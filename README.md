# Duewise

Duewise is a single Next.js Backend-for-Frontend app for personal life admin and life history: deadlines, documents, subscriptions, inventory, family members, life events, dashboard aggregation, and timeline aggregation.

## Family vault

`/family` is the Family Vault: one hub for documents and life events belonging to you and your family members. Its interactive D3 tree (pan/zoom, collapsible branches, expiry colours) joins `documents` and `lifeEvents` to `familyMembers` client-side through the existing `familyMemberId` field, so no extra schema is required. `__self__` documents appear under “Me”; missing or deleted-member references remain reachable under “Unassigned”. Clicking a person or item opens a dossier with document previews and private-file downloads through the existing signed-URL routes. Documents expiring within 60 days are highlighted amber and expired ones red.

The reusable tree join/expiry logic is covered with:

```bash
npm run test:family-vault
```

## Stack

- Next.js App Router and TypeScript
- Tailwind CSS
- **raqib** for identity: SSO cookies on the web, OAuth PKCE + bearer tokens on Android
- Firebase Admin SDK (Firestore `duewise` database + Cloud Messaging) in route handlers
- **raqib central storage** for files (signed URLs; no per-app bucket)
- **Raff** as the APK shelf, published by GitHub Actions
- Zod, React Hook Form, Lucide icons

## Local Setup

1. Install dependencies:

   ```bash
   npm install
   ```

2. Copy `.env.example` to `.env.local` and fill in Firebase client and Admin credentials.

   For uploads, set `GCP_STORAGE_BUCKET` to the Google Cloud Storage bucket Duewise should use. If it is not set, the app falls back to `FIREBASE_STORAGE_BUCKET`. The Firebase Admin service account must have permission to create objects in that bucket.

   Keep public access prevention enabled on the bucket. Duewise stores files privately and uploads through short-lived signed URLs created by the BFF.

   Browser uploads also need bucket CORS for local development. Copy `gcs-cors.local.json.example` to your own local file, keep `http://localhost:3000` in the origin list, and apply it:

   ```bash
   gcloud storage buckets update gs://YOUR_BUCKET_NAME --cors-file=gcs-cors.local.json
   ```

   To confirm it was applied:

   ```bash
   gcloud storage buckets describe gs://YOUR_BUCKET_NAME --format="default(cors_config)"
   ```

3. Identity, storage and shelf values come from raqib/Raff; see
   [docs/raqib-migration.md](docs/raqib-migration.md) for the one-time checklist.

4. Run the app:

   ```bash
   npm run dev
   ```

5. Open `http://localhost:3000`.

## Free Notifications

Duewise uses Firebase Cloud Messaging for free browser push notifications. Users enable push from Settings, which stores a browser FCM token under their user document in Firestore.

Set these environment variables:

```bash
NEXT_PUBLIC_FIREBASE_VAPID_KEY=your_web_push_certificate_key
CRON_SECRET=long_random_shared_secret
```

Get `NEXT_PUBLIC_FIREBASE_VAPID_KEY` from Firebase Console:

```text
Project settings -> Cloud Messaging -> Web Push certificates
```

For free scheduled delivery, create a cron-job.org job that calls:

```text
https://YOUR_DOMAIN/api/cron/notifications?secret=YOUR_CRON_SECRET
```

Run it once per day. If you prefer headers in cron-job.org, use:

```text
Authorization: Bearer YOUR_CRON_SECRET
```

or:

```text
X-Cron-Secret: YOUR_CRON_SECRET
```

The endpoint also accepts `POST` JSON:

```json
{ "secret": "YOUR_CRON_SECRET" }
```

The endpoint sends at most one attention digest push per user per day and records delivery under `notificationDeliveries` to avoid duplicates.

## Android companion

The native Android app (`com.duewise.app`) signs in with raqib (OAuth PKCE in Custom
Tabs) and is distributed through **Raff**. GitHub Actions builds and signs the APK on a
`v*` tag (or a manual dispatch), publishes a GitHub release and uploads the artifact to
the `duewise` product on the shelf. The website keeps a stable URL,
`GET /api/app-download/android`, which resolves the latest stable Raff release and
redirects to it.

```bash
git tag v1.1.0 && git push --tags          # release
node scripts/verify-android-download.mjs https://duewise.aamsdn.space
node --test scripts/mobile-contracts.test.mjs
```

Manual publishing (any machine with a Raff publish token):

```bash
RAFF_PUBLISH_TOKEN=… node scripts/publish-mobile.mjs   --file duewise-1.1.0-release.apk --version 1.1.0 --channel stable
```

See [docs/android-companion.md](docs/android-companion.md) for build and signing details
and [docs/raqib-migration.md](docs/raqib-migration.md) for the migration checklist.

## Firebase Data Model

All application data is scoped under:

```text
users/{userId}
users/{userId}/tasks/{taskId}
users/{userId}/documents/{documentId}
users/{userId}/subscriptions/{subscriptionId}
users/{userId}/inventory/{itemId}
users/{userId}/familyMembers/{memberId}
users/{userId}/lifeEvents/{eventId}
```

Storage paths:

```text
users/{userId}/documents/{documentId}/{fileName}
users/{userId}/inventory/{itemId}/{fileName}
```

Uploaded file metadata stores a private `gs://bucket/users/{userId}/...` reference plus the object path. The bucket does not need to be public.

## BFF Routes

The app uses one codebase for frontend pages and server-side BFF routes:

- `/api/tasks`
- `/api/documents`
- `/api/documents/upload-url`
- `/api/subscriptions`
- `/api/inventory`
- `/api/inventory/upload-url`
- `/api/notifications/preferences`
- `/api/notifications/register-token`
- `/api/cron/notifications`
- `/api/family`
- `/api/life-events`
- `/api/dashboard`
- `/api/timeline`
- `/api/export`
- `/api/app-download/android` (public redirect to the latest Raff release, including HEAD)
- `/api/auth/logout` (hands off to raqib's logout)
- `/legal`, `/legal/terms|privacy|about` (rendered from raqib's published documents)

Authenticated browser requests carry raqib's SSO cookie; native requests carry a raqib
OAuth access token checked against `/v3/user`. Route handlers resolve membership through
raqib and only operate inside `users/{uid}`; the Android download redirect is the
intentional public exception.

## Deploy

Deploy the Next.js server (Firebase Hosting frameworks backend or Vercel, as before) and
set the environment from `.env.example`. Firestore security rules live in
`firestore.rules`; storage is owned by raqib, so there is no app-managed bucket any
more.

## Notes

- Firebase Admin secrets must stay server-side in `.env.local` or your deployment secret manager.
- The MVP stores reminder dates and surfaces them through dashboard/timeline aggregation.
- Scheduled push notifications can be added later with Cloud Functions and Firebase Cloud Messaging.
