import { Download, Smartphone } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardHeader } from "@/components/ui/card";
import { androidRelease, isAndroidReleaseFinalized } from "@/lib/mobile/android-release";

export function MobileAppCard() {
  const published = isAndroidReleaseFinalized();

  return (
    <Card>
      <CardHeader
        icon={<Smartphone className="h-5 w-5" />}
        title="Get the Android app"
        description="Take your Duewise workspace with you."
        action={<Badge tone={published ? "brand" : "warning"}>{published ? `v${androidRelease.versionName}` : "Release pending"}</Badge>}
      />
      <div className="grid gap-4">
        <div className="rounded-xl bg-panel/60 p-4 text-sm">
          <p className="font-semibold text-ink">
            Duewise {androidRelease.versionName} <span className="font-normal text-muted">(build {androidRelease.versionCode})</span>
          </p>
          <p className="mt-1 text-muted">Native Android APK, distributed directly by Duewise rather than through Google Play.</p>
        </div>
        {published ? (
          <a
            href={androidRelease.downloadPath}
            download={androidRelease.fileName}
            className="inline-flex h-11 w-fit items-center justify-center gap-2 rounded-xl bg-brand-gradient px-4 text-sm font-semibold text-white shadow-glow transition hover:brightness-105 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand/45 focus-visible:ring-offset-2 focus-visible:ring-offset-bg"
          >
            <Download className="h-4 w-4" />
            Download Android APK
          </a>
        ) : (
          <Button disabled className="w-fit" title="The release metadata and APK still need to be finalized.">
            <Download className="h-4 w-4" />
            APK release pending
          </Button>
        )}
        <div className="text-xs leading-5 text-muted">
          <p className="font-medium text-ink">Installing a direct APK</p>
          <ol className="mt-1 list-decimal space-y-1 pl-4">
            <li>Download the APK on your Android phone using your trusted browser.</li>
            <li>If Android asks, allow that browser to install unknown apps, then open the downloaded APK.</li>
            <li>After installation, turn the browser&apos;s install-unknown-apps permission off again.</li>
          </ol>
        </div>
      </div>
    </Card>
  );
}
