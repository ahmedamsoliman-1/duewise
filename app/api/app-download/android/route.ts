import { Readable } from "node:stream";
import { adminStorage } from "@/lib/firebase/admin";
import { androidRelease as release, isAndroidReleaseFinalized } from "@/lib/mobile/android-release";
import { storageBucketName } from "@/lib/storage/bucket";

export const dynamic = "force-dynamic";
export const runtime = "nodejs";

function unavailable(status: number, message: string) {
  return new Response(message, {
    status,
    headers: {
      "Cache-Control": "no-store",
      "Content-Type": "text/plain; charset=utf-8",
      "X-Content-Type-Options": "nosniff"
    }
  });
}

function isMissingObject(error: unknown) {
  const code = (error as { code?: unknown })?.code;
  return code === 404 || code === "404";
}

function releaseHeaders() {
  const headers = new Headers({
    "Content-Type": release.contentType,
    "Content-Length": String(release.byteSize),
    "Content-Disposition": `attachment; filename="${release.fileName.replace(/["\\\r\n]/g, "-")}"`,
    "Cache-Control": "public, max-age=0, must-revalidate",
    "X-Content-Type-Options": "nosniff",
    "Content-Security-Policy": "default-src 'none'; sandbox",
    "X-Duewise-App-Version": release.versionName
  });
  if (release.sha256) headers.set("X-Duewise-App-Sha256", release.sha256);
  return headers;
}

/**
 * Public, fixed-key exception to private storage access. Callers cannot select
 * an object, list the bucket, or reach any Firebase user data through this route.
 */
async function download(method: "GET" | "HEAD") {
  if (!isAndroidReleaseFinalized()) {
    return unavailable(503, "The Android app release has not been finalized yet.");
  }

  const bucketName = storageBucketName();
  if (!bucketName) {
    return unavailable(503, "Android app storage is not configured.");
  }

  try {
    const file = adminStorage().bucket(bucketName).file(release.objectKey);
    const [metadata] = await file.getMetadata();
    const storedSize = Number(metadata.size);
    if (!Number.isSafeInteger(storedSize) || storedSize !== release.byteSize) {
      console.error(
        `[duewise] Android release size mismatch: expected ${release.byteSize}, received ${metadata.size ?? "unknown"}.`
      );
      return unavailable(502, "The Android download failed its integrity check.");
    }

    const headers = releaseHeaders();
    if (method === "HEAD") return new Response(null, { headers });

    const stream = file.createReadStream();

    // Catch open/read failures before committing the streaming response. Later
    // stream failures close the response body rather than crashing the process.
    await new Promise<void>((resolve, reject) => {
      const cleanup = () => {
        stream.off("readable", onReadable);
        stream.off("end", onEnd);
        stream.off("error", onError);
      };
      const onReadable = () => {
        cleanup();
        resolve();
      };
      const onEnd = () => {
        cleanup();
        resolve();
      };
      const onError = (error: Error) => {
        cleanup();
        reject(error);
      };

      stream.once("readable", onReadable);
      stream.once("end", onEnd);
      stream.once("error", onError);
    });
    stream.on("error", (error) => {
      console.error("[duewise] Android release stream interrupted.", error);
    });

    return new Response(Readable.toWeb(stream) as unknown as BodyInit, { headers });
  } catch (error) {
    if (isMissingObject(error)) return unavailable(404, "The Android app has not been published yet.");
    console.error("[duewise] Android release download unavailable.", error);
    return unavailable(502, "The Android download service is temporarily unavailable.");
  }
}

export async function GET() {
  return download("GET");
}

export async function HEAD() {
  return download("HEAD");
}
