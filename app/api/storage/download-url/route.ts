import { NextRequest, NextResponse } from "next/server";
import { z } from "zod";
import { apiError } from "@/lib/api/errors";
import { requireUser } from "@/lib/auth/server";
import { downloadUrl, isUserKey, storageConfigured } from "@/lib/storage/raqib";
import { objectKey } from "@/lib/storage/key";

const downloadUrlSchema = z.object({
  storagePath: z.string().min(1)
});

function downloadName(key: string) {
  const name = key.split("/").pop() || "duewise-file";
  return name.replace(/["\\\r\n]/g, "-");
}

export async function POST(request: NextRequest) {
  try {
    const user = await requireUser(request);
    if (!storageConfigured()) {
      throw Object.assign(new Error("Storage is not configured on this deployment."), { status: 503 });
    }
    const { storagePath } = downloadUrlSchema.parse(await request.json());
    const key = objectKey(storagePath);
    if (key.startsWith("gs://")) {
      throw Object.assign(new Error("This file has not been moved to raqib storage yet."), { status: 410 });
    }
    if (!isUserKey(user.uid, key)) {
      throw Object.assign(new Error("This file is outside your storage area."), { status: 403 });
    }
    const url = await downloadUrl(key, { expiresIn: 900, filename: downloadName(key) });
    return NextResponse.json({ data: { url } });
  } catch (error) {
    return apiError(error);
  }
}
