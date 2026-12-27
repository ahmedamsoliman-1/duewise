"use client";

import { AlertTriangle, CheckCircle2, Info, Megaphone, Wrench, X } from "lucide-react";
import { useEffect, useState } from "react";
import type { RaqibBanner } from "@/lib/raqib/content";

const tones: Record<RaqibBanner["tone"], { className: string; icon: typeof Info }> = {
  info: { className: "border-sky-500/25 bg-sky-500/10 text-sky-800 dark:text-sky-200", icon: Info },
  success: { className: "border-emerald-500/25 bg-emerald-500/10 text-emerald-800 dark:text-emerald-200", icon: CheckCircle2 },
  warn: { className: "border-amber-500/30 bg-amber-500/10 text-amber-900 dark:text-amber-200", icon: AlertTriangle },
  critical: { className: "border-red-500/30 bg-red-500/10 text-red-700 dark:text-red-200", icon: AlertTriangle },
  maintenance: { className: "border-violet-500/25 bg-violet-500/10 text-violet-800 dark:text-violet-200", icon: Wrench }
};

function storageKey(id: string) {
  return `duewise:banner:${id}`;
}

/**
 * Announcements published in the raqib Admin Portal and targeted at Duewise.
 * Dismissal is cosmetic and local: the banner remains active centrally.
 */
export function RaqibBanners({ banners, className = "" }: { banners: RaqibBanner[]; className?: string }) {
  const [dismissed, setDismissed] = useState<Set<string>>(new Set());
  const [ready, setReady] = useState(false);

  useEffect(() => {
    const hidden = new Set<string>();
    for (const banner of banners) {
      if (window.localStorage.getItem(storageKey(banner.id)) === "1") hidden.add(banner.id);
    }
    setDismissed(hidden);
    setReady(true);
  }, [banners]);

  if (!banners.length) return null;

  function dismiss(id: string) {
    window.localStorage.setItem(storageKey(id), "1");
    setDismissed((current) => new Set(current).add(id));
  }

  const visible = banners.filter((banner) => !ready || !dismissed.has(banner.id));
  if (!visible.length) return null;

  return (
    <div className={`grid gap-2 ${className}`}>
      {visible.map((banner) => {
        const tone = tones[banner.tone] ?? tones.info;
        const Icon = banner.tone === "info" ? Megaphone : tone.icon;
        return (
          <div key={banner.id} className={`flex items-start gap-3 rounded-2xl border px-4 py-3 text-sm ${tone.className}`}>
            <Icon className="mt-0.5 h-4 w-4 shrink-0" />
            <div className="min-w-0 flex-1">
              <p className="font-semibold">{banner.title}</p>
              <p className="mt-0.5 leading-5 opacity-90">{banner.body}</p>
              {banner.linkUrl && (
                <a
                  href={banner.linkUrl}
                  target={banner.linkUrl.startsWith("http") ? "_blank" : undefined}
                  rel={banner.linkUrl.startsWith("http") ? "noreferrer noopener" : undefined}
                  className="mt-1.5 inline-block font-semibold underline underline-offset-2"
                >
                  {banner.linkLabel || "Learn more"}
                </a>
              )}
            </div>
            {banner.dismissible && (
              <button
                type="button"
                onClick={() => dismiss(banner.id)}
                aria-label="Dismiss announcement"
                className="grid h-7 w-7 shrink-0 place-items-center rounded-lg opacity-70 transition hover:opacity-100"
              >
                <X className="h-4 w-4" />
              </button>
            )}
          </div>
        );
      })}
    </div>
  );
}
