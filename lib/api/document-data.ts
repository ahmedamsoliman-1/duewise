import type { DocumentData } from "firebase-admin/firestore";

/** Pure payload/response helpers shared by the resource BFF handlers. */

export function prepareCreatePayload(value: Record<string, unknown>) {
  return Object.fromEntries(Object.entries(value).filter(([, item]) => item !== "" && item !== undefined));
}

export function preparePatchPayload(value: Record<string, unknown>) {
  // Empty strings are intentional clear operations for optional text/file/date fields.
  // Undefined and fields absent after partial schema validation remain non-mutations.
  return Object.fromEntries(Object.entries(value).filter(([, item]) => item !== undefined));
}

export function serializeDocument(id: string, data: DocumentData) {
  return {
    id,
    ...data,
    createdAt: data.createdAt?.toDate?.().toISOString?.() ?? data.createdAt,
    updatedAt: data.updatedAt?.toDate?.().toISOString?.() ?? data.updatedAt
  };
}
