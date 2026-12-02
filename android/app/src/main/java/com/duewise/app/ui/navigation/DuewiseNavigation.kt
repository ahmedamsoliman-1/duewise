package com.duewise.app.ui.navigation

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.duewise.app.data.auth.Session
import com.duewise.app.data.model.ResourceKind
import com.duewise.app.ui.auth.MfaScreen
import com.duewise.app.ui.auth.MfaStatusErrorScreen
import com.duewise.app.ui.auth.SignedOutScreen
import com.duewise.app.ui.components.AmbientBackground
import com.duewise.app.ui.components.DuewiseCard
import com.duewise.app.ui.components.EmptyState
import com.duewise.app.ui.components.Eyebrow
import com.duewise.app.ui.components.LoadingState
import com.duewise.app.ui.components.ScreenHeader
import com.duewise.app.ui.components.SecondaryButton
import com.duewise.app.ui.dashboard.DashboardScreen
import com.duewise.app.ui.files.FileViewer
import com.duewise.app.ui.files.FileViewerTarget
import com.duewise.app.ui.profile.ProfileScreen
import com.duewise.app.ui.resources.ResourceScreen
import com.duewise.app.ui.settings.SettingsScreen
import com.duewise.app.ui.state.AppUiState
import com.duewise.app.ui.state.AppViewModel
import com.duewise.app.ui.stream.StreamScreen
import com.duewise.app.ui.theme.DuewiseTheme
import com.duewise.app.ui.timeline.TimelineScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

object Routes {
    const val DASHBOARD = "dashboard"
    const val STREAM = "stream"
    const val TASKS = "tasks"
    const val DOCUMENTS = "documents"
    const val SUBSCRIPTIONS = "subscriptions"
    const val INVENTORY = "inventory"
    const val FAMILY = "family"
    const val LIFE_EVENTS = "life-events"
    const val TIMELINE = "timeline"
    const val PROFILE = "profile"
    const val SETTINGS = "settings"
}

@Composable
fun DuewiseNavigation(state: AppUiState, viewModel: AppViewModel, onExport: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val message = state.error ?: state.notice
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message, withDismissAction = true)
            viewModel.dismissMessage()
        }
    }
    LaunchedEffect(state.session) {
        if (state.session is Session.SignedIn) viewModel.openSession()
    }
    Box(Modifier.fillMaxSize()) {
        AmbientBackground()
        when (state.session) {
            Session.Loading -> Box(Modifier.fillMaxSize().safeDrawingPadding()) { LoadingState() }
            Session.SignedOut, Session.Expired -> Box(Modifier.fillMaxSize().safeDrawingPadding()) { SignedOutScreen(state, viewModel) }
            is Session.MfaRequired -> Box(Modifier.fillMaxSize().safeDrawingPadding()) { MfaScreen(state, viewModel) }
            is Session.SignedIn -> when {
                state.sessionCheckFailed -> Box(Modifier.fillMaxSize().safeDrawingPadding()) { MfaStatusErrorScreen(state, viewModel) }
                !state.loaded -> Box(Modifier.fillMaxSize().safeDrawingPadding()) { LoadingState() }
                else -> SignedInShell(state, viewModel, snackbar, onExport)
            }
        }
        if (state.session !is Session.SignedIn) {
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
        }
    }
}

private data class PrimaryTab(val route: String, val label: String, val icon: ImageVector)
private data class MoreDestination(val route: String, val title: String, val subtitle: String, val icon: ImageVector)

private val primaryTabs = listOf(
    PrimaryTab(Routes.DASHBOARD, "Dashboard", Icons.Rounded.Dashboard),
    PrimaryTab(Routes.STREAM, "Stream", Icons.Rounded.ChatBubbleOutline),
    PrimaryTab(Routes.TASKS, "Tasks", Icons.Rounded.TaskAlt),
    PrimaryTab(Routes.DOCUMENTS, "Documents", Icons.Rounded.Description),
)

private val moreDestinations = listOf(
    MoreDestination(Routes.SUBSCRIPTIONS, "Subscriptions", "Recurring spend and upcoming renewals", Icons.Rounded.Subscriptions),
    MoreDestination(Routes.INVENTORY, "Inventory", "Items, photos, receipts, and warranties", Icons.Rounded.Inventory2),
    MoreDestination(Routes.FAMILY, "Family", "Household people and assignments", Icons.Rounded.FamilyRestroom),
    MoreDestination(Routes.LIFE_EVENTS, "Life Events", "Milestones, chapters, and memories", Icons.Rounded.WorkspacePremium),
    MoreDestination(Routes.TIMELINE, "Timeline", "Every date in one clear view", Icons.Rounded.CalendarMonth),
    MoreDestination(Routes.PROFILE, "Profile", "Account, workspace counts, and data export", Icons.Rounded.Person),
    MoreDestination(Routes.SETTINGS, "Settings", "Theme, options, notifications, and backend", Icons.Rounded.Settings),
)

@Composable
private fun SignedInShell(state: AppUiState, viewModel: AppViewModel, snackbar: SnackbarHostState, onExport: () -> Unit) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: Routes.DASHBOARD
    var moreOpen by remember { mutableStateOf(false) }
    var viewerTarget by remember { mutableStateOf<FileViewerTarget?>(null) }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(currentRoute, state.session) {
        viewModel.openRoute(currentRoute)
    }

    fun navigate(route: String) {
        moreOpen = false
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    fun openFile(path: String, download: Boolean) {
        if (!download) {
            moreOpen = false
            viewerTarget = FileViewerTarget(path = path)
            return
        }
        scope.launch {
            try {
                val url = viewModel.resolveSignedUrl(path, download)
                uriHandler.openUri(url)
            } catch (error: CancellationException) {
                throw error
            } catch (_: ActivityNotFoundException) {
                viewModel.showError("No app is available to open this file.")
            } catch (_: Exception) {
                // Repository errors are already mapped and displayed by resolveSignedUrl.
            }
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = 82.dp)) },
        bottomBar = {
            NavigationBar(containerColor = DuewiseTheme.colors.surface, tonalElevation = 0.dp) {
                primaryTabs.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = { navigate(tab.route) },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                        colors = duewiseNavigationColors(),
                    )
                }
                NavigationBarItem(
                    selected = moreDestinations.any { it.route == currentRoute },
                    onClick = { moreOpen = true },
                    icon = { Icon(Icons.Rounded.MoreHoriz, contentDescription = null) },
                    label = { Text("More") },
                    colors = duewiseNavigationColors(),
                )
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.DASHBOARD,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                // Content stays clear of status bars/cutouts; backgrounds still draw behind them.
                // The bottom navigation and resource FAB handle their own system-bar insets.
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            composable(Routes.DASHBOARD) { DashboardScreen(state, state.refreshing, viewModel::refreshAll, viewModel::refreshDashboard, ::navigate) }
            composable(Routes.STREAM) { StreamScreen(state, viewModel, ::openFile) }
            composable(Routes.TASKS) { ResourceScreen(ResourceKind.TASKS, state, viewModel, onOpenFile = ::openFile) }
            composable(Routes.DOCUMENTS) { ResourceScreen(ResourceKind.DOCUMENTS, state, viewModel, onOpenFile = ::openFile) }
            composable(Routes.SUBSCRIPTIONS) { ResourceScreen(ResourceKind.SUBSCRIPTIONS, state, viewModel, onBack = { navController.popBackStack() }, onOpenFile = ::openFile) }
            composable(Routes.INVENTORY) { ResourceScreen(ResourceKind.INVENTORY, state, viewModel, onBack = { navController.popBackStack() }, onOpenFile = ::openFile) }
            composable(Routes.FAMILY) { ResourceScreen(ResourceKind.FAMILY, state, viewModel, onBack = { navController.popBackStack() }, onOpenFile = ::openFile) }
            composable(Routes.LIFE_EVENTS) { ResourceScreen(ResourceKind.LIFE_EVENTS, state, viewModel, onBack = { navController.popBackStack() }, onOpenFile = ::openFile) }
            composable(Routes.TIMELINE) {
                when {
                    state.timelineLoad.loading && !state.timelineLoad.hasResource -> LoadingState("Loading timeline…")
                    state.timelineLoad.failed && !state.timelineLoad.hasResource -> {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                            ScreenHeader(
                                title = "Timeline",
                                subtitle = "Every deadline, renewal, warranty, and life chapter in one view.",
                                eyebrow = "Your life in order",
                                onBack = { navController.popBackStack() },
                            )
                            Spacer(Modifier.height(16.dp))
                            DuewiseCard {
                                EmptyState(
                                    title = "Couldn’t load your timeline",
                                    body = "Check your connection and try again.",
                                    icon = Icons.Rounded.WarningAmber,
                                    action = { SecondaryButton("Try again", onClick = viewModel::refreshTimeline) },
                                )
                            }
                        }
                    }
                    else -> TimelineScreen(state, viewModel::refreshAll, onBack = { navController.popBackStack() }, onNavigate = ::navigate)
                }
            }
            composable(Routes.PROFILE) { ProfileScreen(state, onBack = { navController.popBackStack() }, onNavigate = ::navigate, onExport = onExport) }
            composable(Routes.SETTINGS) { SettingsScreen(state, viewModel, onBack = { navController.popBackStack() }) }
        }
    }
    if (moreOpen) {
        MoreSheet(
            state = state,
            onDismiss = { moreOpen = false },
            onNavigate = ::navigate,
        )
    }
    viewerTarget?.let { target ->
        FileViewer(
            target = target,
            onClose = { viewerTarget = null },
        )
    }
}

@Composable
private fun duewiseNavigationColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = DuewiseTheme.colors.brandStrong,
    selectedTextColor = DuewiseTheme.colors.brandStrong,
    indicatorColor = DuewiseTheme.colors.brandSoft,
    unselectedIconColor = DuewiseTheme.colors.muted,
    unselectedTextColor = DuewiseTheme.colors.muted,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreSheet(state: AppUiState, onDismiss: () -> Unit, onNavigate: (String) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DuewiseTheme.colors.background,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                Eyebrow("Everything else")
                Text("More from Duewise", style = MaterialTheme.typography.headlineMedium, color = DuewiseTheme.colors.ink)
                Text("The rest of your life, still in one place.", style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
            }
            moreDestinations.forEach { destination ->
                DuewiseCard(onClick = { onNavigate(destination.route) }) {
                    Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(destination.icon, null, tint = DuewiseTheme.colors.brandStrong, modifier = Modifier.size(27.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(destination.title, style = MaterialTheme.typography.titleMedium, color = DuewiseTheme.colors.ink)
                            Text(destination.subtitle, style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
                        }
                        val count = when (destination.route) {
                            Routes.SUBSCRIPTIONS -> state.subscriptions.size
                            Routes.INVENTORY -> state.inventory.size
                            Routes.FAMILY -> state.family.size
                            Routes.LIFE_EVENTS -> state.lifeEvents.size
                            else -> null
                        }
                        if (count != null) {
                            Text(count.toString(), color = DuewiseTheme.colors.muted, style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.width(8.dp))
                        }
                        Icon(Icons.Rounded.ArrowForward, null, tint = DuewiseTheme.colors.muted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
