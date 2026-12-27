import { NextResponse } from "next/server";

export const dynamic = "force-dynamic";

/**
 * Android App Links verification for the raqib OAuth callback
 * (`https://duewise.aamsdn.space/mobile/callback`).
 *
 * The fingerprint list is public (it identifies the signer, not a secret).
 * Set DUEWISE_ANDROID_CERT_SHA256 to a comma-separated list when rotating the
 * release key; the default is the 1.1.0 release certificate.
 */
const DEFAULT_SHA256 = "7F:44:09:AB:0A:93:9F:4B:63:B7:40:06:ED:86:15:18:A6:1A:34:A8:78:1E:75:0C:B2:2E:99:AF:AA:24:ED:A5";

export function GET() {
  const fingerprints = (process.env.DUEWISE_ANDROID_CERT_SHA256 ?? DEFAULT_SHA256)
    .split(",")
    .map((value) => value.trim().toUpperCase())
    .filter(Boolean);

  return NextResponse.json(
    [
      {
        relation: ["delegate_permission/common.handle_all_urls"],
        target: {
          namespace: "android_app",
          package_name: process.env.DUEWISE_ANDROID_PACKAGE ?? "com.duewise.app",
          sha256_cert_fingerprints: fingerprints
        }
      }
    ],
    { headers: { "Cache-Control": "public, max-age=300" } }
  );
}
