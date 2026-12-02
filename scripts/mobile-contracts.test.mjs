import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";
import { resolve, join } from "node:path";
import test from "node:test";

const rootDir = fileURLToPath(new URL("../", import.meta.url));
const outDir = mkdtempSync(resolve(rootDir, ".omni/local/mobile-contracts-"));
const require = createRequire(import.meta.url);
process.env.DUEWISE_MFA_SESSION_SECRET = "unit-test-only-mfa-signing-secret";

// This isolated Node runner is not a React Server Component bundler. Stub only
// Next's environment marker; the session code under test remains unchanged.
mkdirSync(join(outDir, "node_modules/server-only"), { recursive: true });
writeFileSync(join(outDir, "node_modules/server-only/index.js"), "module.exports = {};\n");

try {
  execFileSync(process.execPath, [
    resolve(rootDir, "node_modules/typescript/bin/tsc"),
    "--target", "ES2020",
    "--module", "commonjs",
    "--moduleResolution", "node",
    "--esModuleInterop",
    "--skipLibCheck",
    "--outDir", outDir,
    resolve(rootDir, "lib/api/document-data.ts"),
    resolve(rootDir, "lib/validators/schemas.ts"),
    resolve(rootDir, "lib/mfa/session.ts")
  ], { cwd: rootDir, stdio: "inherit" });

  const { prepareCreatePayload, preparePatchPayload, serializeDocument } = require(join(outDir, "api/document-data.js"));
  const { inventorySchema, documentSchema } = require(join(outDir, "validators/schemas.js"));
  const {
    createMfaSessionToken, hasTrustedDevice, hasValidMfaSession,
    mfaCookieName, trustedDeviceCookieName
  } = require(join(outDir, "mfa/session.js"));

  test("create preserves existing empty-string omission semantics", () => {
    assert.deepEqual(prepareCreatePayload({ title: "Passport", ownerName: "", notes: undefined }), { title: "Passport" });
  });

  test("PATCH keeps intentional clears but omits undefined fields", () => {
    assert.deepEqual(
      preparePatchPayload({ storagePath: "", fileUrl: "", notes: "", purchasePrice: 0, linked: false, untouched: undefined }),
      { storagePath: "", fileUrl: "", notes: "", purchasePrice: 0, linked: false }
    );
  });

  test("inventory photo reference fields survive BFF validation", () => {
    const input = {
      name: "Desk", category: "Office", imageUrl: "gs://project.appspot.com/users/u/inventory/photo.png",
      storagePath: "users/u/inventory/photo.png", documentIds: ["doc-1"], receiptDocumentId: "doc-1", notes: ""
    };
    const parsed = inventorySchema.parse(input);
    assert.equal(parsed.imageUrl, input.imageUrl);
    assert.equal(parsed.storagePath, input.storagePath);
    assert.deepEqual(parsed.documentIds, ["doc-1"]);
    assert.equal(prepareCreatePayload(parsed).imageUrl, input.imageUrl);
  });

  test("inventory accepts numeric, null, omitted, and blank prices without blank-to-zero coercion", () => {
    const base = { name: "Desk", category: "Office" };
    assert.equal(inventorySchema.parse({ ...base, purchasePrice: "12.5" }).purchasePrice, 12.5);
    assert.equal(inventorySchema.parse({ ...base, purchasePrice: null }).purchasePrice, null);
    assert.equal(inventorySchema.parse(base).purchasePrice, undefined);
    assert.equal(prepareCreatePayload(inventorySchema.parse({ ...base, purchasePrice: "" })).purchasePrice, undefined);
    assert.deepEqual(preparePatchPayload(inventorySchema.partial().parse({ purchasePrice: null })), { purchasePrice: null });
  });

  test("explicit document file removal remains intact after partial validation", () => {
    const patch = preparePatchPayload(documentSchema.partial().parse({ storagePath: "", fileUrl: "" }));
    assert.deepEqual(patch, { storagePath: "", fileUrl: "" });
  });

  test("trusted-device verification requires a signed, unexpired token for this exact account", () => {
    const token = createMfaSessionToken("trusted-user", 60_000);
    const requestFor = (value, name = trustedDeviceCookieName) => ({
      cookies: { get: (key) => key === name ? { value } : undefined }
    });
    assert.equal(hasTrustedDevice(requestFor(token), "trusted-user"), true);
    assert.equal(hasTrustedDevice(requestFor(token), "another-user"), false);
    assert.equal(hasTrustedDevice(requestFor(`${token.slice(0, -1)}x`), "trusted-user"), false);
    assert.equal(hasTrustedDevice(requestFor(createMfaSessionToken("trusted-user", -1)), "trusted-user"), false);
    assert.equal(hasTrustedDevice(requestFor(token, mfaCookieName), "trusted-user"), false);
  });

  test("ordinary short-session and trusted cookies both satisfy MFA without granting cross-account trust", () => {
    const requestFor = (name, value) => ({ cookies: { get: (key) => key === name ? { value } : undefined } });
    assert.equal(hasValidMfaSession(requestFor(mfaCookieName, createMfaSessionToken("user", 60_000)), "user"), true);
    assert.equal(hasValidMfaSession(requestFor(trustedDeviceCookieName, createMfaSessionToken("user", 60_000)), "user"), true);
    assert.equal(hasValidMfaSession(requestFor(trustedDeviceCookieName, createMfaSessionToken("user", 60_000)), "other-user"), false);
  });

  test("PATCH-compatible serialization returns the same timestamps as collection GET", () => {
    const timestamp = (iso) => ({ toDate: () => new Date(iso) });
    const serialized = serializeDocument("task-1", {
      title: "Renew passport",
      createdAt: timestamp("2026-11-30T08:00:00.000Z"),
      updatedAt: timestamp("2026-11-30T10:00:00.000Z")
    });
    assert.deepEqual(serialized, {
      id: "task-1", title: "Renew passport",
      createdAt: "2026-11-30T08:00:00.000Z", updatedAt: "2026-11-30T10:00:00.000Z"
    });
  });
} finally {
  test.after(() => rmSync(outDir, { recursive: true, force: true }));
}
