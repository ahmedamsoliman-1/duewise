package com.duewise.app.ui.state

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duewise.app.BuildConfig
import com.duewise.app.data.api.ApiException
import com.duewise.app.data.auth.AuthRepository
import com.duewise.app.data.auth.Session
import com.duewise.app.data.local.DisplayPreferences
import com.duewise.app.data.model.*
import com.duewise.app.data.repository.DuewiseRepository
import com.duewise.app.data.repository.ResourceDraft
import com.duewise.app.data.repository.UploadedAsset
import com.duewise.app.data.repository.validateResourceDraft
import com.duewise.app.domain.friendlyThrowable
import com.duewise.app.ui.theme.ThemePreference
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject

private const val SIGNED_URL_CACHE_MS = 45_000L

data class DataLoadState(
    val loading: Boolean = false,
    val hasResource: Boolean = false,
    val failed: Boolean = false,
)

data class AppUiState(
    val session: Session = Session.Loading,
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val loaded: Boolean = false,
    val refreshing: Boolean = false,
    val dashboardLoad: DataLoadState = DataLoadState(),
    val timelineLoad: DataLoadState = DataLoadState(),
    val resourceLoads: Map<ResourceKind, DataLoadState> = emptyMap(),
    val authBusy: Boolean = false,
    val authError: String? = null,
    val sessionChecking: Boolean = false,
    val sessionCheckFailed: Boolean = false,
    val saving: Boolean = false,
    val uploading: Boolean = false,
    val exporting: Boolean = false,
    val dashboard: DashboardDto? = null,
    val timeline: List<TimelineEventDto> = emptyList(),
    val tasks: List<TaskDto> = emptyList(),
    val documents: List<DocumentDto> = emptyList(),
    val subscriptions: List<SubscriptionDto> = emptyList(),
    val inventory: List<InventoryDto> = emptyList(),
    val family: List<FamilyMemberDto> = emptyList(),
    val lifeEvents: List<LifeEventDto> = emptyList(),
    val stream: List<StreamItemDto> = emptyList(),
    val profile: UserProfileDto? = null,
    val options: WorkspaceOptions = DefaultWorkspaceOptions,
    val notifications: NotificationsPrefs = NotificationsPrefs(),
    val signedUrls: Map<String, String> = emptyMap(),
    val error: String? = null,
    val notice: String? = null,
) {
    fun loadState(kind: ResourceKind): DataLoadState = resourceLoads[kind] ?: DataLoadState()

    fun count(kind: ResourceKind): Int = when (kind) {
        ResourceKind.TASKS -> tasks.size
        ResourceKind.DOCUMENTS -> documents.size
        ResourceKind.SUBSCRIPTIONS -> subscriptions.size
        ResourceKind.INVENTORY -> inventory.size
        ResourceKind.FAMILY -> family.size
        ResourceKind.LIFE_EVENTS -> lifeEvents.size
        ResourceKind.STREAM -> stream.size
    }
}

private sealed interface LoadTarget {
    data object Dashboard : LoadTarget
    data object Timeline : LoadTarget
    data class Resource(val kind: ResourceKind) : LoadTarget
}

private fun AppUiState.updateLoad(target: LoadTarget?, update: (DataLoadState) -> DataLoadState): AppUiState = when (target) {
    LoadTarget.Dashboard -> copy(dashboardLoad = update(dashboardLoad))
    LoadTarget.Timeline -> copy(timelineLoad = update(timelineLoad))
    is LoadTarget.Resource -> copy(
        resourceLoads = resourceLoads + (target.kind to update(loadState(target.kind))),
    )
    null -> this
}

@HiltViewModel
class AppViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val repository: DuewiseRepository,
    private val preferences: DisplayPreferences,
    private val json: Json,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = mutableState.asStateFlow()
    private val imageRequests = mutableSetOf<String>()
    private val signedUrlTimes = mutableMapOf<String, Long>()
    private var preparedUid: String? = null
    private var sessionPreparing = false
    private var refreshJob: Job? = null
    private var dashboardVersion = 0L
    private var timelineVersion = 0L
    private val resourceVersions = mutableMapOf<ResourceKind, Long>()
    private val staleResources = mutableSetOf<ResourceKind>()
    private var dashboardStale = true
    private var timelineStale = true
    private var activeRoute: String? = null

    init {
        viewModelScope.launch {
            preferences.theme.collectLatest { theme -> mutableState.update { it.copy(theme = theme) } }
        }
        viewModelScope.launch {
            auth.session.collectLatest { session ->
                if (session is Session.SignedOut || session is Session.Expired) {
                    refreshJob?.cancel()
                    preparedUid = null
                    sessionPreparing = false
                    imageRequests.clear()
                    signedUrlTimes.clear()
                    staleResources.clear()
                    dashboardStale = true
                    timelineStale = true
                    mutableState.update {
                        AppUiState(
                            session = session,
                            theme = it.theme,
                            error = if (session is Session.Expired) "Your session has expired. Please sign in again." else null,
                        )
                    }
                } else {
                    mutableState.update { it.copy(session = session) }
                }
            }
        }
    }

    val googleSupported: Boolean get() = auth.googleSupported

    /** Called from a LaunchedEffect tied to the authenticated session. */
    fun openSession() {
        val session = mutableState.value.session as? Session.SignedIn ?: return
        if (sessionPreparing || (preparedUid == session.user.uid && mutableState.value.loaded)) return
        sessionPreparing = true
        mutableState.update { it.copy(sessionChecking = true, sessionCheckFailed = false) }
        viewModelScope.launch {
            try {
                auth.finishSignIn()
                if (mutableState.value.session is Session.SignedIn) {
                    preparedUid = session.user.uid
                    refreshAll()
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                // An unknown MFA result must never leave an empty, apparently unlocked workspace.
                // The BFF remains authoritative; this screen offers a status retry without an unnecessary OTP.
                mutableState.update { it.copy(sessionCheckFailed = true) }
            } finally {
                sessionPreparing = false
                mutableState.update { it.copy(sessionChecking = false) }
            }
        }
    }

    fun refreshAll() {
        if (!BuildConfig.FIREBASE_ENABLED) {
            mutableState.update { seededPreview(it).copy(loaded = true, refreshing = false) }
            return
        }
        if (mutableState.value.refreshing || mutableState.value.session !is Session.SignedIn) return
        mutableState.update { it.copy(refreshing = true, error = null) }
        refreshJob = viewModelScope.launch {
            try {
                supervisorScope {
                    listOf(
                        launchLoad(LoadTarget.Dashboard, "dashboard", { repository.dashboard() }, { value -> copy(dashboard = value) }),
                        launchLoad(LoadTarget.Timeline, "timeline", { repository.timeline() }, { value -> copy(timeline = value) }),
                        launchLoad(null, "profile", { repository.me() }, { value -> copy(profile = value) }),
                        launchLoad(null, "workspace options", { repository.options() }, { value -> copy(options = value.mergeDefaults()) }),
                        launchLoad(null, "notification preferences", { repository.notificationPreferences() }, { value -> copy(notifications = value) }),
                        launchLoad(LoadTarget.Resource(ResourceKind.TASKS), "tasks", { repository.tasks() }, { value -> copy(tasks = value) }),
                        launchLoad(LoadTarget.Resource(ResourceKind.DOCUMENTS), "documents", { repository.documents() }, { value -> copy(documents = value) }),
                        launchLoad(LoadTarget.Resource(ResourceKind.SUBSCRIPTIONS), "subscriptions", { repository.subscriptions() }, { value -> copy(subscriptions = value) }),
                        launchLoad(LoadTarget.Resource(ResourceKind.INVENTORY), "inventory", { repository.inventory() }, { value -> copy(inventory = value) }),
                        launchLoad(LoadTarget.Resource(ResourceKind.FAMILY), "family", { repository.family() }, { value -> copy(family = value) }),
                        launchLoad(LoadTarget.Resource(ResourceKind.LIFE_EVENTS), "life events", { repository.lifeEvents() }, { value -> copy(lifeEvents = value) }),
                        launchLoad(LoadTarget.Resource(ResourceKind.STREAM), "stream", { repository.stream() }, { value -> copy(stream = value) }),
                    )
                }
                if (mutableState.value.session is Session.SignedIn) mutableState.update { it.copy(loaded = true) }
            } finally {
                mutableState.update { it.copy(refreshing = false) }
            }
        }
    }

    private fun <T> kotlinx.coroutines.CoroutineScope.launchLoad(
        target: LoadTarget?,
        label: String,
        load: suspend () -> T,
        apply: AppUiState.(T) -> AppUiState,
    ) = launch(start = CoroutineStart.DEFAULT) {
        performLoad(target, label, load, apply)
    }

    private suspend fun <T> performLoad(
        target: LoadTarget?,
        label: String,
        load: suspend () -> T,
        apply: AppUiState.(T) -> AppUiState,
        reportError: Boolean = true,
    ) {
        val current = mutableState.value
        val loading = when (target) {
            LoadTarget.Dashboard -> current.dashboardLoad.loading
            LoadTarget.Timeline -> current.timelineLoad.loading
            is LoadTarget.Resource -> current.loadState(target.kind).loading
            null -> false
        }
        if (loading) return
        val requestUid = (current.session as? Session.SignedIn)?.user?.uid
        val version = when (target) {
            LoadTarget.Dashboard -> dashboardVersion
            LoadTarget.Timeline -> timelineVersion
            is LoadTarget.Resource -> resourceVersions[target.kind] ?: 0L
            null -> 0L
        }
        mutableState.update { it.updateLoad(target) { load -> load.copy(loading = true, failed = false) } }
        var retryCurrentRoute = false
        try {
            val value = load()
            if ((mutableState.value.session as? Session.SignedIn)?.user?.uid == requestUid) {
                mutableState.update { state -> state.apply(value).updateLoad(target) { it.copy(hasResource = true, failed = false) } }
                when (target) {
                    LoadTarget.Dashboard -> {
                        dashboardStale = version != dashboardVersion
                        retryCurrentRoute = dashboardStale && activeRoute == "dashboard"
                    }
                    LoadTarget.Timeline -> {
                        timelineStale = version != timelineVersion
                        retryCurrentRoute = timelineStale && activeRoute == "timeline"
                    }
                    is LoadTarget.Resource -> {
                        val stale = version != (resourceVersions[target.kind] ?: 0L)
                        if (stale) staleResources += target.kind else staleResources -= target.kind
                        retryCurrentRoute = stale && activeRoute == target.kind.navRoute
                    }
                    null -> Unit
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            if ((mutableState.value.session as? Session.SignedIn)?.user?.uid == requestUid) {
                val message = error.userMessage()
                mutableState.update {
                    it.updateLoad(target) { load -> load.copy(failed = true) }.copy(
                        error = if (reportError) it.error ?: "Could not refresh $label. $message" else it.error,
                    )
                }
                if (target == LoadTarget.Dashboard) dashboardStale = true
                if (target == LoadTarget.Timeline) timelineStale = true
                if (target is LoadTarget.Resource) staleResources += target.kind
            }
        } finally {
            mutableState.update { it.updateLoad(target) { load -> load.copy(loading = false) } }
        }
        if (retryCurrentRoute) {
            when (target) {
                LoadTarget.Dashboard -> refreshDashboard()
                LoadTarget.Timeline -> refreshTimeline()
                is LoadTarget.Resource -> retryResource(target.kind)
                null -> Unit
            }
        }
    }

    fun openRoute(route: String) {
        activeRoute = route
        if (!BuildConfig.FIREBASE_ENABLED || mutableState.value.session !is Session.SignedIn) return
        val session = mutableState.value.session as Session.SignedIn
        if (preparedUid != session.user.uid) return
        when (route) {
            "dashboard" -> if (dashboardStale || mutableState.value.dashboardLoad.let { it.failed || !it.hasResource }) refreshDashboard()
            "timeline" -> if (timelineStale || mutableState.value.timelineLoad.let { it.failed || !it.hasResource }) refreshTimeline()
            else -> ResourceKind.entries.firstOrNull { it.navRoute == route }?.let { kind ->
                val load = mutableState.value.loadState(kind)
                if (load.failed || kind in staleResources || !load.hasResource) retryResource(kind)
                if (kind == ResourceKind.INVENTORY) fetchInventoryPhotos()
            }
        }
    }

    fun refreshDashboard() {
        if (mutableState.value.session !is Session.SignedIn) return
        viewModelScope.launch {
            performLoad(LoadTarget.Dashboard, "dashboard", { repository.dashboard() }, { value -> copy(dashboard = value) })
        }
    }

    fun refreshTimeline() {
        if (mutableState.value.session !is Session.SignedIn) return
        viewModelScope.launch {
            performLoad(LoadTarget.Timeline, "timeline", { repository.timeline() }, { value -> copy(timeline = value) })
        }
    }

    fun retryResource(kind: ResourceKind) {
        if (mutableState.value.session !is Session.SignedIn) return
        viewModelScope.launch {
            loadResource(kind, reportError = true)
        }
    }

    private suspend fun loadResource(kind: ResourceKind, reportError: Boolean, refreshPhotos: Boolean = false) {
        val label = kind.title.lowercase()
        when (kind) {
            ResourceKind.TASKS -> performLoad(LoadTarget.Resource(kind), label, { repository.tasks() }, { value -> copy(tasks = value) }, reportError)
            ResourceKind.DOCUMENTS -> performLoad(LoadTarget.Resource(kind), label, { repository.documents() }, { value -> copy(documents = value) }, reportError)
            ResourceKind.SUBSCRIPTIONS -> performLoad(LoadTarget.Resource(kind), label, { repository.subscriptions() }, { value -> copy(subscriptions = value) }, reportError)
            ResourceKind.INVENTORY -> performLoad(LoadTarget.Resource(kind), label, { repository.inventory() }, { value -> copy(inventory = value) }, reportError)
            ResourceKind.FAMILY -> performLoad(LoadTarget.Resource(kind), label, { repository.family() }, { value -> copy(family = value) }, reportError)
            ResourceKind.LIFE_EVENTS -> performLoad(LoadTarget.Resource(kind), label, { repository.lifeEvents() }, { value -> copy(lifeEvents = value) }, reportError)
            ResourceKind.STREAM -> performLoad(LoadTarget.Resource(kind), label, { repository.stream() }, { value -> copy(stream = value) }, reportError)
        }
        if (kind == ResourceKind.INVENTORY) fetchInventoryPhotos(force = refreshPhotos)
    }

    private fun WorkspaceOptions.mergeDefaults() = WorkspaceOptions(
        taskCategories = taskCategories.ifEmpty { DefaultWorkspaceOptions.taskCategories },
        documentTypes = documentTypes.ifEmpty { DefaultWorkspaceOptions.documentTypes },
        subscriptionCategories = subscriptionCategories.ifEmpty { DefaultWorkspaceOptions.subscriptionCategories },
        inventoryCategories = inventoryCategories.ifEmpty { DefaultWorkspaceOptions.inventoryCategories },
    )

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { preferences.setTheme(theme) }
    }

    fun signInEmail(email: String, password: String) {
        performAuth { auth.signInEmail(email, password) }
    }

    fun signUpEmail(name: String, email: String, password: String) {
        performAuth { auth.signUpEmail(name, email, password) }
    }

    fun signInGoogle(context: Context) {
        performAuth { auth.signInWithGoogle(context) }
    }

    fun verifyMfa(code: String) {
        performAuth(inlineErrors = true) {
            auth.verifyMfa(code)
            preparedUid = (mutableState.value.session as? Session.SignedIn)?.user?.uid
            mutableState.update { it.copy(loaded = false) }
            refreshAll()
        }
    }

    private fun performAuth(inlineErrors: Boolean = false, block: suspend () -> Unit) {
        if (mutableState.value.authBusy) return
        mutableState.update { it.copy(authBusy = true, error = null, authError = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                if (inlineErrors && mutableState.value.session is Session.MfaRequired) {
                    mutableState.update { it.copy(authError = auth.friendlyError(error)) }
                } else {
                    showError(auth.friendlyError(error))
                }
            } finally {
                mutableState.update { it.copy(authBusy = false) }
            }
        }
    }

    fun clearAuthError() {
        mutableState.update { it.copy(authError = null) }
    }

    fun signOut() {
        refreshJob?.cancel()
        viewModelScope.launch {
            mutableState.update { it.copy(authBusy = true) }
            try {
                auth.signOut()
            } finally {
                mutableState.update {
                    AppUiState(session = Session.SignedOut, theme = it.theme, authBusy = false)
                }
            }
        }
    }

    fun saveDraft(draft: ResourceDraft, onSaved: () -> Unit = {}) {
        val validation = validateResourceDraft(draft)
        if (validation != null) {
            showError(validation)
            return
        }
        if (!liveMutationAllowed()) return
        mutableState.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                repository.save(draft)
                markDataStale(draft.kind)
                refreshResource(draft.kind)
                mutableState.update { it.copy(notice = "${draft.kind.singular.replaceFirstChar(Char::uppercase)} saved.") }
                onSaved()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                showError(error.userMessage())
            } finally {
                mutableState.update { it.copy(saving = false) }
            }
        }
    }

    fun delete(kind: ResourceKind, id: String, onDeleted: () -> Unit = {}) {
        if (!liveMutationAllowed()) return
        mutableState.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                repository.delete(kind, id)
                markDataStale(kind)
                removeLocal(kind, id)
                mutableState.update { it.copy(notice = "${kind.singular.replaceFirstChar(Char::uppercase)} deleted.") }
                onDeleted()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                showError(error.userMessage())
            } finally {
                mutableState.update { it.copy(saving = false) }
            }
        }
    }

    fun setTaskCompleted(task: TaskDto, completed: Boolean) {
        if (!liveMutationAllowed()) return
        mutableState.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                repository.setTaskCompleted(task, completed)
                markDataStale(ResourceKind.TASKS)
                // Refresh includes server-created recurring occurrences.
                refreshResource(ResourceKind.TASKS)
                mutableState.update { it.copy(notice = if (completed) "Task completed." else "Task reopened.") }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                showError(error.userMessage())
            } finally {
                mutableState.update { it.copy(saving = false) }
            }
        }
    }

    private fun markResourceStale(kind: ResourceKind) {
        resourceVersions[kind] = (resourceVersions[kind] ?: 0L) + 1
        staleResources += kind
    }

    private fun markDataStale(kind: ResourceKind) {
        markResourceStale(kind)
        dashboardVersion += 1
        timelineVersion += 1
        dashboardStale = true
        timelineStale = true
    }

    private suspend fun refreshResource(kind: ResourceKind) {
        // A successful save should not be presented as a failed save if only its refresh failed.
        loadResource(kind, reportError = false, refreshPhotos = true)
    }

    private fun removeLocal(kind: ResourceKind, id: String) = mutableState.update {
        when (kind) {
            ResourceKind.TASKS -> it.copy(tasks = it.tasks.filterNot { item -> item.id == id })
            ResourceKind.DOCUMENTS -> it.copy(documents = it.documents.filterNot { item -> item.id == id })
            ResourceKind.SUBSCRIPTIONS -> it.copy(subscriptions = it.subscriptions.filterNot { item -> item.id == id })
            ResourceKind.INVENTORY -> it.copy(inventory = it.inventory.filterNot { item -> item.id == id })
            ResourceKind.FAMILY -> it.copy(family = it.family.filterNot { item -> item.id == id })
            ResourceKind.LIFE_EVENTS -> it.copy(lifeEvents = it.lifeEvents.filterNot { item -> item.id == id })
            ResourceKind.STREAM -> it.copy(stream = it.stream.filterNot { item -> item.id == id })
        }
    }

    suspend fun uploadAsset(kind: ResourceKind, uri: Uri): UploadedAsset {
        if (!BuildConfig.FIREBASE_ENABLED) error("Uploads are unavailable in the seeded preview.")
        mutableState.update { it.copy(uploading = true, error = null) }
        try {
            return repository.uploadAsset(kind, uri)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            showError(error.userMessage())
            throw error
        } finally {
            mutableState.update { it.copy(uploading = false) }
        }
    }

    fun sendStream(message: String, attachment: Uri?, onSent: () -> Unit) {
        val clean = message.trim()
        if (clean.length > 5000) {
            showError("Stream messages are limited to 5,000 characters.")
            return
        }
        if (clean.isEmpty() && attachment == null) {
            showError("Add a message or attach a file.")
            return
        }
        if (!liveMutationAllowed()) return
        mutableState.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val uploaded = attachment?.let { repository.uploadAsset(ResourceKind.STREAM, it) }
                val item = repository.sendStream(clean, uploaded)
                markResourceStale(ResourceKind.STREAM)
                mutableState.update { it.copy(stream = listOf(item) + it.stream, notice = "Added to your stream.") }
                onSent()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                showError(error.userMessage())
            } finally {
                mutableState.update { it.copy(saving = false, uploading = false) }
            }
        }
    }

    fun fetchInventoryPhotos(force: Boolean = false) {
        if (!BuildConfig.FIREBASE_ENABLED || mutableState.value.session !is Session.SignedIn) return
        val now = System.currentTimeMillis()
        mutableState.value.inventory.mapNotNull { item -> item.storagePath?.takeIf { it.isNotBlank() } }
            .distinct()
            .forEach { path ->
                val retrievedAt = signedUrlTimes[path]
                if (force || path !in mutableState.value.signedUrls || retrievedAt == null || now - retrievedAt >= SIGNED_URL_CACHE_MS) {
                    requestSignedUrl(path, force = true)
                }
            }
    }

    fun requestSignedUrl(path: String) = requestSignedUrl(path, force = false)

    private fun requestSignedUrl(path: String, force: Boolean) {
        if (!BuildConfig.FIREBASE_ENABLED || mutableState.value.session !is Session.SignedIn || path.isBlank()) return
        val now = System.currentTimeMillis()
        val fresh = path in mutableState.value.signedUrls && signedUrlTimes[path]?.let { now - it < SIGNED_URL_CACHE_MS } == true
        if ((!force && fresh) || !imageRequests.add(path)) return
        val requestUid = (mutableState.value.session as Session.SignedIn).user.uid
        signedUrlTimes.remove(path)
        mutableState.update { it.copy(signedUrls = it.signedUrls - path) }
        viewModelScope.launch {
            try {
                val url = repository.signedUrl(path)
                if ((mutableState.value.session as? Session.SignedIn)?.user?.uid == requestUid) {
                    signedUrlTimes[path] = System.currentTimeMillis()
                    mutableState.update { it.copy(signedUrls = it.signedUrls + (path to url)) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                // Remove the in-flight marker so entering the view again retries the thumbnail.
            } finally {
                imageRequests.remove(path)
            }
        }
    }

    suspend fun resolveSignedUrl(path: String, download: Boolean = false): String = try {
        repository.signedUrl(path, download)
    } catch (error: Throwable) {
        showError(error.userMessage())
        throw error
    }

    fun updateOptions(group: String, add: String? = null, remove: String? = null) {
        val current = mutableState.value.options
        fun edit(values: List<String>): List<String> {
            val next = values.filterNot { it == remove }.toMutableList()
            add?.trim()?.takeIf { it.isNotEmpty() }?.let { value ->
                if (next.none { it.equals(value, ignoreCase = true) }) next += value
            }
            return next
        }
        val next = when (group) {
            "taskCategories" -> current.copy(taskCategories = edit(current.taskCategories))
            "documentTypes" -> current.copy(documentTypes = edit(current.documentTypes))
            "subscriptionCategories" -> current.copy(subscriptionCategories = edit(current.subscriptionCategories))
            "inventoryCategories" -> current.copy(inventoryCategories = edit(current.inventoryCategories))
            else -> return
        }
        val changedGroupEmpty = when (group) {
            "taskCategories" -> next.taskCategories.isEmpty()
            "documentTypes" -> next.documentTypes.isEmpty()
            "subscriptionCategories" -> next.subscriptionCategories.isEmpty()
            else -> next.inventoryCategories.isEmpty()
        }
        if (changedGroupEmpty) {
            showError("Keep at least one option in each list. The server replaces empty lists with defaults.")
            return
        }
        if (!liveMutationAllowed()) return
        mutableState.update { it.copy(saving = true, options = next, error = null) }
        viewModelScope.launch {
            try {
                val saved = repository.saveOptions(next)
                mutableState.update { it.copy(options = saved.mergeDefaults(), notice = "Workspace options updated.") }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                mutableState.update { it.copy(options = current) }
                showError(error.userMessage())
            } finally {
                mutableState.update { it.copy(saving = false) }
            }
        }
    }

    fun setDailyDigest(enabled: Boolean) {
        if (!liveMutationAllowed()) return
        val current = mutableState.value.notifications
        val next = current.copy(dailyDigestEnabled = enabled)
        mutableState.update { it.copy(notifications = next, saving = true) }
        viewModelScope.launch {
            try {
                val saved = repository.saveNotificationPreferences(next)
                mutableState.update { it.copy(notifications = saved, notice = "Notification preference saved.") }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                mutableState.update { it.copy(notifications = current) }
                showError(error.userMessage())
            } finally {
                mutableState.update { it.copy(saving = false) }
            }
        }
    }

    fun export(onReady: (String) -> Unit) {
        if (!BuildConfig.FIREBASE_ENABLED) {
            showError("Export is unavailable in the seeded preview.")
            return
        }
        if (mutableState.value.exporting) return
        mutableState.update { it.copy(exporting = true, error = null) }
        viewModelScope.launch {
            try {
                val payload = repository.exportAll()
                val pretty = Json(from = json) { prettyPrint = true }
                onReady(pretty.encodeToString(ExportPayload.serializer(), payload))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                showError(error.userMessage())
            } finally {
                mutableState.update { it.copy(exporting = false) }
            }
        }
    }

    fun showError(message: String) = mutableState.update { it.copy(error = message) }
    fun dismissMessage() = mutableState.update { it.copy(error = null, notice = null) }

    private fun liveMutationAllowed(): Boolean {
        if (BuildConfig.FIREBASE_ENABLED) return true
        showError("Seeded preview is read-only. Add a real Firebase configuration to use live data.")
        return false
    }

    private fun Throwable.userMessage(): String = when (this) {
        is ApiException -> message ?: friendlyThrowable(this)
        is IOException -> friendlyThrowable(this)
        else -> message?.takeIf { it.isNotBlank() && it.length <= 240 } ?: friendlyThrowable(this)
    }

    private fun seededPreview(current: AppUiState): AppUiState {
        val task = TaskDto(id = "preview-task", title = "Renew sample passport", category = "Identity", dueDate = "2026-12-07", status = "due soon", notes = "Seeded preview data — no account data is being shown.")
        val document = DocumentDto(id = "preview-doc", title = "Sample insurance policy", type = "Insurance policy", ownerName = "Preview household", expiryDate = "2026-12-20", tags = listOf("preview", "insurance"))
        val subscription = SubscriptionDto(id = "preview-sub", name = "Sample cloud storage", category = "Software", cost = 4.99, nextBillingDate = "2026-12-05")
        val inventory = InventoryDto(id = "preview-item", name = "Sample laptop", category = "Electronics", purchasePrice = 1200.0, warrantyExpiryDate = "2027-01-15")
        val family = FamilyMemberDto(id = "preview-family", name = "Alex Preview", relationship = "Partner")
        val life = LifeEventDto(id = "preview-life", title = "Sample graduation", type = "graduation", date = "2027-06-15", importance = "landmark")
        val stream = StreamItemDto(id = "preview-stream", message = "This seeded item appears only when Firebase configuration is missing.")
        return current.copy(
            tasks = listOf(task), documents = listOf(document), subscriptions = listOf(subscription),
            inventory = listOf(inventory), family = listOf(family), lifeEvents = listOf(life), stream = listOf(stream),
            dashboard = DashboardDto(
                attentionItems = listOf(AttentionItemDto(id = "preview-attention", severity = "high", title = task.title, reason = "Seeded task due soon", dueDate = task.dueDate, daysUntil = 7)),
                overdueTasks = emptyList(), documentsExpiringSoon = listOf(document), renewalsThisMonth = listOf(subscription),
                recentDocuments = listOf(document), monthlySpend = 4.99,
                counts = mapOf("tasks" to 1, "documents" to 1, "subscriptions" to 1),
            ),
            timeline = listOf(TimelineEventDto(id = "preview-timeline", title = task.title, date = task.dueDate, label = "Seeded task")),
            profile = UserProfileDto(uid = "preview-user", email = "preview@duewise.local", displayName = "Preview workspace"),
            dashboardLoad = DataLoadState(hasResource = true),
            timelineLoad = DataLoadState(hasResource = true),
            resourceLoads = ResourceKind.entries.associateWith { DataLoadState(hasResource = true) },
        )
    }
}
