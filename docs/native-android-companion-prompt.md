# Reusable prompt — native Android companion for an existing web platform

Distilled from the Duewise companion build. To reuse: replace every `{{PLACEHOLDER}}`, then run the prompt with a coding agent **inside the web platform's repository** (the web app is the source of truth; the agent needs to read it).

---

## The prompt

```text
Build a production-quality NATIVE Android companion app for {{PROJECT_NAME}},
an existing web platform whose repository you are working in.

Context
- Production backend base URL: {{PRODUCTION_BASE_URL}}
- Android application id: {{PACKAGE_ID}} (for example com.example.app)
- Android app name/label: {{APP_NAME}}
- The web app, its API/BFF, design system, and data model already exist and are
  the source of truth. Do not redesign the product. Mirror it.

HARD RULES
1. Native Android only: Kotlin, Jetpack Compose, Material 3. Single activity,
   MVVM/UDF, Hilt for DI, Retrofit/OkHttp with kotlinx-serialization, DataStore
   for preferences. No WebView wrapper, no React Native, no Flutter, no KMP.
2. Talk to the platform's EXISTING backend API. Do not fork or duplicate the
   backend. Extend it only where the native client genuinely needs a contract
   fix, and keep web and native on one shared contract covered by shared tests.
3. Never commit secrets: google-services.json, keystores, service-account keys,
   API keys, signed URLs, or logs containing them. Keep them gitignored.
4. Nothing is merged-to-release, deployed, or published without my explicit
   approval. Prepare everything, then ask.

PHASE 1 — DISCOVER THE PLATFORM (before writing app code)
- Inventory every user-facing screen/feature of the web app and the API routes
  that power them: CRUD resources, search/filter, dashboards/aggregations,
  uploads, exports, notifications, settings.
- Inventory the AUTH model. If the platform has authentication, the native app
  MUST support the same accounts and flows natively (never via a WebView):
  sign-in, sign-out, session persistence across cold restarts, trusted-device
  handling, and any MFA/TOTP step the web app enforces. Requirements:
  * A wrong MFA code shows an actionable inline error and KEEPS the challenge
    and session alive; it must never dump the user on a blank sign-in form.
  * A trusted device returns straight to the signed-in state after a cold
    restart, without re-entering credentials.
  * Unavailable auth/MFA status fails closed with a retry action.
  * Offline starts show retryable errors, and online retry recovers.
- Extract the design system: colors, typography, corner radii, spacing, and
  light/dark themes. Recreate them as a Compose theme so the app is visibly
  the same product. Support the platform's theme options (system/light/dark).
- Inventory file/media handling: which resources carry attachments, where
  files are stored, how the web app previews them, and what stays private.

PHASE 2 — BUILD THE APP
- Architecture: one module, packages by feature (ui/, data/, domain/ as
  needed). Repository layer over the API. No business logic in composables.
- Feature parity: every resource and flow found in Phase 1 gets a native
  screen with the same capabilities (create/edit/delete, search, filter,
  refresh, empty states, error states with retry, snackbars/notices).
- AUTH: implement exactly what Phase 1 found. If the platform uses bearer
  tokens (for example Firebase ID tokens), attach them to every call the way
  the web app does; if it uses cookies, persist a cookie jar. Reuse the
  platform's existing token/MFA routes rather than inventing new ones.
- SYSTEM UI CORRECTNESS — DO NOT SKIP:
  * Call enableEdgeToEdge(), then actually consume insets: apply
    WindowInsets.safeDrawing (top + horizontal) padding to main content, let
    the bottom NavigationBar handle navigation-bar insets, and give full-screen
    auth/loading/MFA states safeDrawingPadding().
  * Screen headers and inputs must NEVER render under the status bar, notch,
    or display cutout. Verify on an API 35/36 emulator WITH a cutout, in both
    orientations, before calling any screen done.
- MEDIA VIEWER:
  * Images and PDFs open IN-APP (decode, zoom/pan, PDF paging, state reset on
    reopen). Only genuinely unsupported types hand off to external apps, with
    a clear prompt.
  * Detect type by magic bytes, not filename or Content-Type; a mislabeled
    file must degrade to the unsupported path, not crash.
  * Enforce integrity: declared vs downloaded length (truncated → retryable
    error), empty-file and changed-during-download detection, and a sane size
    cap with a "download instead" fallback message.
  * Never log or expose signed URLs. Keep all storage objects private; fetch
    through the authenticated backend.
- Error handling everywhere: retryable failures, offline behavior, and
  human-readable messages. No silent catches except where the UI already
  surfaced the error.

PHASE 3 — DISTRIBUTION (direct-APK channel through the platform itself)
- The website is the release channel. Add a public, anonymous, fixed-object
  download route (GET + HEAD) to the backend that streams the APK from the
  private bucket through the backend's admin credentials. It must accept no
  object-key input, never redirect to a signed URL, and never list storage.
- Single source of truth: a release metadata file (version, versionCode,
  fileName, objectKey, byteSize, sha256). While byteSize is 0 or sha256 is
  empty, the route returns 503 instead of serving an unchecked APK.
- Publish runner script with two modes: --dry-run (checks local artifact hash
  and size against the metadata, changes nothing) and --publish (uploads the
  exact object, then reads it back and verifies byte-for-byte). Never publish
  bytes that differ from the reviewed checksum.
- Surfaces: a "Download for Android" card on the public login page (no account
  needed to download) and the current version + download action in Profile.
- Signing: create a dedicated release keystore, keep it and its passwords
  gitignored, record only the certificate SHA-256 in docs, and warn me to back
  up the keystore (losing it permanently breaks updates). Sign the release
  with APK Signature Scheme v2; verify with apksigner before publishing.

PHASE 4 — VERIFICATION GATES (all must pass before I approve release)
- JVM unit tests for every policy/transform/domain module; run debug AND
  release variants.
- Shared web/native contract tests (one suite, run against the same repo).
- Full BFF smoke against the real backend (all routes, auth failures, owner
  boundaries, CRUD, uploads/reads, intentional errors) using a DISPOSABLE
  test account — then clean it up and verify removal (auth user, documents,
  scoped collections, storage objects).
- Anonymous download verifier: HEAD + GET, exact content headers, exact byte
  length, byte-for-byte SHA-256 against the signed artifact; confirm direct
  storage access is denied.
- Typecheck, lint, and a production web build.
- Manual QA checklist on an emulator/device against the real backend:
  * status bar / cutout clearance on EVERY screen (both themes, both
    orientations) — the classic edge-to-edge bug
  * wrong MFA code → inline error, session survives; valid code → signed in
  * trusted-device cold restart
  * sign-out returns to sign-in
  * image zoom/pan, PDF paging, damaged file → error → retry → recovery
  * external handoff for unsupported types and return to the app
  * offline start → retryable errors → online recovery
- Every user-visible fix must be NAMED in its commit message and release
  notes. Never bury a UI fix inside a version-bump or refactor commit.
- State known limitations explicitly (for example: no push, screenshots black
  under FLAG_SECURE, password-protected PDFs unsupported).

DEFINITION OF DONE
- Native app installed from the exact signed artifact authenticates against
  production, passes the MFA checklist, renders every screen clear of system
  bars, previews media in-app, and fails gracefully offline.
- The website serves that exact artifact byte-for-byte through the anonymous
  route; direct storage access stays denied.
- All Phase 4 gates green; disposable test data cleaned up and verified.
- Docs updated: build/sign/publish/verify steps in one markdown file.
- Nothing merged to the release branch or deployed until I say so.
```

---

## Placeholders

| Placeholder | Example (from Duewise) |
|---|---|
| `{{PROJECT_NAME}}` | Duewise |
| `{{PRODUCTION_BASE_URL}}` | `https://duewise.aamsdn.space` |
| `{{PACKAGE_ID}}` | `com.duewise.app` |
| `{{APP_NAME}}` | Duewise |

## Notes for reuse

- The prompt deliberately does not name Firebase, GCS, or Vercel — Phase 1 makes the agent discover the platform's own auth, storage, and hosting and adapt. The distribution section assumes only "a private object store the backend can read".
- Sections marked **DO NOT SKIP** (insets, MFA survival, magic-byte detection, named commits) are the exact places where Duewise originally slipped: a status-bar overlap shipped in 1.0.0, and its fix was buried in a commit titled as a version bump.
- Keep the "nothing deploys without approval" rule — it is what makes the release channel (deliberate metadata + verified bytes) trustworthy.
