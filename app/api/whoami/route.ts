import { NextRequest, NextResponse } from "next/server";
import { cookies } from "next/headers";
import { getSession, membershipFor, RAQIB_PRODUCT_ID } from "@/lib/raqib/session";
import { adminDb } from "@/lib/firebase/admin";

export const dynamic = "force-dynamic";

/**
 * Deployment self-check for the identity seam.
 *
 * Answers "why is my workspace empty?" without exposing anything secret: which
 * raqib cookies reached this server, what raqib's session endpoint answered,
 * which uid the app resolved, and how many records that uid actually owns.
 *
 * Cookie values, tokens and keys are never returned — only names and booleans.
 * Signed-out callers get the cookie/upstream half only, so a broken sign-in is
 * still diagnosable.
 */
export async function GET(request: NextRequest) {
  const jar = await cookies();
  const names = jar.getAll().map((cookie) => cookie.name);

  const cookieDiagnostics = {
    sessionCookie: names.find((name) => name === "__Secure-raqib_session" || name === "raqib_session") ?? null,
    sidCookie: names.find((name) => name === "__Secure-raqib_sid" || name === "raqib_sid") ?? null,
    allCookieNames: names,
    bearerPresent: Boolean(request.headers.get("authorization"))
  };

  const authUrl = (process.env.RAQIB_AUTH_URL ?? "https://auth.aamsdn.space").replace(/\/+$/, "");
  let upstream: { status: number | string; ok: boolean } = { status: "not-called", ok: false };
  if (cookieDiagnostics.sessionCookie && cookieDiagnostics.sidCookie) {
    const cookieHeader = `${cookieDiagnostics.sessionCookie}=${jar.get(cookieDiagnostics.sessionCookie)?.value}; ` +
      `${cookieDiagnostics.sidCookie}=${jar.get(cookieDiagnostics.sidCookie)?.value}`;
    try {
      const response = await fetch(`${authUrl}/v1/session`, {
        headers: { cookie: cookieHeader },
        cache: "no-store",
        signal: AbortSignal.timeout(5_000)
      });
      upstream = { status: response.status, ok: response.ok };
    } catch (error) {
      upstream = { status: error instanceof Error ? error.name : "network-error", ok: false };
    }
  }

  const view = await getSession();
  const membership = membershipFor(view);

  if (!view || !membership) {
    return NextResponse.json({
      ok: false,
      reason: !view ? "no-session-resolved" : "no-active-membership",
      product: RAQIB_PRODUCT_ID,
      authUrl,
      upstream,
      cookies: cookieDiagnostics
    });
  }

  const db = adminDb();
  const collections = [
    "tasks",
    "documents",
    "subscriptions",
    "inventory",
    "familyMembers",
    "lifeEvents",
    "streamItems"
  ] as const;

  const counts: Record<string, number> = {};
  for (const collection of collections) {
    const snapshot = await db.collection("users").doc(view.user.uid).collection(collection).count().get();
    counts[collection] = snapshot.data().count;
  }

  return NextResponse.json({
    ok: true,
    product: RAQIB_PRODUCT_ID,
    authUrl,
    upstream,
    cookies: cookieDiagnostics,
    identity: {
      uid: view.user.uid,
      email: view.user.email,
      role: membership.role,
      platformRole: view.user.platformRole
    },
    firestore: {
      projectId: process.env.FIREBASE_PROJECT_ID ?? process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID ?? null,
      databaseId: (process.env.FIREBASE_DATABASE_ID ?? "").trim() || "(default)"
    },
    counts
  });
}
