/** Public raqib addresses that client components may link to. */
const AUTH_URL = (process.env.NEXT_PUBLIC_RAQIB_AUTH_URL ?? "https://auth.aamsdn.space").replace(/\/+$/, "");
const ADMIN_URL = (process.env.NEXT_PUBLIC_RAQIB_ADMIN_URL ?? "https://admin.aamsdn.space").replace(/\/+$/, "");

export function accountUrl(): string {
  return `${AUTH_URL}/account`;
}

export function adminProductUrl(productId = process.env.NEXT_PUBLIC_RAQIB_PRODUCT_ID ?? "duewise"): string {
  return `${ADMIN_URL}/products/${encodeURIComponent(productId)}`;
}

export type LegalKind = "terms" | "privacy" | "about";

/** Duewise renders the central document locally; raqib stays the source of truth. */
export function localLegalHref(kind: LegalKind): string {
  return `/legal/${kind}`;
}
