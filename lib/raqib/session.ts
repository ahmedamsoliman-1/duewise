import "server-only";

import { createHash } from "node:crypto";
import { cookies, headers } from "next/headers";

/**
 * raqib sign-in for Duewise.
 *
 * duewise.aamsdn.space sits inside the raqib SSO domain, so raqib sets
 * `__Secure-raqib_session` / `__Secure-raqib_sid` with Domain=.aamsdn.space.
 * This app forwards only those two cookies to `${RAQIB_AUTH_URL}/v1/session`
 * and caches the answer briefly. There is no local login, no local password,
 * no app-level MFA and no Duewise-issued token: raqib owns identity, sessions,
 * MFA and revocation.
 *
 * Native clients authenticate with a raqib OAuth access token. The token is
 * checked with `GET /v3/user` using the confidential `duewise-web` caller, so
 * membership and revocation are authoritative on every request.
 */

const AUTH_URL = (process.env.RAQIB_AUTH_URL ?? "https://auth.aamsdn.space").replace(/\/+$/, "");
const ADMIN_URL = (process.env.RAQIB_ADMIN_URL ?? "https://admin.aamsdn.space").replace(/\/+$/, "");
export const RAQIB_PRODUCT_ID = process.env.RAQIB_PRODUCT_ID ?? "duewise";
const CALLER_ID = (process.env.RAQIB_CALLER_ID ?? "duewise-web").trim();
const CALLER_SECRET = process.env.RAQIB_CALLER_SECRET?.trim() ?? "";

const SESSION_COOKIE_NAMES = ["__Secure-raqib_session", "raqib_session"] as const;
const SID_COOKIE_NAMES = ["__Secure-raqib_sid", "raqib_sid"] as const;

const CACHE_TTL_MS = 30_000;
const CACHE_MAX = 500;
const cache = new Map<string, { view: RaqibSessionView | null; at: number }>();

export type RaqibProduct = {
  role: string;
  capabilities: string[];
  status: string;
  name: string;
  expiresAt: number | null;
};

export type RaqibUser = {
  uid: string;
  email: string | null;
  displayName: string | null;
  photoURL: string | null;
  status: string;
  platformRole: string | null;
};

export type RaqibSessionView = {
  user: RaqibUser;
  session: { id: string; createdAt: number; expiresAt: number; amr: string[] };
  products: Record<string, RaqibProduct & { permissions?: unknown }>;
};

/** The authenticated person and their Duewise membership. */
export type AppUser = {
  uid: string;
  email: string | null;
  displayName: string | null;
  photoURL: string | null;
  status: string;
  platformRole: string | null;
  role: string;
  capabilities: string[];
};

export class RaqibAuthError extends Error {
  constructor(
    readonly code: "unauthenticated" | "no_membership" | "forbidden" | "unavailable",
    message: string,
    readonly status: 401 | 403 | 503,
  ) {
    super(message);
  }
}

function remember(key: string, view: RaqibSessionView | null): RaqibSessionView | null {
  if (cache.size >= CACHE_MAX) cache.clear();
  cache.set(key, { view, at: Date.now() });
  return view;
}

function firstCookie(jar: Awaited<ReturnType<typeof cookies>>, names: readonly string[]): string | null {
  for (const name of names) {
    const value = jar.get(name)?.value;
    if (value) return `${name}=${value}`;
  }
  return null;
}

/** Both raqib cookies are required; anything else in the jar is never forwarded. */
async function forwardedCookieHeader(): Promise<string | null> {
  const jar = await cookies();
  const session = firstCookie(jar, SESSION_COOKIE_NAMES);
  if (!session) return null;
  const sid = firstCookie(jar, SID_COOKIE_NAMES);
  if (!sid) return null;
  return `${session}; ${sid}`;
}

export async function siteOrigin(): Promise<string> {
  const configured = (process.env.RAQIB_SITE_URL ?? process.env.NEXT_PUBLIC_SITE_URL ?? "").trim();
  if (configured) return configured.replace(/\/+$/, "");
  try {
    const h = await headers();
    const host = h.get("x-forwarded-host") ?? h.get("host");
    if (host) {
      const local = host.startsWith("localhost") || host.startsWith("127.0.0.1");
      const proto = h.get("x-forwarded-proto") ?? (local ? "http" : "https");
      return `${proto}://${host}`;
    }
  } catch {
    // Outside a request scope.
  }
  return "https://duewise.aamsdn.space";
}

function localPath(value: string | null | undefined, fallback = "/dashboard"): string {
  if (value && value.startsWith("/") && !value.startsWith("//")) return value;
  return fallback;
}

/** The raqib session for the current request, or null. Cached for 30 seconds. */
export async function getSession(): Promise<RaqibSessionView | null> {
  // Development-only preview: localhost never receives `.aamsdn.space` cookies.
  // Never enabled in a production build.
  if (process.env.NODE_ENV === "development" && process.env.RAQIB_DEV_USER_UID) {
    const uid = process.env.RAQIB_DEV_USER_UID.trim();
    return {
      user: {
        uid,
        email: process.env.RAQIB_DEV_USER_EMAIL ?? "preview@duewise.local",
        displayName: process.env.RAQIB_DEV_USER_NAME ?? "Local preview",
        photoURL: null,
        status: "active",
        platformRole: process.env.RAQIB_DEV_PLATFORM_ROLE ?? "owner",
      },
      session: { id: "local-preview", createdAt: 0, expiresAt: 0, amr: [] },
      products: {
        [RAQIB_PRODUCT_ID]: {
          role: "admin",
          capabilities: [],
          status: "active",
          name: "DueWise",
          expiresAt: null,
        },
      },
    };
  }

  const cookieHeader = await forwardedCookieHeader();
  if (!cookieHeader) {
    // Distinguish "never signed in" from "signed in at raqib but the cookies did
    // not reach this origin" — the second one leaves a workspace looking empty
    // for no visible reason.
    try {
      const jar = await cookies();
      const seen = [...SESSION_COOKIE_NAMES, ...SID_COOKIE_NAMES].filter((name) => jar.get(name)?.value);
      if (seen.length > 0) {
        console.warn(`[Raqib] incomplete session cookies reached this origin: ${seen.join(", ")}`);
      }
    } catch {
      // Outside a request scope.
    }
    return null;
  }

  const key = `${AUTH_URL}|${cookieHeader}`;
  const hit = cache.get(key);
  if (hit && Date.now() - hit.at < CACHE_TTL_MS) return hit.view;

  try {
    const response = await fetch(`${AUTH_URL}/v1/session`, {
      headers: { cookie: cookieHeader },
      cache: "no-store",
      signal: AbortSignal.timeout(5_000),
    });
    if (!response.ok) {
      // A definitive 401 is "signed out" for the cache window. Anything else
      // (5xx/network) is not cached so recovery is instant.
      if (response.status !== 401) console.warn(`[Raqib] /v1/session answered ${response.status}`);
      return response.status === 401 ? remember(key, null) : null;
    }
    const body = (await response.json()) as { ok?: boolean; data?: RaqibSessionView };
    return remember(key, body.ok ? (body.data ?? null) : null);
  } catch {
    return null;
  }
}

export function membershipFor(view: RaqibSessionView | null): RaqibProduct | null {
  const membership = view?.products?.[RAQIB_PRODUCT_ID];
  if (!membership || membership.status !== "active") return null;
  if (membership.expiresAt !== null && membership.expiresAt <= Date.now()) return null;
  return membership;
}

export function hasCapability(user: Pick<AppUser, "role" | "capabilities"> | null, capability: string): boolean {
  if (!user) return false;
  return user.role === "owner" || user.capabilities.includes(capability);
}

export function isPlatformAdmin(view: RaqibSessionView | null): boolean {
  return view?.user.platformRole === "owner" || view?.user.platformRole === "admin";
}

function toAppUser(view: RaqibSessionView, product: RaqibProduct): AppUser {
  return {
    uid: view.user.uid,
    email: view.user.email,
    displayName: view.user.displayName,
    photoURL: view.user.photoURL,
    status: view.user.status,
    platformRole: view.user.platformRole,
    role: product.role,
    capabilities: product.capabilities,
  };
}

export async function loginUrl(returnTo = "/dashboard"): Promise<string> {
  const url = new URL("/login", AUTH_URL);
  url.searchParams.set("product", RAQIB_PRODUCT_ID);
  url.searchParams.set("returnTo", `${await siteOrigin()}${localPath(returnTo)}`);
  return url.toString();
}

export async function signupUrl(returnTo = "/dashboard"): Promise<string> {
  const url = new URL("/signup", AUTH_URL);
  url.searchParams.set("product", RAQIB_PRODUCT_ID);
  url.searchParams.set("returnTo", `${await siteOrigin()}${localPath(returnTo)}`);
  return url.toString();
}

export async function logoutUrl(): Promise<string> {
  const url = new URL("/logout", AUTH_URL);
  url.searchParams.set("product", RAQIB_PRODUCT_ID);
  url.searchParams.set("returnTo", `${await siteOrigin()}/login`);
  return url.toString();
}

export function accountUrl(): string {
  return `${AUTH_URL}/account`;
}

export function adminProductUrl(): string {
  return `${ADMIN_URL}/products/${encodeURIComponent(RAQIB_PRODUCT_ID)}`;
}

/** Page-side guard result: three distinct states, never collapsed into a 403. */
export type PageAccess =
  | { state: "signed-out" }
  | { state: "no-membership"; view: RaqibSessionView }
  | { state: "member"; view: RaqibSessionView; user: AppUser };

export async function getPageAccess(): Promise<PageAccess> {
  const view = await getSession();
  if (!view) return { state: "signed-out" };
  const membership = membershipFor(view);
  if (!membership) return { state: "no-membership", view };
  return { state: "member", view, user: toAppUser(view, membership) };
}

/**
 * Resolve a native bearer token through raqib's authoritative product check.
 * The caller secret stays server-side; the APK never carries it.
 */
async function bearerUser(request: Request): Promise<AppUser | null> {
  const header = request.headers.get("authorization");
  const token = header?.match(/^Bearer\s+([A-Za-z0-9\-._~+/]+=*)$/i)?.[1];
  if (!token) return null;
  if (!CALLER_SECRET) {
    throw new RaqibAuthError("unavailable", "Native sign-in is not configured on this deployment.", 503);
  }

  const cacheKey = `bearer:${createHash("sha256").update(token).digest("hex")}`;
  const hit = cache.get(cacheKey);
  if (hit && Date.now() - hit.at < CACHE_TTL_MS) {
    if (!hit.view) return null;
    const membership = membershipFor(hit.view);
    return membership ? toAppUser(hit.view, membership) : null;
  }

  try {
    const response = await fetch(`${AUTH_URL}/v3/user`, {
      headers: {
        authorization: `Bearer ${token}`,
        "x-caller-id": CALLER_ID,
        "x-caller-secret": CALLER_SECRET,
      },
      cache: "no-store",
      signal: AbortSignal.timeout(5_000),
    });
    const body = (await response.json().catch(() => ({}))) as {
      product_id?: unknown;
      user?: {
        id?: unknown;
        email?: unknown;
        firstname?: unknown;
        lastname?: unknown;
        status?: unknown;
      } | null;
      membership?: { role?: unknown; status?: unknown; expires_at?: unknown } | null;
      capabilities?: unknown;
      expires_at?: unknown;
    };

    if (
      !response.ok ||
      body.product_id !== RAQIB_PRODUCT_ID ||
      typeof body.user?.id !== "string" ||
      !body.user.id ||
      (body.user.status !== undefined && body.user.status !== "active") ||
      !body.membership ||
      body.membership.status !== "active"
    ) {
      // Only a definitive rejection is cached; a 5xx is retried next time.
      if (response.status === 401 || response.status === 403) remember(cacheKey, null);
      return null;
    }

    const displayName = [body.user.firstname, body.user.lastname]
      .filter((part): part is string => typeof part === "string" && part.length > 0)
      .join(" ");
    const capabilities = Array.isArray(body.capabilities)
      ? body.capabilities.filter((item): item is string => typeof item === "string")
      : [];
    const view: RaqibSessionView = {
      user: {
        uid: body.user.id,
        email: typeof body.user.email === "string" ? body.user.email : null,
        displayName: displayName || null,
        photoURL: null,
        status: "active",
        platformRole: null,
      },
      session: {
        id: "native-oauth",
        createdAt: 0,
        expiresAt: typeof body.expires_at === "number" ? body.expires_at * 1000 : 0,
        amr: [],
      },
      products: {
        [RAQIB_PRODUCT_ID]: {
          role: typeof body.membership.role === "string" ? body.membership.role : "member",
          capabilities,
          status: "active",
          name: "DueWise",
          expiresAt:
            typeof body.membership.expires_at === "number" ? body.membership.expires_at * 1000 : null,
        },
      },
    };
    remember(cacheKey, view);
    return toAppUser(view, view.products[RAQIB_PRODUCT_ID]);
  } catch {
    // Fail closed for private data, but keep it distinguishable from a bad token.
    throw new RaqibAuthError("unavailable", "Identity is temporarily unavailable. Try again.", 503);
  }
}

/**
 * API guard. A supplied bearer token never silently falls back to browser
 * cookies, so a stale native token cannot borrow a browser session.
 */
export async function requireApiUser(request?: Request): Promise<AppUser> {
  if (request?.headers.get("authorization") !== null && request?.headers.get("authorization") !== undefined) {
    const user = await bearerUser(request);
    if (!user) throw new RaqibAuthError("unauthenticated", "Invalid or expired sign-in.", 401);
    return user;
  }

  const view = await getSession();
  if (!view) throw new RaqibAuthError("unauthenticated", "Sign in to continue.", 401);
  const membership = membershipFor(view);
  if (!membership) {
    throw new RaqibAuthError("no_membership", "You do not have Duewise access yet.", 403);
  }
  const user = toAppUser(view, membership);
  // One line per API call: which identity the app resolved and which database it
  // will read. A correct uid against the wrong Firebase project looks exactly
  // like lost data (200s, empty lists), so name the project every time.
  const project = process.env.FIREBASE_PROJECT_ID ?? process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID ?? "(unset)";
  const database = (process.env.FIREBASE_DATABASE_ID ?? "").trim() || "(default)";
  console.info(
    `[api] uid=${user.uid} role=${user.role} path=${requestPath(request)} firestore=${project}/${database}`
  );
  return user;
}

function requestPath(request?: Request): string {
  if (!request) return "-";
  try {
    return new URL(request.url).pathname;
  } catch {
    return "-";
  }
}

// eslint-disable-next-line @typescript-eslint/no-unused-vars
export async function requirePlatformAdmin(request?: Request): Promise<AppUser> {
  // Bearer tokens carry no platform role in /v3/user, so admin APIs stay
  // browser-session only. Native apps never call them.
  const view = await getSession();
  if (!view) throw new RaqibAuthError("unauthenticated", "Sign in to continue.", 401);
  if (!isPlatformAdmin(view)) {
    throw new RaqibAuthError("forbidden", "Platform admin access required.", 403);
  }
  const membership = membershipFor(view);
  const user: AppUser = {
    uid: view.user.uid,
    email: view.user.email,
    displayName: view.user.displayName,
    photoURL: view.user.photoURL,
    status: view.user.status,
    platformRole: view.user.platformRole,
    role: membership?.role ?? "admin",
    capabilities: membership?.capabilities ?? [],
  };
  return user;
}
