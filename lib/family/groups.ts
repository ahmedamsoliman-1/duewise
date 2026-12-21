export type RelationshipGroup = "parents" | "partner" | "children" | "siblings" | "other";

const groupMatchers: [RelationshipGroup, RegExp][] = [
  ["parents", /\b(mother|father|parent|mom|mum|dad|stepmother|stepfather)\b/],
  ["partner", /\b(wife|husband|spouse|partner)\b/],
  ["children", /\b(son|daughter|child|kid|children)\b/],
  ["siblings", /\b(brother|sister|sibling)\b/]
];

/** Best-effort grouping of a free-text relationship label for family visualisations. */
export function relationshipGroupByLabel(relationship: string): RelationshipGroup {
  const normalized = relationship.toLowerCase();
  const match = groupMatchers.find(([, pattern]) => pattern.test(normalized));
  return match?.[0] ?? "other";
}

/** Order used when laying out family members around the account owner. */
export const relationshipGroupOrder: RelationshipGroup[] = ["partner", "children", "parents", "siblings", "other"];

export const relationshipGroupLabels: Record<RelationshipGroup, string> = {
  partner: "Spouse / partner",
  children: "Children",
  parents: "Parents",
  siblings: "Siblings",
  other: "Extended family"
};
