package com.duewise.app.ui.resources

import com.duewise.app.data.model.*
import com.duewise.app.data.repository.ResourceDraft
import com.duewise.app.domain.friendlyDate
import com.duewise.app.ui.state.AppUiState

internal data class ResourceCardModel(
    val id: String,
    val title: String,
    val subtitle: String,
    val date: String? = null,
    val status: String? = null,
    val badges: List<String> = emptyList(),
    val details: List<Pair<String, String>> = emptyList(),
    val notes: String? = null,
    val storagePath: String? = null,
    val fileName: String? = null,
    val image: Boolean = false,
    val facets: Map<String, String> = emptyMap(),
    val flags: Set<String> = emptySet(),
    val raw: Any,
) {
    fun matches(query: String, filter: String): Boolean {
        val haystack = listOf(title, subtitle, date.orEmpty(), status.orEmpty(), notes.orEmpty(), fileName.orEmpty()) +
            badges + details.flatMap { listOf(it.first, it.second) } + facets.values
        val matchesQuery = query.isBlank() || haystack.any { it.contains(query.trim(), ignoreCase = true) }
        val matchesFilter = filter == "All" || when {
            filter in flags -> true
            facets.containsValue(filter) -> true
            else -> false
        }
        return matchesQuery && matchesFilter
    }
}

internal data class ResourceFilter(val label: String)

internal fun cardsFor(kind: ResourceKind, state: AppUiState): List<ResourceCardModel> {
    val familyNames = state.family.associate { it.id to it.name } + (SELF_FAMILY_MEMBER_ID to "Me")
    val documentNames = state.documents.associate { it.id to it.title }
    val inventoryNames = state.inventory.associate { it.id to it.name }
    fun family(id: String?) = id?.let { familyNames[it] ?: it }.orEmpty()
    return when (kind) {
        ResourceKind.TASKS -> state.tasks.map { task ->
            ResourceCardModel(
                id = task.id, title = task.title, subtitle = task.category, date = task.dueDate,
                status = task.status, badges = listOfNotNull(task.recurrenceInterval.takeUnless { it == "none" }?.let { "Repeats $it" }),
                details = listOfNotNull(
                    family(task.familyMemberId).takeIf { it.isNotBlank() }?.let { "Assigned" to it },
                    task.linkedDocumentId?.let { documentNames[it] }?.let { "Document" to it },
                    task.linkedInventoryItemId?.let { inventoryNames[it] }?.let { "Inventory" to it },
                    task.reminderDates.takeIf { it.isNotEmpty() }?.let { "Reminders" to it.joinToString(", ") },
                ), notes = task.notes, facets = mapOf("status" to task.status, "category" to task.category), raw = task,
            )
        }
        ResourceKind.DOCUMENTS -> state.documents.map { document ->
            ResourceCardModel(
                id = document.id, title = document.title, subtitle = "${document.type} · ${document.ownerName}",
                date = document.expiryDate ?: document.issueDate,
                badges = buildList {
                    if (document.expiryDate != null) add("Expires ${friendlyDate(document.expiryDate)}")
                    addAll(document.tags)
                },
                details = listOfNotNull(
                    "Issued" to (document.issueDate?.let(::friendlyDate) ?: "Not set"),
                    family(document.familyMemberId).takeIf { it.isNotBlank() }?.let { "Family" to it },
                ), notes = document.notes, storagePath = document.storagePath,
                fileName = document.storagePath?.substringAfterLast('/'), image = document.storagePath.isImagePath(),
                facets = mapOf("type" to document.type),
                flags = buildSet {
                    if (!document.storagePath.isNullOrBlank()) add("With file") else add("Missing file")
                    if (!document.expiryDate.isNullOrBlank()) add("Has expiry") else add("No expiry")
                    if (document.type == "Contract" || document.type == "Lease") add("Contracts")
                }, raw = document,
            )
        }
        ResourceKind.SUBSCRIPTIONS -> state.subscriptions.map { subscription ->
            ResourceCardModel(
                id = subscription.id, title = subscription.name,
                subtitle = "${subscription.currency} ${"%.2f".format(subscription.cost)} · ${subscription.billingCycle}",
                date = subscription.nextBillingDate, status = subscription.status,
                badges = listOf(subscription.category),
                details = listOfNotNull(
                    "Next billing" to friendlyDate(subscription.nextBillingDate),
                    subscription.recurrenceInterval.takeUnless { it == "none" }?.let { "Repeats" to it },
                ), notes = subscription.notes,
                facets = mapOf("status" to subscription.status, "cycle" to subscription.billingCycle, "category" to subscription.category), raw = subscription,
            )
        }
        ResourceKind.INVENTORY -> state.inventory.map { item ->
            val documentIds = (item.documentIds + listOfNotNull(item.receiptDocumentId)).distinct()
            ResourceCardModel(
                id = item.id, title = item.name,
                subtitle = buildString {
                    append(item.category)
                    item.purchasePrice?.let { append(" · ${item.currency} ${"%.2f".format(it)}") }
                }, date = item.warrantyExpiryDate ?: item.purchaseDate,
                badges = listOfNotNull(item.warrantyExpiryDate?.let { "Warranty ${friendlyDate(it)}" }),
                details = listOfNotNull(
                    "Purchased" to (item.purchaseDate?.let(::friendlyDate) ?: "Not set"),
                    documentIds.takeIf { it.isNotEmpty() }?.let { ids -> "Documents" to ids.joinToString { documentNames[it] ?: it } },
                ), notes = item.notes, storagePath = item.storagePath, fileName = item.imageUrl?.substringAfterLast('/'),
                image = !item.storagePath.isNullOrBlank(),
                facets = mapOf("category" to item.category),
                flags = buildSet {
                    if (!item.warrantyExpiryDate.isNullOrBlank()) add("Has warranty")
                    if (documentIds.isNotEmpty()) add("Docs linked")
                    if (!item.storagePath.isNullOrBlank()) add("With photo")
                }, raw = item,
            )
        }
        ResourceKind.FAMILY -> state.family.map { member ->
            ResourceCardModel(
                id = member.id, title = member.name, subtitle = member.relationship, date = member.dateOfBirth,
                badges = listOfNotNull(member.dateOfBirth?.let { "Born ${friendlyDate(it)}" }),
                notes = member.notes, flags = setOf(relationshipGroup(member.relationship)), raw = member,
            )
        }
        ResourceKind.LIFE_EVENTS -> state.lifeEvents.map { event ->
            ResourceCardModel(
                id = event.id, title = event.title, subtitle = event.type.replaceFirstChar(Char::uppercase), date = event.date,
                status = event.importance,
                badges = listOfNotNull(
                    event.privacy.takeIf { it == "sensitive" },
                    event.location?.takeIf { it.isNotBlank() },
                ),
                details = listOfNotNull(
                    "Date" to friendlyDate(event.date),
                    event.endDate?.takeIf { it.isNotBlank() }?.let { "End" to friendlyDate(it) },
                    (family(event.familyMemberId).ifBlank { event.personName.orEmpty() }).takeIf { it.isNotBlank() }?.let { "Person" to it },
                ), notes = event.notes,
                facets = mapOf("type" to event.type, "importance" to event.importance, "privacy" to event.privacy),
                flags = setOfNotNull(event.importance.takeIf { it in setOf("Landmark", "landmark") }?.let { "Landmark" }, event.privacy.takeIf { it == "sensitive" }?.let { "Sensitive" }), raw = event,
            )
        }
        ResourceKind.STREAM -> emptyList()
    }
}

internal fun filtersFor(kind: ResourceKind, state: AppUiState): List<String> = when (kind) {
    ResourceKind.TASKS -> listOf("All", "due soon", "overdue", "completed") + state.options.taskCategories
    ResourceKind.DOCUMENTS -> listOf("All", "With file", "Missing file", "Has expiry", "No expiry", "Contracts")
    ResourceKind.SUBSCRIPTIONS -> listOf("All", "active", "paused", "cancelled", "monthly", "yearly")
    ResourceKind.INVENTORY -> listOf("All", "Has warranty", "Docs linked", "With photo")
    ResourceKind.FAMILY -> listOf("All", "Parents", "Partner", "Children", "Siblings")
    ResourceKind.LIFE_EVENTS -> listOf("All", "Landmark", "high", "Sensitive", "work", "wedding", "birth", "property")
    ResourceKind.STREAM -> listOf("All")
}.distinct()

internal fun emptyDraft(kind: ResourceKind, state: AppUiState): ResourceDraft {
    val values = when (kind) {
        ResourceKind.TASKS -> mapOf("title" to "", "category" to state.options.taskCategories.firstOrNull().orEmpty(), "dueDate" to "", "status" to "upcoming", "recurrenceInterval" to "none", "recurrenceEndDate" to "", "notes" to "", "familyMemberId" to "", "linkedDocumentId" to "", "linkedInventoryItemId" to "")
        ResourceKind.DOCUMENTS -> mapOf("title" to "", "type" to state.options.documentTypes.firstOrNull().orEmpty(), "ownerName" to state.profile?.displayName.orEmpty(), "familyMemberId" to "", "issueDate" to "", "expiryDate" to "", "storagePath" to "", "fileUrl" to "", "tags" to "", "notes" to "")
        ResourceKind.SUBSCRIPTIONS -> mapOf("name" to "", "category" to state.options.subscriptionCategories.firstOrNull().orEmpty(), "cost" to "0", "currency" to "USD", "billingCycle" to "monthly", "nextBillingDate" to "", "recurrenceInterval" to "none", "recurrenceEndDate" to "", "status" to "active", "cancellationUrl" to "", "notes" to "")
        ResourceKind.INVENTORY -> mapOf("name" to "", "category" to state.options.inventoryCategories.firstOrNull().orEmpty(), "purchaseDate" to "", "purchasePrice" to "", "currency" to "USD", "warrantyExpiryDate" to "", "receiptDocumentId" to "", "storagePath" to "", "imageUrl" to "", "notes" to "")
        ResourceKind.FAMILY -> mapOf("name" to "", "relationship" to "", "dateOfBirth" to "", "notes" to "")
        ResourceKind.LIFE_EVENTS -> mapOf("title" to "", "type" to "custom", "date" to "", "endDate" to "", "personName" to "", "familyMemberId" to "", "location" to "", "importance" to "medium", "privacy" to "normal", "notes" to "")
        ResourceKind.STREAM -> mapOf("message" to "")
    }
    return ResourceDraft(kind = kind, values = values)
}

internal fun editDraft(kind: ResourceKind, raw: Any, state: AppUiState): ResourceDraft = when (kind) {
    ResourceKind.TASKS -> (raw as TaskDto).let { item -> ResourceDraft(kind, item.id, mapOf("title" to item.title, "category" to item.category, "dueDate" to item.dueDate, "status" to item.status, "recurrenceInterval" to item.recurrenceInterval, "recurrenceEndDate" to item.recurrenceEndDate.orEmpty(), "notes" to item.notes.orEmpty(), "familyMemberId" to item.familyMemberId.orEmpty(), "linkedDocumentId" to item.linkedDocumentId.orEmpty(), "linkedInventoryItemId" to item.linkedInventoryItemId.orEmpty()), reminders = item.reminderDates) }
    ResourceKind.DOCUMENTS -> (raw as DocumentDto).let { item -> ResourceDraft(kind, item.id, mapOf("title" to item.title, "type" to item.type, "ownerName" to item.ownerName, "familyMemberId" to item.familyMemberId.orEmpty(), "issueDate" to item.issueDate.orEmpty(), "expiryDate" to item.expiryDate.orEmpty(), "storagePath" to item.storagePath.orEmpty(), "fileUrl" to item.fileUrl.orEmpty(), "tags" to item.tags.joinToString(", "), "notes" to item.notes.orEmpty())) }
    ResourceKind.SUBSCRIPTIONS -> (raw as SubscriptionDto).let { item -> ResourceDraft(kind, item.id, mapOf("name" to item.name, "category" to item.category, "cost" to item.cost.toString(), "currency" to item.currency, "billingCycle" to item.billingCycle, "nextBillingDate" to item.nextBillingDate, "recurrenceInterval" to item.recurrenceInterval, "recurrenceEndDate" to item.recurrenceEndDate.orEmpty(), "status" to item.status, "cancellationUrl" to item.cancellationUrl.orEmpty(), "notes" to item.notes.orEmpty())) }
    ResourceKind.INVENTORY -> (raw as InventoryDto).let { item -> ResourceDraft(kind, item.id, mapOf("name" to item.name, "category" to item.category, "purchaseDate" to item.purchaseDate.orEmpty(), "purchasePrice" to item.purchasePrice?.toString().orEmpty(), "currency" to item.currency, "warrantyExpiryDate" to item.warrantyExpiryDate.orEmpty(), "receiptDocumentId" to item.receiptDocumentId.orEmpty(), "storagePath" to item.storagePath.orEmpty(), "imageUrl" to item.imageUrl.orEmpty(), "notes" to item.notes.orEmpty()), documentIds = (item.documentIds + listOfNotNull(item.receiptDocumentId)).distinct()) }
    ResourceKind.FAMILY -> (raw as FamilyMemberDto).let { item -> ResourceDraft(kind, item.id, mapOf("name" to item.name, "relationship" to item.relationship, "dateOfBirth" to item.dateOfBirth.orEmpty(), "notes" to item.notes.orEmpty())) }
    ResourceKind.LIFE_EVENTS -> (raw as LifeEventDto).let { item -> ResourceDraft(kind, item.id, mapOf("title" to item.title, "type" to item.type, "date" to item.date, "endDate" to item.endDate.orEmpty(), "personName" to item.personName.orEmpty(), "familyMemberId" to item.familyMemberId.orEmpty(), "location" to item.location.orEmpty(), "importance" to item.importance, "privacy" to item.privacy, "notes" to item.notes.orEmpty())) }
    ResourceKind.STREAM -> emptyDraft(kind, state)
}

internal fun String?.isImagePath(): Boolean = this?.substringBefore('?')?.substringAfterLast('.', "")?.lowercase() in setOf("jpg", "jpeg", "png", "gif", "webp", "avif", "bmp")

private fun relationshipGroup(value: String): String {
    val relationship = value.lowercase()
    return when {
        Regex("\\b(mother|father|parent|mom|mum|dad|stepmother|stepfather)\\b").containsMatchIn(relationship) -> "Parents"
        Regex("\\b(wife|husband|spouse|partner)\\b").containsMatchIn(relationship) -> "Partner"
        Regex("\\b(son|daughter|child|kid|children)\\b").containsMatchIn(relationship) -> "Children"
        Regex("\\b(brother|sister|sibling)\\b").containsMatchIn(relationship) -> "Siblings"
        else -> "Other"
    }
}
