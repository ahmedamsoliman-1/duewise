# Android companion and release channel

## Identity: raqib

The app (`com.duewise.app`) is a **public OAuth client** of raqib:

- client id `duewise-android` (kind *browser*; no secret in the APK)
- redirect `https://duewise.aamsdn.space/mobile/callback` (verified Android App Link;
  `duewise://auth/callback` is compiled in as an optional fallback)
- authorization code + PKCE (S256), scope `openid profile email offline_access`
- tokens live in EncryptedSharedPreferences; refresh happens inside the OkHttp
  interceptor, rotation is expected and a revoked family signs the app out
- the Duewise BFF validates the access token with `GET /v3/user` using the
  confidential `duewise-web` caller, so membership and revocation are always current

Sign-in opens the system browser (Custom Tabs) at raqib; the webview is never used.
Password, Google, MFA, invitations and email verification all happen on raqib's pages.

## Release channel: Raff

GitHub Actions (`.github/workflows/android-release.yml`) is the only publisher:

| Trigger | Version | Channel |
|---|---|---|
| tag `v<version>` | the tag | `stable` |
| manual dispatch | input or `build.gradle.kts` | chosen |

The workflow runs `:app:testDebugUnitTest`, builds `assembleRelease` with the decoded
keystore (versionCode = run number + 1000), verifies the signature and versionCode
floor, then:

1. creates/updates the GitHub release `v<version>` with `Duewise-<version>-universal.apk`
   and its `.sha256`,
2. publishes the artifact to the `duewise` product on Raff
   (`scripts/publish-mobile.mjs`),
3. prints a step summary with both links.

`GET /api/app-download/android` (website) resolves the latest stable Raff release and
`302`-redirects to it; it answers `HEAD` too and carries `X-Duewise-App-Version` /
`X-Duewise-App-Sha256`.

## Required GitHub secrets

`RAFF_PUBLISH_TOKEN`, `DUEWISE_ANDROID_KEYSTORE_BASE64`, `DUEWISE_STORE_PASSWORD`,
`DUEWISE_KEY_ALIAS`, `DUEWISE_KEY_PASSWORD`.

Keep the keystore and its passwords in the approved password manager; a lost key breaks
trusted updates (the certificate is registered with raqib's App Link verification and
shows up in `/.well-known/assetlinks.json`).

## Local builds

```bash
cd android
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

`android/local.properties` (git-ignored) configures the SDK, the API base URL and the
raqib client values:

```
duewise.api.base.url=https://duewise.aamsdn.space
duewise.raqib.auth.url=https://auth.aamsdn.space
duewise.raqib.client.id=duewise-android
duewise.raqib.redirect.uri=https://duewise.aamsdn.space/mobile/callback
```

Verify a published release end-to-end:

```bash
node scripts/verify-android-download.mjs https://duewise.aamsdn.space
```

It follows the redirect chain, checks the announced version and SHA-256 and compares the
bytes with a matching local signed APK when present.
