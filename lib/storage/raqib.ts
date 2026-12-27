import "server-only";

import { createHash } from "node:crypto";

/**
 * raqib central storage client.
 *
 * Duewise holds no GCS credential and no bucket name any more. This service's
 * `duewise-storage` application obtains a client-credentials token, then the
 * storage service signs the PUT/GET. Objects live under
 * `products/duewise/<key>` inside the platform bucket.
 */

const BASE = (process.env.RAQIB_STORAGE_URL ?? "https://storage.aamsdn.space").replace(/\/+$/, "");
const AUTH = (process.env.RAQIB_AUTH_URL ?? "https://auth.aamsdn.space").replace(/\/+$/, "");
const CLIENT_ID = process.env.RAQIB_STORAGE_CLIENT_ID?.trim() ?? "";
const CLIENT_SECRET = process.env.RAQIB_STORAGE_CLIENT_SECRET?.trim() ?? "";
const SCOPE = "storage.read storage.write storage.delete";

export class RaqibStorageError extends Error {
  constructor(
    readonly code: string,
    message: string,
    readonly status: number,
    readonly requestId?: string | null
  ) {
    super(message);
    this.name = "RaqibStorageError";
  }
}

export type ReservedUpload = {
  uploadId: string;
  key: string;
  name: string;
  url: string;
  method: "PUT" | "POST";
  headers: Record<string, string>;
  expiresAt: number;
  maxBytes: number;
  resumable: boolean;
};

export type StorageObjectView = {
  key: string;
  size: number;
  contentType: string;
  etag: string | null;
  generation: string | null;
  sha256: string | null;
  visibility: "private" | "public";
  createdAt: number;
  updatedAt: number;
  metadata?: Record<string, string>;
  indexed?: boolean;
};

let tokenCache: { value: string; expiresAt: number } | null = null;

export function storageConfigured(): boolean {
  return Boolean(CLIENT_ID && CLIENT_SECRET);
}

async function token(force = false): Promise<string> {
  if (!force && tokenCache && tokenCache.expiresAt > Date.now()) return tokenCache.value;
  const response = await fetch(`${AUTH}/v3/oauth/token`, {
    method: "POST",
    headers: {
      authorization: `Basic ${Buffer.from(`${CLIENT_ID}:${CLIENT_SECRET}`).toString("base64")}`,
      "content-type": "application/x-www-form-urlencoded"
    },
    body: new URLSearchParams({ grant_type: "client_credentials", scope: SCOPE }),
    cache: "no-store",
    signal: AbortSignal.timeout(20_000)
  });
  const payload = (await response.json().catch(() => null)) as
    | { access_token?: string; expires_in?: number; error?: string; error_description?: string }
    | null;
  if (!response.ok || !payload?.access_token) {
    throw new RaqibStorageError(
      payload?.error ?? "invalid_client",
      payload?.error_description ?? "Could not obtain a storage token.",
      response.status
    );
  }
  tokenCache = {
    value: payload.access_token,
    expiresAt: Date.now() + Math.max(30, (payload.expires_in ?? 900) - 60) * 1000
  };
  return payload.access_token;
}

async function api<T>(path: string, init: RequestInit = {}, retry = true): Promise<T> {
  const response = await fetch(`${BASE}${path}`, {
    ...init,
    cache: "no-store",
    signal: AbortSignal.timeout(30_000),
    headers: {
      authorization: `Bearer ${await token()}`,
      ...(init.body ? { "content-type": "application/json" } : {}),
      ...(init.headers ?? {})
    }
  });
  if (response.status === 401 && retry) {
    tokenCache = null;
    return api<T>(path, init, false);
  }
  const payload = (await response.json().catch(() => null)) as
    | { ok?: boolean; data?: T; error?: string; message?: string; requestId?: string }
    | null;
  if (!response.ok || !payload?.ok) {
    throw new RaqibStorageError(
      payload?.error ?? "http_error",
      payload?.message ?? `Storage request failed (${response.status}).`,
      response.status,
      payload?.requestId
    );
  }
  return payload.data as T;
}

function encodeKey(key: string): string {
  return key.split("/").map(encodeURIComponent).join("/");
}

/** Keys are always relative to products/duewise/ and must stay inside users/{uid}/. */
export function isUserKey(uid: string, key: string): boolean {
  return key.startsWith(`users/${uid}/`) && !key.includes("..") && !key.includes("\\");
}

export function reserveUpload(
  key: string,
  contentType: string,
  size: number,
  sha256?: string
): Promise<ReservedUpload> {
  return api<ReservedUpload>("/v1/uploads", {
    method: "POST",
    body: JSON.stringify({
      key,
      contentType,
      size,
      overwrite: false,
      ...(sha256 ? { sha256 } : {})
    })
  });
}

export async function completeUpload(uploadId: string): Promise<StorageObjectView> {
  const result = await api<{ object: StorageObjectView | null }>(
    `/v1/uploads/${encodeURIComponent(uploadId)}/complete`,
    { method: "POST", body: "{}" }
  );
  if (!result.object) throw new RaqibStorageError("upload_failed", "The upload could not be indexed.", 502);
  return result.object;
}

export async function downloadUrl(key: string, options: { expiresIn?: number; filename?: string } = {}): Promise<string> {
  const query = new URLSearchParams({ expiresIn: String(options.expiresIn ?? 900) });
  if (options.filename) query.set("download", options.filename);
  const result = await api<{ url: string }>(`/v1/download/${encodeKey(key)}?${query}`);
  return result.url;
}

export async function statObject(key: string): Promise<StorageObjectView | null> {
  try {
    return await api<StorageObjectView>(`/v1/objects/${encodeKey(key)}`);
  } catch (error) {
    if (error instanceof RaqibStorageError && error.status === 404) return null;
    throw error;
  }
}

export async function listObjects(prefix: string): Promise<{ objects: StorageObjectView[]; nextCursor: string | null }> {
  return api<{ objects: StorageObjectView[]; nextCursor: string | null }>(
    `/v1/objects?prefix=${encodeURIComponent(prefix)}&limit=200`
  );
}

export async function deleteObject(key: string): Promise<void> {
  try {
    await api(`/v1/objects/${encodeKey(key)}`, { method: "DELETE" });
  } catch (error) {
    // Delete is idempotent: a missing object is already the desired state.
    if (!(error instanceof RaqibStorageError) || error.status !== 404) throw error;
  }
}

/** Delete every object under a user's prefix (used by account data wipe). */
export async function deleteUserObjects(uid: string): Promise<number> {
  let cursor: string | null = null;
  let deleted = 0;
  for (;;) {
    const query = new URLSearchParams({ prefix: `users/${uid}/`, limit: "200" });
    if (cursor) query.set("cursor", cursor);
    const page = await api<{ objects: StorageObjectView[]; nextCursor: string | null }>(
      `/v1/objects?${query.toString()}`
    );
    for (const object of page.objects) {
      await deleteObject(object.key);
      deleted += 1;
    }
    cursor = page.nextCursor;
    if (!cursor) break;
  }
  return deleted;
}

/** Upload bytes server-side (migration and server-generated artifacts). */
export async function putObject(
  key: string,
  bytes: Uint8Array,
  contentType: string,
  sha256 = createHash("sha256").update(bytes).digest("hex")
): Promise<StorageObjectView> {
  const upload = await reserveUpload(key, contentType, bytes.byteLength, sha256);
  if (upload.resumable) {
    const start = await fetch(upload.url, {
      method: "POST",
      headers: { ...upload.headers, "x-goog-resumable": "start" }
    });
    const location = start.headers.get("location");
    if (!start.ok || !location) {
      throw new RaqibStorageError("upload_failed", `Storage could not start the upload (${start.status}).`, start.status);
    }
    await start.arrayBuffer().catch(() => undefined);
    const response = await fetch(location, {
      method: "PUT",
      headers: {
        "content-type": contentType,
        "content-range": `bytes 0-${Math.max(0, bytes.byteLength - 1)}/${bytes.byteLength}`
      },
      body: bytes as unknown as BodyInit
    });
    if (!response.ok) {
      throw new RaqibStorageError("upload_failed", `Storage refused the upload (${response.status}).`, response.status);
    }
  } else {
    const response = await fetch(upload.url, {
      method: upload.method,
      headers: upload.headers,
      body: bytes as unknown as BodyInit
    });
    if (!response.ok) {
      throw new RaqibStorageError("upload_failed", `Storage refused the upload (${response.status}).`, response.status);
    }
  }
  return completeUpload(upload.uploadId);
}
