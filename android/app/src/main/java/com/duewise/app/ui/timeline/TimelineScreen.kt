package com.duewise.app.ui.timeline

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.duewise.app.data.model.TimelineEventDto
import com.duewise.app.domain.friendlyDate
import com.duewise.app.domain.isoDateOrNull
import com.duewise.app.domain.monthLabel
import com.duewise.app.ui.components.*
import com.duewise.app.ui.dashboard.toLabel
import com.duewise.app.ui.dashboard.toRoute
import com.duewise.app.ui.state.AppUiState
import com.duewise.app.ui.theme.DuewiseTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineScreen(state: AppUiState, onRefresh: () -> Unit, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    var filter by rememberSaveable { mutableStateOf("All") }
    val sources = listOf("All", "task", "document", "subscription", "inventory", "lifeEvent")
    val filtered = state.timeline.filter { filter == "All" || it.source == filter }
    val grouped = filtered.groupBy { event ->
        val date = isoDateOrNull(event.date)
        date?.year?.times(100)?.plus(date.monthValue) ?: 0
    }.toList().sortedByDescending { it.first }

    PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ScreenHeader(
                    title = "Timeline",
                    subtitle = "Every deadline, renewal, warranty, and life chapter in one view.",
                    eyebrow = "Your life in order",
                    onBack = onBack,
                )
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sources.forEach { source ->
                        FilterChip(
                            selected = filter == source,
                            onClick = { filter = source },
                            label = { Text(source.toLabel()) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = DuewiseTheme.colors.surface,
                                labelColor = DuewiseTheme.colors.muted,
                                selectedContainerColor = DuewiseTheme.colors.brandSoft,
                                selectedLabelColor = DuewiseTheme.colors.brandStrong,
                            ),
                        )
                    }
                }
            }
            if (grouped.isEmpty()) {
                item {
                    DuewiseCard {
                        EmptyState(
                            title = if (state.timeline.isEmpty()) "Your timeline starts here" else "No matching events",
                            body = if (state.timeline.isEmpty()) "Add tasks, document expiries, subscriptions, warranties, or life events to bring it to life." else "Choose another source filter.",
                            icon = Icons.Rounded.CalendarMonth,
                        )
                    }
                }
            } else {
                grouped.forEach { (_, events) ->
                    item(key = "month-${events.firstOrNull()?.date}") {
                        Text(
                            monthLabel(events.first().date),
                            style = MaterialTheme.typography.titleLarge,
                            color = DuewiseTheme.colors.ink,
                            modifier = Modifier.padding(top = 10.dp, start = 4.dp),
                        )
                    }
                    items(events.sortedByDescending { it.date }, key = { "timeline-${it.id}-${it.date}" }) { event ->
                        TimelineCard(event = event, onClick = { onNavigate(event.source.toRoute()) })
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineCard(event: TimelineEventDto, onClick: () -> Unit) {
    DuewiseCard(onClick = onClick) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(sourceIcon(event.source), null, tint = DuewiseTheme.colors.brandStrong, modifier = Modifier.size(28.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    StatusPill(event.source.toLabel(), PillTone.BRAND)
                    event.importance?.takeIf { it.isNotBlank() }?.let { StatusPill(it, toneForStatus(it)) }
                }
                Text(event.title, color = DuewiseTheme.colors.ink, style = MaterialTheme.typography.titleMedium)
                Text(event.label.ifBlank { friendlyDate(event.date) }, color = DuewiseTheme.colors.muted, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(friendlyDate(event.date) + (event.endDate?.takeIf { it.isNotBlank() }?.let { " → ${friendlyDate(it)}" } ?: ""), color = DuewiseTheme.colors.brandStrong, style = MaterialTheme.typography.labelMedium)
                }
                event.personName?.takeIf { it.isNotBlank() }?.let {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Person, null, tint = DuewiseTheme.colors.muted, modifier = Modifier.size(15.dp))
                        Text(it, color = DuewiseTheme.colors.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                event.location?.takeIf { it.isNotBlank() }?.let {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LocationOn, null, tint = DuewiseTheme.colors.muted, modifier = Modifier.size(15.dp))
                        Text(it, color = DuewiseTheme.colors.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Icon(Icons.Rounded.ArrowForward, contentDescription = "Open ${event.source.toLabel()}", tint = DuewiseTheme.colors.muted, modifier = Modifier.size(19.dp))
        }
    }
}

private fun sourceIcon(source: String): ImageVector = when (source) {
    "document" -> Icons.Rounded.Description
    "subscription" -> Icons.Rounded.Subscriptions
    "inventory" -> Icons.Rounded.Inventory2
    "lifeEvent" -> Icons.Rounded.WorkspacePremium
    else -> Icons.Rounded.TaskAlt
}
