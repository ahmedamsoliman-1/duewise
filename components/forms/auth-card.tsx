import { CalendarClock, FileText, ShieldCheck, Sparkles } from "lucide-react";
import Link from "next/link";
import { AndroidDownloadLink } from "@/components/cards/mobile-app-card";
import { DuewiseLogo } from "@/components/ui/duewise-logo";
import { RaqibBanners } from "@/components/layout/raqib-banners";
import type { RaqibBanner } from "@/lib/raqib/content";

const highlights = [
  { icon: CalendarClock, title: "Never miss a due date", body: "Renewals, bills, and appointments surfaced before they bite." },
  { icon: FileText, title: "Every document, in reach", body: "Passports, warranties, and policies organized and searchable." },
  { icon: ShieldCheck, title: "One account, every app", body: "Duewise uses raqib for sign-in, MFA, and devices across aamsdn.space." }
];

export function AuthCard({
  mode,
  loginHref,
  signupHref,
  banners = [],
  legal,
}: {
  mode: "login" | "signup";
  loginHref: string;
  signupHref: string;
  banners?: RaqibBanner[];
  legal: { terms: string; privacy: string; about: string };
}) {
  const signup = mode === "signup";

  return (
    <main className="grid min-h-screen lg:grid-cols-[1.05fr_1fr]">
      <section className="relative hidden overflow-hidden bg-onyx lg:flex lg:flex-col lg:justify-between lg:p-12">
        <div className="brand-aurora pointer-events-none absolute inset-0 opacity-90" />
        <div className="relative">
          <DuewiseLogo className="[&_span.text-ink]:text-white [&_span.text-muted]:text-white/60" />
        </div>
        <div className="relative max-w-md">
          <h1 className="font-display text-4xl font-extrabold leading-tight text-white">
            Stay ahead of everything that&apos;s <span className="text-brand">due</span>.
          </h1>
          <p className="mt-4 text-base text-white/70">
            Deadlines, documents, subscriptions, inventory, and family admin — one calm, confident command center.
          </p>
          <div className="mt-9 grid gap-4">
            {highlights.map((item) => {
              const Icon = item.icon;
              return (
                <div key={item.title} className="flex items-start gap-3">
                  <span className="grid h-10 w-10 shrink-0 place-items-center rounded-xl bg-white/10 text-brand ring-1 ring-white/10">
                    <Icon className="h-5 w-5" />
                  </span>
                  <div>
                    <p className="font-semibold text-white">{item.title}</p>
                    <p className="text-sm text-white/60">{item.body}</p>
                  </div>
                </div>
              );
            })}
          </div>
        </div>
        <p className="relative text-xs text-white/40">Personal life admin, handled early.</p>
      </section>

      <section className="flex items-center justify-center bg-bg px-5 py-10">
        <div className="w-full max-w-md">
          <div className="mb-8 lg:hidden">
            <DuewiseLogo />
          </div>

          <div className="animate-rise">
            <RaqibBanners banners={banners} className="mb-5" />
            <span className="mb-4 inline-flex items-center gap-1.5 rounded-full bg-brand-soft px-3 py-1 text-xs font-semibold text-brand-strong">
              <Sparkles className="h-3.5 w-3.5" />
              {signup ? "Create your workspace" : "Welcome back"}
            </span>
            <h2 className="font-display text-3xl font-bold text-ink">
              {signup ? "Get set up in a minute" : "Sign in to Duewise"}
            </h2>
            <p className="mt-1.5 text-sm text-muted">
              {signup
                ? "Your account is created and protected by raqib."
                : "Pick up right where you left off. Raqib handles password, Google and MFA."}
            </p>

            <div className="mt-7 grid gap-3">
              <a
                href={signup ? signupHref : loginHref}
                className="inline-flex h-12 items-center justify-center gap-2 rounded-xl bg-brand-gradient px-6 text-base font-semibold text-white shadow-glow transition hover:brightness-105"
              >
                {signup ? "Continue to raqib sign-up" : "Continue with raqib"}
              </a>
              <a
                href={signup ? loginHref : signupHref}
                className="text-center text-sm font-semibold text-brand-strong hover:underline"
              >
                {signup ? "Already have an account? Sign in" : "New to Duewise? Create an account"}
              </a>
            </div>

            <p className="mt-4 text-center text-xs leading-5 text-muted">
              You will sign in on <span className="font-medium text-ink">auth.aamsdn.space</span>. Duewise never
              sees or stores your password.
            </p>

            <div className="mt-7 rounded-2xl border border-line bg-panel/45 p-4 text-center">
              <p className="mb-3 text-sm font-semibold text-ink">Take Duewise with you</p>
              <AndroidDownloadLink className="w-full" />
              <p className="mt-2.5 text-xs leading-5 text-muted">
                Open the downloaded file to install. If Android asks you to confirm, tap Install anyway.
              </p>
            </div>

            <p className="mt-7 text-center text-xs text-muted">
              Trouble signing in?{" "}
              <Link className="font-semibold text-brand-strong hover:underline" href="https://auth.aamsdn.space/forgot-password">
                Reset your raqib password
              </Link>
            </p>

            <nav className="mt-5 flex flex-wrap items-center justify-center gap-x-4 gap-y-1 text-xs text-muted">
              <a className="hover:text-ink hover:underline" href={legal.terms}>Terms</a>
              <a className="hover:text-ink hover:underline" href={legal.privacy}>Privacy</a>
              <a className="hover:text-ink hover:underline" href={legal.about}>About</a>
            </nav>
          </div>
        </div>
      </section>
    </main>
  );
}
