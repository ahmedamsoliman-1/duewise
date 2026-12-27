package com.duewise.app.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Mirrors the TypeScript types in the Duewise web app. */
@Serializable
data class TaskDto(
    val id: String = "",
    val title: String = "",
    val category: String = "",
    val dueDate: String = "",
    val reminderDates: List<String> = emptyList(),
    val status: String = "upcoming",
    val recurrenceInterval: String = "none",
    val recurrenceEndDate: String? = null,
    val notes: String? = null,
    val linkedDocumentId: String? = null,
    val linkedInventoryItemId: String? = null,
    val familyMemberId: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class DocumentDto(
    val id: String = "",
    val title: String = "",
    val type: String = "",
    val ownerName: String = "",
    val fileUrl: String? = null,
    val storagePath: String? = null,
    val issueDate: String? = null,
    val expiryDate: String? = null,
    val tags: List<String> = emptyList(),
    val notes: String? = null,
    val familyMemberId: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class SubscriptionDto(
    val id: String = "",
    val name: String = "",
    val category: String = "",
    val cost: Double = 0.0,
    val currency: String = "USD",
    val billingCycle: String = "monthly",
    val nextBillingDate: String = "",
    val recurrenceInterval: String = "none",
    val recurrenceEndDate: String? = null,
    val cancellationUrl: String? = null,
    val status: String = "active",
    val notes: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class InventoryDto(
    val id: String = "",
    val name: String = "",
    val category: String = "",
    val purchaseDate: String? = null,
    // V1 responses contain a number; v2 can explicitly null the optional price.
    val purchasePrice: Double? = null,
    val currency: String = "USD",
    val warrantyExpiryDate: String? = null,
    val documentIds: List<String> = emptyList(),
    val receiptDocumentId: String? = null,
    val imageUrl: String? = null,
    val storagePath: String? = null,
    val notes: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class FamilyMemberDto(
    val id: String = "",
    val name: String = "",
    val relationship: String = "",
    val dateOfBirth: String? = null,
    val notes: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class LifeEventDto(
    val id: String = "",
    val title: String = "",
    val type: String = "custom",
    val date: String = "",
    val endDate: String? = null,
    val personName: String? = null,
    val familyMemberId: String? = null,
    val location: String? = null,
    val importance: String = "medium",
    val privacy: String = "normal",
    val notes: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class StreamItemDto(
    val id: String = "",
    val message: String? = null,
    val storagePath: String? = null,
    val fileName: String? = null,
    val contentType: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class TimelineEventDto(
    val id: String = "",
    val source: String = "task",
    val title: String = "",
    val date: String = "",
    val endDate: String? = null,
    val label: String = "",
    val href: String = "",
    val importance: String? = null,
    val personName: String? = null,
    val location: String? = null,
)

@Serializable
data class AttentionItemDto(
    val id: String = "",
    val severity: String = "low",
    val score: Int = 0,
    val title: String = "",
    val reason: String = "",
    val dueDate: String = "",
    val daysUntil: Int = 0,
    val href: String = "",
    val source: String = "task",
    val relatedName: String? = null,
)

@Serializable
data class DashboardDto(
    val upcomingDeadlines: List<TimelineEventDto> = emptyList(),
    val attentionItems: List<AttentionItemDto> = emptyList(),
    val overdueTasks: List<TaskDto> = emptyList(),
    val documentsExpiringSoon: List<DocumentDto> = emptyList(),
    val renewalsThisMonth: List<SubscriptionDto> = emptyList(),
    val monthlySpend: Double = 0.0,
    val recentDocuments: List<DocumentDto> = emptyList(),
    val counts: Map<String, Int> = emptyMap(),
)

@Serializable
data class WorkspaceOptions(
    val taskCategories: List<String> = emptyList(),
    val documentTypes: List<String> = emptyList(),
    val subscriptionCategories: List<String> = emptyList(),
    val inventoryCategories: List<String> = emptyList(),
)

@Serializable
data class UserProfileDto(
    val uid: String = "",
    val email: String? = null,
    val displayName: String? = null,
    val photoURL: String? = null,
    val providerIds: List<String> = emptyList(),
    val emailVerified: Boolean = false,
    val mfaEnabled: Boolean = false,
    val disabled: Boolean = false,
    val createdAt: String? = null,
    val lastLoginAt: String? = null,
)

@Serializable
data class MfaStatusDto(val enabled: Boolean = false, val verified: Boolean = true)

@Serializable
data class NotificationsPrefs(val browserPushEnabled: Boolean = false, val dailyDigestEnabled: Boolean = true)

@Serializable
data class UploadResultDto(
    val uploadUrl: String = "",
    val uploadId: String = "",
    val method: String = "PUT",
    val headers: Map<String, String> = emptyMap(),
    val resumable: Boolean = false,
    val completeUrl: String = "/api/storage/complete",
    val storagePath: String = "",
    val fileUrl: String = "",
    val itemId: String = "",
)

@Serializable
data class SignedUrlDto(val url: String = "")

@Serializable
data class Envelope<T>(val data: T)

@Serializable
data class ExportPayload(
    val exportedAt: String? = null,
    val userId: String? = null,
    val data: JsonObject = JsonObject(emptyMap()),
)
