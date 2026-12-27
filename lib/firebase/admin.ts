import "server-only";

import { cert, getApps, initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";

function getPrivateKey() {
  return process.env.FIREBASE_PRIVATE_KEY?.replace(/\\n/g, "\n");
}

/**
 * One identity project (`aamsdn-space`). Duewise's app data lives in the
 * `(default)` Firestore database under the `users/` tree; raqib's directory
 * shares that database but keeps to its `raqib_*` collections, so the two never
 * overlap. A dedicated `duewise` database cannot be created until the project
 * has billing (Firestore answers `databases.create` with 403 billing required),
 * which is why the default database is the target.
 *
 * `FIREBASE_DATABASE_ID` therefore defaults to `(default)`; pointing it at a
 * database that does not exist makes every read fail with `5 NOT_FOUND`.
 */
export function getAdminApp() {
  if (getApps().length) return getApps()[0];

  const projectId = process.env.FIREBASE_PROJECT_ID ?? process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID;
  const clientEmail = process.env.FIREBASE_CLIENT_EMAIL;
  const privateKey = getPrivateKey();

  if (!projectId || !clientEmail || !privateKey) {
    throw new Error("Missing Firebase Admin environment variables.");
  }

  return initializeApp({
    credential: cert({ projectId, clientEmail, privateKey }),
    projectId
  });
}

export const adminAuth = () => getAuth(getAdminApp());

export const adminDb = () => {
  const databaseId = (process.env.FIREBASE_DATABASE_ID ?? "").trim();
  if (!databaseId || databaseId === "(default)") return getFirestore(getAdminApp());
  return getFirestore(getAdminApp(), databaseId);
};

export const adminMessaging = () => getMessaging(getAdminApp());
