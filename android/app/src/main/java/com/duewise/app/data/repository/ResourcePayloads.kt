package com.duewise.app.data.repository

import com.duewise.app.data.api.bodyOf
import com.duewise.app.data.api.numberOrNull
import com.duewise.app.data.api.stringList
import com.duewise.app.data.api.textOrNull
import com.duewise.app.data.model.ResourceKind
import com.duewise.app.domain.calculateTaskStatus
import com.duewise.app.domain.isoDateOrNull
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI
import java.time.LocalDate

data class ResourceDraft(
    val kind: ResourceKind,
    val id: String? = null,
    val values: Map<String, String> = emptyMap(),
    val reminders: List<String> = emptyList(),
    val documentIds: List<String> = emptyList(),
)

fun validateResourceDraft(draft: ResourceDraft): String? {
    val v = draft.values
    fun required(key: String, label: String): String? = if (v[key].orEmpty().trim().isEmpty()) "$label is required." else null
    fun optionalDate(key: String, label: String): String? = v[key].orEmpty().trim().takeIf { it.isNotEmpty() }?.let {
        if (isoDateOrNull(it) == null) "Use YYYY-MM-DD for $label." else null
    }
    fun requiredDate(key: String, label: String): String? = required(key, label) ?: optionalDate(key, label)
    fun validUrl(value: String): Boolean = runCatching {
        val uri = URI(value)
        (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
    }.getOrDefault(false)

    return when (draft.kind) {
        ResourceKind.TASKS -> required("title", "Title")
            ?: required("category", "Category")
            ?: requiredDate("dueDate", "due date")
            ?: optionalDate("recurrenceEndDate", "repeat-until date")
            ?: if (draft.reminders.any { isoDateOrNull(it) == null }) "Every reminder must use YYYY-MM-DD." else null
        ResourceKind.DOCUMENTS -> required("title", "Title")
            ?: required("type", "Type")
            ?: required("ownerName", "Owner name")
            ?: optionalDate("issueDate", "issue date")
            ?: optionalDate("expiryDate", "expiry date")
        ResourceKind.SUBSCRIPTIONS -> {
            val cost = v["cost"].orEmpty().toDoubleOrNull()
            val currency = v["currency"].orEmpty().trim()
            val cancellation = v["cancellationUrl"].orEmpty().trim()
            required("name", "Name")
                ?: required("category", "Category")
                ?: if (cost == null || cost < 0) "Cost must be zero or more." else null
                ?: if (currency.length != 3) "Currency must be a three-letter code." else null
                ?: requiredDate("nextBillingDate", "next billing date")
                ?: optionalDate("recurrenceEndDate", "repeat-until date")
                ?: if (cancellation.isNotEmpty() && !validUrl(cancellation)) "Cancellation URL must start with http:// or https://." else null
        }
        ResourceKind.INVENTORY -> {
            val rawPrice = v["purchasePrice"].orEmpty().trim()
            val price = rawPrice.toDoubleOrNull()
            required("name", "Name")
                ?: required("category", "Category")
                ?: if (rawPrice.isNotEmpty() && (price == null || price < 0)) "Purchase price must be zero or more." else null
                ?: if (v["currency"].orEmpty().trim().length != 3) "Currency must be a three-letter code." else null
                ?: optionalDate("purchaseDate", "purchase date")
                ?: optionalDate("warrantyExpiryDate", "warranty expiry")
        }
        ResourceKind.FAMILY -> required("name", "Name")
            ?: required("relationship", "Relationship")
            ?: optionalDate("dateOfBirth", "date of birth")
        ResourceKind.LIFE_EVENTS -> required("title", "Title")
            ?: requiredDate("date", "event date")
            ?: optionalDate("endDate", "end date")
            ?: run {
                val start = v["date"].orEmpty().let(::isoDateOrNull)
                val end = v["endDate"].orEmpty().let(::isoDateOrNull)
                if (start != null && end != null && end.isBefore(start)) "End date cannot be before the event date." else null
            }
        ResourceKind.STREAM -> null
    }
}

private fun optionalText(value: String?): JsonPrimitive = JsonPrimitive(value.orEmpty().trim().ifEmpty { "" })
private fun optionalDate(value: String?): JsonPrimitive = JsonPrimitive(value.orEmpty().trim())

/** Mirrors web field names and prepareTask status calculation. */
fun resourceBody(draft: ResourceDraft, today: LocalDate = LocalDate.now()): JsonObject {
    val v = draft.values
    val body = when (draft.kind) {
        ResourceKind.TASKS -> bodyOf(
            "title" to textOrNull(v["title"]),
            "category" to textOrNull(v["category"]),
            "dueDate" to textOrNull(v["dueDate"]),
            "reminderDates" to stringList(draft.reminders.distinct().sorted()),
            "status" to JsonPrimitive(calculateTaskStatus(v["dueDate"].orEmpty(), v["status"] == "completed", today)),
            "recurrenceInterval" to JsonPrimitive(v["recurrenceInterval"].orEmpty().ifEmpty { "none" }),
            "recurrenceEndDate" to optionalDate(v["recurrenceEndDate"]),
            "notes" to optionalText(v["notes"]),
            "familyMemberId" to optionalText(v["familyMemberId"]),
            "linkedDocumentId" to optionalText(v["linkedDocumentId"]),
            "linkedInventoryItemId" to optionalText(v["linkedInventoryItemId"]),
        )
        ResourceKind.DOCUMENTS -> bodyOf(
            "title" to textOrNull(v["title"]),
            "type" to textOrNull(v["type"]),
            "ownerName" to textOrNull(v["ownerName"]),
            "familyMemberId" to optionalText(v["familyMemberId"]),
            "issueDate" to optionalDate(v["issueDate"]),
            "expiryDate" to optionalDate(v["expiryDate"]),
            "storagePath" to optionalText(v["storagePath"]),
            "fileUrl" to optionalText(v["fileUrl"]),
            "tags" to stringList(v["tags"].orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()),
            "notes" to optionalText(v["notes"]),
        )
        ResourceKind.SUBSCRIPTIONS -> bodyOf(
            "name" to textOrNull(v["name"]),
            "category" to textOrNull(v["category"]),
            "cost" to (numberOrNull(v["cost"]) ?: JsonPrimitive(0)),
            "currency" to JsonPrimitive(v["currency"].orEmpty().trim().uppercase()),
            "billingCycle" to JsonPrimitive(v["billingCycle"].orEmpty().ifEmpty { "monthly" }),
            "nextBillingDate" to textOrNull(v["nextBillingDate"]),
            "recurrenceInterval" to JsonPrimitive(v["recurrenceInterval"].orEmpty().ifEmpty { "none" }),
            "recurrenceEndDate" to optionalDate(v["recurrenceEndDate"]),
            "status" to JsonPrimitive(v["status"].orEmpty().ifEmpty { "active" }),
            "cancellationUrl" to optionalText(v["cancellationUrl"]),
            "notes" to optionalText(v["notes"]),
        )
        ResourceKind.INVENTORY -> bodyOf(
            "name" to textOrNull(v["name"]),
            "category" to textOrNull(v["category"]),
            "purchaseDate" to optionalDate(v["purchaseDate"]),
            "purchasePrice" to (numberOrNull(v["purchasePrice"]) ?: JsonNull),
            "currency" to JsonPrimitive(v["currency"].orEmpty().trim().uppercase().ifEmpty { "USD" }),
            "warrantyExpiryDate" to optionalDate(v["warrantyExpiryDate"]),
            "documentIds" to stringList((draft.documentIds + v["receiptDocumentId"].orEmpty()).filter { it.isNotBlank() }.distinct()),
            "receiptDocumentId" to optionalText(draft.documentIds.firstOrNull() ?: v["receiptDocumentId"]),
            "storagePath" to optionalText(v["storagePath"]),
            "imageUrl" to optionalText(v["imageUrl"]),
            "notes" to optionalText(v["notes"]),
        )
        ResourceKind.FAMILY -> bodyOf(
            "name" to textOrNull(v["name"]),
            "relationship" to textOrNull(v["relationship"]),
            "dateOfBirth" to optionalDate(v["dateOfBirth"]),
            "notes" to optionalText(v["notes"]),
        )
        ResourceKind.LIFE_EVENTS -> bodyOf(
            "title" to textOrNull(v["title"]),
            "type" to JsonPrimitive(v["type"].orEmpty().ifEmpty { "custom" }),
            "date" to textOrNull(v["date"]),
            "endDate" to optionalDate(v["endDate"]),
            "personName" to optionalText(v["personName"]),
            "familyMemberId" to optionalText(v["familyMemberId"]),
            "location" to optionalText(v["location"]),
            "importance" to JsonPrimitive(v["importance"].orEmpty().ifEmpty { "medium" }),
            "privacy" to JsonPrimitive(v["privacy"].orEmpty().ifEmpty { "normal" }),
            "notes" to optionalText(v["notes"]),
        )
        ResourceKind.STREAM -> bodyOf("message" to optionalText(v["message"]))
    }
    return draft.id?.let { JsonObject(body + ("id" to JsonPrimitive(it))) } ?: body
}
