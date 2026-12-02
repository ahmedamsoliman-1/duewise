import { NextRequest, NextResponse } from "next/server";
import { apiError } from "@/lib/api/errors";
import { requireUser } from "@/lib/auth/server";
import { getUserMfaState } from "@/lib/firestore/users";
import { hasTrustedDevice, hasValidMfaSession, setTrustedDeviceCookie } from "@/lib/mfa/session";

export async function GET(request: NextRequest) {
  try {
    const user = await requireUser(request, { skipMfa: true });
    const state = await getUserMfaState(user.uid);
    const verified = !state.enabled || hasValidMfaSession(request, user.uid);
    const response = NextResponse.json(
      { data: { enabled: state.enabled, verified } },
      { headers: { "Cache-Control": "no-store" } }
    );
    // Renew rolling 30-day trust on authenticated use, never on a failed/expired cookie.
    if (state.enabled && hasTrustedDevice(request, user.uid)) {
      setTrustedDeviceCookie(response, user.uid);
    }
    return response;
  } catch (error) {
    return apiError(error);
  }
}
