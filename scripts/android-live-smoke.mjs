#!/usr/bin/env node

import { createHash, createHmac, randomBytes, randomUUID } from "node:crypto";
import { existsSync } from "node:fs";
import { mkdir, readFile, rename, rm, writeFile } from "node:fs/promises";
import { homedir } from "node:os";
import { dirname, resolve } from "node:path";
import { spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import { cert, getApps, initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { getStorage } from "firebase-admin/storage";

const rootDir = fileURLToPath(new URL("../", import.meta.url));
const statePath = process.env.DUEWISE_SMOKE_STATE ?? resolve(homedir(), ".omni/tmp/duewise-native-smoke/credentials.json");
const evidenceDir = dirname(statePath);
const args = process.argv.slice(2);
const command = args[0];
const baseArg = args.indexOf("--base");
const baseUrl = (baseArg >= 0 ? args[baseArg + 1] : "http://localhost:3000").replace(/\/$/, "");
const isLocal = new URL(baseUrl).hostname === "localhost" || new URL(baseUrl).hostname === "127.0.0.1";
const results = [];
const differences = [];
const created = { tasks: [], documents: [], subscriptions: [], inventory: [], familyMembers: [], lifeEvents: [], streamItems: [] };
const uploads = new Map();

if (existsSync(resolve(rootDir, ".env.local"))) process.loadEnvFile(resolve(rootDir, ".env.local"));
else if (existsSync(resolve(rootDir, ".env"))) process.loadEnvFile(resolve(rootDir, ".env"));

function adminApp() {
  if (getApps().length) return getApps()[0];
  const projectId = process.env.FIREBASE_PROJECT_ID ?? process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID;
  const clientEmail = process.env.FIREBASE_CLIENT_EMAIL;
  const privateKey = process.env.FIREBASE_PRIVATE_KEY?.replace(/\\n/g, "\n");
  if (!projectId || !clientEmail || !privateKey) throw new Error("Firebase Admin environment is incomplete.");
  return initializeApp({ credential: cert({ projectId, clientEmail, privateKey }) });
}

function bucketName() {
  const value = process.env.GCP_STORAGE_BUCKET ?? process.env.FIREBASE_STORAGE_BUCKET ?? process.env.NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET;
  if (!value) throw new Error("Storage bucket environment is missing.");
  return value;
}

async function readState() {
  const state = JSON.parse(await readFile(statePath, "utf8"));
  if (!state.uid || !state.email || !state.password || !state.marker) throw new Error("Disposable smoke state is invalid.");
  return state;
}

async function saveState(state) {
  await mkdir(evidenceDir, { recursive: true, mode: 0o700 });
  await writeFile(statePath, `${JSON.stringify(state, null, 2)}\n`, { mode: 0o600 });
}

async function saveJson(name, value) {
  await mkdir(evidenceDir, { recursive: true, mode: 0o700 });
  const path = resolve(evidenceDir, name);
  await writeFile(path, `${JSON.stringify(value, null, 2)}\n`, { mode: 0o600 });
  return path;
}

async function provision() {
  if (existsSync(statePath)) throw new Error(`Refusing to create a second account: ${statePath} already exists.`);
  const marker = `duewise-native-smoke-${Date.now()}-${randomBytes(4).toString("hex")}`;
  const email = `${marker}@example.com`;
  const password = `${randomBytes(30).toString("base64url")}-Dw9!`;
  const user = await getAuth(adminApp()).createUser({ email, password, displayName: `Native Smoke ${marker.slice(-12)}`, emailVerified: false });
  const temporary = `${statePath}.tmp`;
  await mkdir(evidenceDir, { recursive: true, mode: 0o700 });
  await writeFile(temporary, `${JSON.stringify({ uid: user.uid, email, password, marker, createdAt: new Date().toISOString() })}\n`, { mode: 0o600 });
  await rename(temporary, statePath);
  console.log(JSON.stringify({ provisioned: true, uid: user.uid, email, marker, credentialFile: statePath, mode: "600" }, null, 2));
}

async function rotatePassword() {
  const state = await readState();
  const password = `${randomBytes(30).toString("base64url")}-Dw9!`;
  await getAuth(adminApp()).updateUser(state.uid, { password });
  await writeFile(statePath, `${JSON.stringify({ ...state, password, rotatedAt: new Date().toISOString() })}\n`, { mode: 0o600 });
  console.log(JSON.stringify({ rotated: true, uid: state.uid, credentialFile: statePath, mode: "600" }));
}

async function firebaseToken(state) {
  const apiKey = process.env.NEXT_PUBLIC_FIREBASE_API_KEY;
  if (!apiKey) throw new Error("NEXT_PUBLIC_FIREBASE_API_KEY is missing.");
  const response = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${apiKey}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email: state.email, password: state.password, returnSecureToken: true }),
  });
  const body = await response.json();
  if (!response.ok || !body.idToken || body.localId !== state.uid) throw new Error(`Firebase password sign-in failed (${response.status}).`);
  return body.idToken;
}

function generateTotpCode(secret, now = Date.now(), drift = 0) {
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  const normalized = secret.toUpperCase().replace(/[^A-Z2-7]/g, "");
  let bits = "";
  for (const char of normalized) bits += alphabet.indexOf(char).toString(2).padStart(5, "0");
  const bytes = [];
  for (let index = 0; index + 8 <= bits.length; index += 8) bytes.push(parseInt(bits.slice(index, index + 8), 2));
  const counter = Math.floor(now / 1000 / 30) + drift;
  const buffer = Buffer.alloc(8);
  buffer.writeBigUInt64BE(BigInt(counter));
  const hmac = createHmac("sha1", Buffer.from(bytes)).update(buffer).digest();
  const offset = hmac[hmac.length - 1] & 0x0f;
  const binary = ((hmac[offset] & 0x7f) << 24) | ((hmac[offset + 1] & 0xff) << 16) | ((hmac[offset + 2] & 0xff) << 8) | (hmac[offset + 3] & 0xff);
  return String(binary % 1_000_000).padStart(6, "0");
}

function invalidTotpCode(secret) {
  const valid = new Set([-1, 0, 1].map((drift) => generateTotpCode(secret, Date.now(), drift)));
  let candidate = generateTotpCode(secret);
  while (valid.has(candidate)) candidate = String((Number(candidate) + 1) % 1_000_000).padStart(6, "0");
  return candidate;
}

async function remoteMfaStatus(token) {
  const response = await fetch("https://duewise.aamsdn.space/api/mfa/status", { headers: { Authorization: `Bearer ${token}` } });
  const body = await response.json().catch(() => null);
  return { status: response.status, enabled: body?.data?.enabled, verified: body?.data?.verified };
}

async function mfaEnroll() {
  const state = await readState();
  assert(isLocal, "mfa-enroll requires the local BFF; use --base http://localhost:3000.");
  assert(!state.mfaEnrolledAt, "TOTP MFA is already enrolled for this disposable account.");
  const token = await firebaseToken(state);
  const before = (await api(token, "GET", "/api/mfa/status", 200)).data;
  assert(before.enabled === false && before.verified === true, "The fresh account did not start with MFA disabled.");
  const setup = (await api(token, "POST", "/api/mfa/setup", 200, {})).data;
  assert(typeof setup.secret === "string" && /^[A-Z2-7]+$/.test(setup.secret), "The setup response did not contain a valid base32 secret.");
  await saveState({ ...state, totpSecret: setup.secret, mfaSetupAt: new Date().toISOString() });
  const verification = (await api(token, "POST", "/api/mfa/verify", 200, { code: generateTotpCode(setup.secret), rememberDevice: false })).data;
  assert(verification.enabled === true && verification.verified === true, "The local genuine TOTP verification was not accepted.");
  const localUnverifiedAfter = await fetch(`${baseUrl}/api/mfa/status`, { headers: { Authorization: `Bearer ${token}` } }).then(async (response) => ({ status: response.status, ...(await response.json())?.data }));
  const productionAfter = await remoteMfaStatus(token);
  assert(localUnverifiedAfter.status === 200 && localUnverifiedAfter.enabled === true && localUnverifiedAfter.verified === false, "A fresh local request did not require MFA after enrollment.");
  assert(productionAfter.status === 200 && productionAfter.enabled === true && productionAfter.verified === false, "Production MFA status did not expose enabled-but-unverified state.");
  await saveState({ ...state, totpSecret: setup.secret, mfaSetupAt: new Date().toISOString(), mfaEnrolledAt: new Date().toISOString() });
  const report = { uid: state.uid, before: { enabled: before.enabled, verified: before.verified }, verification: { status: 200, enabled: verification.enabled, verified: verification.verified }, localUnverifiedAfter, productionAfter, artifact: "android/app/build/outputs/apk/release/duewise-1.0.0-release.apk", completedAt: new Date().toISOString(), secretOrCodeRecorded: false };
  const path = await saveJson("90-mfa-enrollment.json", report);
  console.log(JSON.stringify({ enrolled: true, uid: state.uid, local: localUnverifiedAfter, production: productionAfter, report: path }, null, 2));
}

async function nativeMfaType() {
  const state = await readState();
  assert(typeof state.totpSecret === "string", "No enrolled TOTP secret is available in private state.");
  const serialArg = args.indexOf("--device");
  const serial = serialArg >= 0 ? args[serialArg + 1] : process.env.ANDROID_SERIAL;
  assert(serial, "Use --device SERIAL or ANDROID_SERIAL to choose an Android device.");
  const adb = process.env.ADB ?? resolve(process.env.ANDROID_HOME ?? resolve(homedir(), "Library/Android/sdk"), "platform-tools/adb");
  assert(existsSync(adb), "ADB was not found; set ADB or ANDROID_HOME.");
  runAdb();
  function runAdb() {
    for (const key of ["KEYCODE_MOVE_END", ...Array(6).fill("KEYCODE_DEL")]) {
      const cleared = spawnSync(adb, ["-s", serial, "shell", "input", "keyevent", key], { stdio: "ignore" });
      if (cleared.status !== 0) throw new Error("Could not focus/clear the native MFA code field using ADB.");
    }
    const invalid = args.includes("--invalid");
    const code = invalid ? invalidTotpCode(state.totpSecret) : generateTotpCode(state.totpSecret);
    const typed = spawnSync(adb, ["-s", serial, "shell", "input", "text", code], { stdio: "ignore" });
    if (typed.status !== 0) throw new Error("Could not type the native MFA code using ADB.");
    console.log(JSON.stringify({ typed: true, invalid, device: serial, codeRecorded: false }));
  }
}

async function nativeSignIn() {
  const state = await readState();
  const serialArg = args.indexOf("--device");
  const serial = serialArg >= 0 ? args[serialArg + 1] : process.env.ANDROID_SERIAL;
  assert(serial, "Use --device SERIAL or ANDROID_SERIAL to choose an Android device.");
  const adb = process.env.ADB ?? resolve(process.env.ANDROID_HOME ?? resolve(homedir(), "Library/Android/sdk"), "platform-tools/adb");
  assert(existsSync(adb), "ADB was not found; set ADB or ANDROID_HOME.");
  const pause = (milliseconds) => new Promise((resolvePause) => setTimeout(resolvePause, milliseconds));
  const input = (inputArgs) => {
    const result = spawnSync(adb, ["-s", serial, "shell", "input", ...inputArgs], { stdio: "ignore" });
    if (result.status !== 0) throw new Error("Native sign-in ADB input failed.");
  };
  input(["tap", "540", "966"]);
  await pause(1000);
  input(["text", state.email]);
  await pause(2500);
  const dumped = spawnSync(adb, ["-s", serial, "exec-out", "uiautomator", "dump", "/dev/tty"], { encoding: "utf8" });
  const emailNode = dumped.stdout?.match(/<node\b[^>]*class="android\.widget\.EditText"[^>]*password="false"[^>]*>/g)?.[0] ?? "";
  const emailValue = emailNode.match(/\btext="([^"]*)"/)?.[1] ?? "";
  assert(emailValue === state.email, "Native email field did not retain the complete disposable address; no credentials were logged.");
  input(["keyevent", "KEYCODE_BACK"]);
  await pause(1000);
  input(["tap", "540", "1183"]);
  await pause(1000);
  input(["text", state.password]);
  await pause(3000);
  input(["keyevent", "KEYCODE_BACK"]);
  await pause(1000);
  input(["tap", "576", "1381"]);
  console.log(JSON.stringify({ submitted: true, emailVerified: true, device: serial, credentialsRecorded: false }));
}

async function invalidateUser() {
  const state = await readState();
  let deletion = "deleted";
  try { await getAuth(adminApp()).deleteUser(state.uid); }
  catch (error) {
    if (error?.errorInfo?.code !== "auth/user-not-found" && error?.code !== "auth/user-not-found") throw error;
    deletion = "already-deleted";
  }
  let authGone = false;
  try { await getAuth(adminApp()).getUser(state.uid); }
  catch (error) { authGone = error?.errorInfo?.code === "auth/user-not-found" || error?.code === "auth/user-not-found"; }
  assert(authGone, "Deleted Firebase Auth user still exists.");
  await saveState({ ...state, invalidatedAt: new Date().toISOString() });
  const path = await saveJson("99-auth-invalidation.json", { uid: state.uid, deletion, authGone, invalidatedAt: new Date().toISOString() });
  console.log(JSON.stringify({ deletion, authGone, uid: state.uid, report: path }));
}

function summarizeBody(body) {
  if (Array.isArray(body?.data)) return { envelope: "data[]", count: body.data.length };
  if (body?.data && typeof body.data === "object") {
    const summary = { envelope: "data{}", keys: Object.keys(body.data).sort() };
    if (typeof body.data.id === "string") summary.id = body.data.id;
    return summary;
  }
  if (body?.ok === true) return { envelope: "ok", ok: true };
  return { envelope: "error", error: body?.error, code: body?.code, details: body?.details ? Object.keys(body.details) : undefined };
}

async function api(token, method, path, expected, body) {
  const response = await fetch(`${baseUrl}${path}`, {
    method,
    headers: {
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
    },
    ...(body !== undefined ? { body: JSON.stringify(body) } : {}),
  });
  const text = await response.text();
  let json;
  try { json = JSON.parse(text); } catch { throw new Error(`${method} ${path}: non-JSON ${response.status}`); }
  const allowed = Array.isArray(expected) ? expected : [expected];
  const record = { method, path, status: response.status, ...summarizeBody(json) };
  results.push(record);
  if (!allowed.includes(response.status)) {
    console.error(JSON.stringify(record));
    throw new Error(`${method} ${path}: expected ${allowed.join("/")}, got ${response.status}: ${json?.error ?? "unknown error"}`);
  }
  if (allowed.some((status) => status >= 200 && status < 300)) {
    if (path.includes("/delete") || method === "DELETE") {
      if (json?.ok !== true) throw new Error(`${method} ${path}: missing {ok:true}`);
    } else if (!json || typeof json !== "object" || !("data" in json)) {
      throw new Error(`${method} ${path}: missing data envelope`);
    }
  } else if (!json?.error) {
    throw new Error(`${method} ${path}: expected an error envelope`);
  }
  console.log(JSON.stringify(record));
  return json;
}

function assert(condition, message) {
  if (!condition) throw new Error(message);
}

function timestampKind(value) {
  return typeof value === "string" && /^\d{4}-\d{2}-\d{2}T/.test(value) ? "ISO" : typeof value;
}

function checkTimestamp(label, item) {
  const createdKind = timestampKind(item.createdAt);
  const updatedKind = timestampKind(item.updatedAt);
  results.push({ check: "timestamps", label, createdAt: createdKind, updatedAt: updatedKind });
  if (isLocal || args.includes("--strict")) {
    assert(createdKind === "ISO" && updatedKind === "ISO", `${label}: timestamps were not serialized to ISO strings`);
  } else if (createdKind !== "ISO" || updatedKind !== "ISO") {
    differences.push(`${label}: production returned ${createdKind}/${updatedKind} timestamp representations instead of the repaired local ISO representation.`);
  }
}

function observeCleared(label, item, fields) {
  for (const field of fields) {
    const cleared = field === "purchasePrice" ? item[field] === null || item[field] === "" : item[field] === "";
    results.push({ check: "clear", label, field, valueType: item[field] === null ? "null" : typeof item[field], cleared });
    if (isLocal || args.includes("--strict")) assert(cleared, `${label}: ${field} did not clear; got ${JSON.stringify(item[field])}`);
    else if (!cleared) differences.push(`${label}: production PATCH did not clear ${field}; repaired local BFF behavior awaits Hosting deployment.`);
  }
}

function sha256(bytes) { return createHash("sha256").update(bytes).digest("hex"); }

const png = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAFElEQVR4nGP8z8DAwMDAxMDAwMAAAAwAAf8B9pQAAAAASUVORK5CYII=", "base64");

async function uploadAndVerify(token, state, kind) {
  const fileName = `${state.marker}-${kind}.png`;
  const signed = (await api(token, "POST", `/api/${kind}/upload-url`, 200, { fileName, contentType: "image/png" })).data;
  assert(signed.storagePath.startsWith(`users/${state.uid}/${kind}/`), `${kind}: upload path is not scoped to disposable UID`);
  assert(signed.fileUrl === `gs://${signed.bucket}/${signed.storagePath}`, `${kind}: fileUrl does not match storagePath`);
  uploads.set(signed.storagePath, signed.bucket);
  let previousBuckets = {};
  try { previousBuckets = JSON.parse(await readFile(resolve(evidenceDir, "upload-buckets.json"), "utf8")); } catch {}
  await saveJson("upload-buckets.json", { ...previousBuckets, ...Object.fromEntries(uploads) });
  results.push({ check: "signed-upload-url", kind, bucket: signed.bucket, storagePath: signed.storagePath, ttl: "server-configured" });
  const put = await fetch(signed.uploadUrl, { method: "PUT", headers: { "Content-Type": "image/png" }, body: png });
  results.push({ method: "PUT", path: `signed-${kind}-upload`, status: put.status, byteCount: png.length });
  if (put.status !== 200) {
    const xml = await put.text();
    const code = xml.match(/<Code>([^<]+)<\/Code>/)?.[1];
    const message = xml.match(/<Message>([^<]+)<\/Message>/)?.[1];
    throw new Error(`${kind}: signed GCS PUT failed (${put.status})${code ? ` ${code}` : ""}${message ? `: ${message}` : ""}`);
  }
  const [stored] = await getStorage(adminApp()).bucket(signed.bucket).file(signed.storagePath).download();
  assert(sha256(stored) === sha256(png), `${kind}: Admin GCS byte read-back differs`);
  results.push({ check: "gcs-readback", kind, storagePath: signed.storagePath, bytes: stored.length, sha256: sha256(stored) });
  return { ...signed, fileName, contentType: "image/png" };
}

async function verifySignedRead(token, upload, download = false) {
  const route = download ? "/api/storage/download-url" : "/api/storage/read-url";
  const signed = (await api(token, "POST", route, 200, { storagePath: upload.storagePath })).data;
  assert(typeof signed.url === "string" && signed.url.startsWith("https://"), "Signed read URL is absent or not HTTPS");
  const response = await fetch(signed.url);
  const bytes = Buffer.from(await response.arrayBuffer());
  results.push({ method: "GET", path: download ? "signed-download" : "signed-read", status: response.status, disposition: response.headers.get("content-disposition") ? "present" : "absent", bytes: bytes.length });
  assert(response.status === 200 && sha256(bytes) === sha256(png), "Signed URL did not return the uploaded bytes");
  assert(!download || /attachment/i.test(response.headers.get("content-disposition") ?? ""), "Download URL did not request attachment disposition");
}

async function deleteResource(token, collection, id) {
  if (!id) return;
  await api(token, "DELETE", `/api/${collection}?id=${encodeURIComponent(id)}`, 200);
  created[collection === "family" ? "familyMembers" : collection === "life-events" ? "lifeEvents" : collection]?.push?.();
}

async function cleanupApiRecords(token) {
  const routeFor = { lifeEvents: "life-events", familyMembers: "family" };
  for (const [collection, ids] of Object.entries(created)) {
    const route = routeFor[collection] ?? collection;
    for (const id of [...new Set(ids)].reverse()) {
      try { await api(token, "DELETE", `/api/${route}?id=${encodeURIComponent(id)}`, 200); }
      catch (error) { differences.push(`API cleanup ${route}/${id}: ${error.message}`); }
    }
  }
  for (const [path, bucket] of uploads) {
    try { await getStorage(adminApp()).bucket(bucket).file(path).delete({ ignoreNotFound: true }); }
    catch (error) { differences.push(`GCS cleanup ${path}: ${error.message}`); }
  }
}

async function smoke() {
  const state = await readState();
  const token = await firebaseToken(state);
  const db = getFirestore(adminApp());
  await mkdir(evidenceDir, { recursive: true, mode: 0o700 });
  try {
    await api(null, "GET", "/api/tasks", 401);
    await api("invalid-smoke-token", "GET", "/api/tasks", 401);
    const mfa = (await api(token, "GET", "/api/mfa/status", 200)).data;
    assert(mfa.enabled === false && mfa.verified === true, "Disposable account is not naturally MFA-not-enrolled");
    results.push({ check: "mfa", enabled: false, verified: true });
    await api(token, "POST", "/api/me", 200);

    const taskTitle = `${state.marker} recurring task`;
    const task = (await api(token, "POST", "/api/tasks", 201, {
      title: taskTitle, category: "Other", dueDate: "2026-12-15", reminderDates: ["2026-12-14"], status: "upcoming", recurrenceInterval: "weekly", recurrenceEndDate: "2027-01-31", notes: "clear this note",
    })).data;
    assert(task.id && task.title === taskTitle, "Task create content mismatch");
    created.tasks.push(task.id);
    checkTimestamp("task POST", task);
    const patchedTask = (await api(token, "PATCH", "/api/tasks", 200, { id: task.id, title: `${taskTitle} edited`, notes: "temporary note" })).data;
    assert(patchedTask.id === task.id && patchedTask.title.endsWith("edited"), "Task PATCH content mismatch");
    checkTimestamp("task PATCH", patchedTask);
    const clearedTask = (await api(token, "PATCH", "/api/tasks", 200, { id: task.id, notes: "", recurrenceEndDate: "" })).data;
    observeCleared("task PATCH", clearedTask, ["notes", "recurrenceEndDate"]);
    await api(token, "PATCH", "/api/tasks", 200, { id: task.id, status: "completed" });
    const tasks = (await api(token, "GET", "/api/tasks", 200)).data;
    const original = tasks.find((item) => item.id === task.id && item.status === "completed");
    const recurrence = tasks.find((item) => item.title === `${taskTitle} edited` && item.dueDate === "2026-12-22");
    assert(original?.status === "completed", "Completed task did not persist on GET");
    assert(recurrence?.status === "upcoming" && recurrence.recurrenceInterval === "weekly", "Weekly next occurrence missing or incorrect");
    assert(Array.isArray(recurrence.reminderDates) && recurrence.reminderDates.length === 0, "Recurrence copied source reminders");
    const uniqueRecurrenceId = recurrence.id !== task.id;
    if (!uniqueRecurrenceId) {
      const snapshot = await db.collection("users").doc(state.uid).collection("tasks").where("dueDate", "==", "2026-12-22").get();
      const actual = snapshot.docs.filter((doc) => doc.id !== task.id && doc.data().title === `${taskTitle} edited`).sort((a, b) => (b.data().createdAt?.toMillis?.() ?? 0) - (a.data().createdAt?.toMillis?.() ?? 0))[0];
      assert(actual, "Could not identify actual next-occurrence Firestore document for cleanup");
      created.tasks.push(actual.id);
      differences.push(`${isLocal ? "Local" : "Production"} recurrence response aliases the completed source ID ${task.id} instead of the new Firestore document ID ${actual.id}.`);
    } else {
      created.tasks.push(recurrence.id);
    }
    if (isLocal || args.includes("--strict")) assert(uniqueRecurrenceId, "Local recurrence response used the completed source ID for the next occurrence");
    results.push({ check: "task-recurrence", sourceStatus: original.status, nextDueDate: recurrence.dueDate, nextStatus: recurrence.status, remindersCleared: true, uniqueRecurrenceId });

    const document = (await api(token, "POST", "/api/documents", 201, { title: `${state.marker} document`, type: "Other", ownerName: "Native Smoke", issueDate: "2026-01-01", expiryDate: "2027-01-01", tags: ["smoke"], notes: "temporary" })).data;
    created.documents.push(document.id);
    checkTimestamp("document POST", document);
    const clearedDocument = (await api(token, "PATCH", "/api/documents", 200, { id: document.id, title: `${state.marker} document edited`, expiryDate: "", notes: "" })).data;
    assert(clearedDocument.title.endsWith("edited"), "Document title PATCH missing");
    observeCleared("document PATCH", clearedDocument, ["expiryDate", "notes"]);

    const subscription = (await api(token, "POST", "/api/subscriptions", 201, { name: `${state.marker} subscription`, category: "Software", cost: 12.5, currency: "USD", billingCycle: "monthly", nextBillingDate: "2026-12-15", recurrenceInterval: "monthly", recurrenceEndDate: "2027-03-31", cancellationUrl: "https://example.com/cancel", status: "active", notes: "temporary" })).data;
    assert(subscription.id && subscription.cost === 12.5, "Subscription create content mismatch");
    created.subscriptions.push(subscription.id);
    checkTimestamp("subscription POST", subscription);
    const patchedSubscription = (await api(token, "PATCH", "/api/subscriptions", 200, { id: subscription.id, name: `${subscription.name} edited`, cost: 14.25 })).data;
    assert(patchedSubscription.cost === 14.25 && patchedSubscription.name.endsWith("edited"), "Subscription update content mismatch");
    checkTimestamp("subscription PATCH", patchedSubscription);
    const clearedSubscription = (await api(token, "PATCH", "/api/subscriptions", 200, { id: subscription.id, cancellationUrl: "", recurrenceEndDate: "", notes: "" })).data;
    observeCleared("subscription PATCH", clearedSubscription, ["cancellationUrl", "recurrenceEndDate", "notes"]);
    await api(token, "PATCH", "/api/subscriptions", 200, { id: subscription.id, status: "cancelled" });
    const subscriptions = (await api(token, "GET", "/api/subscriptions", 200)).data;
    assert(subscriptions.find((item) => item.id === subscription.id)?.status === "cancelled", "Cancelled subscription missing");
    const nextSubscription = subscriptions.find((item) => item.name === `${subscription.name} edited` && item.nextBillingDate === "2027-01-15");
    assert(nextSubscription?.status === "active", "Monthly subscription recurrence missing");
    const uniqueSubscriptionRecurrenceId = nextSubscription.id !== subscription.id;
    if (!uniqueSubscriptionRecurrenceId) {
      const snapshot = await db.collection("users").doc(state.uid).collection("subscriptions").where("nextBillingDate", "==", "2027-01-15").get();
      const actual = snapshot.docs.filter((doc) => doc.id !== subscription.id && doc.data().name === `${subscription.name} edited`).sort((a, b) => (b.data().createdAt?.toMillis?.() ?? 0) - (a.data().createdAt?.toMillis?.() ?? 0))[0];
      assert(actual, "Could not identify actual next-subscription Firestore document for cleanup");
      created.subscriptions.push(actual.id);
      differences.push(`${isLocal ? "Local" : "Production"} subscription recurrence response aliases the cancelled source ID ${subscription.id} instead of the new Firestore document ID ${actual.id}.`);
    } else {
      created.subscriptions.push(nextSubscription.id);
    }
    if (isLocal || args.includes("--strict")) assert(uniqueSubscriptionRecurrenceId, "Local subscription recurrence response used the source ID for the next occurrence");
    results.push({ check: "subscription-recurrence", sourceStatus: "cancelled", nextBillingDate: nextSubscription.nextBillingDate, nextStatus: nextSubscription.status, uniqueRecurrenceId: uniqueSubscriptionRecurrenceId });

    let localStorageBlocked = false;
    try {
    const streamUpload = await uploadAndVerify(token, state, "stream");
    const stream = (await api(token, "POST", "/api/stream", 201, { message: `${state.marker} attached stream`, storagePath: streamUpload.storagePath, fileName: streamUpload.fileName, contentType: streamUpload.contentType })).data;
    created.streamItems.push(stream.id);
    assert(stream.storagePath === streamUpload.storagePath && stream.fileName === streamUpload.fileName, "Stream attachment reference mismatch");
    const streamRead = (await api(token, "GET", "/api/stream", 200)).data;
    assert(streamRead.some((item) => item.id === stream.id && item.storagePath === streamUpload.storagePath), "Stream attachment did not persist");
    await verifySignedRead(token, streamUpload);
    await verifySignedRead(token, streamUpload, true);
    await api(null, "POST", "/api/storage/read-url", 401, { storagePath: streamUpload.storagePath });
    await api(token, "POST", "/api/storage/read-url", 403, { storagePath: "users/a-different-uid/stream/secret.png" });
    await api(token, "POST", "/api/storage/download-url", 403, { storagePath: `users/${state.uid}/../outside.png` });
    results.push({ check: "storage-isolation", wrongUserPrefix: 403, parentTraversal: 403, unauthenticated: 401 });
    await api(token, "DELETE", `/api/stream?id=${encodeURIComponent(stream.id)}`, 200);
    const [deletedStreamObject] = await getStorage(adminApp()).bucket(streamUpload.bucket).file(streamUpload.storagePath).exists();
    assert(!deletedStreamObject, "Stream DELETE did not remove its GCS object");
    results.push({ check: "stream-delete", documentRemoved: true, gcsObjectRemoved: true });
    uploads.delete(streamUpload.storagePath);
    created.streamItems = created.streamItems.filter((id) => id !== stream.id);

    const inventoryUpload = await uploadAndVerify(token, state, "inventory");
    await verifySignedRead(token, inventoryUpload);
    const inventory = (await api(token, "POST", "/api/inventory", 201, { name: `${state.marker} inventory`, category: "Electronics", purchaseDate: "2026-01-01", purchasePrice: 99.95, currency: "USD", warrantyExpiryDate: "2027-01-01", documentIds: [], receiptDocumentId: "", imageUrl: inventoryUpload.fileUrl, storagePath: inventoryUpload.storagePath, notes: "temporary" })).data;
    created.inventory.push(inventory.id);
    const createImagesPersisted = inventory.imageUrl === inventoryUpload.fileUrl && inventory.storagePath === inventoryUpload.storagePath;
    if (isLocal || args.includes("--strict")) assert(createImagesPersisted, "Inventory image fields were not persisted on create");
    else if (!createImagesPersisted) differences.push("Production inventory create dropped imageUrl/storagePath; repaired local schema behavior awaits Hosting deployment.");
    const inventoryRead = (await api(token, "GET", "/api/inventory", 200)).data;
    const getImagesPersisted = inventoryRead.find((item) => item.id === inventory.id)?.storagePath === inventoryUpload.storagePath;
    if (isLocal || args.includes("--strict")) assert(getImagesPersisted, "Inventory storagePath missing on GET");
    else if (!getImagesPersisted) differences.push("Production inventory GET omitted storagePath after upload/reference create; native inventory photo display awaits Hosting deployment.");
    const patchedInventory = (await api(token, "PATCH", "/api/inventory", 200, { id: inventory.id, name: `${inventory.name} edited`, purchasePrice: 120.25 })).data;
    assert(patchedInventory.purchasePrice === 120.25, "Inventory numeric update mismatch");
    const clearedInventory = (await api(token, "PATCH", "/api/inventory", 200, { id: inventory.id, purchasePrice: null, warrantyExpiryDate: "", notes: "", storagePath: "", imageUrl: "" })).data;
    const nullablePricePersisted = clearedInventory.purchasePrice === null;
    if (isLocal || args.includes("--strict")) assert(nullablePricePersisted, "Inventory nullable price PATCH mismatch");
    else if (!nullablePricePersisted) differences.push(`Production inventory nullable-price PATCH returned ${JSON.stringify(clearedInventory.purchasePrice)} instead of null; repaired local behavior awaits Hosting deployment.`);
    observeCleared("inventory PATCH", clearedInventory, ["warrantyExpiryDate", "notes", "storagePath", "imageUrl"]);
    results.push({ check: "inventory-image", createPersisted: createImagesPersisted, getPersisted: getImagesPersisted, nullablePrice: nullablePricePersisted, returnedPurchasePrice: clearedInventory.purchasePrice });
    } catch (error) {
      if (!isLocal || args.includes("--strict") || !/NoSuchBucket/.test(error?.message ?? "")) throw error;
      localStorageBlocked = true;
      differences.push(`Local signed GCS upload is blocked by NoSuchBucket for ${bucketName()}; independent non-storage CRUD checks continued.`);
      results.push({ check: "local-storage-blocker", signedPut: "404 NoSuchBucket", subsequentStorageChecksSkipped: true });
    }

    await api(token, "POST", "/api/inventory", 422, { name: `${state.marker} invalid`, category: "Electronics", purchasePrice: -1 });
    if (isLocal || args.includes("--strict")) await api(token, "POST", "/api/inventory", 422, { name: `${state.marker} invalid image`, category: "Electronics", imageUrl: 42 });

    const family = (await api(token, "POST", "/api/family", 201, { name: `Native Smoke ${state.marker.slice(-8)}`, relationship: "Other", dateOfBirth: "1990-01-01", notes: "temporary" })).data;
    created.familyMembers.push(family.id);
    const familyPatched = (await api(token, "PATCH", "/api/family", 200, { id: family.id, relationship: "Sibling", notes: "" })).data;
    assert(familyPatched.relationship === "Sibling", "Family edit mismatch");
    observeCleared("family PATCH", familyPatched, ["notes"]);

    const event = (await api(token, "POST", "/api/life-events", 201, { title: `${state.marker} event`, type: "custom", date: "2026-02-01", endDate: "2026-02-02", personName: "Native Smoke", importance: "medium", privacy: "normal", notes: "temporary" })).data;
    created.lifeEvents.push(event.id);
    const eventPatched = (await api(token, "PATCH", "/api/life-events", 200, { id: event.id, location: "Test location", endDate: "", notes: "" })).data;
    assert(eventPatched.location === "Test location", "Life event edit mismatch");
    observeCleared("life-event PATCH", eventPatched, ["endDate", "notes"]);

    const dashboard = (await api(token, "GET", "/api/dashboard", 200)).data;
    const timeline = (await api(token, "GET", "/api/timeline", 200)).data;
    assert(dashboard.counts && dashboard.counts.inventory >= (localStorageBlocked ? 0 : 1) && Array.isArray(timeline), "Dashboard/timeline envelope or aggregate content mismatch");
    assert(timeline.some((item) => item.title?.includes(state.marker)), "Timeline did not include disposable dated records");
    results.push({ check: "aggregates", taskCount: dashboard.counts.tasks, inventoryCount: dashboard.counts.inventory, timelineEvents: timeline.length });
    void db;
  } finally {
    await cleanupApiRecords(token);
    const report = {
      baseUrl,
      liveProject: process.env.FIREBASE_PROJECT_ID ?? process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID,
      uid: state.uid,
      marker: state.marker,
      totalCalls: results.filter((item) => item.method).length,
      checks: results,
      deploymentDifferences: [...new Set(differences)],
      completedAt: new Date().toISOString(),
    };
    const name = isLocal ? "bff-local-report.json" : "bff-production-report.json";
    const path = await saveJson(name, report);
    console.log(JSON.stringify({ report: path, calls: report.totalCalls, deploymentDifferences: report.deploymentDifferences.length }));
  }
}

async function snapshot() {
  const state = await readState();
  const token = await firebaseToken(state);
  const snapshot = { uid: state.uid, marker: state.marker, baseUrl, collections: {} };
  for (const route of ["tasks", "documents", "subscriptions", "inventory", "family", "life-events", "stream"]) {
    const data = (await api(token, "GET", `/api/${route}`, 200)).data;
    snapshot.collections[route] = data.map((item) => ({ id: item.id, title: item.title ?? item.name ?? item.message, status: item.status, dueDate: item.dueDate, nextBillingDate: item.nextBillingDate, issueDate: item.issueDate, expiryDate: item.expiryDate, recurrenceInterval: item.recurrenceInterval, recurrenceEndDate: item.recurrenceEndDate, notes: item.notes, purchasePrice: item.purchasePrice, storagePath: item.storagePath, imageUrl: item.imageUrl, createdAt: item.createdAt }));
  }
  const notifications = (await api(token, "GET", "/api/notifications/preferences", 200)).data;
  snapshot.notifications = { dailyDigestEnabled: notifications.dailyDigestEnabled, browserPushEnabled: notifications.browserPushEnabled };
  const path = await saveJson(`snapshot-${new URL(baseUrl).hostname.replaceAll(".", "-")}.json`, snapshot);
  console.log(JSON.stringify({ snapshot: path, counts: Object.fromEntries(Object.entries(snapshot.collections).map(([key, values]) => [key, values.length])) }, null, 2));
}

async function cleanup() {
  const state = await readState();
  const db = getFirestore(adminApp());
  const userRef = db.collection("users").doc(state.uid);
  const before = {};
  for (const name of ["tasks", "documents", "subscriptions", "inventory", "familyMembers", "lifeEvents", "streamItems"]) {
    const docs = await userRef.collection(name).listDocuments();
    before[name] = docs.length;
  }
  let knownBuckets = {};
  try { knownBuckets = JSON.parse(await readFile(resolve(evidenceDir, "upload-buckets.json"), "utf8")); } catch {}
  const bucketNames = [...new Set([bucketName(), ...Object.values(knownBuckets)])];
  const storage = getStorage(adminApp());
  const storageErrors = [];
  let objectsBefore = 0;
  for (const name of bucketNames) {
    try { const [objects] = await storage.bucket(name).getFiles({ prefix: `users/${state.uid}/` }); objectsBefore += objects.length; }
    catch (error) { storageErrors.push({ bucket: name, phase: "list-before", message: error.message }); }
  }
  await db.recursiveDelete(userRef);
  for (const name of bucketNames) {
    try { await storage.bucket(name).deleteFiles({ prefix: `users/${state.uid}/` }); }
    catch (error) { storageErrors.push({ bucket: name, phase: "delete", message: error.message }); }
  }
  try { await getAuth(adminApp()).deleteUser(state.uid); }
  catch (error) {
    if (error?.errorInfo?.code !== "auth/user-not-found" && error?.code !== "auth/user-not-found") throw error;
  }
  const userDocGone = !(await userRef.get()).exists;
  const remainingDocuments = {};
  for (const name of ["tasks", "documents", "subscriptions", "inventory", "familyMembers", "lifeEvents", "streamItems"]) {
    const docs = await userRef.collection(name).listDocuments();
    remainingDocuments[name] = docs.length;
  }
  let objectsRemaining = 0;
  for (const name of bucketNames) {
    try { const [remaining] = await storage.bucket(name).getFiles({ prefix: `users/${state.uid}/` }); objectsRemaining += remaining.length; }
    catch (error) { storageErrors.push({ bucket: name, phase: "list-after", message: error.message }); }
  }
  let authGone = false;
  try { await getAuth(adminApp()).getUser(state.uid); } catch (error) { authGone = error?.errorInfo?.code === "auth/user-not-found" || error?.code === "auth/user-not-found"; }
  assert(userDocGone && authGone && objectsRemaining === 0 && Object.values(remainingDocuments).every((count) => count === 0), "Disposable account cleanup verification failed");
  const report = { uid: state.uid, email: state.email, marker: state.marker, deletedDocumentCounts: before, remainingDocuments, bucketsChecked: bucketNames, gcsObjectsBefore: objectsBefore, userDocGone, authGone, gcsObjectsRemaining: objectsRemaining, storageErrors, cleanedAt: new Date().toISOString() };
  const path = await saveJson("cleanup-report.json", report);
  console.log(JSON.stringify({ ...report, report: path }, null, 2));
  await rm(statePath, { force: true });
  console.log("Private credential file removed.");
}

if (!command || !["provision", "rotate-password", "smoke", "snapshot", "mfa-enroll", "native-sign-in", "native-mfa-type", "invalidate-user", "cleanup"].includes(command)) {
  console.error("Usage: node scripts/android-live-smoke.mjs provision | rotate-password | smoke --base URL [--strict] | snapshot --base URL | mfa-enroll --base http://localhost:3000 | native-sign-in --device SERIAL | native-mfa-type --device SERIAL [--invalid] | invalidate-user | cleanup");
  process.exit(2);
}

const actions = { provision, "rotate-password": rotatePassword, smoke, snapshot, "mfa-enroll": mfaEnroll, "native-sign-in": nativeSignIn, "native-mfa-type": nativeMfaType, "invalidate-user": invalidateUser, cleanup };
actions[command]().catch(async (error) => {
  console.error(error?.message ?? String(error));
  process.exitCode = 1;
});
