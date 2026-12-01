import { z } from "zod";

const optionalText = z.string().trim().optional().or(z.literal(""));
const optionalUrl = z.string().url().optional().or(z.literal(""));
const optionalFileRef = z.string().trim().optional().or(z.literal(""));
const date = z.string().regex(/^\d{4}-\d{2}-\d{2}$/, "Use YYYY-MM-DD.");
const optionalDate = date.optional().or(z.literal(""));
const relationIds = z.preprocess(
  (value) => {
    if (Array.isArray(value)) return value.filter((item) => typeof item === "string" && item.trim());
    if (typeof value === "string" && value.trim()) return [value.trim()];
    return [];
  },
  z.array(z.string().trim()).default([])
);

export const taskSchema = z.object({
  title: z.string().trim().min(1),
  category: z.string().trim().min(1),
  dueDate: date,
  reminderDates: z.array(date).default([]),
  status: z.enum(["upcoming", "due soon", "overdue", "completed"]).default("upcoming"),
  recurrenceInterval: z.enum(["none", "weekly", "monthly", "yearly"]).default("none"),
  recurrenceEndDate: optionalDate,
  notes: optionalText,
  linkedDocumentId: optionalText,
  linkedInventoryItemId: optionalText,
  familyMemberId: optionalText
});

export const documentSchema = z.object({
  title: z.string().trim().min(1),
  type: z.string().trim().min(1),
  ownerName: z.string().trim().min(1),
  fileUrl: optionalFileRef,
  storagePath: optionalText,
  issueDate: optionalDate,
  expiryDate: optionalDate,
  tags: z.preprocess(
    (value) =>
      typeof value === "string"
        ? value
            .split(",")
            .map((tag) => tag.trim())
            .filter(Boolean)
        : value,
    z.array(z.string().trim()).default([])
  ),
  notes: optionalText,
  familyMemberId: optionalText
});

export const subscriptionSchema = z.object({
  name: z.string().trim().min(1),
  category: z.string().trim().min(1),
  cost: z.coerce.number().min(0),
  currency: z.string().trim().min(3).max(3).default("USD"),
  billingCycle: z.enum(["monthly", "yearly", "weekly"]).default("monthly"),
  nextBillingDate: date,
  recurrenceInterval: z.enum(["none", "weekly", "monthly", "yearly"]).default("none"),
  recurrenceEndDate: optionalDate,
  cancellationUrl: optionalUrl,
  status: z.enum(["active", "paused", "cancelled"]).default("active"),
  notes: optionalText
});

export const inventorySchema = z.object({
  name: z.string().trim().min(1),
  category: z.string().trim().min(1),
  purchaseDate: optionalDate,
  purchasePrice: z.union([z.null(), z.literal(""), z.coerce.number().min(0)]).optional(),
  currency: z.string().trim().min(3).max(3).default("USD"),
  warrantyExpiryDate: optionalDate,
  documentIds: relationIds,
  receiptDocumentId: optionalText,
  imageUrl: optionalFileRef,
  storagePath: optionalText,
  notes: optionalText
});

export const familySchema = z.object({
  name: z.string().trim().min(1),
  relationship: z.string().trim().min(1),
  dateOfBirth: optionalDate,
  notes: optionalText
});

export const lifeEventSchema = z.object({
  title: z.string().trim().min(1),
  type: z.enum([
    "graduation",
    "work",
    "national service",
    "wedding",
    "birth",
    "death",
    "relocation",
    "medical",
    "property",
    "legal",
    "custom"
  ]),
  date,
  endDate: optionalDate,
  personName: optionalText,
  familyMemberId: optionalText,
  location: optionalText,
  importance: z.enum(["low", "medium", "high", "landmark"]).default("medium"),
  privacy: z.enum(["normal", "sensitive"]).default("normal"),
  notes: optionalText
});

export const streamItemSchema = z.object({
  message: z.string().trim().max(5000).optional().or(z.literal("")),
  storagePath: optionalText,
  fileName: z.string().trim().max(255).optional().or(z.literal("")),
  contentType: z.string().trim().max(120).optional().or(z.literal(""))
}).refine((value) => Boolean(value.message || value.storagePath), {
  message: "Add a message or attach a file."
});

export type TaskInput = z.infer<typeof taskSchema>;
export type DocumentInput = z.infer<typeof documentSchema>;
export type SubscriptionInput = z.infer<typeof subscriptionSchema>;
export type InventoryInput = z.infer<typeof inventorySchema>;
export type FamilyInput = z.infer<typeof familySchema>;
export type LifeEventInput = z.infer<typeof lifeEventSchema>;
export type StreamItemInput = z.infer<typeof streamItemSchema>;
