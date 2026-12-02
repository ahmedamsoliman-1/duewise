package com.duewise.app.ui.resources

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.duewise.app.data.model.ResourceKind
import com.duewise.app.data.model.TaskDto
import com.duewise.app.data.repository.ResourceDraft
import com.duewise.app.domain.dueLabel
import com.duewise.app.domain.friendlyDate
import com.duewise.app.ui.components.*
import com.duewise.app.ui.state.AppUiState
import com.duewise.app.ui.state.AppViewModel
import com.duewise.app.ui.theme.DuewiseTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResourceScreen(
    kind: ResourceKind,
    state: AppUiState,
    viewModel: AppViewModel,
    onBack: (() -> Unit)? = null,
    onOpenFile: (String, Boolean) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }
    var editor by remember { mutableStateOf<ResourceDraft?>(null) }
    var deleting by remember { mutableStateOf<ResourceCardModel?>(null) }
    val allCards = cardsFor(kind, state)
    val cards = allCards.filter { it.matches(query, filter) }
    val loadState = state.loadState(kind)
    val icon = resourceIcon(kind)

    Scaffold(
        containerColor = Color.Transparent,
        // The parent shell consumes display cutouts/status bars before hosting this screen.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editor = emptyDraft(kind, state) },
                expanded = true,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("New ${kind.singular}") },
                containerColor = DuewiseTheme.colors.brandStrong,
                contentColor = DuewiseTheme.colors.onAccent,
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = viewModel::refreshAll,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 94.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    ScreenHeader(
                        title = kind.title,
                        subtitle = kind.description,
                        eyebrow = if (onBack == null) null else "More",
                        onBack = onBack,
                    )
                }
                item { SearchField(query, { query = it }, "Search ${kind.title.lowercase()}") }
                item {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.FilterList, null, tint = DuewiseTheme.colors.muted, modifier = Modifier.size(19.dp))
                        filtersFor(kind, state).forEach { label ->
                            FilterChip(
                                selected = filter == label,
                                onClick = { filter = label },
                                label = { Text(label.replaceFirstChar(Char::uppercase)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = DuewiseTheme.colors.surface,
                                    labelColor = DuewiseTheme.colors.muted,
                                    selectedContainerColor = DuewiseTheme.colors.brandSoft,
                                    selectedLabelColor = DuewiseTheme.colors.brandStrong,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true, selected = filter == label,
                                    borderColor = DuewiseTheme.colors.line,
                                    selectedBorderColor = DuewiseTheme.colors.brand.copy(alpha = 0.45f),
                                ),
                            )
                        }
                    }
                }
                when {
                    loadState.loading && !loadState.hasResource -> {
                        item { LoadingState("Loading ${kind.title.lowercase()}…") }
                    }
                    loadState.failed && !loadState.hasResource -> {
                        item {
                            DuewiseCard {
                                EmptyState(
                                    title = "Couldn’t load ${kind.title.lowercase()}",
                                    body = "Check your connection and try again.",
                                    icon = Icons.Rounded.WarningAmber,
                                    action = { SecondaryButton("Try again", onClick = { viewModel.retryResource(kind) }) },
                                )
                            }
                        }
                    }
                    cards.isEmpty() -> {
                        item {
                            DuewiseCard {
                                EmptyState(
                                    title = if (allCards.isEmpty()) emptyTitle(kind) else "No matches",
                                    body = if (allCards.isEmpty()) emptyBody(kind) else "Try another search or clear the selected filter.",
                                    icon = icon,
                                    action = if (allCards.isEmpty()) {
                                        { SecondaryButton("Create ${kind.singular}", icon = Icons.Rounded.Add, onClick = { editor = emptyDraft(kind, state) }) }
                                    } else null,
                                )
                            }
                        }
                    }
                    else -> {
                        items(cards, key = { "${kind.navRoute}-${it.id}" }) { item ->
                            ResourceCard(
                                kind = kind,
                                item = item,
                                state = state,
                                viewModel = viewModel,
                                onEdit = { editor = editDraft(kind, item.raw, state) },
                                onDelete = { deleting = item },
                                onOpenFile = onOpenFile,
                            )
                        }
                    }
                }
            }
        }
    }

    editor?.let { draft ->
        ResourceEditor(
            draft = draft,
            state = state,
            viewModel = viewModel,
            onChange = { editor = it },
            onDismiss = { editor = null },
            onOpenFile = onOpenFile,
        )
    }
    deleting?.let { item ->
        ConfirmDialog(
            title = "Delete this ${kind.singular}?",
            body = "“${item.title}” will be removed from your Duewise workspace. This cannot be undone.",
            busy = state.saving,
            onDismiss = { deleting = null },
            onConfirm = { viewModel.delete(kind, item.id) { deleting = null } },
        )
    }
}

@Composable
private fun ResourceCard(
    kind: ResourceKind,
    item: ResourceCardModel,
    state: AppUiState,
    viewModel: AppViewModel,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenFile: (String, Boolean) -> Unit,
) {
    val c = DuewiseTheme.colors
    val completed = kind == ResourceKind.TASKS && (item.raw as TaskDto).status == "completed"
    DuewiseCard(onClick = onEdit) {
        Column {
            if (!item.storagePath.isNullOrBlank() && item.image && (kind == ResourceKind.DOCUMENTS || kind == ResourceKind.INVENTORY)) {
                StoredImage(
                    storagePath = item.storagePath,
                    signedUrls = state.signedUrls,
                    onRequestUrl = viewModel::requestSignedUrl,
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxWidth().height(if (kind == ResourceKind.INVENTORY) 156.dp else 108.dp),
                )
            }
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    if (kind == ResourceKind.TASKS) {
                        Checkbox(
                            checked = completed,
                            onCheckedChange = { checked -> viewModel.setTaskCompleted(item.raw as TaskDto, checked) },
                            enabled = !state.saving,
                            modifier = Modifier.size(48.dp),
                            colors = CheckboxDefaults.colors(checkedColor = c.success, checkmarkColor = Color.White),
                        )
                    } else {
                        Icon(resourceIcon(kind), contentDescription = null, tint = c.brandStrong, modifier = Modifier.padding(top = 4.dp).size(26.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.title,
                            style = MaterialTheme.typography.titleLarge,
                            color = if (completed) c.muted else c.ink,
                            textDecoration = if (completed) TextDecoration.LineThrough else null,
                        )
                        if (item.subtitle.isNotBlank()) {
                            Text(item.subtitle, color = c.muted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) { Icon(Icons.Rounded.Edit, "Edit ${item.title}", tint = c.muted, modifier = Modifier.size(20.dp)) }
                    IconButton(onClick = onDelete, enabled = !state.saving, modifier = Modifier.size(48.dp)) { Icon(Icons.Rounded.DeleteOutline, "Delete ${item.title}", tint = c.danger, modifier = Modifier.size(20.dp)) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    item.status?.let { StatusPill(it, toneForStatus(it)) }
                    item.date?.let { date ->
                        StatusPill(if (kind == ResourceKind.TASKS) dueLabel(date) else friendlyDate(date), if (kind == ResourceKind.TASKS) toneForStatus(item.status.orEmpty()) else PillTone.NEUTRAL)
                    }
                    item.badges.forEach { StatusPill(it, PillTone.BRAND) }
                }
                if (item.details.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) { item.details.take(4).forEach { (label, value) -> DetailRow(label, value) } }
                }
                item.notes?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = c.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                item.storagePath?.takeIf { it.isNotBlank() }?.let { path ->
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton("Open ${if (kind == ResourceKind.INVENTORY) "photo" else "file"}", icon = Icons.Rounded.OpenInNew, onClick = { onOpenFile(path, false) })
                        SecondaryButton("Download", icon = Icons.Rounded.Download, onClick = { onOpenFile(path, true) })
                    }
                }
                if (kind == ResourceKind.TASKS && completed) {
                    Text("Uncheck to reopen this task", color = c.muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

private fun resourceIcon(kind: ResourceKind): ImageVector = when (kind) {
    ResourceKind.TASKS -> Icons.Rounded.TaskAlt
    ResourceKind.DOCUMENTS -> Icons.Rounded.Description
    ResourceKind.SUBSCRIPTIONS -> Icons.Rounded.Subscriptions
    ResourceKind.INVENTORY -> Icons.Rounded.Inventory2
    ResourceKind.FAMILY -> Icons.Rounded.FamilyRestroom
    ResourceKind.LIFE_EVENTS -> Icons.Rounded.WorkspacePremium
    ResourceKind.STREAM -> Icons.Rounded.RadioButtonUnchecked
}

private fun emptyTitle(kind: ResourceKind) = when (kind) {
    ResourceKind.TASKS -> "No deadlines yet"
    ResourceKind.DOCUMENTS -> "Your vault is empty"
    ResourceKind.SUBSCRIPTIONS -> "No recurring payments tracked"
    ResourceKind.INVENTORY -> "No inventory items yet"
    ResourceKind.FAMILY -> "No family members yet"
    ResourceKind.LIFE_EVENTS -> "No life events yet"
    ResourceKind.STREAM -> "Your stream is ready"
}

private fun emptyBody(kind: ResourceKind) = when (kind) {
    ResourceKind.TASKS -> "Add passports, registrations, renewals, appointments, and bills for Future You."
    ResourceKind.DOCUMENTS -> "Start with IDs, leases, policies, receipts, and warranties. Files stay in your user-scoped storage."
    ResourceKind.SUBSCRIPTIONS -> "Track subscriptions and memberships to understand recurring spend before renewal day."
    ResourceKind.INVENTORY -> "Add valuable items while their receipts and warranty details are still easy to find."
    ResourceKind.FAMILY -> "Add household members to assign tasks, documents, and milestones to the right person."
    ResourceKind.LIFE_EVENTS -> "Capture graduations, work, moves, service, weddings, births, and the moments that matter."
    ResourceKind.STREAM -> "Send your first thought, image, or document."
}
