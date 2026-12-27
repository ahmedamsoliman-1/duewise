import Link from "next/link";
import { getLegal, type LegalKind } from "@/lib/raqib/content";
import { DuewiseLogo } from "@/components/ui/duewise-logo";

export const dynamic = "force-dynamic";

const kinds: { kind: LegalKind; title: string; blurb: string }[] = [
  { kind: "terms", title: "Terms of service", blurb: "The agreement that governs using Duewise and the platform services it runs on." },
  { kind: "privacy", title: "Privacy policy", blurb: "What Duewise and raqib store, and how your data is handled." },
  { kind: "about", title: "About", blurb: "Who operates raqib and the aamsdn.space products." }
];

export default async function LegalIndexPage() {
  const entries = await Promise.all(
    kinds.map(async (entry) => ({ ...entry, doc: await getLegal(entry.kind) }))
  );

  return (
    <main className="mx-auto min-h-screen w-full max-w-3xl px-5 py-10 sm:px-8">
      <div className="mb-8 flex items-center justify-between">
        <DuewiseLogo />
        <Link className="text-sm font-semibold text-brand-strong hover:underline" href="/dashboard">
          Back to Duewise
        </Link>
      </div>
      <h1 className="font-display text-3xl font-bold text-ink">Legal &amp; privacy</h1>
      <p className="mt-2 text-sm text-muted">
        Published centrally by raqib for every product on aamsdn.space. Duewise never keeps its own copy,
        so what you read here is always the version in force.
      </p>
      <div className="mt-8 grid gap-4">
        {entries.map((entry) => (
          <div key={entry.kind} className="rounded-2xl border border-line bg-panel/45 p-5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="font-semibold text-ink">{entry.title}</h2>
              {entry.doc && (
                <span className="rounded-full bg-brand-soft px-2.5 py-0.5 text-xs font-semibold text-brand-strong">
                  v{entry.doc.version}
                </span>
              )}
            </div>
            <p className="mt-1.5 text-sm leading-6 text-muted">{entry.blurb}</p>
            {entry.doc ? (
              <Link className="mt-3 inline-block text-sm font-semibold text-brand-strong hover:underline" href={`/legal/${entry.kind}`}>
                Read the document →
              </Link>
            ) : (
              <p className="mt-3 text-sm italic text-muted">Not published yet.</p>
            )}
          </div>
        ))}
      </div>
    </main>
  );
}
