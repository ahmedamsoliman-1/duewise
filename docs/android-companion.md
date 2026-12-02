# Android companion and website release channel

## Current release

- Native package / Firebase Android package: `com.duewise.app`
- Version: `1.0.1` (`versionCode` 2), min SDK 26 and target SDK 36
- Public download: `GET /api/app-download/android` (and `HEAD`)
- Local build artifact: `android/app/build/outputs/apk/release/duewise-1.0.1-release.apk`
- Private storage object: `releases/android/duewise-1.0.1.apk`

`lib/mobile/release.json` is the single source of truth for the public release metadata. For a future release, `byteSize: 0` and an empty `sha256` mean **release not finalized**. Until real values are entered and the object is published, the download route returns 503 rather than serving an unchecked APK. Publishing the reviewed object is separate from deploying the website that serves it.

The reviewed `1.0.1` artifact is **3,135,286 bytes** with SHA-256 **`921744d2b2d26d0ba5f70304ec21ff6d1d8bc59c3bf9cdb97bb075ab3527e877`**. It is non-debuggable, uses APK Signature Scheme v2, and has certificate SHA-256 `ce19e0e964ce8cb73bc1675ae44f4e9b7894a0daeb141cc1b2de9fbd29873ae4`. The signed file, private cloud upload, and APK pulled back from the installed release all matched byte-for-byte.

**This private publication does not update the live download.** `https://duewise.aamsdn.space/api/app-download/android` still serves version `1.0.0` (3,102,518 bytes, SHA-256 `4ffdeb5b76fcce195e3471b2b7ca067535dd150f8aa71c75db71e563eb474772`). A website/Hosting deployment awaits explicit owner approval. The existing `v1.0.0` object is preserved.

### Verification record — 2026-12-01

- Both debug and release JVM test variants passed **28 native JVM tests** in seven suites, with zero skips, failures, or errors. Debug was rerun explicitly with JDK 17 and Gradle 8.14.2; the signed release/test release build succeeded beforehand. Their builds emitted 14 distinct Kotlin deprecation warnings; the release lint-vital tasks were skipped. The subsequent debug-only test run did not change the published APK hash.
- The exact installed APK displayed version `1.0.1 (2)`, build `Release`, and production backend `https://duewise.aamsdn.space`.
- Genuine production Firebase/BFF MFA was tested with an isolated account. A wrong TOTP displayed actionable inline feedback without opening the workspace; a fresh valid TOTP opened the dashboard. A trusted-device cold restart returned to the signed-in dashboard without password or TOTP prompts. Unavailable MFA status failed closed with a real retry action. Final Settings sign-out reached the sign-in screen before app removal.
- Native file viewing decoded real image bytes and supported double-tap zoom `100 → 200 → 100`, genuine pan/drag, and fit restoration on reopening. The three-page PDF decoded, navigated forward and backward through pages 1–3, disabled boundary controls, and reset zoom/page state on reopening.
- An intentionally damaged image produced an actionable error. Retry failed while it remained corrupt; after its private GCS object was restored to exact bytes, retry decoded successfully. The image and PDF external handoffs reached real Android handlers, returned to Duewise, and did not record private URIs or file contents in reports.
- `production-viewer-check --base https://duewise.aamsdn.space` fetched both production fixtures through authentic BFF storage reads and compared their bytes with known-good local fixtures. Signed URLs were excluded from logs and reports.
- A stale 404 during one fixture replacement run was caused by the app holding a deleted-and-replaced test path, not malformed viewer content. Reloading after the fixture replacement resolved it; no viewer error handling was weakened.
- The fresh production-built website passed TypeScript, lint with no warnings/errors, and the Next production build (49 generated static pages). Eight shared web/MFA contract tests and the full **53-call** local production-built BFF smoke passed with zero deployment differences. The BFF regression used real Firebase/GCS services and explicitly checked auth failures, owner file boundaries, uploads/reads, CRUD, intentional clears, and aggregates.
- The anonymous website download verifier on dedicated port 3002 passed HEAD/GET, content headers, exact length, and byte-for-byte SHA-256 comparison against the signed APK. Anonymous direct access to the published GCS object returned **403**. The public login page displayed `Download for Android` with the short `Install anyway` guidance.
- The disposable Firebase user, its two current Stream records, and two current GCS objects were deleted. The user document, all scoped collections, Firebase Auth account, and user-prefixed GCS contents were verified absent. The alternate conventional Firebase Storage bucket named in cleanup does not exist; `aams-due-wise-1` remains the configured bucket.
- No Git commit/push or production website/Hosting deployment was made. After an approved deployment, rerun the anonymous exact-byte production download verifier and production `--strict` BFF smoke with another disposable account, followed by scoped cleanup. Native `FLAG_SECURE` screenshots remain intentionally black; UI hierarchy and runtime behavior were checked instead.

## Architecture parity

The website is the distribution channel for the native APK; storage remains private. The implementation follows the same deliberate-release model as Wadah, using this repository's Firebase Admin/GCS stack rather than S3 or HMAC URLs:

1. The release JSON names an exact version, filename, object key, byte size, and SHA-256.
2. The publish runner refuses unfinalized metadata or a local artifact that does not match it.
3. Uploads require an explicit `--publish` flag and are read back and verified after upload.
4. The anonymous BFF route accepts no object-key input and streams only the fixed object through Firebase Admin. It does not redirect to a signed URL, list the bucket, or expose user data.
5. Before streaming, the route checks the stored size against the metadata. Missing objects return 404; storage/integrity failures return 502; unfinalized metadata or missing configuration returns 503.

The permanent website URL can therefore stay the same across releases while only the reviewed object and metadata change. The Profile page exposes the current version and download action without adding a global navigation item. The public login view also offers `Download for Android` and brief installation guidance; an authenticated user account is not needed just to download an APK.

### Shared resource-contract guarantees

- Inventory photo `imageUrl` and `storagePath` references are validated and persisted by the shared inventory schema.
- Create requests preserve the site's existing omission of empty optional values. PATCH also validates partial payloads but retains explicit empty strings so text, file, and date references can be cleared deliberately; omitted fields remain untouched.
- Task PATCH responses use the same serialized timestamp representation as collection GET. Native task mutations still tolerate the older raw-Timestamp response deployed before this correction and refresh the typed list afterward.

Run the shared-contract regression tests directly with Node (without requiring npm or a separate test framework):

```bash
node --test scripts/mobile-contracts.test.mjs
```

Use the exact local JDK 17 explicitly because it is not on the default shell PATH:

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
```

On another machine, substitute its installed JDK 17 home or use `$(/usr/libexec/java_home -v 17)` when that returns a valid installation.

## Firebase and signing hygiene

Register the native app in Firebase with Android package **`com.duewise.app`**. Any certificate fingerprints requested by Firebase or Google sign-in must come from the same release certificate used to sign the APK.

`google-services.json`, Firebase Admin credentials, signing keystores, keystore properties, private keys, passwords, and logs containing local configuration must never be committed. The Android `.gitignore` keeps local Firebase configuration and signing material outside version control; preserve those exclusions.

For the one-time custom signing setup, record a non-secret certificate fingerprint (SHA-256 is preferred for release records; SHA-1 may also be requested by Firebase) and back up the keystore and its credentials in an approved password manager and offline backup. Losing the signing key prevents trusted updates to the installed app. A certificate fingerprint identifies the signer and is not a password; never publish the keystore or its passwords.

## Build the signed release

Use JDK 17 and the signed `release` variant. From the repository's `android/` directory:

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
export PATH="$JAVA_HOME/bin:$PATH"
gradle :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleRelease --offline
```

The verified build used Gradle 8.14.2. Recalculate the artifact's real size/hash after each release build and update its metadata before publication; do not assume byte identity across builds.

The build reads local Firebase configuration and external custom signing configuration already described by the Android project. Do not replace the release signing setup with a debug key. Verify the resulting artifact and signer before publishing:

```bash
apksigner verify --print-certs app/build/outputs/apk/release/duewise-1.0.1-release.apk
```

No Android build is performed by the website's typecheck or by the publish runner.

## Finalize and publish an exact APK

From the website repository root, calculate the actual values for the signed local artifact:

```bash
wc -c < android/app/build/outputs/apk/release/duewise-1.0.1-release.apk
shasum -a 256 android/app/build/outputs/apk/release/duewise-1.0.1-release.apk
```

Update **`lib/mobile/release.json` only** with the reviewed byte count and lowercase SHA-256. For this release its other fields are already set. Future releases must deliberately update the version fields, filename, object key, and local build instructions together; never publish bytes that differ from the reviewed checksum.

Check the local artifact and configured storage target without making changes:

```bash
npm run publish:android-release -- --dry-run
```

Then explicitly upload and verify the object:

```bash
npm run publish:android-release -- --publish
```

The runner loads `.env.local` first, then `.env`, and uses the same credentials and bucket priority as the website:

- Bucket: `GCP_STORAGE_BUCKET`, then `FIREBASE_STORAGE_BUCKET`, then `NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET`.
- Service account: `FIREBASE_PROJECT_ID`, `FIREBASE_CLIENT_EMAIL`, and `FIREBASE_PRIVATE_KEY` (literal `\n` sequences in the private key are supported).
- If no service-account key fields are present, it uses Google Application Default Credentials.

The service account or ADC identity needs read/write access to the existing private bucket. The script prints only safe release information and the target bucket/object names, never private keys. Without `--dry-run` or `--publish`, it refuses to write.

After approval, deploy through the established website process so the same release JSON and public route are live. Publishing the private APK is not a website deployment. Production needs the existing Firebase Admin environment and storage bucket setting; no Firebase user credentials are needed by downloaders.

## Install and product scope

1. Tap the website's **Download for Android** link in a trusted browser.
2. Allow the browser to install unknown apps if Android asks, then open the downloaded APK.
3. If Android asks for installation confirmation, tap **Install anyway**. Turn the browser's install permission off afterward if desired.

This is a direct APK channel, not Google Play. Updates must use package `com.duewise.app` and the same signing certificate.

The native companion supports signed-in user workflows across tasks, documents, subscriptions, inventory, family, and timeline/day-to-day work. Native admin authentication and administrative operations are not offered and remain web-only. Native push notifications are not wired into this release; use the website's browser push support until native FCM registration, permissions, and delivery are implemented deliberately. Google account sign-in remains untested on a physical Google account, and password-protected PDFs are not supported.

## Test the anonymous website route

Start the web app and request the route without an Authorization header or cookies:

```bash
npm run dev
curl -i http://localhost:3000/api/app-download/android
curl -I http://localhost:3000/api/app-download/android
```

Once metadata is finalized and the object has been published, both requests should return **200** with `application/vnd.android.package-archive`, the exact content length, attachment disposition, and `X-Duewise-App-Version`; GET also streams the APK, while HEAD has no body. The SHA-256 response header can be compared with `lib/mobile/release.json`:

```bash
curl -fL http://localhost:3000/api/app-download/android -o duewise-1.0.1.apk
shasum -a 256 duewise-1.0.1.apk
```

For a reproducible check of both HEAD and GET against the signed local APK, run this from the repository root:

```bash
node scripts/verify-android-download.mjs http://localhost:3000
```

The verifier refuses unfinalized/mismatched metadata or downloads and checks exact file bytes, SHA-256, content type/length/disposition, and release headers. It sends no cookies or Authorization header and forbids redirects. If `npm` is unavailable, use the direct `node` command for both this script and `scripts/publish-android-release.mjs`.

Before finalization, expect **503 release not finalized**. With finalized metadata but no uploaded object, expect **404 not published**. A size mismatch returns **502 integrity check failed** instead of distributing the object.
