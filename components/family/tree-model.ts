import { SELF_FAMILY_MEMBER_ID, SELF_FAMILY_MEMBER_LABEL } from "@/lib/family/self";
import { relationshipGroupByLabel, relationshipGroupOrder } from "@/lib/family/groups";
import type { DuewiseDocument, FamilyMember, LifeEvent } from "@/types";

/** Documents expiring within this window are highlighted in the family vault. */
export const EXPIRING_SOON_DAYS = 60;

export const SELF_PERSON_KEY = "self";
export const UNASSIGNED_PERSON_KEY = "unassigned";
export const ROOT_PERSON_KEY = "root";

export type VaultNodeKind = "root" | "member" | "branch" | "group" | "document" | "event";

export type ExpiryState = "expired" | "expiring" | "valid" | "none";

export type VaultNode = {
  id: string;
  kind: VaultNodeKind;
  label: string;
  sublabel?: string;
  /** Owning person bucket, used to open the matching dossier. */
  personKey: string;
  documentId?: string;
  eventId?: string;
  expiryState?: ExpiryState;
  children?: VaultNode[];
};

export function daysBetween(date: string, today: Date) {
  const target = new Date(`${date}T00:00:00Z`);
  const base = Date.UTC(today.getUTCFullYear(), today.getUTCMonth(), today.getUTCDate());
  return Math.round((target.getTime() - base) / 86400000);
}

export function documentExpiryState(expiryDate: string | undefined, today = new Date()): ExpiryState {
  if (!expiryDate) return "none";
  const days = daysBetween(expiryDate, today);
  if (days < 0) return "expired";
  if (days <= EXPIRING_SOON_DAYS) return "expiring";
  return "valid";
}

export function expiryLabel(expiryDate: string | undefined, today = new Date()) {
  const state = documentExpiryState(expiryDate, today);
  if (state === "none") return "No expiry";
  if (state === "expired") return `Expired ${Math.abs(daysBetween(expiryDate!, today))}d ago`;
  if (daysBetween(expiryDate!, today) === 0) return "Expires today";
  if (state === "expiring") return `Expires in ${daysBetween(expiryDate!, today)}d`;
  return `Valid until ${expiryDate}`;
}

/** Resolves any document/event owner reference into a stable person bucket. */
export function personKeyForRef(ref: string | undefined, memberIds: Set<string>) {
  if (ref === SELF_FAMILY_MEMBER_ID) return SELF_PERSON_KEY;
  if (ref && memberIds.has(ref)) return ref;
  // Empty, unknown or deleted members never hide documents; they land in unassigned.
  return UNASSIGNED_PERSON_KEY;
}

function groupDocuments(documents: DuewiseDocument[], personKey: string, today: Date): VaultNode {
  const types = new Map<string, DuewiseDocument[]>();
  for (const doc of documents) {
    const type = doc.type?.trim() || "Other";
    const list = types.get(type) ?? [];
    list.push(doc);
    types.set(type, list);
  }

  const groups: VaultNode[] = [...types.entries()]
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([type, docs]) => ({
      id: `${personKey}:type:${type}`,
      kind: "group" as const,
      label: type,
      sublabel: `${docs.length}`,
      personKey,
      children: docs
        .sort((a, b) => {
          const aDays = a.expiryDate ? daysBetween(a.expiryDate, today) : Number.MAX_SAFE_INTEGER;
          const bDays = b.expiryDate ? daysBetween(b.expiryDate, today) : Number.MAX_SAFE_INTEGER;
          return aDays - bDays || a.title.localeCompare(b.title);
        })
        .map((doc): VaultNode => ({
          id: `doc:${doc.id}`,
          kind: "document",
          label: doc.title,
          sublabel: expiryLabel(doc.expiryDate, today),
          personKey,
          documentId: doc.id,
          expiryState: documentExpiryState(doc.expiryDate, today)
        }))
    }));

  return {
    id: `${personKey}:documents`,
    kind: "branch",
    label: "Documents",
    sublabel: `${documents.length}`,
    personKey,
    children: groups
  };
}

function groupEvents(events: LifeEvent[], personKey: string): VaultNode {
  return {
    id: `${personKey}:events`,
    kind: "branch",
    label: "Life events",
    sublabel: `${events.length}`,
    personKey,
    children: [...events]
      .sort((a, b) => b.date.localeCompare(a.date))
      .map((event): VaultNode => ({
        id: `event:${event.id}`,
        kind: "event",
        label: event.title,
        sublabel: `${event.type} · ${event.date}`,
        personKey,
        eventId: event.id
      }))
  };
}

function personNode(
  personKey: string,
  label: string,
  relationship: string,
  documents: DuewiseDocument[],
  events: LifeEvent[],
  today: Date
): VaultNode {
  const children: VaultNode[] = [];
  if (documents.length > 0) children.push(groupDocuments(documents, personKey, today));
  if (events.length > 0) children.push(groupEvents(events, personKey));
  const counts = [
    documents.length ? `${documents.length} doc${documents.length === 1 ? "" : "s"}` : "",
    events.length ? `${events.length} event${events.length === 1 ? "" : "s"}` : ""
  ]
    .filter(Boolean)
    .join(" · ");
  return {
    id: `person:${personKey}`,
    kind: "member",
    label,
    sublabel: counts ? `${relationship} · ${counts}` : `${relationship} · nothing stored yet`,
    personKey,
    children: children.length ? children : undefined
  };
}

/** Joins family members, documents and life events into a single vault tree. */
export function buildVaultTree(members: FamilyMember[], documents: DuewiseDocument[], events: LifeEvent[], today = new Date()): VaultNode {
  const memberIds = new Set(members.map((member) => member.id));
  const documentsByPerson = new Map<string, DuewiseDocument[]>();
  const eventsByPerson = new Map<string, LifeEvent[]>();

  for (const doc of documents) {
    const key = personKeyForRef(doc.familyMemberId, memberIds);
    documentsByPerson.set(key, [...(documentsByPerson.get(key) ?? []), doc]);
  }
  for (const event of events) {
    const key = personKeyForRef(event.familyMemberId, memberIds);
    eventsByPerson.set(key, [...(eventsByPerson.get(key) ?? []), event]);
  }

  const orderedMembers = [...members].sort((a, b) => {
    const aGroup = relationshipGroupOrder.indexOf(relationshipGroupByLabel(a.relationship ?? ""));
    const bGroup = relationshipGroupOrder.indexOf(relationshipGroupByLabel(b.relationship ?? ""));
    return aGroup - bGroup || a.name.localeCompare(b.name);
  });

  const people: VaultNode[] = orderedMembers.map((member) =>
    personNode(
      member.id,
      member.name,
      member.relationship?.trim() || "Family member",
      documentsByPerson.get(member.id) ?? [],
      eventsByPerson.get(member.id) ?? [],
      today
    )
  );

  const children: VaultNode[] = [];
  const selfDocs = documentsByPerson.get(SELF_PERSON_KEY) ?? [];
  const selfEvents = eventsByPerson.get(SELF_PERSON_KEY) ?? [];
  if (selfDocs.length || selfEvents.length) {
    children.push(personNode(SELF_PERSON_KEY, SELF_FAMILY_MEMBER_LABEL, "You", selfDocs, selfEvents, today));
  }
  children.push(...people);

  const unassignedDocs = documentsByPerson.get(UNASSIGNED_PERSON_KEY) ?? [];
  const unassignedEvents = eventsByPerson.get(UNASSIGNED_PERSON_KEY) ?? [];
  if (unassignedDocs.length || unassignedEvents.length) {
    children.push(
      personNode(UNASSIGNED_PERSON_KEY, "Unassigned", "Household / needs a person", unassignedDocs, unassignedEvents, today)
    );
  }

  return {
    id: "root",
    kind: "root",
    label: "Family vault",
    sublabel: `${members.length} ${members.length === 1 ? "person" : "people"} · ${documents.length} docs`,
    personKey: ROOT_PERSON_KEY,
    children
  };
}

export function collectNodeIds(node: VaultNode): string[] {
  return [node.id, ...(node.children ?? []).flatMap(collectNodeIds)];
}

export function findVaultNode(node: VaultNode, id: string): VaultNode | undefined {
  if (node.id === id) return node;
  for (const child of node.children ?? []) {
    const found = findVaultNode(child, id);
    if (found) return found;
  }
  return undefined;
}
