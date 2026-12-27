import { redirect } from "next/navigation";
import { loginUrl } from "@/lib/raqib/session";

export const dynamic = "force-dynamic";

/** Kept so old bookmarks do not 404; raqib hosts the only login form. */
export default async function AdminLoginPage() {
  redirect(await loginUrl("/admin"));
}
