import { redirect } from "next/navigation";
import {
  adminProductUrl,
  getSession,
  isPlatformAdmin,
  loginUrl
} from "@/lib/raqib/session";

export const dynamic = "force-dynamic";

/**
 * Platform administration lives in raqib. Duewise no longer keeps a second
 * user directory: the BFF's database only holds a person's Duewise data, while
 * raqib owns who exists, roles and access.
 */
export default async function AdminPage() {
  const view = await getSession();
  if (!view) redirect(await loginUrl("/admin"));
  if (!isPlatformAdmin(view)) {
    return (
      <main className="grid min-h-screen place-items-center bg-bg px-5">
        <div className="max-w-md text-center">
          <h1 className="font-display text-2xl font-bold text-ink">Platform admin only</h1>
          <p className="mt-2 text-sm text-muted">
            This console is managed from raqib. Ask a platform owner for access.
          </p>
        </div>
      </main>
    );
  }
  redirect(adminProductUrl());
}
