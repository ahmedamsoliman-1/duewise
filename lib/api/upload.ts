"use client";

export type UploadDescriptor = {
  uploadUrl: string;
  uploadId: string;
  method: "PUT" | "POST";
  headers: Record<string, string>;
  resumable: boolean;
  completeUrl: string;
  storagePath: string;
  fileUrl: string;
  itemId?: string;
};

export type CompletedUpload = {
  storagePath: string;
  fileUrl: string;
  size: number;
  contentType: string;
  sha256: string | null;
};

/**
 * Move bytes directly to raqib central storage, then finalise the upload.
 *
 * All signed headers from the BFF must be sent back verbatim: the V4 signature
 * covers them (including x-goog-content-length-range). Large files use GCS's
 * resumable session because raqib switches the URL to `resumable` above 8 MiB.
 */
export async function uploadToRaqib(descriptor: UploadDescriptor, file: File): Promise<CompletedUpload> {
  const contentType = file.type || "application/octet-stream";

  if (descriptor.resumable) {
    const start = await fetch(descriptor.uploadUrl, {
      method: "POST",
      headers: { ...descriptor.headers, "x-goog-resumable": "start" }
    });
    const location = start.headers.get("location");
    if (!start.ok || !location) {
      throw new Error(`Storage could not start the upload (${start.status}).`);
    }
    const write = await fetch(location, {
      method: "PUT",
      headers: {
        "Content-Type": contentType,
        "Content-Range": `bytes 0-${Math.max(0, file.size - 1)}/${file.size}`
      },
      body: file
    });
    if (!write.ok) {
      throw new Error(`Storage refused the upload (${write.status}).`);
    }
  } else {
    const write = await fetch(descriptor.uploadUrl, {
      method: descriptor.method,
      headers: descriptor.headers,
      body: file
    });
    if (!write.ok) {
      throw new Error(`Storage refused the upload (${write.status}).`);
    }
  }

  const complete = await fetch(descriptor.completeUrl, {
    method: "POST",
    credentials: "same-origin",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ uploadId: descriptor.uploadId, storagePath: descriptor.storagePath })
  });
  const body = (await complete.json().catch(() => ({}))) as { data?: CompletedUpload; error?: string };
  if (!complete.ok || !body.data) {
    throw new Error(body.error ?? "The upload could not be finalised.");
  }
  return body.data;
}
