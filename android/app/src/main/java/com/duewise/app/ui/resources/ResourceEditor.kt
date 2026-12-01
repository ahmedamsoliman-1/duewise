package com.duewise.app.ui.resources

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.duewise.app.data.model.ResourceKind
import com.duewise.app.data.model.SELF_FAMILY_MEMBER_ID
import com.duewise.app.data.repository.ResourceDraft
import com.duewise.app.domain.isoDateOrNull
import com.duewise.app.domain.localDateToPickerMillis
import com.duewise.app.domain.pickerMillisToIso
import com.duewise.app.domain.shiftIsoDate
import com.duewise.app.ui.components.*
import com.duewise.app.ui.state.AppUiState
import com.duewise.app.ui.state.AppViewModel
import com.duewise.app.ui.theme.DuewiseTheme
import kotlinx.coroutines.launch
import java.time.LocalDate

private enum class EditorFieldType { TEXT, TEXTAREA, NUMBER, URL, DATE, SELECT, FAMILY, DOCUMENT, INVENTORY }
private data class EditorField(
    val key: String,
    val label: String,
    val type: EditorFieldType = EditorFieldType.TEXT,
    val placeholder: String = "",
    val options: List<String> = emptyList(),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResourceEditor(
    draft: ResourceDraft,
    state: AppUiState,
    viewModel: AppViewModel,
    onChange: (ResourceDraft) -> Unit,
    onDismiss: () -> Unit,
    onOpenFile: (String, Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestDraft = rememberUpdatedState(draft)
    var localImage by remember(draft.id) { mutableStateOf<Uri?>(null) }
    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            if (draft.kind == ResourceKind.INVENTORY) localImage = uri
            scope.launch {
                runCatching { viewModel.uploadAsset(draft.kind, uri) }.onSuccess { asset ->
                    localImage = null
                    val additions = when (draft.kind) {
                        ResourceKind.DOCUMENTS -> mapOf("storagePath" to asset.upload.storagePath, "fileUrl" to asset.upload.fileUrl)
                        ResourceKind.INVENTORY -> mapOf("storagePath" to asset.upload.storagePath, "imageUrl" to asset.upload.fileUrl)
                        else -> emptyMap()
                    }
                    onChange(latestDraft.value.copy(values = latestDraft.value.values + additions))
                }
            }
        }
    }
    val busy = state.saving || state.uploading
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DuewiseTheme.colors.background,
        dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Eyebrow(if (draft.id == null) "New ${draft.kind.singular}" else "Edit ${draft.kind.singular}")
                    Text(
                        if (draft.id == null) "Add to ${draft.kind.title}" else "Update the details",
                        style = MaterialTheme.typography.headlineMedium, color = DuewiseTheme.colors.ink,
                    )
                }
                IconButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close editor")
                }
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp),
            ) {
                editorFields(draft.kind, state, draft.values).forEach { field ->
                    EditorField(
                        field = field,
                        value = draft.values[field.key].orEmpty(),
                        state = state,
                        enabled = !busy,
                        onValueChange = { value -> onChange(draft.copy(values = draft.values + (field.key to value))) },
                    )
                }
                if (draft.kind == ResourceKind.TASKS) {
                    ReminderEditor(draft = draft, enabled = !busy, onChange = onChange)
                }
                if (draft.kind == ResourceKind.INVENTORY) {
                    LinkedDocumentsEditor(draft = draft, state = state, enabled = !busy, onChange = onChange)
                }
                if (draft.kind == ResourceKind.DOCUMENTS || draft.kind == ResourceKind.INVENTORY) {
                    FileEditor(
                        draft = draft, state = state, localImage = localImage, busy = busy,
                        onPick = { uploadLauncher.launch(if (draft.kind == ResourceKind.INVENTORY) "image/*" else "*/*") },
                        onRemove = {
                            localImage = null
                            val cleared = if (draft.kind == ResourceKind.DOCUMENTS) mapOf("storagePath" to "", "fileUrl" to "") else mapOf("storagePath" to "", "imageUrl" to "")
                            onChange(draft.copy(values = draft.values + cleared))
                        },
                        onOpenFile = onOpenFile,
                        onRequestUrl = viewModel::requestSignedUrl,
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
            HorizontalDivider(color = DuewiseTheme.colors.line)
            Row(Modifier.fillMaxWidth().background(DuewiseTheme.colors.surface).padding(18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton("Cancel", onClick = onDismiss, enabled = !busy, modifier = Modifier.weight(1f))
                PrimaryButton(
                    text = if (draft.id == null) "Create" else "Save changes",
                    icon = Icons.Rounded.Save,
                    loading = state.saving,
                    enabled = !state.uploading,
                    modifier = Modifier.weight(1.4f),
                    onClick = { viewModel.saveDraft(draft, onSaved = onDismiss) },
                )
            }
        }
    }
}

@Composable
private fun EditorField(field: EditorField, value: String, state: AppUiState, enabled: Boolean, onValueChange: (String) -> Unit) {
    when (field.type) {
        EditorFieldType.DATE -> DuewiseDateField(label = field.label, value = value, enabled = enabled, onValueChange = onValueChange)
        EditorFieldType.SELECT -> SelectField(label = field.label, value = value, options = field.options.map { it to it }, enabled = enabled, onValueChange = onValueChange)
        EditorFieldType.FAMILY -> SelectField(
            label = field.label, value = value,
            options = listOf("" to "No linked family member", SELF_FAMILY_MEMBER_ID to "Me") + state.family.map { it.id to it.name },
            enabled = enabled, onValueChange = onValueChange,
        )
        EditorFieldType.DOCUMENT -> SelectField(label = field.label, value = value, options = listOf("" to "No linked document") + state.documents.map { it.id to it.title }, enabled = enabled, onValueChange = onValueChange)
        EditorFieldType.INVENTORY -> SelectField(label = field.label, value = value, options = listOf("" to "No linked item") + state.inventory.map { it.id to it.name }, enabled = enabled, onValueChange = onValueChange)
        else -> OutlinedTextField(
            value = value,
            onValueChange = { next ->
                onValueChange(if (field.key == "currency") next.filter { it.isLetter() }.uppercase().take(3) else next)
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(field.label) },
            placeholder = { Text(field.placeholder) },
            enabled = enabled,
            singleLine = field.type != EditorFieldType.TEXTAREA,
            minLines = if (field.type == EditorFieldType.TEXTAREA) 3 else 1,
            maxLines = if (field.type == EditorFieldType.TEXTAREA) 6 else 1,
            keyboardOptions = KeyboardOptions(
                keyboardType = when (field.type) {
                    EditorFieldType.NUMBER -> KeyboardType.Decimal
                    EditorFieldType.URL -> KeyboardType.Uri
                    else -> KeyboardType.Text
                },
            ),
            shape = RoundedCornerShape(14.dp),
            colors = duewiseTextFieldColors(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectField(label: String, value: String, options: List<Pair<String, String>>, enabled: Boolean, onValueChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val effective = if (options.any { it.first == value }) options else options + (value to value)
    val selected = effective.firstOrNull { it.first == value }?.second ?: "Not selected"
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (enabled) expanded = it }, modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selected, onValueChange = {}, readOnly = true, enabled = enabled,
            modifier = Modifier.menuAnchor().fillMaxWidth(),
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Show $label options") },
            shape = RoundedCornerShape(14.dp), colors = duewiseTextFieldColors(),
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.background(DuewiseTheme.colors.surface)) {
            effective.distinctBy { it.first }.forEach { (optionValue, optionLabel) ->
                DropdownMenuItem(
                    text = { Text(optionLabel.ifBlank { "None" }, color = DuewiseTheme.colors.ink) },
                    onClick = { onValueChange(optionValue); expanded = false },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DuewiseDateField(label: String, value: String, enabled: Boolean, onValueChange: (String) -> Unit) {
    var showPicker by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value, onValueChange = onValueChange, enabled = enabled,
        modifier = Modifier.fillMaxWidth(), label = { Text(label) }, placeholder = { Text("YYYY-MM-DD") },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        trailingIcon = {
            IconButton(onClick = { showPicker = true }, enabled = enabled, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = "Choose $label")
            }
        }, shape = RoundedCornerShape(14.dp), colors = duewiseTextFieldColors(),
    )
    if (showPicker) {
        val initial = isoDateOrNull(value)?.let(::localDateToPickerMillis) ?: localDateToPickerMillis(LocalDate.now())
        val picker = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { onValueChange(pickerMillisToIso(it)) }
                    showPicker = false
                }) { Text("Use date") }
            },
            dismissButton = {
                Row {
                    if (value.isNotBlank()) TextButton(onClick = { onValueChange(""); showPicker = false }) { Text("Clear") }
                    TextButton(onClick = { showPicker = false }) { Text("Cancel") }
                }
            },
        ) { DatePicker(state = picker, showModeToggle = true) }
    }
}

@Composable
private fun ReminderEditor(draft: ResourceDraft, enabled: Boolean, onChange: (ResourceDraft) -> Unit) {
    var text by remember(draft.id) { mutableStateOf(draft.reminders.joinToString(", ")) }
    fun update(values: List<String>) {
        text = values.joinToString(", ")
        onChange(draft.copy(reminders = values))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Reminder dates", style = MaterialTheme.typography.titleSmall, color = DuewiseTheme.colors.ink)
        Text("Comma-separated ISO dates, or quick offsets from the due date.", style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                onChange(draft.copy(reminders = it.split(',', '\n').map(String::trim).filter(String::isNotEmpty)))
            },
            enabled = enabled, modifier = Modifier.fillMaxWidth(), placeholder = { Text("2026-12-01, 2026-12-04") },
            shape = RoundedCornerShape(14.dp), colors = duewiseTextFieldColors(),
        )
        val dueDate = draft.values["dueDate"].orEmpty()
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf(7L to "+7d", -7L to "−7d", -3L to "−3d", -1L to "−1d").forEach { (offset, label) ->
                SecondaryButton(
                    text = label,
                    enabled = enabled && isoDateOrNull(dueDate) != null,
                    onClick = {
                        shiftIsoDate(dueDate, offset)?.let { shifted -> update((draft.reminders + shifted).distinct().sorted()) }
                    },
                )
            }
            if (draft.reminders.isNotEmpty()) SecondaryButton("Clear", enabled = enabled, onClick = { update(emptyList()) })
        }
    }
}

@Composable
private fun LinkedDocumentsEditor(draft: ResourceDraft, state: AppUiState, enabled: Boolean, onChange: (ResourceDraft) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Receipts & linked documents", style = MaterialTheme.typography.titleSmall, color = DuewiseTheme.colors.ink)
        Text("Select receipts, warranties, manuals, or invoices. The first selection is also the receipt.", style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
        if (state.documents.isEmpty()) {
            StatusPill("Create a document first", PillTone.NEUTRAL)
        } else {
            Column(Modifier.fillMaxWidth().background(DuewiseTheme.colors.panel, RoundedCornerShape(14.dp)).padding(horizontal = 10.dp)) {
                state.documents.forEach { document ->
                    val selected = document.id in draft.documentIds
                    Row(
                        Modifier.fillMaxWidth().height(52.dp).clickable(enabled = enabled) {
                            val next = if (selected) draft.documentIds.filterNot { it == document.id } else draft.documentIds + document.id
                            onChange(draft.copy(documentIds = next, values = draft.values + ("receiptDocumentId" to next.firstOrNull().orEmpty())))
                        }, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = selected, onCheckedChange = null, enabled = enabled)
                        Column {
                            Text(document.title, style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.ink)
                            Text(document.type, style = MaterialTheme.typography.labelSmall, color = DuewiseTheme.colors.muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileEditor(draft: ResourceDraft, state: AppUiState, localImage: Uri?, busy: Boolean, onPick: () -> Unit, onRemove: () -> Unit, onOpenFile: (String, Boolean) -> Unit, onRequestUrl: (String) -> Unit) {
    val path = draft.values["storagePath"].orEmpty()
    val hasAttachment = path.isNotBlank()
    val isInventory = draft.kind == ResourceKind.INVENTORY
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (isInventory) "Item photo" else "Document file", style = MaterialTheme.typography.titleSmall, color = DuewiseTheme.colors.ink)
        if (localImage != null) {
            AsyncImage(model = localImage, contentDescription = "Selected item photo", modifier = Modifier.fillMaxWidth().height(180.dp).background(DuewiseTheme.colors.panel, RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
        } else if (hasAttachment && (isInventory || path.isImagePath())) {
            StoredImage(
                storagePath = path, signedUrls = state.signedUrls, onRequestUrl = onRequestUrl,
                contentDescription = if (isInventory) "Item photo" else "Attached document image",
                modifier = Modifier.fillMaxWidth().height(180.dp).background(DuewiseTheme.colors.panel, RoundedCornerShape(14.dp)),
            )
        }
        if (hasAttachment) {
            Text(path.substringAfterLast('/'), style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
        } else {
            Text(if (isInventory) "Add a clear photo for insurance and identification." else "PDF, image, spreadsheet, or document.", style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(
                text = if (state.uploading) "Uploading…" else if (hasAttachment) "Replace" else if (isInventory) "Choose photo" else "Attach file",
                icon = if (isInventory) Icons.Rounded.Image else Icons.Rounded.AttachFile,
                enabled = !busy, onClick = onPick,
            )
            if (hasAttachment) {
                SecondaryButton("Open", icon = Icons.Rounded.OpenInNew, enabled = !busy, onClick = { onOpenFile(path, false) })
                SecondaryButton("Download", icon = Icons.Rounded.Download, enabled = !busy, onClick = { onOpenFile(path, true) })
                SecondaryButton("Remove", icon = Icons.Rounded.Close, enabled = !busy, onClick = onRemove)
            }
        }
    }
}

private fun editorFields(kind: ResourceKind, state: AppUiState, values: Map<String, String>): List<EditorField> {
    fun options(current: String, configured: List<String>) = if (current.isBlank() || current in configured) configured else listOf(current) + configured
    return when (kind) {
        ResourceKind.TASKS -> listOf(
            EditorField("title", "Title", placeholder = "Passport renewal"),
            EditorField("category", "Category", EditorFieldType.SELECT, options = options(values["category"].orEmpty(), state.options.taskCategories)),
            EditorField("dueDate", "Due date", EditorFieldType.DATE),
            EditorField("status", "Completion", EditorFieldType.SELECT, options = listOf("upcoming", "due soon", "overdue", "completed")),
            EditorField("recurrenceInterval", "Repeat", EditorFieldType.SELECT, options = listOf("none", "weekly", "monthly", "yearly")),
            EditorField("recurrenceEndDate", "Repeat until (optional)", EditorFieldType.DATE),
            EditorField("familyMemberId", "Assigned family member", EditorFieldType.FAMILY),
            EditorField("linkedDocumentId", "Linked document", EditorFieldType.DOCUMENT),
            EditorField("linkedInventoryItemId", "Linked inventory item", EditorFieldType.INVENTORY),
            EditorField("notes", "Notes", EditorFieldType.TEXTAREA, placeholder = "Anything useful to remember"),
        )
        ResourceKind.DOCUMENTS -> listOf(
            EditorField("title", "Title", placeholder = "Passport scan"),
            EditorField("type", "Type", EditorFieldType.SELECT, options = options(values["type"].orEmpty(), state.options.documentTypes)),
            EditorField("ownerName", "Owner name", placeholder = "Person or household"),
            EditorField("familyMemberId", "Assigned family member", EditorFieldType.FAMILY),
            EditorField("issueDate", "Issue date (optional)", EditorFieldType.DATE),
            EditorField("expiryDate", "Expiry date (optional)", EditorFieldType.DATE),
            EditorField("tags", "Tags", placeholder = "travel, identity"),
            EditorField("notes", "Notes", EditorFieldType.TEXTAREA),
        )
        ResourceKind.SUBSCRIPTIONS -> listOf(
            EditorField("name", "Name", placeholder = "Cloud storage"),
            EditorField("category", "Category", EditorFieldType.SELECT, options = options(values["category"].orEmpty(), state.options.subscriptionCategories)),
            EditorField("cost", "Cost", EditorFieldType.NUMBER),
            EditorField("currency", "Currency", placeholder = "USD"),
            EditorField("billingCycle", "Billing cycle", EditorFieldType.SELECT, options = listOf("monthly", "yearly", "weekly")),
            EditorField("nextBillingDate", "Next billing date", EditorFieldType.DATE),
            EditorField("recurrenceInterval", "Repeat", EditorFieldType.SELECT, options = listOf("none", "weekly", "monthly", "yearly")),
            EditorField("recurrenceEndDate", "Repeat until (optional)", EditorFieldType.DATE),
            EditorField("status", "Status", EditorFieldType.SELECT, options = listOf("active", "paused", "cancelled")),
            EditorField("cancellationUrl", "Cancellation URL (optional)", EditorFieldType.URL, placeholder = "https://"),
            EditorField("notes", "Notes", EditorFieldType.TEXTAREA),
        )
        ResourceKind.INVENTORY -> listOf(
            EditorField("name", "Name", placeholder = "Laptop"),
            EditorField("category", "Category", EditorFieldType.SELECT, options = options(values["category"].orEmpty(), state.options.inventoryCategories)),
            EditorField("purchaseDate", "Purchase date", EditorFieldType.DATE),
            EditorField("purchasePrice", "Purchase price (optional)", EditorFieldType.NUMBER),
            EditorField("currency", "Currency", placeholder = "USD"),
            EditorField("warrantyExpiryDate", "Warranty expiry", EditorFieldType.DATE),
            EditorField("notes", "Notes", EditorFieldType.TEXTAREA, placeholder = "Serial number, store, warranty terms, repairs…"),
        )
        ResourceKind.FAMILY -> listOf(
            EditorField("name", "Name", placeholder = "Alex"),
            EditorField("relationship", "Relationship", placeholder = "Partner, child, parent"),
            EditorField("dateOfBirth", "Date of birth (optional)", EditorFieldType.DATE),
            EditorField("notes", "Notes", EditorFieldType.TEXTAREA),
        )
        ResourceKind.LIFE_EVENTS -> listOf(
            EditorField("title", "Title", placeholder = "Graduated from university"),
            EditorField("type", "Type", EditorFieldType.SELECT, options = listOf("graduation", "work", "national service", "wedding", "birth", "death", "relocation", "medical", "property", "legal", "custom")),
            EditorField("date", "Date", EditorFieldType.DATE),
            EditorField("endDate", "End date (optional)", EditorFieldType.DATE),
            EditorField("personName", "Person (optional)"),
            EditorField("familyMemberId", "Linked family member", EditorFieldType.FAMILY),
            EditorField("location", "Location", placeholder = "City, country, venue"),
            EditorField("importance", "Importance", EditorFieldType.SELECT, options = listOf("low", "medium", "high", "landmark")),
            EditorField("privacy", "Privacy", EditorFieldType.SELECT, options = listOf("normal", "sensitive")),
            EditorField("notes", "Story / notes", EditorFieldType.TEXTAREA, placeholder = "What happened, why it mattered, or what to remember"),
        )
        ResourceKind.STREAM -> emptyList()
    }
}

