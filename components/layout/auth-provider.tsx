"use client";

import { usePathname, useRouter } from "next/navigation";
import { createContext, useContext, useEffect, useMemo } from "react";

export type AuthUser = {
  uid: string;
  email: string | null;
  displayName: string | null;
  photoURL: string | null;
  platformRole?: string | null;
  role?: string;
  capabilities?: string[];
};

type AuthContextValue = {
  user: AuthUser | null;
  loading: boolean;
  hasAccess: boolean;
  signedIn: boolean;
};

const AuthContext = createContext<AuthContextValue>({
  user: null,
  loading: true,
  hasAccess: false,
  signedIn: false
});

const publicPaths = ["/login", "/signup"];
const publicPrefixes = ["/legal", "/mobile", "/api"];

function isAdminPath(pathname: string) {
  return pathname === "/admin" || pathname.startsWith("/admin/");
}

/**
 * Identity is resolved on the server from raqib's SSO cookie and passed in.
 * This provider only decides which screen to render; every authority decision
 * is still made by the BFF on each request.
 */
export function AuthProvider({
  user,
  hasAccess,
  children
}: {
  user: AuthUser | null;
  hasAccess: boolean;
  children: React.ReactNode;
}) {
  const pathname = usePathname();
  const router = useRouter();

  useEffect(() => {
    // The admin console has its own server guard; never bounce it through the
    // member flow.
    if (isAdminPath(pathname)) return;
    const isPublic = publicPaths.includes(pathname) || publicPrefixes.some((prefix) => pathname.startsWith(prefix));
    if (!user && !isPublic) router.replace("/login");
    if (user && hasAccess && isPublic) router.replace("/dashboard");
  }, [hasAccess, pathname, router, user]);

  const value = useMemo(
    () => ({ user, loading: false, hasAccess, signedIn: Boolean(user) }),
    [hasAccess, user]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  return useContext(AuthContext);
}
