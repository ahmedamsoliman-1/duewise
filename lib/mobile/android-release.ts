import releaseMetadata from "./release.json";

type AndroidReleaseMetadata = {
  versionName: string;
  versionCode: number;
  fileName: string;
  objectKey: string;
  byteSize: number;
  sha256: string;
};

const metadata: AndroidReleaseMetadata = releaseMetadata;

/** Public metadata for the exact signed APK served by the website BFF. */
export const androidRelease = {
  ...metadata,
  localPath: `android/app/build/outputs/apk/release/duewise-${metadata.versionName}-release.apk`,
  downloadPath: "/api/app-download/android",
  contentType: "application/vnd.android.package-archive"
} as const;

/** An empty checksum and zero size deliberately mean that no release is ready. */
export function isAndroidReleaseFinalized(release: AndroidReleaseMetadata = androidRelease) {
  return Number.isSafeInteger(release.byteSize) && release.byteSize > 0 && /^[a-f0-9]{64}$/.test(release.sha256);
}
