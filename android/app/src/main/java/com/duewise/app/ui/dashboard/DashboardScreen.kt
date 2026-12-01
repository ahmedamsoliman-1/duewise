package com.duewise.app.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.duewise.app.data.auth.Session
import com.duewise.app.data.model.AttentionItemDto
import com.duewise.app.data.model.ResourceKind
import com.duewise.app.domain.dueLabel
import com.duewise.app.domain.friendlyDate
import com.duewise.app.ui.components.*
import com.duewise.app.ui.state.AppUiState
import com.duewise.app.ui.theme.DuewiseTheme
import java.text.NumberFormat
import java.time.LocalTime
import java.util.Currency
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(state: AppUiState, refreshing: Boolean, onRefresh: () -> Unit, onRetry: () -> Unit, onNavigate: (String) -> Unit) {
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item { DashboardHero(state, onNavigate) }
            item { QuickCounts(state, onNavigate) }
            val dashboard = state.dashboard
            if (dashboard != null) {
                item {
                    SectionHeading("Needs your attention", "The most urgent items across your workspace", action = {
                        TextButton(onClick = { onNavigate(ResourceKind.TASKS.navRoute) }) { Text("Tasks") }
                    })
                }
                if (dashboard.attentionItems.isEmpty()) {
                    item { DuewiseCard { Text("You’re all clear", modifier = Modifier.padding(18.dp), color = DuewiseTheme.colors.muted) } }
                } else {
                    items(dashboard.attentionItems, key = { it.id }) { item -> AttentionCard(item, onNavigate) }
                }
                item {
                    SectionHeading("Upcoming deadlines", "The next dates on your horizon", action = {
                        TextButton(onClick = { onNavigate("timeline") }) { Text("Timeline") }
                    })
                }
                if (dashboard.upcomingDeadlines.isEmpty()) {
                    item { CompactEmpty("No upcoming deadlines", "Add a task or expiry to see it here.") }
                } else {
                    items(dashboard.upcomingDeadlines.take(5), key = { "dashboard-${it.id}" }) { event ->
                        DuewiseCard(onClick = { onNavigate(event.source.toRoute()) }) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CalendarBadge()
                                Column(Modifier.weight(1f)) {
                                    Text(event.title, color = DuewiseTheme.colors.ink, style = MaterialTheme.typography.titleMedium)
                                    Text(event.label.ifBlank { event.source.toLabel() }, color = DuewiseTheme.colors.muted, style = MaterialTheme.typography.bodyMedium)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(friendlyDate(event.date), color = DuewiseTheme.colors.brandStrong, style = MaterialTheme.typography.labelMedium)
                                    Text(dueLabel(event.date), color = DuewiseTheme.colors.muted, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
                item { DashboardSummary(dashboard = dashboard, state = state, onNavigate = onNavigate) }
                item {
                    SectionHeading("Recent documents", action = {
                        TextButton(onClick = { onNavigate(ResourceKind.DOCUMENTS.navRoute) }) { Text("Open vault") }
                    })
                }
                if (dashboard.recentDocuments.isEmpty()) {
                    item { CompactEmpty("Your vault is ready", "Documents you add will appear here.") }
                } else {
                    items(dashboard.recentDocuments.take(4), key = { "recent-${it.id}" }) { document ->
                        DuewiseCard(onClick = { onNavigate(ResourceKind.DOCUMENTS.navRoute) }) {
                            Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icons.Rounded.Description, null, tint = DuewiseTheme.colors.brandStrong, modifier = Modifier.size(26.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(document.title, color = DuewiseTheme.colors.ink, style = MaterialTheme.typography.titleSmall)
                                    Text("${document.type} · ${document.ownerName}", color = DuewiseTheme.colors.muted, style = MaterialTheme.typography.bodyMedium)
                                }
                                document.expiryDate?.let { StatusPill(friendlyDate(it), PillTone.WARNING) }
                            }
                        }
                    }
                }
            } else if (state.dashboardLoad.failed) {
                item {
                    DuewiseCard {
                        EmptyState(
                            title = "Couldn’t load your overview",
                            body = "Check your connection and try again.",
                            icon = Icons.Rounded.WarningAmber,
                            action = { SecondaryButton("Try again", onClick = onRetry) },
                        )
                    }
                }
            } else if (refreshing || state.dashboardLoad.loading) {
                item { LoadingState() }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun DashboardHero(state: AppUiState, onNavigate: (String) -> Unit) {
    val session = state.session as? Session.SignedIn
    val name = (state.profile?.displayName ?: session?.user?.displayName.orEmpty()).ifBlank { "there" }.substringBefore(" ")
    val greeting = when (LocalTime.now().hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    val overdue = state.dashboard?.overdueTasks?.size ?: state.tasks.count { it.status == "overdue" }
    val attention = state.dashboard?.attentionItems?.size ?: 0
    HeroCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Eyebrow(greeting, color = DuewiseTheme.colors.flame, modifier = Modifier.weight(1f))
            EnvironmentBadge()
        }
        Spacer(Modifier.height(9.dp))
        Text("$name, let’s keep life moving.", color = Color.White, style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            if (overdue > 0) "$overdue overdue task${if (overdue == 1) "" else "s"} need a decision. $attention items are surfacing across your workspace."
            else if (attention > 0) "Nothing is overdue. $attention upcoming item${if (attention == 1) " is" else "s are"} worth a look."
            else "Nothing is shouting for attention. Enjoy the clear runway.",
            color = Color(0xFFD5CABE), style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ButtonOnHero("Review tasks") { onNavigate(ResourceKind.TASKS.navRoute) }
            ButtonOnHero("Open timeline") { onNavigate("timeline") }
        }
    }
}

@Composable
private fun ButtonOnHero(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.height(42.dp), colors = androidx.compose.material3.ButtonDefaults.textButtonColors(containerColor = Color.White.copy(alpha = 0.10f), contentColor = Color.White), shape = RoundedCornerShape(14.dp)) {
        Text(text)
        Spacer(Modifier.width(5.dp))
        Icon(Icons.Rounded.ArrowForward, null, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun QuickCounts(state: AppUiState, onNavigate: (String) -> Unit) {
    val cards = listOf(
        CountCard(ResourceKind.TASKS, Icons.Rounded.TaskAlt, state.count(ResourceKind.TASKS), "Tasks"),
        CountCard(ResourceKind.DOCUMENTS, Icons.Rounded.Description, state.count(ResourceKind.DOCUMENTS), "Documents"),
        CountCard(ResourceKind.SUBSCRIPTIONS, Icons.Rounded.Subscriptions, state.count(ResourceKind.SUBSCRIPTIONS), "Renewals"),
        CountCard(ResourceKind.INVENTORY, Icons.Rounded.Inventory2, state.count(ResourceKind.INVENTORY), "Inventory"),
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(cards, key = { it.kind.navRoute }) { card ->
            DuewiseCard(onClick = { onNavigate(card.kind.navRoute) }, modifier = Modifier.width(132.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Icon(card.icon, null, tint = DuewiseTheme.colors.brandStrong, modifier = Modifier.size(23.dp))
                    Spacer(Modifier.height(14.dp))
                    Text(card.count.toString(), style = MaterialTheme.typography.headlineMedium, color = DuewiseTheme.colors.ink)
                    Text(card.label, style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
                }
            }
        }
    }
}

private data class CountCard(val kind: ResourceKind, val icon: ImageVector, val count: Int, val label: String)

internal fun formatMonthlySpend(amount: Double, currencyCode: String, locale: Locale = Locale.getDefault()): String = try {
    NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance(currencyCode)
    }.format(amount)
} catch (_: IllegalArgumentException) {
    "$currencyCode ${NumberFormat.getNumberInstance(locale).format(amount)}"
}

@Composable
private fun AttentionCard(item: AttentionItemDto, onNavigate: (String) -> Unit) {
    DuewiseCard(onClick = { onNavigate(item.source.toRoute()) }) {
        Row(Modifier.padding(15.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                Icon(
                    when (item.severity) { "critical", "high" -> Icons.Rounded.WarningAmber; else -> Icons.Rounded.CalendarMonth },
                    contentDescription = null, tint = if (item.severity == "critical" || item.severity == "high") DuewiseTheme.colors.danger else DuewiseTheme.colors.brandStrong,
                    modifier = Modifier.size(25.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    StatusPill(item.severity, toneForStatus(item.severity))
                    StatusPill(item.source.toLabel(), PillTone.NEUTRAL)
                }
                Text(item.title, style = MaterialTheme.typography.titleMedium, color = DuewiseTheme.colors.ink)
                Text(item.reason, style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
                item.relatedName?.takeIf { it.isNotBlank() }?.let { Text("For $it", style = MaterialTheme.typography.labelMedium, color = DuewiseTheme.colors.brandStrong) }
            }
            Icon(Icons.Rounded.ArrowForward, null, tint = DuewiseTheme.colors.muted, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
private fun CalendarBadge() {
    Box(Modifier.size(42.dp).background(DuewiseTheme.colors.brandSoft, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.CalendarMonth, null, tint = DuewiseTheme.colors.brandStrong, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun DashboardSummary(dashboard: com.duewise.app.data.model.DashboardDto, state: AppUiState, onNavigate: (String) -> Unit) {
    val money = formatMonthlySpend(dashboard.monthlySpend, state.subscriptions.firstOrNull()?.currency ?: "USD")
    DuewiseCard {
        Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeading("This month at a glance")
            DetailRow("Overdue tasks", dashboard.overdueTasks.size.toString(), modifier = Modifier.clickable { onNavigate(ResourceKind.TASKS.navRoute) })
            DetailRow("Expiring documents", dashboard.documentsExpiringSoon.size.toString(), modifier = Modifier.clickable { onNavigate(ResourceKind.DOCUMENTS.navRoute) })
            DetailRow("Renewals this month", dashboard.renewalsThisMonth.size.toString(), modifier = Modifier.clickable { onNavigate(ResourceKind.SUBSCRIPTIONS.navRoute) })
            DetailRow("Monthly equivalent spend", money, modifier = Modifier.clickable { onNavigate(ResourceKind.SUBSCRIPTIONS.navRoute) })
        }
    }
}

@Composable
private fun CompactEmpty(title: String, body: String) {
    DuewiseCard {
        Column(Modifier.padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = DuewiseTheme.colors.ink)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
        }
    }
}

internal fun String.toRoute(): String = when (this) {
    "document" -> ResourceKind.DOCUMENTS.navRoute
    "subscription" -> ResourceKind.SUBSCRIPTIONS.navRoute
    "inventory" -> ResourceKind.INVENTORY.navRoute
    "lifeEvent" -> ResourceKind.LIFE_EVENTS.navRoute
    else -> ResourceKind.TASKS.navRoute
}

internal fun String.toLabel(): String = when (this) {
    "document" -> "Document"
    "subscription" -> "Subscription"
    "inventory" -> "Inventory"
    "lifeEvent" -> "Life event"
    "task" -> "Task"
    else -> replaceFirstChar(Char::uppercase)
}
