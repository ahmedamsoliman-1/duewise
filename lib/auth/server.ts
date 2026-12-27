import "server-only";

import type { NextRequest } from "next/server";
import { requireApiUser, requirePlatformAdmin } from "@/lib/raqib/session";

/**
 * The single authentication seam for every BFF route.
 *
 * Browser requests use the raqib SSO cookie; native requests present a raqib
 * OAuth access token. Both resolve to the same `{ uid, email, ... }` shape, so
 * route handlers never care which client called them.
 *
 * There is no app-level MFA gate any more: raqib enforces MFA at sign-in and
 * its session/token is the authority. The legacy `{ skipMfa }` argument is
 * accepted only so old call sites keep their shape.
 */
export async function requireUser(
  request: NextRequest,
  // eslint-disable-next-line @typescript-eslint/no-unused-vars
  _options: { skipMfa?: boolean } = {},
) {
  return requireApiUser(request);
}

export async function requireAdmin(request: NextRequest) {
  return requirePlatformAdmin(request);
}
