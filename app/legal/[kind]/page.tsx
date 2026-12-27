import Link from "next/link";
import { notFound } from "next/navigation";
import ReactMarkdown from "react-markdown";
import { DuewiseLogo } from "@/components/ui/duewise-logo";
import { getLegal, type LegalKind } from "@/lib/raqib/content";

export const dynamic = "force-dynamic";

const allowed = ["terms", "privacy", "about"] as const;

export default async function LegalDocPage({ params }: { params: Promise<{ kind: string }> }) {
  const { kind } = await params;
  if (!allowed.includes(kind as LegalKind)) notFound();
  const doc = await getLegal(kind as LegalKind);

  return (
    <main className="mx-auto min-h-screen w-full max-w-3xl px-5 py-10 sm:px-8">
      <div className="mb-8 flex items-center justify-between">
        <DuewiseLogo />
        <Link className="text-sm font-semibold text-brand-strong hover:underline" href="/legal">
          All documents
        </Link>
      </div>

      {doc ? (
        <article className="animate-rise">
          <header className="rounded-2xl border border-line bg-panel/45 p-5">
            <h1 className="font-display text-3xl font-bold text-ink">{titleFor(kind)}</h1>
            <p className="mt-1.5 text-sm text-muted">
              Version {doc.version}
              {doc.publishedAt ? ` · published ${new Date(doc.publishedAt).toLocaleDateString()}` : ""}
              {doc.productId ? " · Duewise override" : " · platform default"}
            </p>
          </header>
          <div className="mt-6 text-[15px] leading-7 text-ink/85 [&_a]:text-brand-strong [&_a]:underline [&_blockquote]:border-l-2 [&_blockquote]:border-line [&_blockquote]:pl-4 [&_blockquote]:italic [&_code]:rounded [&_code]:bg-panel [&_code]:px-1 [&_h1]:mt-8 [&_h1]:text-2xl [&_h1]:font-bold [&_h1]:text-ink [&_h2]:mt-7 [&_h2]:text-xl [&_h2]:font-semibold [&_h2]:text-ink [&_h3]:mt-6 [&_h3]:font-semibold [&_h3]:text-ink [&_li]:mt-1 [&_ol]:mt-4 [&_ol]:list-decimal [&_ol]:pl-6 [&_p]:mt-4 [&_strong]:text-ink [&_ul]:mt-4 [&_ul]:list-disc [&_ul]:pl-6">
            <ReactMarkdown>{doc.body}</ReactMarkdown>
          </div>
        </article>
      ) : (
        <div className="animate-rise rounded-2xl border border-line bg-panel/45 p-6">
          <h1 className="font-display text-2xl font-bold text-ink">Not published yet</h1>
          <p className="mt-2 text-sm text-muted">
            There is no {titleFor(kind).toLowerCase()} published for Duewise right now. The raqib legal
            centre is the source of truth.
          </p>
          <Link className="mt-4 inline-block text-sm font-semibold text-brand-strong hover:underline" href="/legal">
            Back to legal documents
          </Link>
        </div>
      )}
    </main>
  );
}

function titleFor(kind: string): string {
  return kind === "terms" ? "Terms of service" : kind === "privacy" ? "Privacy policy" : "About";
}
