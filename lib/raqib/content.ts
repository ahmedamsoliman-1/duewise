import "server-only";

/**
 * raqib content: legal documents and Admin Portal announcements.
 *
 * Duewise does not host its own terms, privacy text or notice board. It reads
 * them from the central service so every product shows the same published
 * version, and an operator can target an announcement at `duewise` without a
 * deploy. All calls are read-only and fail soft: identity/content outages must
 * not take the workspace down.
 */

const AUTH_URL = (
  process.env.RAQIB_AUTH_URL ??
  process.env.NEXT_PUBLIC_RAQIB_AUTH_URL ??
  "https://auth.aamsdn.space"
).replace(/\/+$/, "");
const PRODUCT_ID = process.env.RAQIB_PRODUCT_ID ?? "duewise";

export type LegalKind = "terms" | "privacy" | "about";

export type RaqibLegalDoc = {
  id: string;
  kind: LegalKind;
  productId: string | null;
  version: string;
  body: string;
  publishedAt: number | null;
};

export type RaqibBanner = {
  id: string;
  title: string;
  body: string;
  tone: "info" | "success" | "warn" | "critical" | "maintenance";
  linkUrl: string | null;
  linkLabel: string | null;
  dismissible: boolean;
};

type Envelope<T> = { ok?: boolean; data?: T; error?: string; message?: string };

async function raqibData<T>(path: string, revalidate: number): Promise<T | null> {
  try {
    const response = await fetch(`${AUTH_URL}${path}`, {
      next: { revalidate },
      signal: AbortSignal.timeout(5_000)
    });
    if (!response.ok) return null;
    const body = (await response.json()) as Envelope<T>;
    return body.ok === true ? (body.data ?? null) : null;
  } catch {
    return null;
  }
}

/** Published document for Duewise, or the platform default when it has no override. */
export async function getLegal(kind: LegalKind, productId: string = PRODUCT_ID): Promise<RaqibLegalDoc | null> {
  const query = new URLSearchParams({ kind, product: productId });
  return raqibData<RaqibLegalDoc>(`/v1/legal?${query.toString()}`, 300);
}

/** Active announcements targeted at Duewise (or every product). */
export async function getBanners(productId: string = PRODUCT_ID): Promise<RaqibBanner[]> {
  const query = new URLSearchParams({ product: productId });
  const banners = await raqibData<RaqibBanner[]>(`/v1/banners?${query.toString()}`, 60);
  return Array.isArray(banners) ? banners : [];
}

/** Address of the central legal page, so a product never forks the text. */
export function legalUrl(kind: LegalKind, productId: string = PRODUCT_ID): string {
  const url = new URL(`/legal/${kind}`, AUTH_URL);
  url.searchParams.set("product", productId);
  return url.toString();
}
