/** Normalise a stored file reference to a raqib object key. */
export function objectKey(storagePath: string): string {
  return storagePath.startsWith("raqib:") ? storagePath.slice("raqib:".length) : storagePath;
}
