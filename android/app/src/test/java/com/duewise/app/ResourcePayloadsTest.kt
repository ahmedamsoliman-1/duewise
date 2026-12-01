package com.duewise.app

import com.duewise.app.data.model.InventoryDto
import com.duewise.app.data.model.ResourceKind
import com.duewise.app.data.repository.ResourceDraft
import com.duewise.app.data.repository.resourceBody
import com.duewise.app.data.repository.validateResourceDraft
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.time.LocalDate

class ResourcePayloadsTest {
    private val today = LocalDate.of(2026, 11, 30)

    @Test
    fun taskBodyPreparesStatusAndDefaultRecurrence() {
        val draft = ResourceDraft(
            kind = ResourceKind.TASKS,
            values = mapOf(
                "title" to "Renew passport",
                "category" to "Identity",
                "dueDate" to "2026-12-07",
                "status" to "upcoming",
            ),
            reminders = listOf("2026-12-06", "2026-11-30"),
        )
        val body = resourceBody(draft, today)
        assertThat(body["status"]?.jsonPrimitive?.content).isEqualTo("due soon")
        assertThat(body["recurrenceInterval"]?.jsonPrimitive?.content).isEqualTo("none")
        assertThat(body["reminderDates"]?.jsonArray?.map { it.jsonPrimitive.content })
            .containsExactly("2026-11-30", "2026-12-06").inOrder()
        assertThat(body.containsKey("id")).isFalse()
    }

    @Test
    fun patchBodyIncludesProvinceId() {
        val draft = ResourceDraft(
            kind = ResourceKind.DOCUMENTS,
            id = "doc-123",
            values = mapOf("title" to "Passport", "type" to "Passport", "ownerName" to "Alex"),
        )
        assertThat(resourceBody(draft)["id"]?.jsonPrimitive?.content).isEqualTo("doc-123")
    }

    @Test
    fun validationCatchesRequiredAndNumericFields() {
        val missingTitle = ResourceDraft(ResourceKind.TASKS, values = mapOf("category" to "Home", "dueDate" to "2026-12-01"))
        assertThat(validateResourceDraft(missingTitle)).isEqualTo("Title is required.")

        val badCost = ResourceDraft(ResourceKind.SUBSCRIPTIONS, values = mapOf("name" to "Cloud", "category" to "Software", "cost" to "-2", "currency" to "USD", "nextBillingDate" to "2026-12-01"))
        assertThat(validateResourceDraft(badCost)).isEqualTo("Cost must be zero or more.")
    }

    @Test
    fun inventoryReadsV1PriceAndV2NullWithoutChangingPrecision() {
        val v1 = Json.decodeFromString(InventoryDto.serializer(), """{"id":"item-1","purchasePrice":1499.99}""")
        val v2 = Json.decodeFromString(InventoryDto.serializer(), """{"id":"item-1","purchasePrice":null}""")

        assertThat(v1.purchasePrice).isEqualTo(1499.99)
        assertThat(v2.purchasePrice).isNull()
    }

    @Test
    fun inventoryBlankPriceIsValidatedAndWrittenAsNull() {
        val draft = ResourceDraft(
            kind = ResourceKind.INVENTORY,
            id = "item-1",
            values = mapOf("name" to "Laptop", "category" to "Electronics", "purchasePrice" to "", "currency" to "USD"),
        )

        assertThat(validateResourceDraft(draft)).isNull()
        assertThat(resourceBody(draft)["purchasePrice"]).isEqualTo(JsonNull)
    }

    @Test
    fun lifeEventRangeIsChecked() {
        val draft = ResourceDraft(ResourceKind.LIFE_EVENTS, values = mapOf("title" to "Relocation", "date" to "2026-12-01", "endDate" to "2026-11-01"))
        assertThat(validateResourceDraft(draft)).isEqualTo("End date cannot be before the event date.")
    }
}
