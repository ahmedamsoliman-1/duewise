#!/usr/bin/env node
/**
 * One-time migration from the legacy `aamsdn-duewise` Firebase project to
 * raqib's identity project (`aamsdn-space`, database `duewise`) and raqib
 * central storage.
 *
 * Default is a dry run. Writing Firestore requires --apply; moving file bytes
 * additionally requires --files (and raqib storage credentials).
 *
 *   node scripts/migrate-to-raqib.mjs
 *   node scripts/migrate-to-raqib.mjs --apply
 *   node scripts/migrate-to-raqib.mjs --apply --files
 *
 * The legacy credentials must stay available in a local file (default
 * `.env.legacy`); after cutover `.env` points at the new project.
 */

import { createHash } from "node:crypto";
import { existsSync, readFileSync } from "node:fs";
import { resolve } from "node:path";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";

const root = fileURLToPath(new URL("../", import.meta.url));
const require = createRequire(resolve(root, "package.json"));
const admin = require("firebase-admin");
const { getFirestore } = require("firebase-admin/firestore");

const args = process.argv.slice(2);
const flag = (name) => args.includes(`--${name}`);
const arg = (name, fallback) => {
  const index = args.indexOf(`--${name}`);
  return index === -1 ? fallback : args[index + 1];
};

const APPLY = flag("apply");
const FILES = flag("files");
const OLD_ENV = arg("old-env", resolve(root, ".env.legacy"));
const NEW_ENV = arg("new-env", resolve(root, "../raqib/.env"));
const APP_ENV = arg("app-env", resolve(root, ".env"));
const NEW_DB_ARG = arg("new-db", "");
const ONLY_USER = arg("user");
const INCLUDE_EMPTY = flag("include-empty");
const SUBCOLLECTIONS = ["tasks", "documents", "subscriptions", "inventory", "familyMembers", "lifeEvents", "streamItems"];

function loadEnv(path) {
  if (!existsSync(path)) throw new Error(`Missing env file: ${path}`);
  const values = {};
  for (const line of readFileSync(path, "utf8").split("\n")) {
    const match = /^([A-Z0-9_]+)=(.*)$/.exec(line.trim());
    if (!match) continue;
    let value = match[2];
    if ((value.startsWith('"') && value.endsWith('"')) || (value.startsWith("'") && value.endsWith("'"))) {
      value = value.slice(1, -1);
    }
    values[match[1]] = value;
  }
  return values;
}

function credential(env, label) {
  const projectId = env.FIREBASE_PROJECT_ID;
  const clientEmail = env.FIREBASE_CLIENT_EMAIL;
  const privateKey = env.FIREBASE_PRIVATE_KEY?.replace(/\\n/g, "\n");
  if (!projectId || !clientEmail || !privateKey) {
    throw new Error(`${label} needs FIREBASE_PROJECT_ID, FIREBASE_CLIENT_EMAIL and FIREBASE_PRIVATE_KEY.`);
  }
  return { projectId, clientEmail, privateKey };
}

function oldApp(env) {
  const c = credential(env, "The legacy env");
  return admin.initializeApp({ credential: admin.credential.cert(c), projectId: c.projectId }, "legacy");
}

function newApp(env) {
  const c = credential(env, "The raqib env");
  return admin.initializeApp({ credential: admin.credential.cert(c), projectId: c.projectId }, "raqib");
}

function rewrite(value, oldUid, newUid, path = "") {
  if (typeof value === "string") {
    let next = value.split(`users/${oldUid}/`).join(`users/${newUid}/`);
    if (next.startsWith("gs://")) {
      const match = /^gs:\/\/[^/]+\/(.+)$/.exec(next);
      if (match) next = `raqib:${match[1]}`;
    }
    return next;
  }
  if (Array.isArray(value)) return value.map((item, index) => rewrite(item, oldUid, newUid, `${path}[${index}]`));
  if (value && typeof value === "object") {
    if (typeof value.toDate === "function") return value; // Firestore Timestamp
    const out = {};
    for (const [key, item] of Object.entries(value)) {
      // App-level MFA secrets belong to the retired local system, never copy them.
      if (["mfaTotp", "mfaTotpPending", "mfaEnabled"].includes(key)) continue;
      out[key] = rewrite(item, oldUid, newUid, path ? `${path}.${key}` : key);
    }
    return out;
  }
  return value;
}

async function usersByEmail(auth) {
  const map = new Map();
  let page;
  do {
    const result = await auth.listUsers(1000, page);
    for (const user of result.users) {
      if (user.email) map.set(user.email.toLowerCase(), user);
    }
    page = result.pageToken;
  } while (page);
  return map;
}

function storage(env) {
  const base = (env.RAQIB_STORAGE_URL ?? "https://storage.aamsdn.space").replace(/\/+$/, "");
  const auth = (env.RAQIB_AUTH_URL ?? "https://auth.aamsdn.space").replace(/\/+$/, "");
  const clientId = env.RAQIB_STORAGE_CLIENT_ID;
  const clientSecret = env.RAQIB_STORAGE_CLIENT_SECRET;
  if (!clientId || !clientSecret) return null;
  let token = null;
  let expiresAt = 0;

  async function accessToken() {
    if (token && expiresAt > Date.now()) return token;
    const response = await fetch(`${auth}/v3/oauth/token`, {
      method: "POST",
      headers: {
        authorization: `Basic ${Buffer.from(`${clientId}:${clientSecret}`).toString("base64")}`,
        "content-type": "application/x-www-form-urlencoded"
      },
      body: new URLSearchParams({ grant_type: "client_credentials", scope: "storage.read storage.write storage.delete" })
    });
    const payload = await response.json().catch(() => ({}));
    if (!response.ok || !payload.access_token) {
      throw new Error(`Storage token failed: ${payload.error_description ?? payload.error ?? response.status}`);
    }
    token = payload.access_token;
    expiresAt = Date.now() + Math.max(30, (payload.expires_in ?? 900) - 60) * 1000;
    return token;
  }

  async function call(path, init = {}, retry = true) {
    const response = await fetch(`${base}${path}`, {
      ...init,
      headers: {
        authorization: `Bearer ${await accessToken()}`,
        ...(init.body ? { "content-type": "application/json" } : {}),
        ...(init.headers ?? {})
      }
    });
    if (response.status === 401 && retry) {
      token = null;
      return call(path, init, false);
    }
    const payload = await response.json().catch(() => ({}));
    if (!response.ok || payload.ok !== true) {
      const error = new Error(payload.message ?? payload.error ?? `Storage request failed (${response.status}).`);
      error.status = response.status;
      throw error;
    }
    return payload.data;
  }

  return {
    async stat(key) {
      try {
        return await call(`/v1/objects/${key.split("/").map(encodeURIComponent).join("/")}`);
      } catch (error) {
        if (error.status === 404) return null;
        throw error;
      }
    },
    async upload(key, bytes, contentType, sha256) {
      const upload = await call("/v1/uploads", {
        method: "POST",
        body: JSON.stringify({ key, size: bytes.byteLength, contentType, sha256, overwrite: false })
      });
      if (upload.resumable) {
        const start = await fetch(upload.url, {
          method: "POST",
          headers: { ...upload.headers, "x-goog-resumable": "start" }
        });
        const location = start.headers.get("location");
        if (!start.ok || !location) throw new Error(`Storage could not start the upload (${start.status}).`);
        await start.arrayBuffer().catch(() => undefined);
        const write = await fetch(location, {
          method: "PUT",
          headers: {
            "content-type": contentType,
            "content-range": `bytes 0-${Math.max(0, bytes.byteLength - 1)}/${bytes.byteLength}`
          },
          body: bytes
        });
        if (!write.ok) throw new Error(`Storage refused the upload (${write.status}).`);
      } else {
        const write = await fetch(upload.url, { method: upload.method, headers: upload.headers, body: bytes });
        if (!write.ok) throw new Error(`Storage refused the upload (${write.status}).`);
      }
      const done = await call(`/v1/uploads/${encodeURIComponent(upload.uploadId)}/complete`, {
        method: "POST",
        body: "{}"
      });
      return done.object;
    }
  };
}

async function main() {
  const oldEnv = loadEnv(OLD_ENV);
  const newEnv = loadEnv(NEW_ENV);
  const appEnv = loadEnv(APP_ENV);
  const legacy = oldApp(oldEnv);
  const raqib = newApp(newEnv);
  const oldDb = admin.firestore(legacy);
  // Namespaced admin.firestore() ignores a second argument, so the database ID
  // must go through the modular getFirestore() — otherwise every write lands in
  // (default) and a missing target database fails silently instead of loudly.
  //
  // The target database follows the raqib env unless --new-db overrides it.
  // aamsdn-space has no dedicated `duewise` database (Firestore refuses to
  // create one without billing), so the app and this script both use (default).
  const NEW_DB = NEW_DB_ARG || (newEnv.FIREBASE_DATABASE_ID ?? "").trim().replace(/^["']|["']$/g, "") || "(default)";
  const newDb = NEW_DB === "(default)" ? getFirestore(raqib) : getFirestore(raqib, NEW_DB);
  const oldAuth = admin.auth(legacy);
  const newAuth = admin.auth(raqib);
  const oldBucket = admin.storage(legacy).bucket(oldEnv.GCP_STORAGE_BUCKET ?? oldEnv.FIREBASE_STORAGE_BUCKET);

  const targetMap = await usersByEmail(newAuth);
  const oldUsers = [];
  let page;
  do {
    const result = await oldAuth.listUsers(1000, page);
    oldUsers.push(...result.users);
    page = result.pageToken;
  } while (page);

  const legacyDocs = await oldDb.collection("users").get();
  const docsByUid = new Map(legacyDocs.docs.map((doc) => [doc.id, doc.data()]));

  const plan = [];
  for (const user of oldUsers) {
    if (!user.email) continue;
    if (ONLY_USER && user.email.toLowerCase() !== ONLY_USER.toLowerCase()) continue;
    const target = targetMap.get(user.email.toLowerCase());
    const doc = docsByUid.get(user.uid);
    if (!doc && !user.email) continue;
    plan.push({ oldUid: user.uid, email: user.email, newUid: target?.uid ?? null, hasDoc: Boolean(doc) });
  }

  console.log(`Mode: ${APPLY ? "APPLY" : "DRY RUN"}${FILES ? " + files" : ""}`);
  console.log(`Legacy: ${oldEnv.FIREBASE_PROJECT_ID} / (default)`);
  console.log(`Target: ${newEnv.FIREBASE_PROJECT_ID} / ${NEW_DB}`);
  console.log("");

  let migratedDocs = 0;
  let copiedFiles = 0;
  let skippedFiles = 0;
  let skippedUsers = 0;
  const filePlan = [];

  for (const entry of plan) {
    if (!entry.newUid) {
      console.log(`SKIP ${entry.email}: no raqib account with that email. Create/invite it in raqib, then rerun.`);
      skippedUsers += 1;
      continue;
    }
    const oldRef = oldDb.collection("users").doc(entry.oldUid);
    const newRef = newDb.collection("users").doc(entry.newUid);
    const data = docsByUid.get(entry.oldUid) ?? {};
    const counts = {};
    for (const name of SUBCOLLECTIONS) {
      counts[name] = (await oldRef.collection(name).count().get()).data().count;
    }
    const [objects] = await oldBucket.getFiles({ prefix: `users/${entry.oldUid}/`, maxResults: 1000 });
    if (!INCLUDE_EMPTY && !objects.length && !Object.values(counts).some(Boolean)) {
      console.log(`SKIP ${entry.email}: no data to migrate (pass --include-empty to copy the profile anyway).`);
      skippedUsers += 1;
      continue;
    }
    console.log(
      `${entry.email}: ${entry.oldUid} -> ${entry.newUid} ` +
        `(${Object.entries(counts).map(([name, count]) => `${name}=${count}`).join(", ")})`
    );

    if (APPLY) {
      const rewritten = rewrite(data, entry.oldUid, entry.newUid);
      await newRef.set(rewritten, { merge: true });

      for (const name of SUBCOLLECTIONS) {
        if (!counts[name]) continue;
        const snapshot = await oldRef.collection(name).get();
        let batch = newDb.batch();
        let pending = 0;
        for (const doc of snapshot.docs) {
          batch.set(
            newRef.collection(name).doc(doc.id),
            rewrite(doc.data(), entry.oldUid, entry.newUid),
            { merge: true }
          );
          pending += 1;
          if (pending >= 400) {
            await batch.commit();
            batch = newDb.batch();
            pending = 0;
          }
        }
        if (pending) await batch.commit();
      }
      migratedDocs += 1;
    }

    for (const object of objects) {
      const relative = object.name.slice(`users/${entry.oldUid}/`.length);
      filePlan.push({
        email: entry.email,
        oldName: object.name,
        key: `users/${entry.newUid}/${relative}`,
        size: Number(object.metadata.size) || 0,
        contentType: object.metadata.contentType || "application/octet-stream"
      });
    }
  }

  console.log("");
  console.log(`Users to migrate: ${plan.filter((entry) => entry.newUid).length}; skipped without a raqib account: ${skippedUsers}.`);
  console.log(`Files found: ${filePlan.length}.`);

  if (FILES && filePlan.length && !APPLY) {
    // A dry run must not write bytes: an earlier run copied part of the bucket
    // before failing on a content-type rejection, which is not "dry".
    for (const item of filePlan) {
      console.log(`  would copy ${item.key} (${item.size} bytes, ${item.contentType})`);
    }
    console.log(`\nDry run: ${filePlan.length} file(s) would be copied. Re-run with --apply --files to copy them.`);
  } else if (FILES && filePlan.length) {
    const store = storage({ ...newEnv, ...appEnv });
    if (!store) {
      throw new Error("--files needs RAQIB_STORAGE_CLIENT_ID and RAQIB_STORAGE_CLIENT_SECRET in the raqib env.");
    }
    for (const item of filePlan) {
      const existing = await store.stat(item.key);
      if (existing && existing.size === item.size) {
        console.log(`  = ${item.key} (already present)`);
        skippedFiles += 1;
        continue;
      }
      const [bytes] = await oldBucket.file(item.oldName).download();
      const sha256 = createHash("sha256").update(bytes).digest("hex");
      const uploaded = await store.upload(item.key, bytes, item.contentType, sha256);
      if (!uploaded || uploaded.size !== bytes.byteLength) {
        throw new Error(`Upload verification failed for ${item.key}.`);
      }
      console.log(`  + ${item.key} (${bytes.byteLength} bytes)`);
      copiedFiles += 1;
    }
  }

  if (!APPLY) {
    console.log("");
    console.log("Dry run only. Re-run with --apply to write Firestore; add --files to copy bytes.");
  } else {
    console.log("");
    console.log(`Done: ${migratedDocs} user subtree(s) written, ${copiedFiles} file(s) copied, ${skippedFiles} already present.`);
  }

  await legacy.delete();
  await raqib.delete();
}

main().catch((error) => {
  console.error(error instanceof Error ? error.stack ?? error.message : error);
  process.exit(1);
});
