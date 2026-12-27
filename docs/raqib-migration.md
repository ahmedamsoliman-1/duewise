# Duewise → raqib migration

Duewise no longer runs its own identity or its own bucket. Sign-in, MFA, devices,
memberships, terms/privacy and announcements are owned by **raqib**; APK releases are
published to **Raff** from GitHub Actions.

Status legend: ✅ done in this repo · ⬜ one-time step for the owner (Admin UI / console)

## 1. What changed

| Area | Before | After |
|---|---|---|
| Web sign-in | Firebase client SDK, email+Google popups, app TOTP MFA | raqib SSO: redirect to `auth.aamsdn.space`, `.aamsdn.space` cookie resolved via `/v1/session` |
| Native sign-in | Firebase Auth ID tokens | raqib OAuth authorization code + PKCE (`duewise-android`), Custom Tabs, App Link callback |
| BFF auth | `adminAuth().verifyIdToken()` + app MFA gate | `/v1/session` (cookie) or `GET /v3/user` (bearer via `duewise-web`) |
| Firestore | `aamsdn-duewise` project, `(default)` database | `aamsdn-space` project, `(default)` database under `users/…` (raqib's directory stays in `raqib_*` collections) |
| File storage | Own GCS bucket `aams-due-wise-1` with signed URLs | raqib central storage (`storage.aamsdn.space`), keys under `users/…`, prefix `products/duewise/` |
| Admin console | Local `/admin` reading all Auth users | raqib Admin (`admin.aamsdn.space/products/duewise`); `/admin` redirects there |
| Legal & banners | (n/a) | `/legal/terms`, `/legal/privacy`, `/legal/about` render raqib-published documents; Admin Portal banners render in the app shell and on the sign-in card |
| APK distribution | Private GCS object + `lib/mobile/release.json` | Raff product `duewise`; `/api/app-download/android` 302 → latest Raff artifact |
| Release pipeline | Local `publish-android-release.mjs` | `.github/workflows/android-release.yml` builds, signs, publishes GitHub release + Raff |

## 2. Environment

Everything the app needs is in `.env.example`. Highlights:

```
RAQIB_AUTH_URL=https://auth.aamsdn.space
RAQIB_PRODUCT_ID=duewise
RAQIB_SITE_URL=https://duewise.aamsdn.space
RAQIB_CALLER_ID=duewise-web
RAQIB_CALLER_SECRET=rq_app_…            # shown once when the secret was created

RAQIB_STORAGE_URL=https://storage.aamsdn.space
RAQIB_STORAGE_CLIENT_ID=duewise-storage
RAQIB_STORAGE_CLIENT_SECRET=rq_app_…

FIREBASE_PROJECT_ID=aamsdn-space
FIREBASE_DATABASE_ID=(default)         # app data lives under users/; raqib's directory is the raqib_* collections
FIREBASE_CLIENT_EMAIL=…
FIREBASE_PRIVATE_KEY=…                  # a DUEWISE service account, not raqib's

RAFF_BASE_URL=https://raff.aamsdn.space
RAFF_PRODUCT_SLUG=duewise
```

The legacy `aamsdn-duewise` credentials were kept out of git in `.env.legacy`
(git-ignored) so `scripts/migrate-to-raqib.mjs` can still read the old project.

## 3. One-time provisioning checklist

### raqib Admin (`admin.aamsdn.space`)

- ⬜ **Product `duewise`** — created ✅ (live, domains `duewise.aamsdn.space`, providers
  password + Google, invite mode).
- ⬜ **Applications** — created ✅:
  - `duewise-android` (browser/public) with redirect
    `https://duewise.aamsdn.space/mobile/callback`
  - `duewise-web` (confidential web, used as the `/v3/user` caller)
  - `duewise-storage` (service, storage client)
- ⬜ **Membership for the owner** — **still pending** (0 memberships). Without it,
  signing in shows "no access yet". Add yourself on the product's **Access** page
  (role `admin` or `member`).
- ⬜ **Storage config** (`products/duewise → Storage`) — **still pending**. Suggested values:
  - enabled, private only
  - max object size 512 MiB, quota 10 GiB / 20 000 objects
  - allowed content types: at least
    `image/*`, `application/pdf`, `application/msword`,
    `application/vnd.openxmlformats-officedocument.wordprocessingml.document`,
    `application/vnd.android.package-archive`, `application/octet-stream`, `text/plain`
  - signed URL TTL 15 minutes
- ⬜ **Storage grant** for `duewise-storage`: scopes `storage.read`, `storage.write`,
  `storage.delete`, allowed prefixes `users/`.
- ⬜ Verify the **central bucket CORS** allows browser `PUT`/`POST` (resumable) from
  `https://duewise.aamsdn.space` and `http://localhost:3000`, with headers
  `Content-Type`, `x-goog-content-length-range`, `x-goog-resumable` and the
  `x-goog-meta-*` family exposed (raqib signs them).

### Firebase console (`aamsdn-space` project)

- ⬜ A **Duewise service account** with access to the `(default)` Firestore database
  in `aamsdn-space` (don't reuse raqib's key) → put its key in
  `FIREBASE_CLIENT_EMAIL`/`FIREBASE_PRIVATE_KEY`.
- ⬜ A **Web app** registered in that project for Cloud Messaging → fill
  `NEXT_PUBLIC_FIREBASE_MESSAGING_SENDER_ID`, `NEXT_PUBLIC_FIREBASE_APP_ID`, and the
  VAPID key for `NEXT_PUBLIC_FIREBASE_VAPID_KEY`.

### Raff (`raff.aamsdn.space`)

- ⬜ Product `duewise` is created automatically by `scripts/publish-mobile.mjs` on the
  first publish, or create it manually first.
- ⬜ `RAFF_PUBLISH_TOKEN` (publish scope) — already prepared in local `.env`; store the
  same value as the GitHub repo secret.

### GitHub repository secrets

| Secret | Value |
|---|---|
| `RAFF_PUBLISH_TOKEN` | Raff publish token |
| `DUEWISE_ANDROID_KEYSTORE_BASE64` | base64 of `android/keystore/duewise-release.keystore` (single line) |
| `DUEWISE_STORE_PASSWORD` | keystore password |
| `DUEWISE_KEY_ALIAS` | key alias |
| `DUEWISE_KEY_PASSWORD` | key password |

Also add the environment variables `RAFF_BASE_URL` / `RAFF_PRODUCT_SLUG` (optional;
they default to `https://raff.aamsdn.space` / `duewise`).

## 4. Data migration (done)

```
node scripts/migrate-to-raqib.mjs            # dry run
node scripts/migrate-to-raqib.mjs --apply    # Firestore subtree copied ✅
```

`ahmed.halfa.gd@gmail.com` (`vfOb…` → raqib `TJTK…`): 3 tasks, 36 documents,
4 subscriptions, 2 inventory items, 10 family members, 5 life events, 11 stream items.
`gs://…` references were rewritten to `raqib:users/<uid>/…` and app-level MFA secrets
were dropped (MFA is raqib's now).

> **Correction (post-mortem).** The original run used the namespaced
> `admin.firestore(app, id)` call, which silently ignores the database ID, so the
> subtree above landed in `aamsdn-space/(default)` under `users/<uid>`, not in a
> `duewise` database — and a dedicated database cannot be created anyway: Firestore
> answers `databases.create` with *403 billing required* until the project has
> billing. That mismatch made every `/api/*` route return `5 NOT_FOUND` after the
> cut-over. The app now targets `(default)` (`FIREBASE_DATABASE_ID=(default)`);
> raqib's directory keeps to its `raqib_*` collections, so the two never overlap.
> The script was fixed to pass the database ID through the modular
> `getFirestore(app, id)`, which fails loudly when the target does not exist.

- ⬜ **File bytes** — after the storage config/grant exist, run
  `node scripts/migrate-to-raqib.mjs --apply --files` to copy the 59 objects
  (~84 MiB). The script skips files that are already present.
- The old project stays untouched as a read-only backup.

## 5. Cut-over order

1. Complete the ⬜ checklist above (membership, storage, service account, GitHub secrets).
2. `node scripts/migrate-to-raqib.mjs --apply --files` (file bytes).
3. Deploy the website (Firebase Hosting/Vercel as before) and set the new env vars.
4. Sign in via raqib; confirm dashboard/documents render.
5. Publish the Android release: push `v1.1.0` (tag) or dispatch the workflow with
   version/channel. CI builds, signs, publishes GitHub + Raff.
6. `node scripts/verify-android-download.mjs https://duewise.aamsdn.space` —
   expects 302 → Raff artifact, correct bytes and matching SHA-256.
7. Revoke the legacy credentials when comfortable and archive `.env.legacy`.

## 6. Development notes

- `localhost` never receives `.aamsdn.space` cookies. For local UI work set
  `RAQIB_DEV_USER_UID`/`RAQIB_DEV_USER_EMAIL` in `.env` (development builds only) or
  exercise the signed-in flows on a deployed preview URL.
- The Android app's redirect must match raqib exactly; it defaults to the registered
  `https://duewise.aamsdn.space/mobile/callback` App Link
  (`/.well-known/assetlinks.json` carries the release certificate fingerprint).
- Legal text is rendered from raqib (`/v1/legal`); announcements come from
  `/v1/banners`. Both fail soft if raqib is briefly unreachable.
