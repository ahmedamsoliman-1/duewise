import type { Metadata } from "next";
import "./globals.css";
import { AppShell } from "@/components/layout/app-shell";
import { AuthProvider, type AuthUser } from "@/components/layout/auth-provider";
import { ThemeProvider } from "@/components/layout/theme-provider";
import { getPageAccess } from "@/lib/raqib/session";
import { getBanners } from "@/lib/raqib/content";

export const metadata: Metadata = {
  title: "Duewise — never miss what's due",
  description:
    "A bold, calm command center for deadlines, documents, subscriptions, inventory, and family admin. Everything that's due, handled early.",
  icons: { icon: "/icon.svg" }
};

export default async function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  const [access, banners] = await Promise.all([getPageAccess(), getBanners()]);

  let user: AuthUser | null = null;
  if (access.state === "member") {
    user = access.user;
  } else if (access.state === "no-membership") {
    const viewUser = access.view.user;
    user = {
      uid: viewUser.uid,
      email: viewUser.email,
      displayName: viewUser.displayName,
      photoURL: viewUser.photoURL,
      platformRole: viewUser.platformRole
    };
  }

  return (
    <html lang="en" suppressHydrationWarning>
      <body>
        <ThemeProvider>
          <AuthProvider user={user} hasAccess={access.state === "member"}>
            <AppShell banners={banners}>{children}</AppShell>
          </AuthProvider>
        </ThemeProvider>
      </body>
    </html>
  );
}
