#!/usr/bin/env node

import { createHash } from "node:crypto";
import { existsSync } from "node:fs";
import { readFile } from "node:fs/promises";
import { resolve } from "node:path";
import { fileURLToPath } from "node:url";

/**
 * Verify the public download path after the Raff migration.
 *
 *   node scripts/verify-android-download.mjs [baseUrl] [--expect-sha <hex>] [--local]
 *
 * The website returns 302 to Raff, which returns 302 to a signed storage URL.
 * This checks the redirect headers, the final content type/length, that the
 * announced SHA-256 matches the bytes actually served, and that the payload is
 * a real APK (zip container with an AndroidManifest).
 *
 * Android build output is not byte-reproducible (the v2 signature carries
 * timestamps), so a CI-built release will never match a local build. Compare
 * bytes only when you mean it:
 *   --expect-sha <hex>  pin the artifact you intend to serve (from CI logs or
 *                       the Raff release page)
 *   --local             also require a byte match with the local signed APK
 */

const rootDir = fileURLToPath(new URL("../", import.meta.url));
const usage =
  "Usage: node scripts/verify-android-download.mjs [baseUrl] [--expect-sha <hex>] [--local]\n";

const argv = process.argv.slice(2).filter((value) => value !== "--");
const expectShaFlag = (() => {
  const index = argv.indexOf("--expect-sha");
  return index === -1 ? null : argv[index + 1] ?? null;
})();
const compareLocal = argv.includes("--local");
const baseUrl = argv.find((value) => /^https?:\/\//i.test(value)) ?? "http://localhost:3000";

if (argv.includes("--help")) {
  console.log(usage.trimEnd());
} else {
  await verify(baseUrl).catch((error) => {
    console.error(`Android download verification failed: ${error instanceof Error ? error.message : error}`);
    process.exitCode = 1;
  });
}

async function verify(base) {
  const url = new URL("/api/app-download/android", base);
  if (!["http:", "https:"].includes(url.protocol)) throw new Error("Base URL must be HTTP or HTTPS.");

  const head = await fetch(url, { method: "HEAD", redirect: "manual" });
  if (head.status !== 302) throw new Error(`HEAD returned ${head.status}, expected a 302 to Raff.`);
  const version = head.headers.get("x-duewise-app-version");
  const announcedSha = head.headers.get("x-duewise-app-sha256");
  const location = head.headers.get("location");
  if (!location) throw new Error("HEAD returned no Location.");
  if (!version) throw new Error("HEAD is missing X-Duewise-App-Version.");
  if (!announcedSha || !/^[a-f0-9]{64}$/i.test(announcedSha)) {
    throw new Error("HEAD is missing a valid X-Duewise-App-Sha256.");
  }
  console.log(`PASS ${url.href}`);

  const response = await fetch(url, { redirect: "follow" });
  if (response.status !== 200) throw new Error(`GET returned ${response.status} after redirects.`);
  const contentType = response.headers.get("content-type");
  if (contentType !== "application/vnd.android.package-archive") {
    throw new Error(`Unexpected final Content-Type: ${contentType ?? "missing"}.`);
  }
  const bytes = Buffer.from(await response.arrayBuffer());
  const digest = createHash("sha256").update(bytes).digest("hex");

  if (digest !== announcedSha.toLowerCase()) {
    throw new Error(`Downloaded SHA-256 ${digest} does not match the announced ${announcedSha}.`);
  }
  console.log(`PASS version ${version}, ${bytes.byteLength} bytes, SHA-256 ${digest}.`);

  // A real APK is a zip that carries an AndroidManifest entry.
  const isZip = bytes.length > 4 && bytes[0] === 0x50 && bytes[1] === 0x4b && bytes[2] === 0x03 && bytes[3] === 0x04;
  if (!isZip) throw new Error("The downloaded payload is not a zip container.");
  if (!bytes.includes(Buffer.from("AndroidManifest.xml"))) {
    throw new Error("The downloaded zip has no AndroidManifest.xml — not an installable APK.");
  }
  console.log("PASS payload is an APK (zip with AndroidManifest.xml).");

  if (expectShaFlag) {
    const expected = expectShaFlag.toLowerCase();
    if (!/^[a-f0-9]{64}$/.test(expected)) throw new Error("--expect-sha needs a 64-hex SHA-256.");
    if (digest !== expected) {
      throw new Error(`Served artifact ${digest} is not the pinned ${expected}.`);
    }
    console.log("PASS served artifact matches the pinned SHA-256.");
  }

  if (compareLocal) {
    const local = resolve(rootDir, `android/app/build/outputs/apk/release/duewise-${version}-release.apk`);
    if (!existsSync(local)) {
      console.log("SKIP local artifact comparison (no matching signed APK on disk).");
      return;
    }
    const localBytes = await readFile(local);
    if (digest !== createHash("sha256").update(localBytes).digest("hex")) {
      throw new Error("The downloaded APK differs from the local signed artifact.");
    }
    console.log("PASS byte-for-byte identity with the local signed APK.");
  } else {
    console.log("SKIP local artifact comparison (APK builds are not byte-reproducible; pass --local to force it).");
  }
}
