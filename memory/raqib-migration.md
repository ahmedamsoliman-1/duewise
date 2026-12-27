---
title: Duewise raqib migration
tags: [project, duewise, raqib, raff, migration]
updated: 2026-12-27
---

# Duewise raqib migration

- 2026-12-27: Owner asked to migrate Duewise auth + storage to raqib and APK publishing to Raff via GH Actions (pattern: hme.wifi/raff). Decisions (owner-confirmed): owner provisions raqib in Admin UI; migrate the one real account (ahmed.halfa.gd@gmail.com, old uid `vfOb…` → raqib `TJTK…`); full raqib PKCE on Android now; keep `/api/app-download/android` as a stable redirect to Raff; integrate raqib legal (terms/privacy/about) and Admin Portal banners.
- 2026-12-27: Web auth now resolves raqib `/v1/session` (only the two raqib cookies are forwarded, 30 s cache) and native bearer via `/v3/user` with `duewise-web` caller; app-level TOTP MFA removed (raqib owns MFA); admin console retired in favour of `admin.aamsdn.space/products/duewise`; Firestore now uses `aamsdn-space` database `duewise` (`FIREBASE_DATABASE_ID=duewise`); files go through raqib central storage (`products/duewise/users/…`, browser PUT + `/api/storage/complete`).
- 2026-12-27: Android replaced Firebase Auth with raqib PKCE (Custom Tabs, App Link `https://duewise.aamsdn.space/mobile/callback`, encrypted token store, refresh in the interceptor); MFA screens removed; gradle wrapper added; R8 needs `-dontwarn com.google.errorprone.annotations.**` for Tink. `:app:testDebugUnitTest` and unsigned `assembleRelease` pass.
- 2026-12-27: Release stream is `.github/workflows/android-release.yml` (tag `v*`/dispatch) → GitHub release + Raff `duewise` product via `scripts/publish-mobile.mjs`; website download route 302→Raff and `scripts/verify-android-download.mjs` verifies the chain. Old `lib/mobile/release.json`/publish runner deleted.
- 2026-12-27: Data migrated with `scripts/migrate-to-raqib.mjs --apply` (36 docs/3 tasks/4 subs/2 inventory/10 family/5 events/11 stream, gs:// refs rewritten to `raqib:…`, MFA secrets dropped). Legacy credentials kept in git-ignored `.env.legacy`. **Files (59 objects, ~84 MiB) still to copy** once the storage config/grant exist: `node scripts/migrate-to-raqib.mjs --apply --files`.
- 2026-12-27: Owner provisioned in raqib: product `duewise` (live, invite mode, owner `TJTK…`) and apps `duewise-android` (redirect `/mobile/callback`), `duewise-web`, `duewise-storage` (secrets already in duewise `.env`). **Still pending in Admin:** owner membership (0 memberships → app shows "no access yet"), storage config + `duewise-storage` grant (prefix `users/`), a dedicated `aamsdn-space` service account for duewise, web app registration for FCM (sender id/app id/VAPID), GitHub secrets for the release workflow.
- 2026-12-27: Legal is rendered locally at `/legal/terms|privacy|about` from raqib `/v1/legal` (terms 2026.12 published; privacy not yet); banners from `/v1/banners` render in the shell and on the sign-in card (a "Release test · all products" banner is currently live).
