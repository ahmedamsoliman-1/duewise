import assert from "node:assert/strict";
import test from "node:test";
import { SELF_FAMILY_MEMBER_ID } from "@/lib/family/self";
import type { DuewiseDocument, FamilyMember, LifeEvent } from "@/types";
import { buildVaultTree, documentExpiryState, personKeyForRef, type VaultNode } from "./tree-model";

const today = new Date("2026-01-15T12:00:00Z");

function member(id: string, name: string, relationship = "child"): FamilyMember {
  return { id, name, relationship, createdAt: "2025-01-01", updatedAt: "2025-01-01" };
}

function documentRecord(id: string, title: string, familyMemberId?: string, expiryDate?: string): DuewiseDocument {
  return {
    id,
    title,
    type: "Passport",
    ownerName: title,
    familyMemberId,
    expiryDate,
    tags: [],
    createdAt: "2025-01-01",
    updatedAt: "2025-01-01"
  };
}

function event(id: string, familyMemberId?: string): LifeEvent {
  return {
    id,
    title: "Graduation",
    type: "graduation",
    date: "2020-06-01",
    importance: "landmark",
    privacy: "normal",
    familyMemberId,
    createdAt: "2025-01-01",
    updatedAt: "2025-01-01"
  };
}

function findById(node: VaultNode, id: string): VaultNode | undefined {
  if (node.id === id) return node;
  for (const child of node.children ?? []) {
    const match = findById(child, id);
    if (match) return match;
  }
  return undefined;
}

test("maps expiry states against the 60 day renewal window", () => {
  assert.equal(documentExpiryState(undefined, today), "none");
  assert.equal(documentExpiryState("2026-01-14", today), "expired");
  assert.equal(documentExpiryState("2026-01-15", today), "expiring");
  assert.equal(documentExpiryState("2026-03-16", today), "expiring");
  assert.equal(documentExpiryState("2026-03-17", today), "valid");
});

test("keeps missing, self and deleted member references reachable", () => {
  const memberIds = new Set(["sara"]);
  assert.equal(personKeyForRef(undefined, memberIds), "unassigned");
  assert.equal(personKeyForRef("", memberIds), "unassigned");
  assert.equal(personKeyForRef("deleted-member", memberIds), "unassigned");
  assert.equal(personKeyForRef(SELF_FAMILY_MEMBER_ID, memberIds), "self");
  assert.equal(personKeyForRef("sara", memberIds), "sara");
});

test("builds a person, type, leaf hierarchy without losing unassigned documents", () => {
  const root = buildVaultTree(
    [member("sara", "Sara")],
    [
      documentRecord("p1", "Sara passport", "sara", "2026-02-15"),
      documentRecord("p2", "My passport", SELF_FAMILY_MEMBER_ID, "2027-02-15"),
      documentRecord("p3", "Old household lease", undefined, "2025-01-01"),
      documentRecord("p4", "Legacy file", "deleted-member")
    ],
    [event("e1", "sara")],
    today
  );

  assert.equal(root.kind, "root");
  const sara = findById(root, "person:sara");
  const self = findById(root, "person:self");
  const unassigned = findById(root, "person:unassigned");
  assert.ok(sara && self && unassigned);
  assert.equal(findById(root, "sara:documents")?.children?.length, 1);
  assert.equal(findById(root, "sara:documents")?.children?.[0].children?.length, 1);
  assert.equal(findById(root, "doc:p1")?.expiryState, "expiring");
  assert.equal(findById(root, "doc:p2")?.expiryState, "valid");
  assert.equal(findById(root, "doc:p3")?.expiryState, "expired");
  assert.equal(findById(root, "event:e1")?.personKey, "sara");
  assert.equal(findById(root, "doc:p4")?.personKey, "unassigned");
});

test("still renders empty members as branches without inventing empty groups", () => {
  const root = buildVaultTree([member("omar", "Omar")], [], [], today);
  const omar = findById(root, "person:omar");
  assert.ok(omar);
  assert.equal(omar.children, undefined);
  assert.equal(findById(root, "person:self"), undefined);
  assert.equal(findById(root, "person:unassigned"), undefined);
});
