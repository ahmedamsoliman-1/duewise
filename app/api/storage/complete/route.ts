import { NextRequest, NextResponse } from "next/server";
import { z } from "zod";
import { apiError } from "@/lib/api/errors";
import { requireUser } from "@/lib/auth/server";
import { completeUpload, isUserKey, storageConfigured } from "@/lib/storage/raqib";

const completeSchema = z.object({
  uploadId: z.string().min(1).max(200),
  storagePath: z.string().min(1)
});

/** Finalise a direct upload so raqib indexes it and counts quota. */
export async function POST(request: NextRequest) {
  try {
    const user = await requireUser(request);
    if (!storageConfigured()) {
      throw Object.assign(new Error("Storage is not configured on this deployment."), { status: 503 });
    }
    const { uploadId, storagePath } = completeSchema.parse(await request.json());
    if (!isUserKey(user.uid, storagePath)) {
      throw Object.assign(new Error("This file is outside your storage area."), { status: 403 });
    }
    const object = await completeUpload(uploadId);
    if (object.key !== storagePath) {
      throw Object.assign(new Error("The upload did not match the reserved path."), { status: 409 });
    }
    return NextResponse.json({
      data: {
        storagePath: object.key,
        fileUrl: `raqib:${object.key}`,
        size: object.size,
        contentType: object.contentType,
        sha256: object.sha256
      }
    });
  } catch (error) {
    return apiError(error);
  }
}
