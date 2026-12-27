#!/usr/bin/env node

import { createHash } from "node:crypto";
import { existsSync } from "node:fs";
import { readFile } from "node:fs/promises";
import { resolve } from "node:path";
import { fileURLToPath } from "node:url";

/**
 * Verify the public download path after the Raff migration.
 *
 *   node scripts/verify-android-download.mjs [baseUrl]
 *
 * The website returns 302 to Raff, which returns 302 to a signed storage URL.
 * This checks the redirect headers, the final content type/length and the exact
 * bytes, and compares them with a local signed APK when one is present.
 */

const rootDir = fileURLToPath(new URL("../", import.meta.url));
const usage = "Usage: node scripts/verify-android-download.mjs [http://localhost:3000]\n";

if (process.argv.includes("--help")) {
  console.log(usage.trimEnd());
} else {
  if (process.argv[2] === "--") process.argv.splice(2, 1);
  await verify(process.argv[2] ?? "http://localhost:3000").catch((error) => {
    console.error(`Android download verification failed: ${error instanceof Error ? error.message : error}`);
    process.exitCode = 1;
  });
}

async function verify(baseUrl) {
  const url = new URL("/api/app-download/android", baseUrl);
  if (!["http:", "https:"].includes(url.protocol)) throw new Error("Base URL must be HTTP or HTTPS.");

  const head = await fetch(url, { method: "HEAD", redirect: "manual" });
  if (head.status !== 302) throw new Error(`HEAD returned ${head.status}, expected a 302 to Raff.`);
  const version = head.headers.get("x-duewise-app-version");
  const expectedSha = head.headers.get("x-duewise-app-sha256");
  const location = head.headers.get("location");
  if (!location) throw new Error("HEAD returned no Location.");
  if (!version) throw new Error("HEAD is missing X-Duewise-App-Version.");
  if (!expectedSha || !/^[a-f0-9]{64}$/i.test(expectedSha)) {
    throw new Error("HEAD is missing a valid X-Duewise-App-Sha256.");
  }

  const response = await fetch(url, { redirect: "follow" });
  if (response.status !== 200) throw new Error(`GET returned ${response.status} after redirects.`);
  const contentType = response.headers.get("content-type");
  if (contentType !== "application/vnd.android.package-archive") {
    throw new Error(`Unexpected final Content-Type: ${contentType ?? "missing"}.`);
  }
  const bytes = Buffer.from(await response.arrayBuffer());
  const digest = createHash("sha256").update(bytes).digest("hex");
  if (digest !== expectedSha.toLowerCase()) {
    throw new Error(`Downloaded SHA-256 ${digest} does not match the announced ${expectedSha}.`);
  }

  console.log(`PASS ${url.href}`);
  console.log(`PASS version ${version}, ${bytes.byteLength} bytes, SHA-256 ${digest}.`);

  const local = resolve(rootDir, `android/app/build/outputs/apk/release/duewise-${version}-release.apk`);
  if (existsSync(local)) {
    const localBytes = await readFile(local);
    if (digest !== createHash("sha256").update(localBytes).digest("hex")) {
      throw new Error("The downloaded APK differs from the local signed artifact.");
    }
    console.log("PASS byte-for-byte identity with the local signed APK.");
  } else {
    console.log("SKIP local artifact comparison (no matching signed APK on disk).");
  }
}
