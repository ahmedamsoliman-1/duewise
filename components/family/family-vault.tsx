"use client";

import Link from "next/link";
import { useCallback, useEffect, useMemo, useState } from "react";
import { FilePlus2, GitFork, Milestone, RefreshCw, Users } from "lucide-react";
import { Badge, Skeleton } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { apiFetch } from "@/lib/api/client";
import { cn } from "@/lib/utils";
import type { DuewiseDocument, FamilyMember, LifeEvent } from "@/types";
import { FamilyPeople } from "./family-people";
import { FamilyVaultTree } from "./family-vault-tree";
import { MemberDossier } from "./member-dossier";
import { buildVaultTree, documentExpiryState, UNASSIGNED_PERSON_KEY, type VaultNode } from "./tree-model";

const VIEW_KEY = "duewise.family.view";
type View = "tree" | "people";
type ListResponse<T> = { data: T[] };

export function FamilyVault() {
  const [view, setViewState] = useState<View>("tree");
  const [members, setMembers] = useState<FamilyMember[]>([]);
  const [documents, setDocuments] = useState<DuewiseDocument[]>([]);
  const [events, setEvents] = useState<LifeEvent[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState("");
  const [selection, setSelection] = useState<VaultNode | null>(null);

  useEffect(() => {
    const saved = window.localStorage.getItem(VIEW_KEY);
    if (saved === "tree" || saved === "people") setViewState(saved);
  }, []);

  const load = useCallback(async () => {
    setError("");
    try {
      const [family, docs, lifeEvents] = await Promise.all([
        apiFetch<ListResponse<FamilyMember>>("/api/family"),
        apiFetch<ListResponse<DuewiseDocument>>("/api/documents"),
        apiFetch<ListResponse<LifeEvent>>("/api/life-events")
      ]);
      setMembers(family.data ?? []);
      setDocuments(docs.data ?? []);
      setEvents(lifeEvents.data ?? []);
    } catch (nextError) {
      setError(nextError instanceof Error ? nextError.message : "Could not load the family vault.");
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const root = useMemo(() => buildVaultTree(members, documents, events), [members, documents, events]);
  const stats = useMemo(() => {
    let attention = 0;
    let unassigned = 0;
    const memberIds = new Set(members.map((member) => member.id));
    for (const doc of documents) {
      const state = documentExpiryState(doc.expiryDate);
      if (state === "expired" || state === "expiring") attention += 1;
      if (!doc.familyMemberId || !(doc.familyMemberId === "__self__" || memberIds.has(doc.familyMemberId))) unassigned += 1;
    }
    return { people: members.length, documents: documents.length, attention, events: events.length, unassigned };
  }, [documents, members, events]);

  function setView(next: "tree" | "people") {
    setViewState(next);
    window.localStorage.setItem(VIEW_KEY, next);
    setSelection(null);
  }

  function openUnassigned() {
    const stack: VaultNode[] = [root];
    while (stack.length) {
      const node = stack.shift()!;
      if (node.id === `person:${UNASSIGNED_PERSON_KEY}`) {
        setSelection(node);
        return;
      }
      stack.push(...(node.children ?? []));
    }
  }

  return (
    <div className="space-y-6">
      <header className="flex min-w-0 flex-col gap-4 xl:flex-row xl:items-end xl:justify-between">
        <div className="min-w-0">
          <p className="text-xs font-semibold uppercase tracking-[0.18em] text-brand-strong">Family vault</p>
          <h1 className="mt-1 font-display text-3xl font-extrabold tracking-tight text-ink">Your family, every document in one place</h1>
          <p className="mt-2 max-w-2xl text-sm text-muted sm:text-base">
            Retain documents for you and your family, see what expires soon, and walk the tree from a person to their files and life
            events.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Link href="/documents" className="inline-flex h-10 items-center gap-2 rounded-xl border border-line bg-surface px-3 text-sm font-semibold text-ink hover:bg-panel">
            <FilePlus2 className="h-4 w-4 text-brand" /> Add document
          </Link>
          <Button type="button" variant="secondary" size="sm" onClick={() => setView("people")}> 
            <Users className="h-4 w-4" /> Manage people
          </Button>
          <Button
            type="button"
            variant="ghost"
            size="sm"
            title="Reload members, documents and events"
            onClick={() => {
              setRefreshing(true);
              void load();
            }}
            disabled={refreshing}
          >
            <RefreshCw className={cn("h-4 w-4", refreshing && "animate-spin")} /> Refresh
          </Button>
        </div>
      </header>

      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="inline-flex rounded-xl border border-line bg-panel/60 p-1">
          {([
            { id: "tree" as const, label: "Vault tree", icon: GitFork },
            { id: "people" as const, label: "People", icon: Users }
          ]).map((item) => {
            const Icon = item.icon;
            const active = view === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setView(item.id)}
                aria-pressed={active}
                className={cn(
                  "inline-flex h-9 items-center gap-2 rounded-lg px-3.5 text-sm font-semibold transition-colors",
                  active ? "bg-surface text-brand-strong shadow-soft" : "text-ink/60 hover:text-ink"
                )}
              >
                <Icon className="h-4 w-4" /> {item.label}
              </button>
            );
          })}
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Badge tone="neutral">{stats.people} people</Badge>
          <Badge tone="neutral">{stats.documents} documents</Badge>
          <Badge tone={stats.attention ? "warning" : "neutral"}>{stats.attention} expiring / expired</Badge>
          <Badge tone="neutral">{stats.events} life events</Badge>
          {stats.unassigned > 0 && view === "tree" && (
            <button type="button" onClick={openUnassigned} title="Open unassigned documents">
              <Badge tone="brand">{stats.unassigned} unassigned</Badge>
            </button>
          )}
        </div>
      </div>

      {error && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-red-500/25 bg-red-500/10 p-4 text-sm text-red-700 dark:text-red-300">
          <p>{error}</p>
          <Button type="button" variant="secondary" size="sm" onClick={() => void load()}>
            Try again
          </Button>
        </div>
      )}

      {view === "people" ? (
        <FamilyPeople />
      ) : loading ? (
        <Card className="space-y-4">
          <Skeleton className="h-8 w-64" />
          <Skeleton className="h-[50vh] w-full rounded-2xl" />
        </Card>
      ) : (
        <Card className="overflow-hidden p-0">
          <FamilyVaultTree root={root} selectedId={selection?.id} onSelect={setSelection} />
        </Card>
      )}

      <div className="flex items-start gap-2 text-xs text-muted">
        <Milestone className="mt-0.5 h-3.5 w-3.5 shrink-0 text-violet-500" />
        <p>
          Documents and life events join this tree automatically through the family member field you already have. Files stay private in
          your user-scoped storage and open through short-lived signed links.
        </p>
      </div>

      {selection && view === "tree" && (
        <MemberDossier
          selection={{ node: selection }}
          members={members}
          documents={documents}
          events={events}
          onClose={() => setSelection(null)}
          onManagePeople={() => setView("people")}
        />
      )}
    </div>
  );
}
