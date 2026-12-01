#!/usr/bin/env node

import { createHash } from "node:crypto";
import { readFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import { resolve } from "node:path";

const rootDir = fileURLToPath(new URL("../", import.meta.url));
const usage = "Usage: node scripts/verify-android-download.mjs [http://localhost:3000]\nCompares an anonymous website HEAD and GET with the signed local APK.\n";

if (process.argv.includes("--help")) {
  console.log(usage.trimEnd());
} else {
  if (process.argv[2] === "--") process.argv.splice(2, 1);
  await verifyWebsiteDownload(process.argv[2] ?? "http://localhost:3000").catch((error) => {
    const message = error instanceof Error ? error.message : "Unknown verification error.";
    console.error(`Android download verification failed: ${message}`);
    process.exitCode = 1;
  });
}

async function verifyWebsiteDownload(baseUrl) {
  const expected = JSON.parse(await readFile(resolve(rootDir, "lib/mobile/release.json"), "utf8"));
  if (!Number.isSafeInteger(expected.byteSize) || expected.byteSize <= 0 || !/^[a-f0-9]{64}$/.test(expected.sha256 ?? "")) {
    throw new Error("Build the release and finalize lib/mobile/release.json before verifying its download.");
  }
  if (expected.fileName !== `duewise-${expected.versionName}.apk`) {
    throw new Error("Release filename does not match release version.");
  }

  const localPath = resolve(rootDir, `android/app/build/outputs/apk/release/duewise-${expected.versionName}-release.apk`);
  const localBytes = await readFile(localPath);
  const digest = (bytes) => createHash("sha256").update(bytes).digest("hex");
  if (localBytes.byteLength !== expected.byteSize || digest(localBytes) !== expected.sha256) {
    throw new Error("Signed local APK no longer matches release metadata. Do not verify or publish it.");
  }

  const url = new URL("/api/app-download/android", baseUrl);
  if (url.protocol !== "http:" && url.protocol !== "https:") throw new Error("Download URL must use HTTP or HTTPS.");

  const head = await fetch(url, { method: "HEAD", redirect: "error" });
  if (head.status !== 200) throw new Error(`HEAD returned ${head.status}, expected 200.`);
  checkHeadMetadata(head, expected.fileName, expected);

  const response = await fetch(url, { method: "GET", redirect: "error" });
  if (response.status !== 200) throw new Error(`GET returned ${response.status}, expected 200.`);
  checkHeadMetadata(response, expected.fileName, expected);
  const downloadedBytes = Buffer.from(await response.arrayBuffer());
  if (downloadedBytes.byteLength !== localBytes.byteLength || !downloadedBytes.equals(localBytes)) {
    throw new Error("Website body is not byte-for-byte identical to the signed local APK.");
  }
  if (digest(downloadedBytes) !== expected.sha256) throw new Error("Website body failed its SHA-256 check.");

  console.log(`PASS ${url.href}`);
  console.log("PASS anonymous HEAD and GET, content type/length/disposition, version and checksum headers.");
  console.log(`PASS byte-for-byte identity: ${localBytes.byteLength} bytes; SHA-256 ${expected.sha256}.`);
  console.log(`Compared against signed local artifact: ${localPath}`);
}

function checkHeadMetadata(response, fileName, release) {
  const contentType = response.headers.get("content-type");
  if (contentType !== "application/vnd.android.package-archive") {
    throw new Error(`Unexpected Content-Type: ${contentType ?? "missing"}.`);
  }
  if (response.headers.get("content-length") !== String(release.byteSize)) {
    throw new Error(`Content-Length does not equal signed APK size ${release.byteSize}.`);
  }
  if (response.headers.get("content-disposition") !== `attachment; filename="${fileName}"`) {
    throw new Error("Content-Disposition does not contain the expected release filename.");
  }
  if (response.headers.get("x-duewise-app-version") !== release.versionName) {
    throw new Error("Download version header does not match release metadata.");
  }
  if (response.headers.get("x-duewise-app-sha256") !== release.sha256) {
    throw new Error("Download SHA-256 header does not match release metadata.");
  }
}
