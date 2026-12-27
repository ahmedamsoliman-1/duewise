import { NextResponse } from "next/server";

export const dynamic = "force-dynamic";

/**
 * Android App Links verification for the raqib OAuth callback
 * (`https://duewise.aamsdn.space/mobile/callback`).
 *
 * The fingerprint list is public (it identifies the signer, not a secret).
 * Set DUEWISE_ANDROID_CERT_SHA256 to a comma-separated list when rotating the
 * release key; the default is the 1.0.x release certificate.
 */
const DEFAULT_SHA256 = "CE:19:E0:E9:64:CE:8C:B7:3B:C1:67:5A:E4:4F:4E:9B:78:94:A0:DA:EB:14:1C:C1:B2:DE:9F:BD:29:87:3A:E4";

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
