#!/usr/bin/env node
/**
 * Build-time publisher for Raff Mobile (and any other Raff product).
 *
 *   RAFF_BASE_URL=https://raff.aamsdn.space RAFF_PUBLISH_TOKEN=... \
 *     node scripts/publish-mobile.mjs --file app-release.apk --version 0.1.0
 *
 * Requires a publish-scoped Raff token. The script:
 *   1. finds or creates the product,
 *   2. finds or creates the release,
 *   3. reserves a direct upload, PUTs the file, and completes it.
 */
import { createHash } from "node:crypto";
import { readFileSync, statSync } from "node:fs";
import { basename, dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const base = (process.env.RAFF_BASE_URL ?? "https://raff.aamsdn.space").replace(/\/+$/, "");
const token = process.env.RAFF_PUBLISH_TOKEN ?? "";
const slug = process.env.RAFF_PRODUCT_SLUG ?? "duewise";

function arg(name, fallback = undefined) {
  const index = process.argv.indexOf(`--${name}`);
  if (index === -1) return fallback;
  return process.argv[index + 1] ?? fallback;
}

function flag(name) {
  return process.argv.includes(`--${name}`);
}

const sleep = (milliseconds) => new Promise((resolve) => setTimeout(resolve, milliseconds));
const retryableStatuses = new Set([408, 429, 500, 502, 503, 504]);

function withContentType(headers, contentType) {
  const result = { ...(headers ?? {}) };
  if (!Object.keys(result).some((name) => name.toLowerCase() === "content-type")) {
    result["Content-Type"] = contentType;
  }
  return result;
}

/**
 * Accept both the old bare signed URL and the structured direct-upload
 * descriptor returned by raqib-backed storage.
 */
function uploadTarget(presign) {
  const contentType = presign.contentType || "application/octet-stream";
  if (typeof presign.uploadUrl === "string") {
    return {
      url: presign.uploadUrl,
      method: "PUT",
      headers: { "Content-Type": contentType },
      resumable: false,
      contentType,
    };
  }

  const target = presign.uploadUrl;
  if (!target || typeof target !== "object" || typeof target.url !== "string") {
    throw new Error("The upload response did not include a usable upload URL.");
  }
  return {
    url: target.url,
    method: target.method === "POST" ? "POST" : "PUT",
    headers: target.headers ?? {},
    resumable: target.resumable === true,
    contentType,
  };
}

async function putDirect(presign, bytes) {
  const target = uploadTarget(presign);
  let lastError;

  for (let attempt = 1; attempt <= 3; attempt += 1) {
    try {
      let uploadUrl = target.url;
      let headers = withContentType(target.headers, target.contentType);

      if (target.resumable) {
        // GCS initiation must carry no file bytes; the Location is the session
        // that accepts them.
        const start = await fetch(uploadUrl, {
          method: "POST",
          headers: { ...headers, "x-goog-resumable": "start" },
        });
        const location = start.headers.get("location");
        if (!start.ok || !location) {
          const error = new Error(
            `Storage could not start the upload (${start.status}): ${(await start.text()).slice(0, 200)}`,
          );
          error.status = start.status;
          throw error;
        }
        await start.arrayBuffer().catch(() => undefined);
        uploadUrl = location;
        headers = {
          "Content-Type": target.contentType,
          "Content-Range": `bytes 0-${Math.max(0, bytes.byteLength - 1)}/${bytes.byteLength}`,
        };
      }

      const response = await fetch(uploadUrl, {
        method: target.resumable ? "PUT" : target.method,
        headers,
        body: bytes,
      });
      if (response.ok) {
        await response.arrayBuffer().catch(() => undefined);
        return;
      }
      const error = new Error(
        `Storage rejected the upload (${response.status}): ${(await response.text()).slice(0, 200)}`,
      );
      error.status = response.status;
      throw error;
    } catch (error) {
      lastError = error;
      if (typeof error?.status === "number" && !retryableStatuses.has(error.status)) throw error;
    }
    if (attempt < 3) {
      console.log(`Direct upload attempt ${attempt} failed; retrying.`);
      await sleep(attempt * 1000);
    }
  }
  throw lastError;
}

function packageVersion() {
  try {
    const gradle = readFileSync(join(here, "../android/app/build.gradle.kts"), "utf8");
    return /versionName\s*=\s*"([^"]+)"/.exec(gradle)?.[1] ?? "1.0.0";
  } catch {
    return "1.0.0";
  }
}

async function api(path, { method = "GET", body } = {}) {
  const response = await fetch(`${base}${path}`, {
    method,
    headers: {
      Accept: "application/json",
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(body ? { "Content-Type": "application/json" } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await response.text();
  let data = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = text;
  }
  if (!response.ok) {
    const error = new Error(data?.error ?? `Request failed (${response.status})`);
    error.status = response.status;
    error.data = data;
    throw error;
  }
  return data;
}

async function ensureProduct() {
  try {
    return (await api(`/api/v1/products/${slug}`)).product;
  } catch (error) {
    if (error.status !== 404) throw error;
    const created = await api("/api/v1/products", {
      method: "POST",
      body: {
        slug,
        name: "Duewise",
        tagline: "Never miss what's due.",
        description:
          "## Duewise for Android\n\nThe native companion for Duewise: deadlines, documents, subscriptions, inventory, family and life events in one calm workspace.",
        platforms: ["android"],
        tags: ["life-admin", "documents", "android"],
        homepage: "https://duewise.aamsdn.space",
        repo: "https://github.com/ahmedamsoliman-1/duewise",
      },
    });
    return created.product;
  }
}

async function ensureRelease(product, version, channel, notes) {
  try {
    return (
      await api("/api/admin/releases", {
        method: "POST",
        body: {
          productSlug: product.slug,
          version,
          channel,
          changelog: notes,
          prerelease: channel !== "stable",
        },
      })
    ).release;
  } catch (error) {
    if (error.status !== 409) throw error;
    const detail = await api(`/api/v1/products/${product.slug}`);
    const existing = detail.releases.find((release) => release.version === version);
    if (!existing) throw error;
    if (existing.channel !== channel) {
      throw new Error(
        `Version ${version} already exists on ${existing.channel}; choose a new version instead of uploading it to ${channel}.`,
      );
    }
    console.log(`Release v${version} already exists; reusing it.`);
    return existing;
  }
}

async function upload(release, file, kind, platform, arch, { replace = false } = {}) {
  const size = statSync(file).size;
  const filename = basename(file);
  const sha256 = createHash("sha256").update(readFileSync(file)).digest("hex");
  const existing = release.artifacts?.find((artifact) => artifact.sha256 === sha256);
  if (existing) {
    console.log(`Artifact ${existing.filename} is already published; skipping the upload.`);
    return existing;
  }

  const sameFilenames = (release.artifacts ?? []).filter((artifact) => artifact.filename === filename);
  if (sameFilenames.length && !replace) {
    throw new Error(
      `${filename} already exists on v${release.version} with different bytes. Bump the app version, or rerun with --replace deliberately.`,
    );
  }
  for (const artifact of sameFilenames) {
    await api(`/api/admin/artifacts/${artifact.id}`, { method: "DELETE" });
  }

  const presign = await api("/api/admin/uploads", {
    method: "POST",
    body: { releaseId: release.id, filename, size, sha256, kind, platform, arch },
  });

  if (presign.direct && presign.uploadUrl) {
    await putDirect(presign, readFileSync(file));
    const done = await api("/api/admin/uploads/complete", {
      method: "POST",
      body: { uploadToken: presign.uploadToken },
    });
    return done.artifact;
  }

  // Local storage driver: fall back to the multipart endpoint.
  const form = new FormData();
  form.append("releaseId", release.id);
  form.append("kind", kind);
  form.append("platform", platform);
  form.append("arch", arch);
  form.append("file", new Blob([readFileSync(file)]), filename);
  const response = await fetch(`${base}/api/admin/artifacts`, {
    method: "POST",
    headers: { Authorization: `Bearer ${token}` },
    body: form,
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(data.error ?? `Upload failed (${response.status})`);
  return data.artifact;
}

async function main() {
  if (!token) {
    throw new Error(
      "RAFF_PUBLISH_TOKEN is required. Create a publish token in Raff → Admin → API tokens.",
    );
  }

  const file = arg("file");
  if (!file) throw new Error("--file is required");
  const version = arg("version", packageVersion());
  const channel = arg("channel", "stable");
  if (!/^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?$/.test(version)) {
    throw new Error(`Invalid semantic app version: ${version}`);
  }
  if (channel === "stable" && version.includes("-")) {
    throw new Error("Stable releases use MAJOR.MINOR.PATCH without a prerelease suffix.");
  }

  const kind = arg("kind", "apk");
  const platform = arg("platform", "android");
  const arch = arg("arch", "universal");
  const notesFile = arg("notes-file");
  const notesArgument = arg("notes");
  if (notesFile && notesArgument) throw new Error("Use either --notes or --notes-file, not both.");
  const notes =
    (notesFile ? readFileSync(notesFile, "utf8") : notesArgument) ??
    `## Duewise ${version}\n\nBuilt from ${(process.env.GITHUB_SHA ?? "local").slice(0, 7)}.`;

  const product = await ensureProduct();
  const release = await ensureRelease(product, version, channel, notes);
  const artifact = await upload(release, file, kind, platform, arch, { replace: flag("replace") });

  console.log(
    JSON.stringify(
      {
        product: product.slug,
        version,
        channel,
        artifact: artifact.id,
        downloadUrl: artifact.downloadUrl,
        sha256: artifact.sha256,
        size: artifact.size,
      },
      null,
      2,
    ),
  );
  console.log(`\nPublished ${base}/p/${product.slug}`);
}

main().catch((error) => {
  console.error(error instanceof Error ? error.message : error);
  process.exit(1);
});
