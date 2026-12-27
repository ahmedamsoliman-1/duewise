import "server-only";

import { cert, getApps, initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";

function getPrivateKey() {
  return process.env.FIREBASE_PRIVATE_KEY?.replace(/\\n/g, "\n");
}

/**
 * One identity project (`aamsdn-space`) with per-app Firestore databases.
 * Duewise's app data lives in the `duewise` database; raqib's directory lives
 * in the default database under its own prefix and is never read here.
 *
 * `FIREBASE_DATABASE_ID` defaults to `duewise` so an accidental deploy cannot
 * point Duewise at the default database.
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
  const databaseId = (process.env.FIREBASE_DATABASE_ID ?? "duewise").trim() || "duewise";
  return databaseId === "(default)" ? getFirestore(getAdminApp()) : getFirestore(getAdminApp(), databaseId);
};

export const adminMessaging = () => getMessaging(getAdminApp());
