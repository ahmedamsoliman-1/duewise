import { Download, Smartphone } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardHeader } from "@/components/ui/card";
import { androidRelease, isAndroidReleaseFinalized } from "@/lib/mobile/android-release";

export function AndroidDownloadLink({ className = "" }: { className?: string }) {
  if (!isAndroidReleaseFinalized()) return null;

  return (
    <a
      href={androidRelease.downloadPath}
      download={androidRelease.fileName}
      className={`inline-flex h-11 items-center justify-center gap-2 rounded-xl border border-line bg-panel px-4 text-sm font-semibold text-ink transition hover:border-brand/40 hover:bg-brand-soft focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand/45 focus-visible:ring-offset-2 focus-visible:ring-offset-bg ${className}`}
    >
      <Download className="h-4 w-4 text-brand" />
      Download for Android
    </a>
  );
}

export function MobileAppCard() {
  const published = isAndroidReleaseFinalized();

  return (
    <Card>
      <CardHeader
        icon={<Smartphone className="h-5 w-5" />}
        title="Get the Android app"
        description="Take your Duewise workspace with you."
      />
      <div className="grid gap-4">
        <p className="rounded-xl bg-panel/60 p-4 text-sm leading-6 text-muted">Open the downloaded file to install. If Android asks you to confirm, tap Install anyway.</p>
        {published ? (
          <a
            href={androidRelease.downloadPath}
            download={androidRelease.fileName}
            className="inline-flex h-11 w-fit items-center justify-center gap-2 rounded-xl bg-brand-gradient px-4 text-sm font-semibold text-white shadow-glow transition hover:brightness-105 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand/45 focus-visible:ring-offset-2 focus-visible:ring-offset-bg"
          >
            <Download className="h-4 w-4" />
            Download for Android
          </a>
        ) : (
          <Button disabled className="w-fit" title="The Android app is not available yet.">
            <Download className="h-4 w-4" />
            Android app coming soon
          </Button>
        )}
      </div>
    </Card>
  );
}
