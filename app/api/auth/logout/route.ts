import { NextResponse } from "next/server";
import { logoutUrl } from "@/lib/raqib/session";

export const dynamic = "force-dynamic";

/** Signing out is global (raqib owns the session); this only hands off. */
export async function GET() {
  return NextResponse.redirect(await logoutUrl(), { status: 303 });
}
