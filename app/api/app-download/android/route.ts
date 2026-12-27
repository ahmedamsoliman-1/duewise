import { NextResponse } from "next/server";

export const dynamic = "force-dynamic";
export const runtime = "nodejs";

/**
 * Stable public download URL for the Duewise Android app.
 *
 * The APK is built and published by GitHub Actions to Raff (the platform
 * shelf), which owns versions, channels and signed storage URLs. Duewise keeps
 * this URL so existing links and installed apps keep working; it resolves the
 * latest stable Raff release and redirects to the artifact.
 */

const RAFF_BASE = (process.env.RAFF_BASE_URL ?? "https://raff.aamsdn.space").replace(/\/+$/, "");
const PRODUCT = process.env.RAFF_PRODUCT_SLUG ?? "duewise";
const CHANNEL = process.env.RAFF_CHANNEL ?? "stable";

type RaffCheck = {
  latest: {
    version?: string;
    artifacts?: Array<{ sha256?: string | null; size?: number; filename?: string }>;
  } | null;
  downloadUrl?: string | null;
  message?: string;
};

function unavailable(status: number, message: string) {
  return new Response(message, {
    status,
    headers: {
      "Cache-Control": "no-store",
      "Content-Type": "text/plain; charset=utf-8",
      "X-Content-Type-Options": "nosniff"
    }
  });
}

async function resolve(): Promise<{ url: string; version: string; sha256: string | null } | null> {
  try {
    const response = await fetch(
      `${RAFF_BASE}/api/v1/products/${encodeURIComponent(PRODUCT)}/check?platform=android&channel=${encodeURIComponent(CHANNEL)}`,
      { cache: "no-store", signal: AbortSignal.timeout(8_000) }
    );
    if (!response.ok) {
      console.error(`[duewise] Raff update check failed (${response.status}).`);
      return null;
    }
    const body = (await response.json()) as RaffCheck;
    if (!body.downloadUrl || !body.latest) return null;
    const artifact = body.latest.artifacts?.[0];
    return {
      url: body.downloadUrl,
      version: body.latest.version ?? "unknown",
      sha256: artifact?.sha256 ?? null
    };
  } catch (error) {
    console.error("[duewise] Raff update check unavailable.", error);
    return null;
  }
}

async function redirect(status: 302 | 307) {
  const release = await resolve();
  if (!release) return unavailable(503, "The Android app is not available right now.");

  const headers = new Headers({
    Location: release.url,
    "Cache-Control": "no-store",
    "X-Duewise-App-Version": release.version
  });
  if (release.sha256) headers.set("X-Duewise-App-Sha256", release.sha256);
  return new NextResponse(null, { status, headers });
}

export async function GET() {
  return redirect(302);
}

export async function HEAD() {
  return redirect(302);
}
