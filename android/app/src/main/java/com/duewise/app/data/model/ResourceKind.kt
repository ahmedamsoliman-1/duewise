package com.duewise.app.data.model

enum class ResourceKind(
    val navRoute: String,
    val apiPath: String,
    val title: String,
    val singular: String,
    val description: String,
) {
    TASKS("tasks", "api/tasks", "Tasks", "task", "Deadlines, renewals, appointments, payments, and family admin."),
    DOCUMENTS("documents", "api/documents", "Documents", "document", "A private vault for the records you cannot afford to lose."),
    SUBSCRIPTIONS("subscriptions", "api/subscriptions", "Subscriptions", "subscription", "Know what renews, what it costs, and when to cancel."),
    INVENTORY("inventory", "api/inventory", "Inventory", "item", "Valuable household items, receipts, purchases, and warranties."),
    FAMILY("family", "api/family", "Family", "family member", "Keep household people linked to the right tasks and records."),
    LIFE_EVENTS("life-events", "api/life-events", "Life Events", "life event", "Milestones and life chapters beside your practical timeline."),
    STREAM("stream", "api/stream", "Stream", "stream item", "Your private cross-device drop zone."),
}

val DefaultWorkspaceOptions = WorkspaceOptions(
    taskCategories = listOf("Identity", "Vehicle", "Home", "Health", "School", "Tax", "Insurance", "Other"),
    documentTypes = listOf("Passport", "ID", "Visa", "Lease", "Insurance policy", "Medical record", "Receipt", "Warranty", "Contract", "Certificate"),
    subscriptionCategories = listOf("Software", "Streaming", "Utilities", "Insurance", "Membership", "Education", "Other"),
    inventoryCategories = listOf("Electronics", "Appliance", "Furniture", "Jewelry", "Vehicle", "Tools", "Other"),
)

const val SELF_FAMILY_MEMBER_ID = "__self__"
