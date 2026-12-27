"use client";

/**
 * Browser API client.
 *
 * Identity rides on raqib's SSO cookie, which the browser sends to this origin
 * automatically (same-site). There is no client-side token to mint, refresh or
 * leak, and no Firebase SDK in the browser for auth.
 */
export async function apiFetch<T>(path: string, init: RequestInit = {}) {
  const response = await fetch(path, {
    ...init,
    credentials: "same-origin",
    headers: {
      "Content-Type": "application/json",
      ...init.headers
    }
  });

  if (!response.ok) {
    const body = await response.json().catch(() => ({}));
    const error = new Error(body.error ?? "Request failed.") as Error & { status?: number; code?: string };
    error.status = response.status;
    if (typeof body.code === "string") error.code = body.code;
    throw error;
  }

  return response.json() as Promise<T>;
}
