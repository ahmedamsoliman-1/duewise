import { redirect } from "next/navigation";
import { AuthCard } from "@/components/forms/auth-card";
import { getPageAccess, loginUrl, signupUrl } from "@/lib/raqib/session";
import { getBanners } from "@/lib/raqib/content";

export const dynamic = "force-dynamic";

export default async function SignupPage() {
  const access = await getPageAccess();
  if (access.state === "member") redirect("/dashboard");
  if (access.state === "no-membership") redirect("/dashboard");

  const [loginHref, signupHref, banners] = await Promise.all([
    loginUrl("/dashboard"),
    signupUrl("/dashboard"),
    getBanners()
  ]);

  return (
    <AuthCard
      mode="signup"
      loginHref={loginHref}
      signupHref={signupHref}
      banners={banners}
      legal={{
        terms: "/legal/terms",
        privacy: "/legal/privacy",
        about: "/legal/about"
      }}
    />
  );
}
