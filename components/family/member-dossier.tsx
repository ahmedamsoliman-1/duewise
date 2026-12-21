"use client";

import Link from "next/link";
import { useEffect, useMemo, useRef, useState } from "react";
import { AlertCircle, ArrowUpRight, Download, ExternalLink, FileText, FolderOpen, Milestone, ShieldCheck, UserRound, Users, X } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { apiFetch } from "@/lib/api/client";
import { SELF_FAMILY_MEMBER_LABEL } from "@/lib/family/self";
import { cn } from "@/lib/utils";
import type { DuewiseDocument, FamilyMember, LifeEvent } from "@/types";
import {
  documentExpiryState,
  expiryLabel,
  personKeyForRef,
  ROOT_PERSON_KEY,
  SELF_PERSON_KEY,
  UNASSIGNED_PERSON_KEY,
  type VaultNode
} from "./tree-model";

type Selection = {
  node: VaultNode;
};

type Props = {
  selection: Selection;
  members: FamilyMember[];
  documents: DuewiseDocument[];
  events: LifeEvent[];
  onClose: () => void;
  onManagePeople: () => void;
};

type SignedUrlResponse = { data: { url: string } };

const imageExtensions = new Set(["jpg", "jpeg", "png", "gif", "webp", "avif", "bmp", "svg"]);

function fileExtension(storagePath: string) {
  return storagePath.split("?")[0].split(".").pop()?.toLowerCase() ?? "";
}

function previewKind(storagePath: string): "pdf" | "image" | null {
  if (fileExtension(storagePath) === "pdf") return "pdf";
  return imageExtensions.has(fileExtension(storagePath)) ? "image" : null;
}

export function MemberDossier({ selection, members, documents, events, onClose, onManagePeople }: Props) {
  const { node } = selection;
  const personKey = node.personKey;
  const member = members.find((item) => item.id === personKey);
  const [openingPath, setOpeningPath] = useState("");
  const [downloadingPath, setDownloadingPath] = useState("");
  const [error, setError] = useState("");
  const [preview, setPreview] = useState<{ url: string; title: string; kind: "pdf" | "image" } | null>(null);
  const highlightedId = node.documentId ?? node.eventId;
  const highlightRef = useRef<HTMLLIElement>(null);

  const personDocs = useMemo(() => {
    const memberIds = new Set(members.map((item) => item.id));
    return documents
      .filter((doc) => personKey === ROOT_PERSON_KEY || personKeyForRef(doc.familyMemberId, memberIds) === personKey)
      .sort((a, b) => {
        const states = { expired: 0, expiring: 1, valid: 2, none: 3 } as const;
        return (
          states[documentExpiryState(a.expiryDate)] - states[documentExpiryState(b.expiryDate)] ||
          a.title.localeCompare(b.title)
        );
      });
  }, [documents, members, personKey]);

  const personEvents = useMemo(() => {
    const memberIds = new Set(members.map((item) => item.id));
    return events
      .filter((event) => personKey === ROOT_PERSON_KEY || personKeyForRef(event.familyMemberId, memberIds) === personKey)
      .sort((a, b) => b.date.localeCompare(a.date));
  }, [events, members, personKey]);

  useEffect(() => {
    highlightRef.current?.scrollIntoView({ block: "nearest", behavior: "smooth" });
  }, [highlightedId]);

  useEffect(() => {
    setPreview(null);
    setError("");
  }, [node.id]);

  const title =
    personKey === ROOT_PERSON_KEY
      ? "Family overview"
      : personKey === SELF_PERSON_KEY
        ? `${SELF_FAMILY_MEMBER_LABEL} (you)`
        : personKey === UNASSIGNED_PERSON_KEY
          ? "Unassigned documents"
          : member?.name ?? node.label;
  const subtitle =
    personKey === ROOT_PERSON_KEY
      ? "Every document and life event in the vault"
      : personKey === SELF_PERSON_KEY
        ? "Documents and events assigned to you"
        : personKey === UNASSIGNED_PERSON_KEY
          ? "Assign these to a family member so they appear under the right person"
          : member?.relationship || "Family member";

  async function openFile(doc: DuewiseDocument) {
    if (!doc.storagePath) return;
    setError("");
    setOpeningPath(doc.storagePath);
    try {
      const response = await apiFetch<SignedUrlResponse>("/api/storage/read-url", {
        method: "POST",
        body: JSON.stringify({ storagePath: doc.storagePath })
      });
      const kind = previewKind(doc.storagePath);
      if (kind) setPreview({ url: response.data.url, title: doc.title, kind });
      else window.open(response.data.url, "_blank", "noopener,noreferrer");
    } catch (nextError) {
      setError(nextError instanceof Error ? nextError.message : "Could not open file.");
    } finally {
      setOpeningPath("");
    }
  }

  async function downloadFile(doc: DuewiseDocument) {
    if (!doc.storagePath) return;
    setError("");
    setDownloadingPath(doc.storagePath);
    try {
      const response = await apiFetch<SignedUrlResponse>("/api/storage/download-url", {
        method: "POST",
        body: JSON.stringify({ storagePath: doc.storagePath })
      });
      const link = document.createElement("a");
      link.href = response.data.url;
      link.rel = "noopener noreferrer";
      link.download = doc.storagePath.split("/").pop() || "duewise-file";
      document.body.appendChild(link);
      link.click();
      link.remove();
    } catch (nextError) {
      setError(nextError instanceof Error ? nextError.message : "Could not download file.");
    } finally {
      setDownloadingPath("");
    }
  }

  const expiredCount = personDocs.filter((doc) => documentExpiryState(doc.expiryDate) === "expired").length;
  const expiringCount = personDocs.filter((doc) => documentExpiryState(doc.expiryDate) === "expiring").length;

  return (
    <>
      {preview && (
        <div className="fixed inset-0 z-50 grid place-items-center bg-black/70 p-3 backdrop-blur-sm sm:p-6" role="dialog" aria-modal="true" aria-label={preview.title}>
          <div className="flex h-full w-full max-w-4xl flex-col overflow-hidden rounded-2xl border border-line bg-surface shadow-pop">
            <header className="flex min-w-0 items-center justify-between gap-3 border-b border-line px-4 py-3">
              <div className="flex min-w-0 items-center gap-2">
                <FileText className="h-4 w-4 shrink-0 text-brand" />
                <h2 className="truncate font-semibold text-ink">{preview.title}</h2>
              </div>
              <button type="button" aria-label="Close preview" onClick={() => setPreview(null)} className="grid h-9 w-9 place-items-center rounded-lg text-ink/60 hover:bg-ink/[0.06]">
                <X className="h-5 w-5" />
              </button>
            </header>
            <div className="flex-1 overflow-auto bg-panel/40 p-4">
              {preview.kind === "pdf" ? (
                <iframe className="h-full w-full border-0" src={preview.url} title={preview.title} />
              ) : (
                // eslint-disable-next-line @next/next/no-img-element
                <img className="h-full w-full object-contain" src={preview.url} alt={preview.title} />
              )}
            </div>
          </div>
        </div>
      )}

      <div className="pointer-events-none fixed inset-0 z-40">
        <div className="pointer-events-auto absolute inset-0 animate-fade bg-black/50 backdrop-blur-sm sm:hidden" onClick={onClose} />
        <aside className="pointer-events-auto absolute inset-y-0 right-0 flex w-full max-w-md animate-rise flex-col border-l border-line bg-surface shadow-pop">
          <header className="flex items-start justify-between gap-3 border-b border-line p-5">
            <div className="flex min-w-0 items-start gap-3">
              <span className="grid h-11 w-11 shrink-0 place-items-center rounded-2xl bg-brand-soft text-brand">
                {personKey === ROOT_PERSON_KEY ? <Users className="h-5 w-5" /> : personKey === SELF_PERSON_KEY ? <UserRound className="h-5 w-5" /> : <FolderOpen className="h-5 w-5" />}
              </span>
              <div className="min-w-0">
                <h2 className="truncate font-display text-xl font-extrabold text-ink">{title}</h2>
                <p className="mt-0.5 text-sm text-muted">{subtitle}</p>
                {member?.dateOfBirth && <p className="mt-1 text-xs text-muted">Born {member.dateOfBirth}</p>}
              </div>
            </div>
            <button type="button" aria-label="Close dossier" onClick={onClose} className="grid h-9 w-9 shrink-0 place-items-center rounded-lg text-ink/60 hover:bg-ink/[0.06]">
              <X className="h-5 w-5" />
            </button>
          </header>

          <div className="flex flex-wrap gap-2 border-b border-line bg-panel/40 px-5 py-3">
            <Badge tone="neutral">{personDocs.length} documents</Badge>
            <Badge tone="neutral">{personEvents.length} life events</Badge>
            {expiredCount > 0 && <Badge tone="danger">{expiredCount} expired</Badge>}
            {expiringCount > 0 && <Badge tone="warning">{expiringCount} expiring soon</Badge>}
          </div>

          {error && (
            <p className="mx-5 mt-4 flex items-start gap-2 rounded-xl border border-red-500/25 bg-red-500/10 p-3 text-sm text-red-700 dark:text-red-300">
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" /> {error}
            </p>
          )}

          <div className="min-h-0 flex-1 space-y-6 overflow-y-auto p-5">
            <section>
              <h3 className="mb-3 flex items-center gap-2 text-sm font-bold uppercase tracking-wide text-muted">
                <FileText className="h-4 w-4 text-brand" /> Documents
              </h3>
              {personDocs.length === 0 ? (
                <p className="rounded-xl border border-dashed border-line bg-panel/40 p-4 text-sm text-muted">
                  No documents here yet. Add one in Documents and assign it to this person.
                </p>
              ) : (
                <ul className="space-y-2.5">
                  {personDocs.map((doc) => {
                    const state = documentExpiryState(doc.expiryDate);
                    const highlighted = node.documentId === doc.id;
                    return (
                      <li
                        key={doc.id}
                        ref={highlighted ? highlightRef : undefined}
                        className={cn("rounded-xl border border-line bg-panel/30 p-3.5 transition-colors", highlighted && "border-brand/60 bg-brand-soft/60")}
                      >
                        <div className="flex items-start justify-between gap-3">
                          <div className="min-w-0">
                            <p className="truncate font-semibold text-ink">{doc.title}</p>
                            <p className="mt-0.5 text-xs text-muted">
                              {[doc.type, doc.ownerName].filter(Boolean).join(" · ")}
                            </p>
                          </div>
                          <Badge tone={state === "expired" ? "danger" : state === "expiring" ? "warning" : "neutral"} className="shrink-0">
                            {state === "none" ? "No expiry" : expiryLabel(doc.expiryDate)}
                          </Badge>
                        </div>
                        {doc.storagePath ? (
                          <div className="mt-3 flex items-center gap-2">
                            <Button type="button" variant="secondary" size="sm" onClick={() => openFile(doc)} disabled={openingPath === doc.storagePath}>
                              <ExternalLink className="h-4 w-4" />
                              {openingPath === doc.storagePath ? "Opening…" : "Open"}
                            </Button>
                            <Button type="button" variant="ghost" size="sm" onClick={() => downloadFile(doc)} disabled={downloadingPath === doc.storagePath}>
                              <Download className="h-4 w-4" />
                              {downloadingPath === doc.storagePath ? "Preparing…" : "Download"}
                            </Button>
                          </div>
                        ) : (
                          <p className="mt-2 text-xs text-muted">Metadata only — attach the scan in Documents to open it here.</p>
                        )}
                      </li>
                    );
                  })}
                </ul>
              )}
            </section>

            <section>
              <h3 className="mb-3 flex items-center gap-2 text-sm font-bold uppercase tracking-wide text-muted">
                <Milestone className="h-4 w-4 text-violet-500" /> Life events
              </h3>
              {personEvents.length === 0 ? (
                <p className="rounded-xl border border-dashed border-line bg-panel/40 p-4 text-sm text-muted">No life events recorded for this person yet.</p>
              ) : (
                <ul className="space-y-2.5">
                  {personEvents.map((event) => {
                    const highlighted = node.eventId === event.id;
                    return (
                      <li
                        key={event.id}
                        className={cn("rounded-xl border border-line bg-panel/30 p-3.5", highlighted && "border-brand/60 bg-brand-soft/60")}
                      >
                        <div className="flex items-start justify-between gap-3">
                          <div className="min-w-0">
                            <p className="truncate font-semibold text-ink">{event.title}</p>
                            <p className="mt-0.5 text-xs text-muted">
                              {event.type} · {event.date}
                              {event.endDate ? ` → ${event.endDate}` : ""}
                            </p>
                          </div>
                          {event.importance !== "low" && <Badge tone={event.importance === "landmark" ? "brand" : "neutral"} className="shrink-0">{event.importance}</Badge>}
                        </div>
                        {event.privacy === "sensitive" && (
                          <p className="mt-2 flex items-center gap-1.5 text-xs text-muted">
                            <ShieldCheck className="h-3.5 w-3.5" /> Sensitive — only visible in your private vault
                          </p>
                        )}
                      </li>
                    );
                  })}
                </ul>
              )}
            </section>
          </div>

          <footer className="grid grid-cols-2 gap-2 border-t border-line bg-panel/40 p-4">
            <Link href="/documents" className="inline-flex h-10 items-center justify-center gap-2 rounded-xl border border-line bg-surface text-sm font-semibold text-ink hover:bg-panel">
              Documents <ArrowUpRight className="h-4 w-4" />
            </Link>
            <Link href="/life-events" className="inline-flex h-10 items-center justify-center gap-2 rounded-xl border border-line bg-surface text-sm font-semibold text-ink hover:bg-panel">
              Life events <ArrowUpRight className="h-4 w-4" />
            </Link>
            <button type="button" onClick={onManagePeople} className="col-span-2 h-10 rounded-xl text-sm font-semibold text-brand-strong hover:bg-brand-soft">
              {personKey === UNASSIGNED_PERSON_KEY ? "Review family members to assign documents" : "Manage family members"}
            </button>
          </footer>
        </aside>
      </div>
    </>
  );
}
