"use client";

import { CheckCircle2, Download, ExternalLink, LogOut, Mail, ShieldCheck } from "lucide-react";
import { useMemo, useState } from "react";
import { MobileAppCard } from "@/components/cards/mobile-app-card";
import { useAuth } from "@/components/layout/auth-provider";
import { Button } from "@/components/ui/button";
import { Card, CardHeader } from "@/components/ui/card";
import { apiFetch } from "@/lib/api/client";
import { accountUrl, localLegalHref } from "@/lib/raqib/public";
import { reportUnexpectedError } from "@/lib/observability/report";

type Message = { type: "success" | "error"; text: string };

export function ProfileClient() {
  const { user } = useAuth();
  const [message, setMessage] = useState<Message | null>(null);
  const [busy, setBusy] = useState("");

  const initials = useMemo(() => {
    const source = user?.displayName?.trim() || user?.email?.split("@")[0] || "D";
    const parts = source.split(/[\s._-]+/).filter(Boolean);
    return ((parts[0]?.[0] ?? "D") + (parts[1]?.[0] ?? "")).toUpperCase();
  }, [user]);

  async function exportJson() {
    setBusy("export");
    setMessage(null);
    try {
      const data = await apiFetch<Record<string, unknown>>("/api/export");
      const blob = new Blob([JSON.stringify(data, null, 2)], { type: "application/json" });
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = "duewise-export.json";
      link.click();
      URL.revokeObjectURL(url);
      setMessage({ type: "success", text: "Export downloaded." });
    } catch (error) {
      reportUnexpectedError("profile-export", error);
      setMessage({ type: "error", text: "We couldn't build your export. Try again." });
    } finally {
      setBusy("");
    }
  }

  function signOutDuewise() {
    window.location.assign("/api/auth/logout");
  }

  return (
    <div className="mx-auto grid max-w-6xl gap-6 overflow-hidden">
      <header className="relative overflow-hidden rounded-3xl border border-white/5 bg-onyx p-6 text-white sm:p-8">
        <div className="brand-aurora pointer-events-none absolute inset-0 opacity-90" />
        <div className="relative flex flex-col gap-5">
          <span className="inline-flex w-fit items-center gap-1.5 rounded-full bg-white/10 px-3 py-1 text-xs font-semibold text-brand ring-1 ring-white/10">
            Your profile
          </span>
          <div className="flex flex-col gap-4 sm:flex-row sm:items-center">
            {user?.photoURL ? (
              // eslint-disable-next-line @next/next/no-img-element
              <img src={user.photoURL} alt="" className="h-16 w-16 rounded-2xl object-cover ring-2 ring-white/15" />
            ) : (
              <span className="grid h-16 w-16 shrink-0 place-items-center rounded-2xl bg-brand-gradient text-xl font-bold text-white ring-2 ring-white/15">
                {initials}
              </span>
            )}
            <div className="min-w-0">
              <p className="font-display text-2xl font-extrabold tracking-tight">{user?.displayName || "Your account"}</p>
              <p className="flex min-w-0 items-center gap-1.5 text-sm text-white/70">
                <Mail className="h-3.5 w-3.5 shrink-0" />
                <span className="min-w-0 truncate">{user?.email}</span>
              </p>
              <div className="mt-2.5 flex flex-wrap items-center gap-2">
                <span className="inline-flex items-center gap-1 rounded-full bg-white/10 px-2.5 py-0.5 text-xs font-semibold text-white ring-1 ring-white/10">
                  <ShieldCheck className="h-3 w-3" />
                  raqib account
                </span>
                {user?.role && <span className="text-xs text-white/45">Duewise role: {user.role}</span>}
              </div>
            </div>
          </div>
        </div>
      </header>

      {message && (
        <div
          className={`flex items-start gap-2.5 rounded-2xl border px-4 py-3 text-sm font-medium ${
            message.type === "success"
              ? "border-emerald-500/25 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300"
              : "border-red-500/25 bg-red-500/10 text-red-600 dark:text-red-300"
          }`}
        >
          <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" />
          {message.text}
        </div>
      )}

      <div className="grid min-w-0 gap-6 xl:grid-cols-2">
        <Card>
          <CardHeader
            icon={<ShieldCheck className="h-5 w-5" />}
            title="Account & security"
            description="Your raqib account owns your name, password, MFA, and devices."
          />
          <p className="text-sm leading-6 text-muted">
            Change your password, set up an authenticator app, review signed-in devices, or sign out
            everywhere from the central raqib account page. Duewise never stores those credentials.
          </p>
          <div className="mt-4 flex flex-wrap gap-2">
            <a
              href={accountUrl()}
              className="inline-flex h-10 items-center gap-2 rounded-xl border border-line bg-surface px-4 text-sm font-semibold text-ink transition hover:border-brand/40"
            >
              <ExternalLink className="h-4 w-4" />
              Open raqib account
            </a>
          </div>
        </Card>

        <Card>
          <CardHeader icon={<ShieldCheck className="h-5 w-5" />} title="Legal & privacy" description="Published centrally by raqib." />
          <p className="text-sm leading-6 text-muted">
            Duewise links to the platform terms and privacy policy rather than keeping a stale copy. The
            published version you accepted is recorded by raqib.
          </p>
          <div className="mt-4 flex flex-wrap gap-2">
            <a className="inline-flex h-9 items-center gap-1.5 rounded-xl border border-line bg-surface px-3 text-sm font-semibold text-ink hover:border-brand/40" href={localLegalHref("terms")}>
              Terms <ExternalLink className="h-3.5 w-3.5" />
            </a>
            <a className="inline-flex h-9 items-center gap-1.5 rounded-xl border border-line bg-surface px-3 text-sm font-semibold text-ink hover:border-brand/40" href={localLegalHref("privacy")}>
              Privacy <ExternalLink className="h-3.5 w-3.5" />
            </a>
            <a className="inline-flex h-9 items-center gap-1.5 rounded-xl border border-line bg-surface px-3 text-sm font-semibold text-ink hover:border-brand/40" href={localLegalHref("about")}>
              About <ExternalLink className="h-3.5 w-3.5" />
            </a>
          </div>
        </Card>

        <Card>
          <CardHeader icon={<Download className="h-5 w-5" />} title="Your data" description="Take a copy whenever you want." />
          <p className="text-sm text-muted">Download a JSON snapshot of everything Duewise stores for you.</p>
          <div className="mt-4 flex flex-wrap gap-2">
            <Button variant="secondary" onClick={exportJson} disabled={busy === "export"}>
              <Download className="h-4 w-4" />
              {busy === "export" ? "Exporting…" : "Export JSON"}
            </Button>
            <Button variant="ghost" onClick={signOutDuewise}>
              <LogOut className="h-4 w-4" />
              Sign out
            </Button>
          </div>
        </Card>

        <MobileAppCard />
      </div>
    </div>
  );
}
