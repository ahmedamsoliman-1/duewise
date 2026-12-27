import { NextResponse } from "next/server";
import { ZodError } from "zod";

type ApiErrorShape = {
  message?: string;
  status?: number;
  code?: string | number;
  details?: string;
};

/**
 * Firestore answers a read against a database that does not exist with gRPC
 * status 5 (`5 NOT_FOUND`), which used to reach the browser as a bare "5
 * NOT_FOUND" with no hint about which database was asked for. Name it here so
 * an env mistake is obvious in the response and in the logs.
 */
function isFirestoreNotFound(error: unknown) {
  const maybe = error as ApiErrorShape | null;
  if (!maybe) return false;
  if (maybe.code === 5) return true;
  return typeof maybe.message === "string" && /^5 NOT_FOUND\b/.test(maybe.message);
}

export function apiError(error: unknown) {
  if (error instanceof ZodError) {
    return NextResponse.json({ error: "Validation failed.", details: error.flatten() }, { status: 422 });
  }

  const maybe = (error ?? {}) as ApiErrorShape;

  if (isFirestoreNotFound(error)) {
    const projectId =
      process.env.FIREBASE_PROJECT_ID ?? process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID ?? "(unset)";
    const databaseId = (process.env.FIREBASE_DATABASE_ID ?? "").trim() || "(default)";

    console.error(
      `[Firestore] NOT_FOUND project="${projectId}" database="${databaseId}" — ` +
        `that database does not exist in the project, or the service account cannot see it. ` +
        `Set FIREBASE_DATABASE_ID to "(default)" unless a dedicated database really exists.`
    );

    return NextResponse.json(
      {
        error:
          `Firestore database "${databaseId}" was not found in project "${projectId}". ` +
          `Check FIREBASE_DATABASE_ID (use "(default)") and the Firebase service account.`,
        code: "firestore_database_not_found",
        databaseId,
        projectId
      },
      { status: 503 }
    );
  }

  return NextResponse.json(
    {
      error: maybe.message ?? "Something went wrong.",
      ...(typeof maybe.code === "string" ? { code: maybe.code } : {})
    },
    { status: maybe.status ?? 500 }
  );
}
