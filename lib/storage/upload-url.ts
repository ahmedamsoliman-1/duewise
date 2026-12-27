import "server-only";

import { randomUUID } from "node:crypto";
import { NextRequest, NextResponse } from "next/server";
import { z } from "zod";
import { apiError } from "@/lib/api/errors";
import { requireUser } from "@/lib/auth/server";
import { reserveUpload, storageConfigured } from "@/lib/storage/raqib";

const uploadSchema = z.object({
  fileName: z.string().min(1),
  contentType: z.string().min(1),
  size: z.coerce.number().int().positive().max(512 * 1024 * 1024),
  sha256: z.string().regex(/^[a-f0-9]{64}$/i).optional()
});

/**
 * Hand the browser a short-lived signed PUT against raqib central storage.
 * Bytes never pass through this server; the client uploads directly and then
 * calls `/api/storage/complete` so raqib indexes the object and counts quota.
 */
export function makeUploadUrlHandler(kind: "documents" | "inventory" | "stream") {
  return async function POST(request: NextRequest) {
    try {
      const user = await requireUser(request);
      if (!storageConfigured()) {
        throw Object.assign(new Error("Storage is not configured on this deployment."), { status: 503 });
      }

      const { fileName, contentType, size, sha256 } = uploadSchema.parse(await request.json());
      const safeName = fileName.replace(/[^a-zA-Z0-9._-]/g, "-");
      const itemId = randomUUID();
      const storagePath = `users/${user.uid}/${kind}/${itemId}/${safeName}`;

      const upload = await reserveUpload(storagePath, contentType, size, sha256);

      return NextResponse.json({
        data: {
          uploadUrl: upload.url,
          uploadId: upload.uploadId,
          method: upload.method,
          headers: upload.headers,
          resumable: upload.resumable,
          completeUrl: "/api/storage/complete",
          storagePath,
          fileUrl: `raqib:${storagePath}`,
          itemId
        }
      });
    } catch (error) {
      return apiError(error);
    }
  };
}
