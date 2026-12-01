#!/usr/bin/env node

import { createHash } from "node:crypto";
import { existsSync } from "node:fs";
import { readFile } from "node:fs/promises";
import { basename, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { applicationDefault, cert, getApps, initializeApp } from "firebase-admin/app";
import { getStorage } from "firebase-admin/storage";

const rootDir = fileURLToPath(new URL("../", import.meta.url));
const releaseMetadataPath = resolve(rootDir, "lib/mobile/release.json");
const contentType = "application/vnd.android.package-archive";
const flags = new Set(process.argv.slice(2));
const supportedFlags = new Set(["--dry-run", "--publish"]);

function sha256(bytes) {
  return createHash("sha256").update(bytes).digest("hex");
}

function bucketName() {
  return process.env.GCP_STORAGE_BUCKET ?? process.env.FIREBASE_STORAGE_BUCKET ?? process.env.NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET;
}

function initializeFirebase(storageBucket) {
  if (getApps().length) return getApps()[0];

  const projectId = process.env.FIREBASE_PROJECT_ID ?? process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID;
  const clientEmail = process.env.FIREBASE_CLIENT_EMAIL;
  const privateKey = process.env.FIREBASE_PRIVATE_KEY?.replace(/\\n/g, "\n");

  if (clientEmail || privateKey) {
    if (!projectId || !clientEmail || !privateKey) {
      throw new Error("Complete FIREBASE_PROJECT_ID, FIREBASE_CLIENT_EMAIL, and FIREBASE_PRIVATE_KEY, or use Application Default Credentials.");
    }
    return initializeApp({
      credential: cert({ projectId, clientEmail, privateKey }),
      storageBucket
    });
  }

  return initializeApp({ credential: applicationDefault(), projectId, storageBucket });
}

function validateReleaseShape(release) {
  if (!release || typeof release !== "object") throw new Error("lib/mobile/release.json must contain an object.");
  if (typeof release.versionName !== "string" || !release.versionName) throw new Error("Release versionName is required.");
  if (!Number.isSafeInteger(release.versionCode) || release.versionCode <= 0) throw new Error("Release versionCode must be a positive integer.");
  if (typeof release.fileName !== "string" || release.fileName !== `duewise-${release.versionName}.apk`) {
    throw new Error("Release fileName must match duewise-<versionName>.apk.");
  }
  if (release.objectKey !== `releases/android/${release.fileName}`) {
    throw new Error("Release objectKey must be releases/android/<fileName>.");
  }
  if (!Number.isSafeInteger(release.byteSize) || release.byteSize < 0) throw new Error("Release byteSize must be a non-negative integer.");
  if (typeof release.sha256 !== "string" || (release.sha256 && !/^[a-f0-9]{64}$/.test(release.sha256))) {
    throw new Error("Release sha256 must be empty or a lowercase 64-character SHA-256 digest.");
  }
}

async function main() {
  const unknownFlags = [...flags].filter((flag) => !supportedFlags.has(flag));
  if (unknownFlags.length) throw new Error(`Unknown option: ${unknownFlags.join(", ")}. Use --dry-run or --publish.`);

  const envFile = [".env.local", ".env"].map((name) => resolve(rootDir, name)).find(existsSync);
  if (envFile) {
    process.loadEnvFile(envFile);
    console.log(`Loaded ${basename(envFile)}.`);
  }

  let release;
  try {
    release = JSON.parse(await readFile(releaseMetadataPath, "utf8"));
  } catch {
    throw new Error("Could not read valid JSON from lib/mobile/release.json.");
  }
  validateReleaseShape(release);

  const localApkPath = resolve(rootDir, `android/app/build/outputs/apk/release/duewise-${release.versionName}-release.apk`);
  let bytes;
  try {
    bytes = await readFile(localApkPath);
  } catch {
    throw new Error(`Local APK not found at android/app/build/outputs/apk/release/duewise-${release.versionName}-release.apk. Build the signed release first.`);
  }

  const actualSha256 = sha256(bytes);
  if (!release.byteSize || !release.sha256) {
    throw new Error(
      `Finalize lib/mobile/release.json with the reviewed local APK values before publishing: byteSize=${bytes.byteLength}, sha256="${actualSha256}".`
    );
  }
  if (bytes.byteLength !== release.byteSize || actualSha256 !== release.sha256) {
    throw new Error(
      `Local APK does not match lib/mobile/release.json. Actual byteSize=${bytes.byteLength}, sha256="${actualSha256}". Rebuild or deliberately update the metadata, then retry.`
    );
  }

  const targetBucket = bucketName();
  if (!targetBucket) {
    throw new Error("Configure GCP_STORAGE_BUCKET, FIREBASE_STORAGE_BUCKET, or NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET before publishing.");
  }

  console.log(`Verified local ${release.fileName}: ${release.byteSize} bytes, SHA-256 ${actualSha256}.`);
  console.log(`Storage target: bucket ${targetBucket}, object ${release.objectKey}.`);

  if (flags.has("--dry-run")) {
    console.log("Dry run only; no bucket object was changed.");
    return;
  }
  if (!flags.has("--publish")) {
    throw new Error("No object was written. Add --publish after verifying the artifact and storage target.");
  }

  const app = initializeFirebase(targetBucket);
  const file = getStorage(app).bucket(targetBucket).file(release.objectKey);
  await file.save(bytes, { resumable: false, contentType });
  console.log("Upload completed; reading the object back for byte-for-byte verification.");

  const [storedBytes] = await file.download();
  if (storedBytes.byteLength !== release.byteSize || sha256(storedBytes) !== release.sha256) {
    throw new Error("The bucket object failed its size or SHA-256 verification. Do not distribute the download until storage is repaired.");
  }

  console.log(`Published and verified ${release.objectKey}: ${release.byteSize} bytes, SHA-256 unchanged.`);
}

main().catch((error) => {
  const message = error instanceof Error ? error.message : "Unknown publishing error.";
  console.error(`Android release publish failed: ${message}`);
  process.exitCode = 1;
});
