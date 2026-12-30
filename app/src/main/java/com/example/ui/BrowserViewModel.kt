package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BookmarkItem
import com.example.data.BrowserExtension
import com.example.data.BrowserFlag
import com.example.data.BrowserSettings
import com.example.data.BrowserStore
import com.example.data.BrowserTab
import com.example.data.CompanionLogic
import com.example.data.ConsoleLogEntry
import com.example.data.DefaultData
import com.example.data.DohMode
import com.example.data.DownloadRecord
import com.example.data.FilteringMode
import com.example.data.HistoryItem
import com.example.data.InternalUrls
import com.example.data.MascotAnimationMode
import com.example.data.NetworkLogEntry
import com.example.data.OfflineQueueItem
import com.example.data.SearchEngine
import com.example.data.ThemeMode
import com.example.data.WebRtcPolicy
import com.example.agent.AgentActionCacheLogic
import com.example.agent.AgentActionCacheStore
import com.example.agent.AgentAuditEntry
import com.example.agent.AgentAutofillLogic
import com.example.agent.AgentAutofillVault
import com.example.agent.AgentBackendClient
import com.example.agent.AgentBatchItem
import com.example.agent.AgentGeckoBridge
import com.example.agent.AgentKeySnapshot
import com.example.agent.AgentKeyVault
import com.example.agent.AgentLoopGuard
import com.example.agent.AgentRecipe
import com.example.agent.AgentWorkflowTools
import com.example.agent.CachedAgentAction
import com.example.agent.AgentPlanStep
import com.example.agent.AgentSafetyGuard
import com.example.agent.AgentStepAction
import com.example.agent.AgentTaskCheckpoint
import com.example.agent.AiProvider
import com.example.agent.AutofillProfile
import com.example.agent.DomElementSnapshot
import com.example.agent.AgentExecutionMode
import com.example.agent.AgentResearchClient
import com.example.agent.AgentResearchLogic
import com.example.agent.BgAgentTabProgress
import com.example.agent.DomActionStatus
import com.example.agent.PageDomSnapshot
import com.example.agent.ReadablePageContent
import com.example.agent.ResearchSource
import com.example.engine.BrowserCompatPolicy
import com.example.engine.ContentBlocker
import com.example.engine.ExtensionInstaller
import com.example.engine.GeckoEngine
import com.example.mcp.McpActivityEntry
import com.example.mcp.McpActivityStatus
import com.example.mcp.McpBridgeConfig
import com.example.mcp.McpBridgeLogic
import com.example.mcp.McpBridgeUiState
import com.example.mcp.McpBridgeVault
import com.example.mcp.McpConnectionStatus
import com.example.mcp.McpKeepAliveService
import com.example.mcp.McpToolKind
import com.example.mcp.McpWebSocketTransport
import com.example.mcp.PendingMcpApproval
import com.example.ui.components.AgentChatMessage
import com.example.ui.components.PendingAgentApproval
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoSession
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class BrowserUiState(
    val tabs: List<BrowserTab> = listOf(BrowserTab()),
    val activeTabId: String = "",
    val settings: BrowserSettings = BrowserSettings(),
    val bookmarks: List<BookmarkItem> = DefaultData.defaultBookmarks,
    val history: List<HistoryItem> = emptyList(),
    val extensions: List<BrowserExtension> = DefaultData.defaultExtensions,
    val flags: List<BrowserFlag> = DefaultData.defaultFlags,
    val consoleLogs: List<ConsoleLogEntry> = emptyList(),
    val inspectedDom: String = "",
    val inspectedStorage: String = "",
    val showTabSwitcher: Boolean = false,
    val showShieldPopup: Boolean = false,
    val showMenu: Boolean = false,
    val showFindBar: Boolean = false,
    val findQuery: String = "",
    val findMatches: String = "",
    val selectedExtensionId: String? = null,
    val snackbarMessage: String? = null,
    val isIncognitoSwitcherFilter: Boolean = false,
    val lastWebUrl: String = "https://duckduckgo.com",
    val initialized: Boolean = false,
    // Pip Pip Agent state
    val showAgentPanel: Boolean = false,
    val agentRunning: Boolean = false,
    val agentStep: Int = 0,
    val agentMessages: List<AgentChatMessage> = emptyList(),
    val agentCaptchaHandover: Boolean = false,
    val agentHandoverReason: String = "",
    val agentHandoverReadyToResume: Boolean = false,
    val agentPendingApproval: PendingAgentApproval? = null,
    val agentPlanSteps: List<AgentPlanStep> = emptyList(),
    val agentResumableCheckpoint: AgentTaskCheckpoint? = null,
    val agentMode: AgentExecutionMode = AgentExecutionMode.AUTO,
    val bgAgentTabs: List<BgAgentTabProgress> = emptyList(),
    val agentSources: List<ResearchSource> = emptyList(),
    // Companion, offline queue, reader mode & download manager state
    val isOffline: Boolean = false,
    val offlineQueue: List<OfflineQueueItem> = emptyList(),
    val downloads: List<DownloadRecord> = emptyList(),
    val showReaderMode: Boolean = false,
    val readerLoading: Boolean = false,
    val readerContent: ReadablePageContent? = null,
    val downloadReactionFileName: String? = null,
    // BYOK AI provider key config (encrypted on-device via AgentKeyVault)
    val aiKeyConfig: AgentKeySnapshot = AgentKeySnapshot(),
    val aiTestingProvider: AiProvider? = null,
    val aiTestStatus: String? = null,
    val aiTestSucceeded: Boolean? = null,
    // Recently closed non-incognito tabs & action cache count
    val recentlyClosedTabs: List<BrowserTab> = emptyList(),
    val actionCacheCount: Int = 0,
    // Encrypted non-sensitive autofill profile (AES-GCM via AgentAutofillVault)
    val autofillProfile: AutofillProfile = AutofillProfile(),
    // Saved one-tap recipes & compact run audit history
    val agentRecipes: List<AgentRecipe> = AgentWorkflowTools.DEFAULT_RECIPES,
    val agentAuditLog: List<AgentAuditEntry> = emptyList(),
    // Remote MCP Bridge state (pairing token & endpoint encrypted in McpBridgeVault)
    val mcpBridge: McpBridgeUiState = McpBridgeUiState()
) {
    val activeTab: BrowserTab
        get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()

    val isCurrentBookmarked: Boolean
        get() = bookmarks.any { it.url.equals(activeTab.url, ignoreCase = true) }

    val activeRegularTabCount: Int
        get() = tabs.count { !it.isIncognito }

    val activeIncognitoTabCount: Int
        get() = tabs.count { it.isIncognito }

    val isBlockerActiveInCurrentTab: Boolean
        get() {
            val shield = extensions.firstOrNull { it.id == DefaultData.SHIELD_EXT_ID }
                ?: return false
            if (!shield.enabled) return false
            if (activeTab.isIncognito && !shield.allowInIncognito) return false
            return true
        }

    val isTitaniumExtensionActiveInCurrentTab: Boolean
        get() {
            val ext = extensions.firstOrNull { it.id == DefaultData.COMPANION_EXT_ID }
                ?: return false
            if (!ext.enabled) return false
            if (activeTab.isIncognito && !ext.allowInIncognito) return false
            return true
        }
}

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val store = BrowserStore(application.applicationContext)

    private val initialTab = BrowserTab()
    private val _uiState = MutableStateFlow(
        BrowserUiState(
            tabs = listOf(initialTab),
            activeTabId = initialTab.id
        )
    )
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    private val sessions = mutableMapOf<String, GeckoSession>()
    private val savedSessionStates = mutableMapOf<String, GeckoSession.SessionState>()
    private val _networkLogs = MutableStateFlow<List<NetworkLogEntry>>(emptyList())
    val networkLogs: StateFlow<List<NetworkLogEntry>> = _networkLogs.asStateFlow()
    private val networkLock = Any()
    private val networkLogBuffer = ArrayDeque<NetworkLogEntry>(128)
    private val pendingBlockedByTab = mutableMapOf<String, Int>()
    private val pendingDomainsByTab = mutableMapOf<String, LinkedHashSet<String>>()
    private val seenDomainsByTab = mutableMapOf<String, LinkedHashSet<String>>()
    private var pendingTotalBlocked = 0L
    private var lastPersistedBlockedCount = 0L
    private var networkFlushJob: Job? = null

    init {
        viewModelScope.launch {
            val appCtx = application.applicationContext
            val settingsDef = async(Dispatchers.IO) { store.loadSettings() }
            val bookmarksDef = async(Dispatchers.IO) { store.loadBookmarks() }
            val historyDef = async(Dispatchers.IO) { store.loadHistory() }
            val extensionsDef = async(Dispatchers.IO) { store.loadExtensions() }
            val flagsDef = async(Dispatchers.IO) { store.loadFlags() }
            val checkpointDef = async(Dispatchers.IO) { store.loadAgentCheckpoint()?.takeIf { it.canResume } }
            val offlineQueueDef = async(Dispatchers.IO) { store.loadOfflineQueue() }
            val downloadsDef = async(Dispatchers.IO) { store.loadDownloads() }
            val aiKeyDef = async(Dispatchers.IO) { AgentKeyVault.load(appCtx) }
            val autofillDef = async(Dispatchers.IO) { AgentAutofillVault.load(appCtx) }
            val cacheDef = async(Dispatchers.IO) { AgentActionCacheStore.load(appCtx) }
            val recipesDef = async(Dispatchers.IO) { store.loadAgentRecipes() }
            val auditDef = async(Dispatchers.IO) { store.loadAgentAuditLog() }
            val mcpDef = async(Dispatchers.IO) { McpBridgeVault.load(appCtx) }

            val settings = settingsDef.await()
            val bookmarks = bookmarksDef.await()
            val history = historyDef.await()
            val extensions = extensionsDef.await()
            val flags = flagsDef.await()
            val savedCheckpoint = checkpointDef.await()
            val offlineQueue = offlineQueueDef.await()
            val downloads = downloadsDef.await()
            val aiKeyConfig = aiKeyDef.await()
            val autofillProfile = autofillDef.await()
            val cachedActions = cacheDef.await()
            val agentRecipes = recipesDef.await()
            val agentAuditLog = auditDef.await()
            val mcpConfig = mcpDef.await()

            lastPersistedBlockedCount = settings.totalBlockedSinceInstall

            val syncedSettings = settings.copy(
                bottomToolbar = flags.firstOrNull { it.id == "android-bottom-bar" }?.enabled ?: settings.bottomToolbar,
                enhancedDarkMode = flags.firstOrNull { it.id == "darken-websites-checkbox-in-themes-setting" }?.enabled ?: settings.enhancedDarkMode
            )

            GeckoEngine.applyRuntimeSettings(syncedSettings)

            _uiState.update { state ->
                state.copy(
                    settings = syncedSettings,
                    bookmarks = bookmarks,
                    history = history,
                    extensions = extensions,
                    flags = flags,
                    offlineQueue = offlineQueue,
                    downloads = downloads,
                    aiKeyConfig = aiKeyConfig,
                    autofillProfile = autofillProfile,
                    actionCacheCount = cachedActions.size,
                    agentResumableCheckpoint = savedCheckpoint,
                    agentPlanSteps = savedCheckpoint?.plan.orEmpty(),
                    agentRecipes = agentRecipes,
                    agentAuditLog = agentAuditLog,
                    mcpBridge = state.mcpBridge.copy(config = mcpConfig),
                    initialized = true
                )
            }
            McpKeepAliveService.actionListener = { action ->
                viewModelScope.launch(Dispatchers.Main) {
                    when (action) {
                        McpKeepAliveService.ACTION_TOGGLE_PAUSE -> toggleMcpPause()
                        McpKeepAliveService.ACTION_DISCONNECT -> disconnectMcpBridge("Disconnected from notification")
                        McpKeepAliveService.ACTION_TIMEOUT -> disconnectMcpBridge("Background session hit Android limit — tap Connect")
                    }
                }
            }
            if (mcpConfig.autoWakeOnLaunch && mcpConfig.endpointUrl.isNotBlank()) {
                wakeMcpServerAndConnect(mcpConfig.endpointUrl)
            }

            // Keep content.js MutationObserver OFF by default; enable only when Agent or MCP bridge is live.
            viewModelScope.launch {
                _uiState
                    .map { it.agentRunning || it.mcpBridge.status == McpConnectionStatus.ONLINE }
                    .distinctUntilChanged()
                    .collect { active ->
                        GeckoEngine.setBridgeObserverActive(active)
                    }
            }

            // Pre-warm GeckoRuntime softly when user is still idle on the New Tab Page.
            viewModelScope.launch {
                delay(900L)
                val current = _uiState.value
                if (current.activeTab.url == InternalUrls.NEW_TAB) {
                    GeckoEngine.preWarmRuntime(appCtx, current.settings)
                }
            }
        }
    }

    fun registerSession(tabId: String, session: GeckoSession) {
        sessions[tabId] = session
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs.map {
                    if (it.id == tabId && it.isHibernated) it.copy(isHibernated = false, lastActiveAt = System.currentTimeMillis()) else it
                }
            )
        }
    }

    fun replaceSession(tabId: String, fresh: GeckoSession) {
        sessions.remove(tabId)?.let { GeckoEngine.detachSession(it) }
        sessions[tabId] = fresh
    }

    fun saveSessionState(tabId: String, sessionState: GeckoSession.SessionState) {
        savedSessionStates[tabId] = sessionState
    }

    fun getSavedSessionState(tabId: String): GeckoSession.SessionState? = savedSessionStates[tabId]

    /**
     * Hibernates least-recently-used background tab sessions under Android memory pressure
     * so 4 GB RAM devices keep the foreground tab responsive without process kills.
     */
    fun onTrimMemory(trimLevel: Int) {
        val state = _uiState.value
        val toHibernate = BrowserCompatPolicy.selectTabsToHibernate(
            tabs = state.tabs,
            activeTabId = state.activeTabId,
            trimLevel = trimLevel,
            sessionTabIds = sessions.keys.toSet()
        )
        if (toHibernate.isEmpty()) return

        val hibernatedIds = mutableSetOf<String>()
        toHibernate.forEach { tabId ->
            sessions.remove(tabId)?.let { session ->
                GeckoEngine.hibernateSession(session)
                hibernatedIds.add(tabId)
            }
        }
        if (hibernatedIds.isEmpty()) return

        _uiState.update { current ->
            current.copy(
                tabs = current.tabs.map { tab ->
                    if (tab.id in hibernatedIds) {
                        tab.copy(isHibernated = true, isLoading = false, progress = 0)
                    } else {
                        tab
                    }
                }
            )
        }
    }

    private fun enforceWarmSessionCap(activeTabId: String) {
        val state = _uiState.value
        val toHibernate = BrowserCompatPolicy.selectWarmTabsToHibernate(
            tabs = state.tabs,
            activeTabId = activeTabId,
            sessionTabIds = sessions.keys.toSet(),
            maxWarmBackgroundTabs = BrowserCompatPolicy.DEFAULT_MAX_WARM_BG_SESSIONS
        )
        if (toHibernate.isEmpty()) return
        val hibernatedIds = mutableSetOf<String>()
        toHibernate.forEach { tabId ->
            sessions.remove(tabId)?.let { session ->
                GeckoEngine.hibernateSession(session)
                hibernatedIds.add(tabId)
            }
        }
        if (hibernatedIds.isEmpty()) return
        _uiState.update { current ->
            current.copy(
                tabs = current.tabs.map { tab ->
                    if (tab.id in hibernatedIds) {
                        tab.copy(isHibernated = true, isLoading = false, progress = 0)
                    } else {
                        tab
                    }
                }
            )
        }
    }

    fun openPopupSession(isIncognito: Boolean): GeckoSession {
        val state = _uiState.value
        val previousTabId = state.activeTabId
        val newTab = BrowserTab(
            url = "about:blank",
            title = if (isIncognito) "Incognito tab" else "New tab",
            isIncognito = isIncognito
        )
        val session = GeckoEngine.createSession(
            context = getApplication(),
            settings = state.settings,
            isIncognito = isIncognito,
            isDesktopSite = false
        )
        sessions[previousTabId]?.let { runCatching { it.setActive(false) } }
        sessions[newTab.id] = session
        runCatching { session.setActive(true) }
        val openedDuringAgent = state.agentRunning
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs + newTab,
                activeTabId = newTab.id,
                showTabSwitcher = false,
                showMenu = false,
                showShieldPopup = false,
                isIncognitoSwitcherFilter = isIncognito
            )
        }
        enforceWarmSessionCap(newTab.id)
        if (openedDuringAgent) {
            appendAgentMessage(
                "system",
                "Followed link into a new tab — continuing agent there.",
                badge = "NEW TAB"
            )
        }
        return session
    }

    fun getSession(tabId: String): GeckoSession? = sessions[tabId]

    fun getActiveSession(): GeckoSession? = sessions[_uiState.value.activeTabId]

    fun resolveInputToUrl(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return InternalUrls.NEW_TAB
        if (InternalUrls.isInternal(trimmed)) return trimmed.lowercase()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        if (!trimmed.contains(" ") && trimmed.contains(".")) {
            val scheme = if (_uiState.value.settings.httpsOnly) "https://" else "http://"
            return scheme + trimmed
        }
        return _uiState.value.settings.searchEngine.buildSearchUrl(trimmed)
    }

    fun navigate(rawInput: String) {
        val url = resolveInputToUrl(rawInput)
        val tab = _uiState.value.activeTab
        val wasInternal = InternalUrls.isInternal(tab.url)
        val isInternal = InternalUrls.isInternal(url)
        val title = when (url) {
            InternalUrls.NEW_TAB -> if (tab.isIncognito) "New Incognito tab" else "New tab"
            InternalUrls.EXTENSIONS -> "Extensions"
            InternalUrls.CHROME_URLS -> "Chrome URLs"
            InternalUrls.FLAGS -> "Experiments"
            InternalUrls.SETTINGS -> "Settings"
            InternalUrls.AI_PROVIDERS -> "AI Providers"
            InternalUrls.AUTOFILL -> "Autofill Profile"
            InternalUrls.BOOKMARKS -> "Bookmarks"
            InternalUrls.HISTORY -> "History"
            InternalUrls.DOWNLOADS -> "Downloads"
            InternalUrls.TASK_MANAGER -> "Task manager"
            InternalUrls.DEVTOOLS -> "Developer tools"
            else -> ContentBlocker.extractHost(url).ifEmpty { url }
        }

        _uiState.update { state ->
            state.copy(
                tabs = state.tabs.map {
                    if (it.id == tab.id) {
                        it.copy(
                            url = url,
                            title = title,
                            isLoading = !isInternal,
                            progress = if (isInternal) 0 else 10,
                            blockedCount = if (isInternal) 0 else it.blockedCount,
                            connectedDomains = if (isInternal) emptySet() else it.connectedDomains
                        )
                    } else it
                },
                showTabSwitcher = false,
                showShieldPopup = false,
                showMenu = false,
                selectedExtensionId = null,
                lastWebUrl = if (!isInternal) url else state.lastWebUrl
            )
        }

        if (!isInternal) {
            savedSessionStates.remove(tab.id)
            synchronized(networkLock) {
                seenDomainsByTab.remove(tab.id)
                pendingDomainsByTab.remove(tab.id)
                pendingBlockedByTab.remove(tab.id)
            }
            val existing = sessions[tab.id]
            if (existing != null && !wasInternal) {
                runCatching { existing.setActive(true) }
                GeckoEngine.markUrlRequested(existing, url)
                existing.loadUri(url)
            } else if (existing != null) {
                // GeckoBrowserHost is mounting from an internal page; load strictly after setSession + setActive.
                GeckoEngine.clearUrlRequested(existing)
            }
            // When existing == null, GeckoBrowserHost.factory creates the session, attaches delegates,
            // binds the GeckoDisplay via setSession + setActive(true), and then calls loadUri(url).
        } else if (url == InternalUrls.DEVTOOLS) {
            refreshDevToolsSnapshot()
        }
    }

    fun openNewTab(url: String = InternalUrls.NEW_TAB, isIncognito: Boolean = false) {
        val previousTabId = _uiState.value.activeTabId
        val isInternal = InternalUrls.isInternal(url)
        val initialTitle = when {
            !isInternal -> ContentBlocker.extractHost(url).ifEmpty { url }
            isIncognito -> "New Incognito tab"
            else -> "New tab"
        }
        val newTab = BrowserTab(
            url = url,
            title = initialTitle,
            isIncognito = isIncognito,
            isLoading = !isInternal,
            progress = if (isInternal) 0 else 10
        )
        sessions[previousTabId]?.let { runCatching { it.setActive(false) } }
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs + newTab,
                activeTabId = newTab.id,
                showTabSwitcher = false,
                showMenu = false,
                showShieldPopup = false,
                isIncognitoSwitcherFilter = isIncognito,
                selectedExtensionId = null
            )
        }
        enforceWarmSessionCap(newTab.id)
    }

    fun selectTab(tabId: String) {
        val previousTabId = _uiState.value.activeTabId
        val now = System.currentTimeMillis()
        var switched = false
        _uiState.update { state ->
            val target = state.tabs.firstOrNull { it.id == tabId } ?: return@update state
            switched = true
            state.copy(
                tabs = state.tabs.map {
                    if (it.id == tabId) it.copy(isHibernated = false, lastActiveAt = now) else it
                },
                activeTabId = tabId,
                showTabSwitcher = false,
                showShieldPopup = false,
                showMenu = false,
                isIncognitoSwitcherFilter = target.isIncognito,
                selectedExtensionId = null
            )
        }
        if (switched) {
            if (previousTabId != tabId) {
                sessions[previousTabId]?.let { runCatching { it.setActive(false) } }
            }
            sessions[tabId]?.let { runCatching { it.setActive(true) } }
            enforceWarmSessionCap(tabId)
        }
    }

    private fun clearNetworkBuffersFor(tabId: String) {
        synchronized(networkLock) {
            seenDomainsByTab.remove(tabId)
            pendingDomainsByTab.remove(tabId)
            pendingBlockedByTab.remove(tabId)
        }
    }

    fun closeTab(tabId: String) {
        val state = _uiState.value
        val closingTab = state.tabs.firstOrNull { it.id == tabId }
        sessions.remove(tabId)?.let { GeckoEngine.detachSession(it) }
        savedSessionStates.remove(tabId)
        clearNetworkBuffersFor(tabId)
        val updatedClosed = if (closingTab != null && !closingTab.isIncognito && !InternalUrls.isInternal(closingTab.url)) {
            (listOf(closingTab.copy(isLoading = false, progress = 0)) + state.recentlyClosedTabs).take(12)
        } else {
            state.recentlyClosedTabs
        }
        val remaining = state.tabs.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val replacement = BrowserTab(isIncognito = false)
            _uiState.update {
                it.copy(
                    tabs = listOf(replacement),
                    activeTabId = replacement.id,
                    isIncognitoSwitcherFilter = false,
                    recentlyClosedTabs = updatedClosed
                )
            }
        } else {
            val newActive = if (state.activeTabId == tabId) remaining.last().id else state.activeTabId
            _uiState.update {
                it.copy(tabs = remaining, activeTabId = newActive, recentlyClosedTabs = updatedClosed)
            }
        }
    }

    fun reopenClosedTab() {
        val state = _uiState.value
        val target = state.recentlyClosedTabs.firstOrNull() ?: return
        val restored = target.copy(id = java.util.UUID.randomUUID().toString(), isLoading = false, progress = 0)
        _uiState.update {
            it.copy(
                tabs = it.tabs + restored,
                activeTabId = restored.id,
                recentlyClosedTabs = it.recentlyClosedTabs.drop(1),
                showTabSwitcher = false,
                isIncognitoSwitcherFilter = false,
                snackbarMessage = "Restored ${restored.title}"
            )
        }
    }

    fun closeAllTabs(incognitoOnly: Boolean) {
        val state = _uiState.value
        val toClose = state.tabs.filter { it.isIncognito == incognitoOnly }
        val updatedClosed = if (!incognitoOnly) {
            val saveable = toClose.filter { !InternalUrls.isInternal(it.url) }.map { it.copy(isLoading = false, progress = 0) }
            (saveable.reversed() + state.recentlyClosedTabs).take(12)
        } else {
            state.recentlyClosedTabs
        }
        toClose.forEach { t ->
            sessions.remove(t.id)?.let { GeckoEngine.detachSession(it) }
            savedSessionStates.remove(t.id)
            clearNetworkBuffersFor(t.id)
        }
        val remaining = state.tabs.filterNot { it.isIncognito == incognitoOnly }
        if (remaining.isEmpty()) {
            val replacement = BrowserTab()
            _uiState.update {
                it.copy(
                    tabs = listOf(replacement),
                    activeTabId = replacement.id,
                    isIncognitoSwitcherFilter = false,
                    recentlyClosedTabs = updatedClosed
                )
            }
        } else {
            val nextId = if (remaining.any { it.id == state.activeTabId }) state.activeTabId else remaining.last().id
            _uiState.update { it.copy(tabs = remaining, activeTabId = nextId, recentlyClosedTabs = updatedClosed) }
        }
        showMessage(if (incognitoOnly) "Closed all Incognito tabs" else "Closed all tabs")
    }

    fun goBack() {
        val tab = _uiState.value.activeTab
        val session = sessions[tab.id]
        if (!InternalUrls.isInternal(tab.url) && session != null && tab.canGoBack) {
            session.goBack()
        } else if (tab.url != InternalUrls.NEW_TAB) {
            navigate(InternalUrls.NEW_TAB)
        }
    }

    fun goForward() {
        val tab = _uiState.value.activeTab
        val session = sessions[tab.id]
        if (!InternalUrls.isInternal(tab.url) && session != null && tab.canGoForward) {
            session.goForward()
        }
    }

    fun reloadOrStop() {
        val tab = _uiState.value.activeTab
        if (InternalUrls.isInternal(tab.url)) return
        val session = sessions[tab.id] ?: return
        if (tab.isLoading) {
            session.stop()
            updateTabState(tab.id, isLoading = false, progress = 0)
        } else {
            _uiState.update { s ->
                s.copy(
                    tabs = s.tabs.map { if (it.id == tab.id) it.copy(blockedCount = 0, connectedDomains = emptySet()) else it }
                )
            }
            session.reload()
        }
    }

    /**
     * Unconditionally reactivates and reloads the active web tab (used by PiP reload recovery
     * so a stuck-loading or black compositor surface always recovers instead of calling stop()).
     */
    fun forceReloadActiveTab() {
        val tab = _uiState.value.activeTab
        if (InternalUrls.isInternal(tab.url)) return
        val session = sessions[tab.id] ?: return
        runCatching { session.setActive(true) }
        _uiState.update { s ->
            s.copy(
                tabs = s.tabs.map {
                    if (it.id == tab.id) {
                        it.copy(
                            isLoading = true,
                            progress = 10,
                            blockedCount = 0,
                            connectedDomains = emptySet()
                        )
                    } else it
                }
            )
        }
        runCatching { session.stop() }
        runCatching { session.reload() }
    }

    fun updateTabState(
        tabId: String,
        url: String? = null,
        title: String? = null,
        isLoading: Boolean? = null,
        progress: Int? = null,
        canGoBack: Boolean? = null,
        canGoForward: Boolean? = null
    ) {
        _uiState.update { state ->
            val idx = state.tabs.indexOfFirst { it.id == tabId }
            val latestWebUrl = if (url != null && !InternalUrls.isInternal(url)) url else state.lastWebUrl
            if (idx < 0) {
                return@update if (latestWebUrl == state.lastWebUrl) state else state.copy(lastWebUrl = latestWebUrl)
            }
            val t = state.tabs[idx]
            val nextUrl = url ?: t.url
            val nextTitle = title ?: t.title
            val nextLoading = isLoading ?: t.isLoading
            val nextProgress = progress ?: t.progress
            val nextBack = canGoBack ?: t.canGoBack
            val nextForward = canGoForward ?: t.canGoForward
            val tabChanged = nextUrl != t.url ||
                nextTitle != t.title ||
                nextLoading != t.isLoading ||
                nextProgress != t.progress ||
                nextBack != t.canGoBack ||
                nextForward != t.canGoForward
            if (!tabChanged && latestWebUrl == state.lastWebUrl) return@update state
            val updated = if (tabChanged) {
                state.tabs.toMutableList().apply {
                    this[idx] = t.copy(
                        url = nextUrl,
                        title = nextTitle,
                        isLoading = nextLoading,
                        progress = nextProgress,
                        canGoBack = nextBack,
                        canGoForward = nextForward
                    )
                }
            } else {
                state.tabs
            }
            state.copy(tabs = updated, lastWebUrl = latestWebUrl)
        }
    }

    fun recordPageVisit(tabId: String, title: String, url: String) {
        if (InternalUrls.isInternal(url)) return
        val tab = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        if (tab.isIncognito) return
        val cleanTitle = title.ifBlank { ContentBlocker.extractHost(url).ifBlank { url } }
        val newEntry = HistoryItem(title = cleanTitle, url = url)
        var historyToSave: List<HistoryItem>? = null
        _uiState.update { state ->
            val deduped = state.history.filterNot { it.url == url && System.currentTimeMillis() - it.visitedAt < 60_000 }
            val updated = (listOf(newEntry) + deduped).take(250)
            historyToSave = updated
            state.copy(history = updated)
        }
        historyToSave?.let { toSave ->
            viewModelScope.launch(Dispatchers.IO) { store.saveHistory(toSave) }
        }
    }

    fun recordNetworkRequest(tabId: String, requestUrl: String, blocked: Boolean) {
        val host = ContentBlocker.extractHost(requestUrl)
        if (host.isEmpty()) return
        val devToolsOpen = _uiState.value.activeTab.url == InternalUrls.DEVTOOLS
        val shouldScheduleFlush: Boolean
        synchronized(networkLock) {
            if (!blocked) {
                val seen = seenDomainsByTab.getOrPut(tabId) { LinkedHashSet() }
                val isNewDomain = seen.size < 60 && seen.add(host)
                if (!isNewDomain && !devToolsOpen) return
                if (isNewDomain) {
                    pendingDomainsByTab.getOrPut(tabId) { LinkedHashSet() }.add(host)
                }
            } else {
                pendingBlockedByTab[tabId] = (pendingBlockedByTab[tabId] ?: 0) + 1
                pendingTotalBlocked += 1L
            }
            networkLogBuffer.addFirst(NetworkLogEntry(url = requestUrl, host = host, blocked = blocked))
            while (networkLogBuffer.size > 120) {
                networkLogBuffer.removeLast()
            }
            shouldScheduleFlush = networkFlushJob?.isActive != true
            if (shouldScheduleFlush) {
                networkFlushJob = viewModelScope.launch {
                    delay(450L)
                    flushNetworkTelemetry()
                }
            }
        }
    }

    private fun flushNetworkTelemetry() {
        val snapshotLogs: List<NetworkLogEntry>
        val blockedDeltas: Map<String, Int>
        val domainDeltas: Map<String, Set<String>>
        val totalBlockedDelta: Long
        synchronized(networkLock) {
            snapshotLogs = networkLogBuffer.toList()
            blockedDeltas = if (pendingBlockedByTab.isEmpty()) emptyMap() else HashMap(pendingBlockedByTab)
            domainDeltas = if (pendingDomainsByTab.isEmpty()) emptyMap() else pendingDomainsByTab.mapValues { it.value.toSet() }
            totalBlockedDelta = pendingTotalBlocked
            pendingBlockedByTab.clear()
            pendingDomainsByTab.clear()
            pendingTotalBlocked = 0L
        }
        _networkLogs.value = snapshotLogs
        if (blockedDeltas.isEmpty() && domainDeltas.isEmpty() && totalBlockedDelta == 0L) return

        var settingsToPersist: BrowserSettings? = null
        _uiState.update { state ->
            var tabsChanged = false
            val updatedTabs = state.tabs.map { t ->
                val bDelta = blockedDeltas[t.id] ?: 0
                val dDelta = domainDeltas[t.id]
                if (bDelta == 0 && dDelta.isNullOrEmpty()) {
                    t
                } else {
                    val nextDomains = if (!dDelta.isNullOrEmpty() && t.connectedDomains.size < 60) {
                        (t.connectedDomains + dDelta).take(60).toSet()
                    } else {
                        t.connectedDomains
                    }
                    val nextBlocked = t.blockedCount + bDelta
                    if (nextBlocked != t.blockedCount || nextDomains.size != t.connectedDomains.size) {
                        tabsChanged = true
                        t.copy(blockedCount = nextBlocked, connectedDomains = nextDomains)
                    } else {
                        t
                    }
                }
            }
            val newSettings = if (totalBlockedDelta > 0L) {
                val updatedTotal = state.settings.totalBlockedSinceInstall + totalBlockedDelta
                val candidate = state.settings.copy(totalBlockedSinceInstall = updatedTotal)
                if (updatedTotal - lastPersistedBlockedCount >= 10L) {
                    lastPersistedBlockedCount = updatedTotal
                    settingsToPersist = candidate
                }
                candidate
            } else {
                state.settings
            }
            if (!tabsChanged && newSettings === state.settings) {
                state
            } else {
                state.copy(
                    tabs = if (tabsChanged) updatedTabs else state.tabs,
                    settings = newSettings
                )
            }
        }
        settingsToPersist?.let { toSave ->
            viewModelScope.launch(Dispatchers.IO) { store.saveSettings(toSave) }
        }
    }

    fun recordConsoleMessage(level: String, message: String, source: String, line: Int) {
        val entry = ConsoleLogEntry(level = level, message = message, source = source, lineNumber = line)
        _uiState.update { s ->
            s.copy(consoleLogs = (listOf(entry) + s.consoleLogs).take(120))
        }
    }

    fun toggleBookmarkCurrentPage() {
        val tab = _uiState.value.activeTab
        if (InternalUrls.isInternal(tab.url)) {
            showMessage("Internal pages cannot be bookmarked")
            return
        }
        val exists = _uiState.value.bookmarks.any { it.url.equals(tab.url, ignoreCase = true) }
        var bookmarksToSave: List<BookmarkItem>? = null
        _uiState.update { state ->
            val updated = if (exists) {
                state.bookmarks.filterNot { it.url.equals(tab.url, ignoreCase = true) }
            } else {
                listOf(BookmarkItem(title = tab.title.ifBlank { tab.url }, url = tab.url)) + state.bookmarks
            }
            bookmarksToSave = updated
            state.copy(
                bookmarks = updated,
                snackbarMessage = if (exists) "Removed bookmark" else "Bookmarked ${tab.title}"
            )
        }
        bookmarksToSave?.let { toSave ->
            viewModelScope.launch(Dispatchers.IO) { store.saveBookmarks(toSave) }
        }
    }

    fun deleteBookmark(id: String) {
        var bookmarksToSave: List<BookmarkItem>? = null
        _uiState.update { state ->
            val updated = state.bookmarks.filterNot { it.id == id }
            bookmarksToSave = updated
            state.copy(bookmarks = updated)
        }
        bookmarksToSave?.let { toSave ->
            viewModelScope.launch(Dispatchers.IO) { store.saveBookmarks(toSave) }
        }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) { store.saveHistory(emptyList()) }
        _uiState.update { it.copy(history = emptyList(), snackbarMessage = "Browsing history cleared") }
    }

    fun deleteHistoryItem(id: String) {
        var historyToSave: List<HistoryItem>? = null
        _uiState.update { state ->
            val updated = state.history.filterNot { it.id == id }
            historyToSave = updated
            state.copy(history = updated)
        }
        historyToSave?.let { toSave ->
            viewModelScope.launch(Dispatchers.IO) { store.saveHistory(toSave) }
        }
    }

    fun clearAllBrowsingData(context: Context) {
        val appCacheDir = context.applicationContext.cacheDir
        viewModelScope.launch(Dispatchers.IO) {
            store.saveHistory(emptyList())
            runCatching { appCacheDir.deleteRecursively() }
        }
        GeckoEngine.clearAllBrowsingData()
        synchronized(networkLock) {
            networkFlushJob?.cancel()
            networkFlushJob = null
            networkLogBuffer.clear()
            pendingBlockedByTab.clear()
            pendingDomainsByTab.clear()
            seenDomainsByTab.clear()
            pendingTotalBlocked = 0L
        }
        _networkLogs.value = emptyList()
        _uiState.update {
            it.copy(
                history = emptyList(),
                consoleLogs = emptyList(),
                snackbarMessage = "Cleared history, cookies, cache & site storage"
            )
        }
    }

    fun toggleDesktopSite() {
        val tab = _uiState.value.activeTab
        val next = !tab.isDesktopSite
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs.map { if (it.id == tab.id) it.copy(isDesktopSite = next) else it },
                showMenu = false,
                snackbarMessage = if (next) "Desktop site enabled" else "Mobile site restored"
            )
        }
        sessions[tab.id]?.let { session ->
            GeckoEngine.applyDesktopMode(session, next)
        }
    }

    fun setThemeMode(mode: ThemeMode) = updateSettings { it.copy(themeMode = mode) }

    fun setSearchEngine(engine: SearchEngine) = updateSettings { it.copy(searchEngine = engine) }

    fun setWebRtcPolicy(policy: WebRtcPolicy) {
        updateSettings { it.copy(webRtcPolicy = policy) }
        showMessage("WebRTC ICE policy applied: ${policy.label}")
    }

    fun setDohMode(mode: DohMode) {
        updateSettings { it.copy(dohMode = mode) }
        showMessage("DNS-over-HTTPS: ${mode.label}")
    }

    fun setDohUri(rawUri: String) {
        val trimmed = rawUri.trim()
        if (!BrowserCompatPolicy.isValidDohUri(trimmed)) {
            showMessage("DoH server URL must start with https://")
            return
        }
        updateSettings { it.copy(dohUri = trimmed) }
        showMessage("Updated DNS-over-HTTPS resolver")
    }

    fun setFilteringMode(mode: FilteringMode) {
        updateSettings { it.copy(filteringMode = mode) }
        val updatedSettings = _uiState.value.settings
        _uiState.value.tabs.forEach { t ->
            sessions[t.id]?.let { session ->
                GeckoEngine.applySiteTrackingProtection(session, t.url, updatedSettings)
            }
        }
    }

    fun toggleBlockerForHost(host: String) {
        if (host.isBlank()) return
        val disabled = _uiState.value.settings.disabledHosts
        val next = if (disabled.contains(host)) disabled - host else disabled + host
        updateSettings { it.copy(disabledHosts = next) }
        val updatedSettings = _uiState.value.settings
        val activeTab = _uiState.value.activeTab
        getActiveSession()?.let { session ->
            GeckoEngine.applySiteTrackingProtection(session, activeTab.url, updatedSettings)
            session.reload()
        }
    }

    fun setEnhancedDarkMode(enabled: Boolean) {
        updateSettings { it.copy(enhancedDarkMode = enabled) }
        toggleFlagInternal("darken-websites-checkbox-in-themes-setting", enabled)
        viewModelScope.launch {
            sessions.values.forEach { session ->
                GeckoEngine.sendBridgeCommand(
                    session = session,
                    cmd = "dark_mode",
                    args = JSONObject().put("enabled", enabled)
                )
            }
        }
    }

    fun setBottomToolbar(enabled: Boolean) {
        updateSettings { it.copy(bottomToolbar = enabled) }
        toggleFlagInternal("android-bottom-bar", enabled)
    }

    fun setExternalDownloadManager(enabled: Boolean) = updateSettings { it.copy(externalDownloadManager = enabled) }
    fun setBlockThirdPartyCookies(enabled: Boolean) {
        updateSettings { it.copy(blockThirdPartyCookies = enabled) }
    }
    fun setDoNotTrack(enabled: Boolean) = updateSettings { it.copy(doNotTrack = enabled) }
    fun setHttpsOnly(enabled: Boolean) = updateSettings { it.copy(httpsOnly = enabled) }
    fun setJavaScriptEnabled(enabled: Boolean) {
        updateSettings { it.copy(javaScriptEnabled = enabled) }
        sessions.values.forEach { it.settings.allowJavascript = enabled }
    }
    fun setJavaScriptOptimizer(enabled: Boolean) = updateSettings { it.copy(javaScriptOptimizer = enabled) }
    fun setDeveloperMode(enabled: Boolean) = updateSettings { it.copy(developerMode = enabled) }
    fun setPinExtensionsButton(enabled: Boolean) = updateSettings { it.copy(pinExtensionsButton = enabled) }
    fun setMascotAnimationMode(mode: MascotAnimationMode) = updateSettings { it.copy(mascotAnimationMode = mode) }
    fun setBlockPopups(enabled: Boolean) = updateSettings { it.copy(blockPopups = enabled) }
    fun setAutoResumeAfterHandover(enabled: Boolean) = updateSettings { it.copy(autoResumeAfterHandover = enabled) }

    fun addAgentBlockedDomain(rawDomain: String) {
        val domain = AgentAutofillLogic.normalizeDomain(rawDomain)
        if (domain.isBlank() || !domain.contains('.')) {
            showMessage("Enter a valid domain (e.g. bank.example.com)")
            return
        }
        updateSettings { it.copy(agentBlockedDomains = it.agentBlockedDomains + domain) }
        showMessage("Agent blocked on $domain")
    }

    fun removeAgentBlockedDomain(domain: String) {
        updateSettings { it.copy(agentBlockedDomains = it.agentBlockedDomains - domain) }
    }

    fun saveAgentRecipe(title: String, prompt: String, mode: AgentExecutionMode) {
        val recipe = AgentWorkflowTools.sanitizeRecipe(title, prompt, mode) ?: return
        val updated = (_uiState.value.agentRecipes + recipe)
            .distinctBy { "${it.title.lowercase()}|${it.prompt.lowercase()}" }
        viewModelScope.launch { store.saveAgentRecipes(updated) }
        _uiState.update { it.copy(agentRecipes = updated, snackbarMessage = "Saved recipe: ${recipe.title}") }
    }

    fun deleteAgentRecipe(id: String) {
        val updated = _uiState.value.agentRecipes.filterNot { it.id == id && !it.isBuiltIn }
        viewModelScope.launch { store.saveAgentRecipes(updated) }
        _uiState.update { it.copy(agentRecipes = updated) }
    }

    fun clearAgentAuditLog() {
        viewModelScope.launch { store.saveAgentAuditLog(emptyList()) }
        _uiState.update { it.copy(agentAuditLog = emptyList(), snackbarMessage = "Cleared agent audit history") }
    }

    private fun recordAgentAudit(
        status: String,
        summary: String,
        providerModel: String = ""
    ) {
        val goal = activeAgentGoal.trim()
        if (goal.isEmpty()) return
        val state = _uiState.value
        val scrubbedSummary = AgentAutofillLogic.redactVaultSecrets(summary, state.autofillProfile)
        val entry = AgentAuditEntry(
            goal = AgentAutofillLogic.redactVaultSecrets(goal, state.autofillProfile),
            mode = state.agentMode.label,
            status = status,
            steps = state.agentStep,
            host = AgentAutofillLogic.normalizeDomain(state.activeTab.url),
            providerModel = providerModel,
            summary = scrubbedSummary
        )
        val updated = (listOf(entry) + state.agentAuditLog).take(AgentWorkflowTools.MAX_AUDIT_ENTRIES)
        viewModelScope.launch { store.saveAgentAuditLog(updated) }
        _uiState.update { it.copy(agentAuditLog = updated) }
    }

    fun saveAutofillProfile(profile: AutofillProfile) {
        val ctx = getApplication<Application>().applicationContext
        viewModelScope.launch {
            val saved = AgentAutofillVault.save(ctx, profile)
            _uiState.update {
                it.copy(
                    autofillProfile = saved,
                    snackbarMessage = "Autofill profile encrypted & saved (${saved.filledFieldCount()} fields)"
                )
            }
        }
    }

    fun clearAutofillProfile() {
        val ctx = getApplication<Application>().applicationContext
        viewModelScope.launch {
            AgentAutofillVault.clearAll(ctx)
            _uiState.update {
                it.copy(
                    autofillProfile = AutofillProfile(),
                    snackbarMessage = "Cleared encrypted autofill profile"
                )
            }
        }
    }

    // --- Offline Companion Queue & Connectivity Auto-Load ---
    fun setConnectivityStatus(offline: Boolean) {
        val wasOffline = _uiState.value.isOffline
        if (wasOffline == offline) return
        _uiState.update { it.copy(isOffline = offline) }
        if (wasOffline && !offline) {
            autoLoadPendingOfflineQueue()
            onMcpNetworkRestored()
        }
    }

    private fun autoLoadPendingOfflineQueue() {
        val currentQueue = _uiState.value.offlineQueue
        val (next, remaining) = CompanionLogic.popNextOfflineItem(currentQueue)
        if (next != null) {
            viewModelScope.launch { store.saveOfflineQueue(remaining) }
            _uiState.update {
                it.copy(
                    offlineQueue = remaining,
                    snackbarMessage = if (remaining.isEmpty()) {
                        "Back online — opening ${next.title}"
                    } else {
                        "Back online — opening ${next.title} (${remaining.size} more queued)"
                    }
                )
            }
            navigate(next.resolvedUrl)
        } else if (!InternalUrls.isInternal(_uiState.value.activeTab.url)) {
            showMessage("Back online! Tap Retry to refresh if needed.")
        }
    }

    fun queueOfflineInput(rawInput: String) {
        val clean = rawInput.trim()
        if (clean.isEmpty()) return
        val resolved = resolveInputToUrl(clean)
        val title = if (clean.startsWith("http")) {
            ContentBlocker.extractHost(resolved).ifBlank { clean }
        } else {
            clean
        }
        val updated = CompanionLogic.addOfflineItem(
            queue = _uiState.value.offlineQueue,
            input = clean,
            resolvedUrl = resolved,
            title = title
        )
        viewModelScope.launch { store.saveOfflineQueue(updated) }
        _uiState.update {
            it.copy(
                offlineQueue = updated,
                snackbarMessage = "Saved \"$title\" for when you're back online"
            )
        }
    }

    fun removeOfflineQueueItem(id: String) {
        val updated = _uiState.value.offlineQueue.filterNot { it.id == id }
        viewModelScope.launch { store.saveOfflineQueue(updated) }
        _uiState.update { it.copy(offlineQueue = updated) }
    }

    fun openOfflineQueueItem(id: String) {
        val item = _uiState.value.offlineQueue.firstOrNull { it.id == id } ?: return
        val remaining = _uiState.value.offlineQueue.filterNot { it.id == id }
        viewModelScope.launch { store.saveOfflineQueue(remaining) }
        _uiState.update { it.copy(offlineQueue = remaining) }
        navigate(item.resolvedUrl)
    }

    // --- Download Manager & Mascot Completion Reactions ---
    fun recordDownloadStarted(
        downloadManagerId: Long,
        fileName: String,
        url: String,
        mimeType: String
    ) {
        val record = DownloadRecord(
            downloadManagerId = downloadManagerId,
            fileName = fileName,
            url = url,
            mimeType = mimeType
        )
        val updated = (listOf(record) + _uiState.value.downloads).take(100)
        viewModelScope.launch { store.saveDownloads(updated) }
        _uiState.update {
            it.copy(
                downloads = updated,
                snackbarMessage = "Downloading $fileName"
            )
        }
    }

    fun markDownloadComplete(downloadManagerId: Long, succeeded: Boolean) {
        val (matched, updated) = CompanionLogic.updateDownloadStatus(
            records = _uiState.value.downloads,
            downloadManagerId = downloadManagerId,
            succeeded = succeeded
        )
        if (matched == null) return
        viewModelScope.launch { store.saveDownloads(updated) }
        _uiState.update {
            it.copy(
                downloads = updated,
                downloadReactionFileName = if (succeeded) matched.fileName else null,
                snackbarMessage = if (!succeeded) "Download failed: ${matched.fileName}" else it.snackbarMessage
            )
        }
    }

    fun dismissDownloadReaction() {
        _uiState.update { it.copy(downloadReactionFileName = null) }
    }

    fun deleteDownloadRecord(id: String) {
        val updated = _uiState.value.downloads.filterNot { it.id == id }
        viewModelScope.launch { store.saveDownloads(updated) }
        _uiState.update { it.copy(downloads = updated) }
    }

    fun clearDownloads() {
        viewModelScope.launch { store.saveDownloads(emptyList()) }
        _uiState.update { it.copy(downloads = emptyList(), snackbarMessage = "Cleared download list") }
    }

    // --- Reader Mode (reuses existing Readability extractor) ---
    fun openReaderMode() {
        val session = getActiveSession()
        val tab = _uiState.value.activeTab
        if (session == null || InternalUrls.isInternal(tab.url)) {
            showMessage("Open a web article first to use Reader Mode.")
            return
        }
        _uiState.update {
            it.copy(
                showReaderMode = true,
                readerLoading = true,
                readerContent = null,
                showMenu = false
            )
        }
        viewModelScope.launch {
            val content = AgentGeckoBridge.readPageClean(session)
            _uiState.update {
                it.copy(
                    readerLoading = false,
                    readerContent = content
                )
            }
        }
    }

    fun closeReaderMode() {
        _uiState.update { it.copy(showReaderMode = false) }
    }

    private fun updateSettings(transform: (BrowserSettings) -> BrowserSettings) {
        var toSave: BrowserSettings? = null
        _uiState.update { state ->
            val updated = transform(state.settings)
            toSave = updated
            state.copy(settings = updated)
        }
        toSave?.let { updated ->
            GeckoEngine.applyRuntimeSettings(updated)
            viewModelScope.launch(Dispatchers.IO) { store.saveSettings(updated) }
        }
    }

    fun toggleFlag(flagId: String) {
        val current = _uiState.value.flags.firstOrNull { it.id == flagId } ?: return
        val next = !current.enabled
        toggleFlagInternal(flagId, next)
        when (flagId) {
            "android-bottom-bar" -> updateSettings { it.copy(bottomToolbar = next) }
            "darken-websites-checkbox-in-themes-setting" -> setEnhancedDarkMode(next)
        }
    }

    private fun toggleFlagInternal(flagId: String, enabled: Boolean) {
        var toSave: List<BrowserFlag>? = null
        _uiState.update { state ->
            val updated = state.flags.map { if (it.id == flagId) it.copy(enabled = enabled) else it }
            toSave = updated
            state.copy(flags = updated)
        }
        toSave?.let { updated ->
            viewModelScope.launch(Dispatchers.IO) { store.saveFlags(updated) }
        }
    }

    fun resetAllFlags() {
        val reset = DefaultData.defaultFlags
        viewModelScope.launch(Dispatchers.IO) { store.saveFlags(reset) }
        _uiState.update {
            it.copy(
                flags = reset,
                settings = it.settings.copy(bottomToolbar = false, enhancedDarkMode = false),
                snackbarMessage = "All experiments reset to defaults"
            )
        }
    }

    fun toggleExtensionEnabled(extId: String) {
        updateExtensions { list -> list.map { if (it.id == extId) it.copy(enabled = !it.enabled) else it } }
    }

    fun toggleExtensionIncognito(extId: String) {
        updateExtensions { list -> list.map { if (it.id == extId) it.copy(allowInIncognito = !it.allowInIncognito) else it } }
    }

    fun toggleExtensionPinned(extId: String) {
        updateExtensions { list -> list.map { if (it.id == extId) it.copy(pinnedToToolbar = !it.pinnedToToolbar) else it } }
    }

    fun removeExtension(extId: String) {
        val ext = _uiState.value.extensions.firstOrNull { it.id == extId } ?: return
        if (ext.isBuiltIn) {
            showMessage("Built-in extension can be disabled instead of removed")
            return
        }
        updateExtensions { list -> list.filterNot { it.id == extId } }
        _uiState.update { it.copy(selectedExtensionId = null, snackbarMessage = "Removed ${ext.name}") }
    }

    fun installExtensionFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            ExtensionInstaller.importFromUri(context, uri).onSuccess { ext ->
                updateExtensions { list -> list.filterNot { it.id == ext.id } + ext }
                showMessage("Installed ${ext.name} (MV${ext.manifestVersion})")
            }.onFailure { err ->
                showMessage("Install failed: ${err.message ?: "Invalid package"}")
            }
        }
    }

    private fun updateExtensions(transform: (List<BrowserExtension>) -> List<BrowserExtension>) {
        var toSave: List<BrowserExtension>? = null
        _uiState.update { state ->
            val updated = transform(state.extensions)
            toSave = updated
            state.copy(extensions = updated)
        }
        toSave?.let { updated ->
            viewModelScope.launch(Dispatchers.IO) { store.saveExtensions(updated) }
        }
    }

    fun selectExtensionDetails(extId: String?) {
        _uiState.update { it.copy(selectedExtensionId = extId) }
    }

    fun setShowTabSwitcher(show: Boolean) {
        _uiState.update {
            it.copy(
                showTabSwitcher = show,
                showMenu = false,
                showShieldPopup = false,
                isIncognitoSwitcherFilter = it.activeTab.isIncognito
            )
        }
    }

    fun setSwitcherIncognitoFilter(incognito: Boolean) {
        _uiState.update { it.copy(isIncognitoSwitcherFilter = incognito) }
    }

    fun setShowShieldPopup(show: Boolean) {
        _uiState.update { it.copy(showShieldPopup = show, showMenu = false) }
    }

    fun setShowMenu(show: Boolean) {
        _uiState.update { it.copy(showMenu = show, showShieldPopup = false) }
    }

    fun setShowFindBar(show: Boolean) {
        _uiState.update { it.copy(showFindBar = show, showMenu = false, findQuery = if (!show) "" else it.findQuery, findMatches = "") }
        if (!show) getActiveSession()?.finder?.clear()
    }

    fun updateFindQuery(query: String) {
        _uiState.update { it.copy(findQuery = query) }
        val session = getActiveSession() ?: return
        if (query.isBlank()) {
            session.finder.clear()
            _uiState.update { it.copy(findMatches = "") }
        } else {
            session.finder.find(query, 0).accept(
                { res ->
                    if (res != null) {
                        val label = if (res.total == 0) "0/0" else "${res.current}/${res.total}"
                        _uiState.update { it.copy(findMatches = label) }
                    }
                },
                { }
            )
        }
    }

    fun findNext(forward: Boolean) {
        val query = _uiState.value.findQuery
        if (query.isBlank()) return
        val flags = if (forward) 0 else org.mozilla.geckoview.GeckoSession.FINDER_FIND_BACKWARDS
        getActiveSession()?.finder?.find(query, flags)?.accept(
            { res ->
                if (res != null) {
                    val label = if (res.total == 0) "0/0" else "${res.current}/${res.total}"
                    _uiState.update { it.copy(findMatches = label) }
                }
            },
            { }
        )
    }

    fun updateFindMatches(activeOrdinal: Int, count: Int) {
        val label = if (count == 0) "0/0" else "${activeOrdinal + 1}/$count"
        _uiState.update { it.copy(findMatches = label) }
    }

    fun refreshDevToolsSnapshot() {
        val targetTab = _uiState.value.tabs.firstOrNull { !InternalUrls.isInternal(it.url) }
        val session = targetTab?.let { sessions[it.id] }
        if (session == null) {
            _uiState.update {
                it.copy(
                    inspectedDom = "<!-- Open a web page first, then reopen devtools://devtools to inspect its live DOM. -->",
                    inspectedStorage = "No active web page loaded."
                )
            }
            return
        }

        viewModelScope.launch {
            val html = GeckoEngine.sendBridgeCommand(session, "dom_html")?.optString("html").orEmpty()
            _uiState.update { it.copy(inspectedDom = html.ifBlank { "<html><!-- Waiting for page bridge --></html>" }) }
            val storage = GeckoEngine.sendBridgeCommand(session, "storage_info")?.optString("info").orEmpty()
            _uiState.update { it.copy(inspectedStorage = storage.ifBlank { "Storage unavailable." }) }
        }
    }

    fun runConsoleJs(expression: String) {
        if (expression.isBlank()) return
        val targetTab = _uiState.value.tabs.firstOrNull { !InternalUrls.isInternal(it.url) }
        val session = targetTab?.let { sessions[it.id] }
        recordConsoleMessage("CMD", "> $expression", "devtools", 0)
        if (session == null) {
            recordConsoleMessage("WARN", "Open an HTTP/HTTPS tab to execute JavaScript.", "devtools", 0)
            return
        }
        viewModelScope.launch {
            val res = GeckoEngine.sendBridgeCommand(
                session = session,
                cmd = "eval_js",
                args = JSONObject().put("code", expression)
            )
            recordConsoleMessage("LOG", res?.optString("result").orEmpty().ifEmpty { "undefined" }, "devtools", 0)
        }
    }

    private fun decodeJsString(raw: String?): String {
        if (raw == null || raw == "null") return ""
        return runCatching {
            org.json.JSONArray("[$raw]").getString(0)
        }.getOrDefault(raw.trim('"'))
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun endTask(taskKey: String) {
        when {
            taskKey.startsWith("tab:") -> {
                val id = taskKey.removePrefix("tab:")
                closeTab(id)
                showMessage("Terminated tab process")
            }
            taskKey.startsWith("ext:") -> {
                val id = taskKey.removePrefix("ext:")
                val ext = _uiState.value.extensions.firstOrNull { it.id == id }
                if (ext != null && ext.enabled) {
                    toggleExtensionEnabled(id)
                    showMessage("Stopped ${ext.name}")
                }
            }
        }
    }

    // --- Built-in MV3 Pip Pip Agent Controller ---
    private var agentJob: Job? = null
    private var handoverWatchJob: Job? = null
    private var pendingApprovalAction: AgentStepAction? = null
    private var pendingApprovalSnapshot: PageDomSnapshot? = null
    private var activeAgentGoal: String = ""
    private var activeAgentHistory = mutableListOf<String>()
    private var activeAgentPlan: List<AgentPlanStep> = emptyList()
    private var activeExtractedText: String = ""
    private var requestVisionNextStep: Boolean = false
    private var rejectedPrematureHandoff = false
    private val loopGuard = AgentLoopGuard()
    private val activeBgSessions = CopyOnWriteArrayList<GeckoSession>()

    fun setAgentMode(mode: AgentExecutionMode) {
        _uiState.update { it.copy(agentMode = mode) }
    }

    private fun closeAllBgAgentSessions() {
        val snapshot = activeBgSessions.toList()
        activeBgSessions.clear()
        if (snapshot.isEmpty()) return
        viewModelScope.launch(Dispatchers.Main.immediate) {
            snapshot.forEach { bg -> GeckoEngine.detachSession(bg) }
        }
    }

    private sealed interface AgentActionResult {
        data object PausedOrBlocked : AgentActionResult
        data class Executed(
            val verification: AgentSafetyGuard.ActionVerification,
            val needsVisionRetry: Boolean = false,
            val updatedSnapshot: PageDomSnapshot? = null
        ) : AgentActionResult
    }

    private fun persistAgentCheckpoint(status: AgentTaskCheckpoint.Status, step: Int = _uiState.value.agentStep) {
        if (activeAgentGoal.isBlank()) return
        val cp = AgentTaskCheckpoint(
            goal = activeAgentGoal,
            currentStep = step,
            maxSteps = AgentSafetyGuard.MAX_AGENT_STEPS,
            status = status,
            plan = activeAgentPlan,
            history = activeAgentHistory.takeLast(12),
            lastUrl = _uiState.value.activeTab.url,
            updatedAt = System.currentTimeMillis()
        )
        viewModelScope.launch {
            store.saveAgentCheckpoint(cp)
        }
        _uiState.update {
            it.copy(agentResumableCheckpoint = if (cp.canResume) cp else null)
        }
    }

    fun dismissSavedAgentTask() {
        viewModelScope.launch { store.clearAgentCheckpoint() }
        _uiState.update { it.copy(agentResumableCheckpoint = null, agentPlanSteps = emptyList()) }
    }

    fun resumeSavedAgentTask() {
        val cp = _uiState.value.agentResumableCheckpoint ?: return
        agentJob?.cancel()
        activeAgentGoal = cp.goal
        activeAgentHistory = cp.history.toMutableList()
        activeAgentPlan = cp.plan
        activeExtractedText = ""
        requestVisionNextStep = false
        loopGuard.reset()
        pendingApprovalAction = null
        pendingApprovalSnapshot = null
        _uiState.update {
            it.copy(
                agentRunning = true,
                agentStep = cp.currentStep,
                agentPlanSteps = cp.plan,
                agentResumableCheckpoint = null,
                agentCaptchaHandover = false,
                agentPendingApproval = null
            )
        }
        appendAgentMessage("system", "Resuming saved task: ${cp.goal}", badge = "RESUME")
        val next = (cp.currentStep + 1).coerceIn(1, AgentSafetyGuard.MAX_AGENT_STEPS)
        launchAgentLoop(startStep = next)
    }

    fun toggleAgentPanel() {
        _uiState.update { it.copy(showAgentPanel = !it.showAgentPanel, showMenu = false) }
    }

    fun setShowAgentPanel(show: Boolean) {
        _uiState.update { it.copy(showAgentPanel = show) }
    }

    fun saveAiKeyConfig(snapshot: AgentKeySnapshot) {
        val ctx = getApplication<Application>().applicationContext
        viewModelScope.launch {
            AgentKeyVault.save(ctx, snapshot)
            _uiState.update {
                it.copy(
                    aiKeyConfig = snapshot,
                    snackbarMessage = "Saved AI keys securely (${snapshot.configuredCount()}/3 configured)"
                )
            }
        }
    }

    fun clearAllAiKeys() {
        val ctx = getApplication<Application>().applicationContext
        viewModelScope.launch {
            AgentKeyVault.clearAll(ctx)
            _uiState.update {
                it.copy(
                    aiKeyConfig = AgentKeySnapshot(),
                    aiTestStatus = null,
                    aiTestSucceeded = null,
                    snackbarMessage = "Cleared all saved AI API keys"
                )
            }
        }
    }

    fun testAiProvider(provider: AiProvider, key: String, customModel: String) {
        _uiState.update {
            it.copy(
                aiTestingProvider = provider,
                aiTestStatus = null,
                aiTestSucceeded = null
            )
        }
        viewModelScope.launch {
            val result = AgentBackendClient.testProviderConnection(
                provider = provider,
                apiKey = key,
                customModel = customModel
            )
            _uiState.update {
                it.copy(
                    aiTestingProvider = null,
                    aiTestSucceeded = result.isSuccess,
                    aiTestStatus = result.getOrElse { err ->
                        err.message ?: "${provider.label} connection failed."
                    }
                )
            }
        }
    }

    fun dismissAiTestStatus() {
        _uiState.update { it.copy(aiTestStatus = null, aiTestSucceeded = null) }
    }

    private fun appendAgentMessage(
        role: String,
        text: String,
        badge: String = "",
        csvData: String = "",
        csvTitle: String = ""
    ) {
        _uiState.update { s ->
            s.copy(
                agentMessages = (
                    s.agentMessages + AgentChatMessage(
                        role = role,
                        text = text,
                        badge = badge,
                        csvData = csvData,
                        csvTitle = csvTitle
                    )
                ).takeLast(80)
            )
        }
    }

    fun stopAgent() {
        agentJob?.cancel()
        agentJob = null
        handoverWatchJob?.cancel()
        handoverWatchJob = null
        closeAllBgAgentSessions()
        pendingApprovalAction = null
        pendingApprovalSnapshot = null
        requestVisionNextStep = false
        rejectedPrematureHandoff = false
        loopGuard.reset()
        if (activeAgentGoal.isNotBlank() && _uiState.value.agentStep > 0) {
            persistAgentCheckpoint(AgentTaskCheckpoint.Status.PAUSED)
        }
        _uiState.update {
            it.copy(
                agentRunning = false,
                agentCaptchaHandover = false,
                agentHandoverReason = "",
                agentHandoverReadyToResume = false,
                agentPendingApproval = null,
                bgAgentTabs = it.bgAgentTabs.map { t ->
                    if (t.status == BgAgentTabProgress.Status.LOADING ||
                        t.status == BgAgentTabProgress.Status.EXTRACTING ||
                        t.status == BgAgentTabProgress.Status.QUEUED
                    ) {
                        t.copy(status = BgAgentTabProgress.Status.FAILED)
                    } else t
                }
            )
        }
        appendAgentMessage("system", "Agent stopped. Background tabs closed & RAM freed.", badge = "STOPPED")
        recordAgentAudit(status = "STOPPED", summary = "Stopped by user")
    }

    fun quickAgentSnapshot() {
        val session = getActiveSession()
        if (session == null || InternalUrls.isInternal(_uiState.value.activeTab.url)) {
            appendAgentMessage("system", "Open an HTTP/HTTPS web page first to capture a sanitized DOM snapshot.")
            return
        }
        viewModelScope.launch {
            val snap = AgentGeckoBridge.takeSnapshot(session)
            if (snap == null) {
                appendAgentMessage("system", "Could not capture DOM snapshot.")
                return@launch
            }
            if (snap.captchaDetected) {
                _uiState.update { it.copy(agentCaptchaHandover = true) }
                appendAgentMessage("safety", "CAPTCHA detected on page. Handed over to you.", badge = "SAFETY")
            }
            val redacted = snap.elements.count { it.sensitive }
            val approvalFlagged = snap.elements.count { it.requiresApproval }
            appendAgentMessage(
                "agent",
                "Captured ${snap.elements.size} interactive elements on ${snap.title.ifBlank { snap.url }}.\n" +
                    "Redacted sensitive fields: $redacted • Approval-gated actions: $approvalFlagged.",
                badge = "DOM SNAPSHOT"
            )
        }
    }

    fun quickAgentReadPage() {
        val session = getActiveSession()
        if (session == null || InternalUrls.isInternal(_uiState.value.activeTab.url)) {
            appendAgentMessage("system", "Open an HTTP/HTTPS web page first to extract readable text.")
            return
        }
        viewModelScope.launch {
            val readable = AgentGeckoBridge.readPageClean(session)
            if (readable == null) {
                appendAgentMessage("system", "Could not extract readable content from this page.")
                return@launch
            }
            activeExtractedText = readable.text
            appendAgentMessage(
                "agent",
                "${readable.title.ifBlank { readable.url }} (${readable.chars} chars)\n\n${readable.text.take(650)}",
                badge = "READ PAGE"
            )
        }
    }

    fun quickAgentExtractTable() {
        val session = getActiveSession()
        if (session == null || InternalUrls.isInternal(_uiState.value.activeTab.url)) {
            appendAgentMessage("system", "Open an HTTP/HTTPS web page with a table or list first.")
            return
        }
        viewModelScope.launch {
            val table = AgentGeckoBridge.extractTables(session)
            if (table == null) {
                appendAgentMessage("system", "No HTML table or structured list found on this page.", badge = "EXTRACT")
                return@launch
            }
            val profile = _uiState.value.autofillProfile
            val safeCsv = AgentAutofillLogic.redactVaultSecrets(AgentWorkflowTools.toCsv(table), profile)
            val safePreview = AgentAutofillLogic.redactVaultSecrets(AgentWorkflowTools.toCompactPreview(table), profile)
            appendAgentMessage(
                role = "agent",
                text = safePreview,
                badge = "TABLE • ${table.totalRows} ROWS",
                csvData = safeCsv,
                csvTitle = table.title
            )
        }
    }

    fun quickAgentScroll(direction: String) {
        val session = getActiveSession()
        if (session == null || InternalUrls.isInternal(_uiState.value.activeTab.url)) {
            appendAgentMessage("system", "Open a web page to scroll.")
            return
        }
        viewModelScope.launch {
            AgentGeckoBridge.scrollPage(session, direction)
            appendAgentMessage("system", "Scrolled $direction.")
        }
    }

    fun runAgentGoal(goal: String) {
        val normalizedGoal = AgentSafetyGuard.normalizeVoiceGoal(goal)
        if (normalizedGoal.isBlank()) return
        val agentExt = _uiState.value.extensions.firstOrNull { it.id == DefaultData.PIP_PIP_AGENT_EXT_ID }
        if (agentExt == null || !agentExt.enabled) {
            appendAgentMessage("system", "Enable Pip Pip Agent in chrome://extensions first.")
            return
        }
        if (_uiState.value.activeTab.isIncognito && !agentExt.allowInIncognito) {
            appendAgentMessage("safety", "Pip Pip Agent is disabled in Incognito. Allow it in Extension Details if needed.", badge = "INCOGNITO")
            return
        }
        val activeUrl = _uiState.value.activeTab.url
        if (!InternalUrls.isInternal(activeUrl) &&
            AgentWorkflowTools.isDomainBlockedByUser(activeUrl, _uiState.value.settings.agentBlockedDomains)
        ) {
            val host = AgentAutofillLogic.normalizeDomain(activeUrl)
            activeAgentGoal = normalizedGoal
            appendAgentMessage("safety", "Agent is blocked on $host by your 'Never Run Agent Here' list in Settings.", badge = "BLOCKED SITE")
            recordAgentAudit(status = "BLOCKED", summary = "User blocklist prevented run on $host")
            return
        }

        agentJob?.cancel()
        handoverWatchJob?.cancel()
        handoverWatchJob = null
        closeAllBgAgentSessions()
        activeAgentGoal = normalizedGoal
        activeAgentHistory.clear()
        activeAgentPlan = emptyList()
        activeExtractedText = ""
        requestVisionNextStep = false
        rejectedPrematureHandoff = false
        loopGuard.reset()
        pendingApprovalAction = null
        pendingApprovalSnapshot = null

        val activeIsInternal = InternalUrls.isInternal(_uiState.value.activeTab.url)
        val resolvedMode = AgentResearchLogic.resolveExecutionMode(
            goal = normalizedGoal,
            selectedMode = _uiState.value.agentMode,
            activeTabIsInternal = activeIsInternal
        )

        val previousMode = _uiState.value.agentMode
        appendAgentMessage("user", normalizedGoal)
        if (previousMode == AgentExecutionMode.MULTI_TAB && resolvedMode == AgentExecutionMode.NAVIGATE) {
            appendAgentMessage(
                role = "system",
                text = "Interactive/login task detected — opening in your visible tab so you can sign in & approve safely.",
                badge = "LIVE TAB"
            )
        }
        _uiState.update {
            it.copy(
                agentRunning = true,
                agentStep = 0,
                agentPlanSteps = emptyList(),
                agentResumableCheckpoint = null,
                agentCaptchaHandover = false,
                agentHandoverReason = "",
                agentHandoverReadyToResume = false,
                agentPendingApproval = null,
                bgAgentTabs = emptyList(),
                agentSources = emptyList()
            )
        }

        when (resolvedMode) {
            AgentExecutionMode.CHAT_RESEARCH -> launchChatResearch(normalizedGoal)
            AgentExecutionMode.MULTI_TAB -> launchMultiTabBackgroundAgent(normalizedGoal)
            else -> {
                persistAgentCheckpoint(AgentTaskCheckpoint.Status.RUNNING, step = 0)
                launchAgentLoop(startStep = 1)
            }
        }
    }

    private fun launchChatResearch(goal: String) {
        agentJob = viewModelScope.launch {
            try {
                appendAgentMessage(
                    role = "system",
                    text = "Running low-token Chat Research (0 extra GeckoView tabs)…",
                    badge = "FAST RESEARCH"
                )
                val result = AgentResearchClient.runFastChatResearch(
                    goal = goal,
                    keyConfig = _uiState.value.aiKeyConfig,
                    onProgress = { status ->
                        _uiState.update { it.copy(agentStep = (it.agentStep + 1).coerceAtMost(3)) }
                        appendAgentMessage("system", status)
                    }
                )
                result.onSuccess { res ->
                    _uiState.update {
                        it.copy(
                            agentRunning = false,
                            agentSources = res.sources
                        )
                    }
                    val modelTag = if (res.providerUsed.isNotBlank()) " • ${res.providerUsed}/${res.modelUsed}" else ""
                    appendAgentMessage("agent", res.answer, badge = "${res.methodLabel}$modelTag")
                    recordAgentAudit(status = "DONE", summary = res.answer.take(180), providerModel = "${res.providerUsed}/${res.modelUsed}".trim('/'))
                }.onFailure { err ->
                    _uiState.update { it.copy(agentRunning = false) }
                    appendAgentMessage(
                        role = "safety",
                        text = err.message ?: "Chat research failed.",
                        badge = "RESEARCH"
                    )
                    recordAgentAudit(status = "ERROR", summary = err.message ?: "Chat research failed.")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { it.copy(agentRunning = false) }
                appendAgentMessage("safety", "Research error: ${t.message ?: "unknown"}", badge = "ERROR")
            }
        }
    }

    private fun launchMultiTabBackgroundAgent(goal: String) {
        val isIncognito = _uiState.value.activeTab.isIncognito
        val settingsSnapshot = _uiState.value.settings
        val keyConfig = _uiState.value.aiKeyConfig
        agentJob = viewModelScope.launch {
            try {
                appendAgentMessage(
                    role = "system",
                    text = "Discovering up to ${AgentResearchLogic.MAX_BG_AGENT_TABS} URLs for parallel background tabs…",
                    badge = "MULTI-TAB (≤${AgentResearchLogic.MAX_BG_AGENT_TABS})"
                )
                val targets = AgentResearchClient.discoverUrls(goal, AgentResearchLogic.MAX_BG_AGENT_TABS)
                if (targets.isEmpty()) {
                    _uiState.update { it.copy(agentRunning = false) }
                    appendAgentMessage("safety", "Could not find public URLs to open in background tabs.", badge = "MULTI-TAB")
                    return@launch
                }

                val initialProgress = targets.mapIndexed { idx, src ->
                    BgAgentTabProgress(
                        index = idx,
                        url = src.url,
                        title = src.title.ifBlank { AgentResearchLogic.hostLabel(src.url) },
                        status = BgAgentTabProgress.Status.QUEUED
                    )
                }
                _uiState.update { it.copy(bgAgentTabs = initialProgress, agentStep = 1) }

                val extracted = targets.mapIndexed { idx, src ->
                    async {
                        extractInBackgroundGeckoTab(
                            index = idx,
                            source = src,
                            settings = settingsSnapshot,
                            isIncognito = isIncognito
                        )
                    }
                }.awaitAll().filterNotNull()

                if (extracted.isEmpty()) {
                    val topUrl = targets.firstOrNull()?.url
                    if (topUrl != null && AgentResearchLogic.isSafePublicHttpUrl(topUrl)) {
                        appendAgentMessage(
                            role = "system",
                            text = "This site needs a live visible tab (JS/login). Opening ${AgentResearchLogic.hostLabel(topUrl)} for you…",
                            badge = "OPENED TAB"
                        )
                        navigate(topUrl)
                    }
                    _uiState.update { it.copy(agentRunning = false) }
                    appendAgentMessage(
                        "safety",
                        "Background tabs could not read this page (login or JS wall). Use Browse mode on the visible tab or Chat Research.",
                        badge = "MULTI-TAB"
                    )
                    return@launch
                }

                _uiState.update { it.copy(agentStep = 2) }
                appendAgentMessage(
                    role = "system",
                    text = "Extracted ${extracted.size} background tabs & freed RAM. Synthesizing in 1 LLM call…",
                    badge = "SYNTHESIS"
                )
                val summary = AgentResearchClient.synthesizeExtractedPages(
                    goal = goal,
                    sources = extracted,
                    keyConfig = keyConfig,
                    methodLabel = "MULTI-TAB • ${extracted.size} BG TABS (CLOSED)"
                )
                summary.onSuccess { res ->
                    _uiState.update {
                        it.copy(
                            agentRunning = false,
                            agentStep = 3,
                            agentSources = res.sources
                        )
                    }
                    val modelTag = if (res.providerUsed.isNotBlank()) " • ${res.providerUsed}/${res.modelUsed}" else ""
                    appendAgentMessage("agent", res.answer, badge = "${res.methodLabel}$modelTag")
                    recordAgentAudit(status = "DONE", summary = res.answer.take(180), providerModel = "${res.providerUsed}/${res.modelUsed}".trim('/'))
                }.onFailure { err ->
                    _uiState.update { it.copy(agentRunning = false) }
                    appendAgentMessage("safety", err.message ?: "Synthesis failed.", badge = "ERROR")
                    recordAgentAudit(status = "ERROR", summary = err.message ?: "Synthesis failed.")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { it.copy(agentRunning = false) }
                appendAgentMessage("safety", "Multi-tab agent error: ${t.message ?: "unknown"}", badge = "ERROR")
            } finally {
                closeAllBgAgentSessions()
            }
        }
    }

    private fun updateBgTabProgress(index: Int, transform: (BgAgentTabProgress) -> BgAgentTabProgress) {
        _uiState.update { s ->
            s.copy(
                bgAgentTabs = s.bgAgentTabs.map { item ->
                    if (item.index == index) transform(item) else item
                }
            )
        }
    }

    private suspend fun extractInBackgroundGeckoTab(
        index: Int,
        source: ResearchSource,
        settings: BrowserSettings,
        isIncognito: Boolean
    ): ResearchSource? {
        if (!AgentResearchLogic.isSafePublicHttpUrl(source.url)) {
            updateBgTabProgress(index) { it.copy(status = BgAgentTabProgress.Status.FAILED) }
            return null
        }
        val pageDone = CompletableDeferred<Boolean>()
        var loadedTitle = source.title
        var session: GeckoSession? = null
        return try {
            updateBgTabProgress(index) { it.copy(status = BgAgentTabProgress.Status.LOADING) }

            // 1) Fast HTTP extraction first (0 extra GeckoView RAM, works even when headless port won't attach)
            val httpSource = AgentResearchClient.fetchReadableViaHttp(source.url, source.title)
            if (httpSource != null && httpSource.snippet.length >= 100) {
                updateBgTabProgress(index) {
                    it.copy(title = httpSource.title, status = BgAgentTabProgress.Status.DONE, chars = httpSource.snippet.length)
                }
                return httpSource
            }

            // 2) Fallback: headless GeckoSession for JS-rendered pages
            session = withContext(Dispatchers.Main.immediate) {
                GeckoEngine.createSession(
                    context = getApplication(),
                    settings = settings,
                    isIncognito = isIncognito,
                    isDesktopSite = false
                ).also { created ->
                    activeBgSessions.add(created)
                    created.progressDelegate = object : GeckoSession.ProgressDelegate {
                        override fun onPageStop(s: GeckoSession, success: Boolean) {
                            if (!pageDone.isCompleted) pageDone.complete(success)
                        }
                    }
                    created.contentDelegate = object : GeckoSession.ContentDelegate {
                        override fun onTitleChange(s: GeckoSession, title: String?) {
                            if (!title.isNullOrBlank()) {
                                loadedTitle = title.trim().take(90)
                            }
                        }
                    }
                    created.loadUri(source.url)
                }
            }

            withTimeoutOrNull(12_000L) { pageDone.await() }
            updateBgTabProgress(index) {
                it.copy(title = loadedTitle, status = BgAgentTabProgress.Status.EXTRACTING)
            }

            val currentSession = session
            var readable: ReadablePageContent? = null
            var waitPortMs = 0L
            while (waitPortMs < 4000L && !GeckoEngine.hasBridgePort(currentSession)) {
                delay(250L)
                waitPortMs += 250L
            }
            for (attempt in 0 until 4) {
                if (attempt == 0) AgentGeckoBridge.dismissOverlays(currentSession)
                val candidate = AgentGeckoBridge.readPageClean(currentSession)
                if (candidate != null && candidate.text.length >= 40) {
                    readable = candidate
                    break
                }
                delay(350L)
            }
            if (readable == null || readable.text.length < 40) {
                val snap = AgentGeckoBridge.takeSnapshot(currentSession)
                if (snap != null && snap.textExcerpt.isNotBlank()) {
                    readable = ReadablePageContent(
                        url = snap.url.ifBlank { source.url },
                        title = snap.title.ifBlank { loadedTitle },
                        text = snap.textExcerpt,
                        chars = snap.textExcerpt.length
                    )
                }
            }

            val cleanText = readable?.text?.take(AgentResearchLogic.MAX_SOURCE_CHARS).orEmpty()
            if (cleanText.length < 40) {
                updateBgTabProgress(index) { it.copy(status = BgAgentTabProgress.Status.FAILED) }
                null
            } else {
                val finalTitle = readable?.title?.ifBlank { loadedTitle } ?: loadedTitle
                updateBgTabProgress(index) {
                    it.copy(title = finalTitle, status = BgAgentTabProgress.Status.DONE, chars = cleanText.length)
                }
                ResearchSource(
                    title = finalTitle,
                    url = source.url,
                    snippet = cleanText,
                    via = "gecko_bg"
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            updateBgTabProgress(index) { it.copy(status = BgAgentTabProgress.Status.FAILED) }
            null
        } finally {
            session?.let { bg ->
                activeBgSessions.remove(bg)
                withContext(Dispatchers.Main.immediate) {
                    GeckoEngine.detachSession(bg)
                }
            }
        }
    }

    fun resumeAgentAfterCaptcha() {
        handoverWatchJob?.cancel()
        handoverWatchJob = null
        _uiState.update {
            it.copy(
                agentCaptchaHandover = false,
                agentHandoverReason = "",
                agentHandoverReadyToResume = false,
                agentRunning = true
            )
        }
        appendAgentMessage("system", "Handed back to Pip Pip Agent — continuing…", badge = "HAND BACK")
        val next = (_uiState.value.agentStep + 1).coerceAtMost(AgentSafetyGuard.MAX_AGENT_STEPS)
        launchAgentLoop(startStep = next)
    }

    private fun enterHumanHandover(
        reason: String,
        badge: String,
        baselineUrl: String,
        hadCaptcha: Boolean,
        hadSensitive: Boolean,
        hadFileInput: Boolean = false
    ) {
        _uiState.update {
            it.copy(
                agentRunning = false,
                agentCaptchaHandover = true,
                agentHandoverReason = reason,
                agentHandoverReadyToResume = false
            )
        }
        appendAgentMessage("safety", reason, badge = badge)
        startHandoverCompletionWatcher(baselineUrl, hadCaptcha, hadSensitive, hadFileInput)
    }

    private fun startHandoverCompletionWatcher(
        baselineUrl: String,
        hadCaptcha: Boolean,
        hadSensitive: Boolean,
        hadFileInput: Boolean = false
    ) {
        handoverWatchJob?.cancel()
        handoverWatchJob = viewModelScope.launch {
            delay(1800L)
            repeat(120) {
                val state = _uiState.value
                if (!state.agentCaptchaHandover || state.agentRunning) return@launch
                var completed = false
                val currentUrl = state.activeTab.url
                if (!InternalUrls.isInternal(currentUrl) &&
                    !currentUrl.equals(baselineUrl, ignoreCase = true) &&
                    !state.activeTab.isLoading
                ) {
                    completed = true
                }
                if (!completed) {
                    val session = getActiveSession()
                    if (session != null && GeckoEngine.hasBridgePort(session) && !state.activeTab.isLoading) {
                        val snap = AgentGeckoBridge.takeSnapshot(session)
                        if (snap != null) {
                            val captchaCleared = hadCaptcha && !snap.captchaDetected
                            val sensitiveCleared = hadSensitive && snap.elements.none { it.sensitive }
                            val fileSelected = hadFileInput && snap.elements.any {
                                it.tag == "input" && it.type == "file" && it.hasValue
                            }
                            if (captchaCleared || sensitiveCleared || fileSelected) {
                                completed = true
                            }
                        }
                    }
                }
                if (completed) {
                    _uiState.update { it.copy(agentHandoverReadyToResume = true) }
                    val cur = _uiState.value
                    if (cur.settings.autoResumeAfterHandover && cur.agentPendingApproval == null) {
                        appendAgentMessage(
                            "system",
                            "কাজ সম্পন্ন শনাক্ত হয়েছে — স্বয়ংক্রিয়ভাবে এজেন্ট চালু হচ্ছে…",
                            badge = "AUTO-RESUME"
                        )
                        delay(1200L)
                        val refreshed = _uiState.value
                        if (refreshed.agentCaptchaHandover && !refreshed.agentRunning &&
                            refreshed.settings.autoResumeAfterHandover && refreshed.agentPendingApproval == null
                        ) {
                            resumeAgentAfterCaptcha()
                        }
                    }
                    return@launch
                }
                delay(1800L)
            }
        }
    }

    fun approvePendingAgentAction() {
        val action = pendingApprovalAction ?: return
        val snapshot = pendingApprovalSnapshot
        pendingApprovalAction = null
        pendingApprovalSnapshot = null
        _uiState.update { it.copy(agentPendingApproval = null, agentRunning = true) }
        appendAgentMessage("system", "Approved once: ${action.action}", badge = "APPROVED")
        viewModelScope.launch {
            when (val result = executeAgentAction(action, snapshot, bypassApproval = true)) {
                is AgentActionResult.Executed -> {
                    val verification = result.verification
                    appendAgentMessage(
                        role = if (verification.changed) "system" else "safety",
                        text = verification.summary,
                        badge = if (verification.changed) "VERIFIED" else "NO CHANGE"
                    )
                    activeAgentHistory.add(
                        "approved_${action.action}_${action.targetId}: " +
                            (if (verification.changed) "OK (${verification.summary})" else "NO_CHANGE (${verification.summary})")
                    )
                    val verdict = loopGuard.record(
                        action = action.action,
                        targetId = action.targetId,
                        direction = action.direction,
                        url = action.url,
                        text = action.text,
                        changed = verification.changed
                    )
                    if (verdict is AgentLoopGuard.Verdict.Stop) {
                        _uiState.update { it.copy(agentRunning = false) }
                        appendAgentMessage("safety", verdict.message, badge = "LOOP GUARD")
                        return@launch
                    }
                    if (verdict is AgentLoopGuard.Verdict.Warn) {
                        appendAgentMessage("safety", verdict.message, badge = "LOOP WARN")
                        activeAgentHistory.add("LOOP_WARNING: ${verdict.message}")
                    }
                    val next = _uiState.value.agentStep + 1
                    if (AgentSafetyGuard.isStepAllowed(next)) {
                        launchAgentLoop(startStep = next)
                    } else {
                        _uiState.update { it.copy(agentRunning = false) }
                        appendAgentMessage("system", "Reached max 25 steps limit.")
                    }
                }
                is AgentActionResult.PausedOrBlocked -> {
                    _uiState.update { it.copy(agentRunning = false) }
                }
            }
        }
    }

    fun denyPendingAgentAction() {
        pendingApprovalAction = null
        pendingApprovalSnapshot = null
        _uiState.update { it.copy(agentPendingApproval = null, agentRunning = false) }
        appendAgentMessage("safety", "Action cancelled by user.", badge = "CANCELLED")
    }

    private fun launchAgentLoop(startStep: Int) {
        agentJob = viewModelScope.launch {
            try {
                for (step in startStep..AgentSafetyGuard.MAX_AGENT_STEPS) {
                    if (!AgentSafetyGuard.isStepAllowed(step)) break
                    _uiState.update { it.copy(agentStep = step) }

                    var tab = _uiState.value.activeTab
                    var session = getActiveSession()

                    // Fast 0-token jump when starting from New Tab and the goal names a known site or URL
                    if (step == 1 && activeAgentHistory.isEmpty() && InternalUrls.isInternal(tab.url)) {
                        val quickUrl = AgentResearchLogic.resolveQuickStartUrl(activeAgentGoal)
                        if (quickUrl != null && AgentSafetyGuard.isSafeNavigationUrl(quickUrl)) {
                            appendAgentMessage(
                                role = "system",
                                text = "Opening ${AgentResearchLogic.hostLabel(quickUrl)} in your active tab…",
                                badge = "NAVIGATE"
                            )
                            navigate(quickUrl)
                            val readySession = waitForActiveWebPageReady(timeoutMs = 10_000L)
                            tab = _uiState.value.activeTab
                            session = readySession
                            activeAgentHistory.add("navigate(-> $quickUrl) -> OK: Opened ${tab.url}")
                        }
                    }

                    // Auto-dismiss common cookie/consent banners once before step 1
                    if (step == 1 && session != null && !InternalUrls.isInternal(tab.url) && GeckoEngine.hasBridgePort(session)) {
                        val dismissedLabel = AgentGeckoBridge.dismissOverlays(session)
                        if (dismissedLabel != null) {
                            appendAgentMessage("system", "Dismissed cookie banner ($dismissedLabel).", badge = "OVERLAY")
                            delay(250L)
                        }
                    }

                    if (!InternalUrls.isInternal(tab.url) &&
                        AgentWorkflowTools.isDomainBlockedByUser(tab.url, _uiState.value.settings.agentBlockedDomains)
                    ) {
                        val host = AgentAutofillLogic.normalizeDomain(tab.url)
                        persistAgentCheckpoint(AgentTaskCheckpoint.Status.STOPPED, step = step)
                        _uiState.update { it.copy(agentRunning = false) }
                        appendAgentMessage("safety", "Stopped: $host is in your 'Never Run Agent Here' blocklist.", badge = "BLOCKED SITE")
                        recordAgentAudit(status = "BLOCKED", summary = "User blocklist stopped run on $host")
                        return@launch
                    }

                    val snapshot = if (session != null && !InternalUrls.isInternal(tab.url)) {
                        AgentGeckoBridge.takeSnapshot(session)
                    } else {
                        PageDomSnapshot(tab.url, tab.title, false, emptyList(), "")
                    } ?: PageDomSnapshot(tab.url, tab.title, false, emptyList(), "")

                    if (snapshot.captchaDetected) {
                        persistAgentCheckpoint(AgentTaskCheckpoint.Status.PAUSED, step = step)
                        enterHumanHandover(
                            reason = "CAPTCHA দেখা গেছে — পেজে ভেরিফাই করে নিচে Hand Back চাপুন।",
                            badge = "CAPTCHA",
                            baselineUrl = snapshot.url.ifBlank { tab.url },
                            hadCaptcha = true,
                            hadSensitive = snapshot.elements.any { it.sensitive }
                        )
                        return@launch
                    }

                    // Stagehand-style 0-token local action cache hit on step 1 for verified safe clicks
                    var decision: AgentStepAction? = null
                    var usedCache = false
                    if (step == 1 && activeAgentHistory.isEmpty() && session != null && !InternalUrls.isInternal(tab.url)) {
                        val cachedEntry = AgentActionCacheLogic.lookup(
                            entries = AgentActionCacheStore.getCached(),
                            url = snapshot.url.ifBlank { tab.url },
                            goal = activeAgentGoal
                        )
                        val cachedTarget = cachedEntry?.let { AgentActionCacheLogic.resolveCachedElement(it, snapshot) }
                        if (cachedEntry != null && cachedTarget != null) {
                            usedCache = true
                            decision = AgentStepAction(
                                action = "click",
                                targetId = cachedTarget.id,
                                expectedLabel = cachedTarget.label,
                                thought = "Reused verified shortcut \"${cachedTarget.label}\" (0 tokens).",
                                providerUsed = "CACHE",
                                modelUsed = "local"
                            )
                        }
                    }

                    if (decision == null) {
                        // Hybrid vision fallback: only capture scaled Set-of-Marks screenshot when needed
                        var visionBase64: String? = null
                        if (requestVisionNextStep && session != null && !InternalUrls.isInternal(tab.url)) {
                            requestVisionNextStep = false
                            AgentGeckoBridge.setOverlayMarks(session, true)
                            delay(80L)
                            visionBase64 = GeckoEngine.captureViewportJpegBase64(session, scale = 0.5f, jpegQuality = 60)
                            AgentGeckoBridge.setOverlayMarks(session, false)
                            if (visionBase64 != null) {
                                appendAgentMessage("system", "Attached scaled Set-of-Marks screenshot for visual recovery.", badge = "VISION")
                            }
                        }

                        val roleMode = if (step == 1 || activeAgentPlan.isEmpty()) "planner" else "navigator"
                        decision = AgentBackendClient.requestNextAction(
                            goal = activeAgentGoal,
                            stepNumber = step,
                            snapshot = snapshot,
                            historySummaries = activeAgentHistory,
                            plan = activeAgentPlan,
                            extractedPageText = activeExtractedText,
                            viewportImageJpegBase64 = visionBase64,
                            roleMode = roleMode,
                            keyConfig = _uiState.value.aiKeyConfig,
                            autofillProfile = _uiState.value.autofillProfile
                        ).getOrElse { err ->
                            persistAgentCheckpoint(AgentTaskCheckpoint.Status.PAUSED, step = step)
                            _uiState.update { it.copy(agentRunning = false) }
                            appendAgentMessage("system", err.message ?: "Agent backend error.", badge = "AI ROUTER")
                            return@launch
                        }
                    }
                    // Consume one-shot extracted article text after sending once
                    activeExtractedText = ""

                    // Update Nanobrowser Planner checklist if provided
                    if (decision.plan.isNotEmpty()) {
                        val activeIdx = decision.activePlanIndex.coerceAtLeast(0)
                        activeAgentPlan = AgentTaskCheckpoint.buildPlan(decision.plan, activeIdx)
                        _uiState.update { it.copy(agentPlanSteps = activeAgentPlan) }
                    } else if (decision.activePlanIndex >= 0 && activeAgentPlan.isNotEmpty()) {
                        activeAgentPlan = AgentTaskCheckpoint.buildPlan(
                            activeAgentPlan.map { it.title },
                            decision.activePlanIndex
                        )
                        _uiState.update { it.copy(agentPlanSteps = activeAgentPlan) }
                    }

                    if (decision.requestVisionNext) {
                        requestVisionNextStep = true
                    }

                    val providerLabel = decision.providerUsed.uppercase().ifEmpty { "AGENT" }
                    val modelShort = decision.modelUsed.substringAfterLast('/').removeSuffix(":free").take(22)
                    val providerBadge = if (modelShort.isNotEmpty()) "$providerLabel · $modelShort" else providerLabel
                    if (decision.thought.isNotBlank()) {
                        appendAgentMessage("agent", decision.thought, badge = "$providerBadge • $step/${AgentSafetyGuard.MAX_AGENT_STEPS}")
                    }

                    when (decision.action) {
                        "done" -> {
                            val hadVerifiedStep = activeAgentHistory.any { it.contains("-> OK") || it.contains("OK (") }
                            activeAgentPlan = activeAgentPlan.map { it.copy(status = AgentPlanStep.Status.DONE) }
                            viewModelScope.launch { store.clearAgentCheckpoint() }
                            _uiState.update {
                                it.copy(
                                    agentRunning = false,
                                    agentPlanSteps = activeAgentPlan,
                                    agentResumableCheckpoint = null
                                )
                            }
                            if (decision.thought.isBlank()) {
                                appendAgentMessage(
                                    "system",
                                    if (hadVerifiedStep) "Task completed and verified." else "Task finished.",
                                    badge = if (hadVerifiedStep) "VERIFIED DONE" else "DONE"
                                )
                            }
                            recordAgentAudit(
                                status = "DONE",
                                summary = decision.thought.ifBlank { if (hadVerifiedStep) "Completed & verified" else "Task finished" },
                                providerModel = providerBadge
                            )
                            return@launch
                        }
                        "handoff" -> {
                            val hasSensitiveOnScreen = snapshot.elements.any { it.sensitive }
                            val hasInteractiveInput = snapshot.elements.any {
                                !it.sensitive && !it.disabled &&
                                    (it.tag == "textarea" || it.role == "textbox" ||
                                        (it.tag == "input" && it.type != "hidden"))
                            }
                            if (!rejectedPrematureHandoff &&
                                !snapshot.captchaDetected &&
                                !hasSensitiveOnScreen &&
                                hasInteractiveInput
                            ) {
                                rejectedPrematureHandoff = true
                                activeAgentHistory.add(
                                    "SYSTEM_GUARD: Handoff rejected because NO password/OTP field or CAPTCHA is blocking this page and an input/prompt box IS visible. Type into the prompt/input or click the login button directly!"
                                )
                                appendAgentMessage(
                                    "system",
                                    "পেজে কোনো পাসওয়ার্ড/ক্যাপচা নেই — এজেন্ট নিজেই প্রম্পট/ইনপুট চেষ্টা করছে…",
                                    badge = "AUTO-RETRY"
                                )
                            } else {
                                persistAgentCheckpoint(AgentTaskCheckpoint.Status.PAUSED, step = step)
                                val reason = decision.thought.ifBlank {
                                    "লগইন বা ভেরিফিকেশন পেজে শেষ করে নিচে Hand Back চাপুন।"
                                }
                                enterHumanHandover(
                                    reason = reason,
                                    badge = "HANDOVER",
                                    baselineUrl = snapshot.url.ifBlank { tab.url },
                                    hadCaptcha = snapshot.captchaDetected,
                                    hadSensitive = hasSensitiveOnScreen
                                )
                                recordAgentAudit(status = "HANDOVER", summary = reason, providerModel = providerBadge)
                                return@launch
                            }
                        }
                        else -> {
                            when (val result = executeAgentAction(decision, snapshot, bypassApproval = false)) {
                                is AgentActionResult.PausedOrBlocked -> {
                                    persistAgentCheckpoint(AgentTaskCheckpoint.Status.PAUSED, step = step)
                                    return@launch
                                }
                                is AgentActionResult.Executed -> {
                                    val verification = result.verification
                                    val ctx = getApplication<Application>().applicationContext
                                    // Self-healing action cache update/eviction for step 1 safe clicks
                                    if (step == 1 && decision.action == "click") {
                                        val pageUrl = snapshot.url.ifBlank { tab.url }
                                        if (verification.changed) {
                                            val targetEl = snapshot.elements.firstOrNull { it.id == decision.targetId }
                                            if (targetEl != null && !targetEl.sensitive && !targetEl.requiresApproval) {
                                                val host = AgentActionCacheLogic.normalizeHost(pageUrl)
                                                val goalKey = AgentActionCacheLogic.normalizeGoal(activeAgentGoal)
                                                val updated = AgentActionCacheLogic.put(
                                                    AgentActionCacheStore.getCached(),
                                                    CachedAgentAction(
                                                        host = host,
                                                        goalKey = goalKey,
                                                        action = "click",
                                                        expectedLabel = targetEl.label,
                                                        tag = targetEl.tag
                                                    )
                                                )
                                                AgentActionCacheStore.save(ctx, updated)
                                                _uiState.update { it.copy(actionCacheCount = updated.size) }
                                            }
                                        } else if (usedCache) {
                                            val evicted = AgentActionCacheLogic.evict(
                                                AgentActionCacheStore.getCached(),
                                                pageUrl,
                                                activeAgentGoal
                                            )
                                            AgentActionCacheStore.save(ctx, evicted)
                                            _uiState.update { it.copy(actionCacheCount = evicted.size) }
                                            appendAgentMessage("system", "Cached selector stale — switching to live AI.", badge = "SELF-HEAL")
                                        }
                                    }
                                    if (result.needsVisionRetry || !verification.changed) {
                                        requestVisionNextStep = true
                                    }
                                    appendAgentMessage(
                                        role = if (verification.changed) "system" else "safety",
                                        text = verification.summary,
                                        badge = if (verification.changed) "VERIFIED" else "NO CHANGE"
                                    )
                                    val statusTag = if (verification.changed) "OK" else "NO_CHANGE"
                                    activeAgentHistory.add(
                                        "${decision.action}(${decision.targetId},${decision.key.ifBlank { decision.direction }},${decision.url.take(40)}) -> $statusTag: ${verification.summary}"
                                    )
                                    persistAgentCheckpoint(AgentTaskCheckpoint.Status.RUNNING, step = step)
                                    when (
                                        val verdict = loopGuard.record(
                                            action = decision.action,
                                            targetId = decision.targetId,
                                            direction = decision.direction,
                                            url = decision.url,
                                            text = decision.text,
                                            changed = verification.changed
                                        )
                                    ) {
                                        is AgentLoopGuard.Verdict.Stop -> {
                                            persistAgentCheckpoint(AgentTaskCheckpoint.Status.STOPPED, step = step)
                                            _uiState.update { it.copy(agentRunning = false) }
                                            appendAgentMessage("safety", verdict.message, badge = "LOOP GUARD")
                                            return@launch
                                        }
                                        is AgentLoopGuard.Verdict.Warn -> {
                                            requestVisionNextStep = true
                                            appendAgentMessage("safety", verdict.message, badge = "LOOP WARN")
                                            activeAgentHistory.add("LOOP_WARNING: ${verdict.message}")
                                        }
                                        is AgentLoopGuard.Verdict.Ok -> Unit
                                    }
                                }
                            }
                        }
                    }
                }
                persistAgentCheckpoint(AgentTaskCheckpoint.Status.PAUSED, step = AgentSafetyGuard.MAX_AGENT_STEPS)
                _uiState.update { it.copy(agentRunning = false) }
                appendAgentMessage("system", "Stopped after reaching the 25-step limit.", badge = "MAX STEPS")
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    private data class SelfHealOutcome(
        val status: DomActionStatus,
        val freshSnapshot: PageDomSnapshot,
        val matchedElement: DomElementSnapshot
    )

    private suspend fun executeAgentAction(
        decision: AgentStepAction,
        snapshot: PageDomSnapshot?,
        bypassApproval: Boolean
    ): AgentActionResult {
        if (decision.action == "batch" && decision.batch.isNotEmpty()) {
            var anyChanged = false
            val summaries = mutableListOf<String>()
            var activeSnap = snapshot
            for ((idx, item) in decision.batch.take(5).withIndex()) {
                val sub = AgentStepAction(
                    action = item.action,
                    targetId = item.targetId,
                    expectedLabel = item.expectedLabel,
                    text = item.text,
                    key = item.key,
                    direction = item.direction
                )
                val matchedFromBatch = if (item.parentContext.isNotBlank() && activeSnap != null) {
                    activeSnap.elements.firstOrNull {
                        it.id == item.targetId && it.parentContext.equals(item.parentContext, ignoreCase = true)
                    } ?: AgentActionCacheLogic.findSelfHealElement(
                        snapshot = activeSnap,
                        expectedLabel = item.expectedLabel,
                        expectedParentContext = item.parentContext
                    )?.element
                } else null
                val effectiveSub = if (matchedFromBatch != null && matchedFromBatch.id != sub.targetId) {
                    sub.copy(targetId = matchedFromBatch.id)
                } else sub

                when (val subRes = executeSingleAgentAction(effectiveSub, activeSnap, bypassApproval = false)) {
                    is AgentActionResult.PausedOrBlocked -> {
                        if (anyChanged) {
                            appendAgentMessage("system", "Batch stopped safely at item ${idx + 1}: ${summaries.joinToString(" | ")}", badge = "BATCH")
                        }
                        return AgentActionResult.PausedOrBlocked
                    }
                    is AgentActionResult.Executed -> {
                        if (subRes.updatedSnapshot != null) {
                            activeSnap = subRes.updatedSnapshot
                        }
                        anyChanged = anyChanged || subRes.verification.changed
                        summaries.add("#${idx + 1} ${item.action}: ${if (subRes.verification.changed) "OK" else "no change"}")
                        if (!subRes.verification.changed) {
                            return AgentActionResult.Executed(
                                AgentSafetyGuard.ActionVerification(
                                    changed = anyChanged,
                                    summary = "Batch paused at #${idx + 1}: ${subRes.verification.summary}"
                                ),
                                needsVisionRetry = subRes.needsVisionRetry,
                                updatedSnapshot = activeSnap
                            )
                        }
                    }
                }
            }
            return AgentActionResult.Executed(
                AgentSafetyGuard.ActionVerification(
                    changed = anyChanged,
                    summary = "Batch completed (${summaries.joinToString(" • ")})."
                ),
                updatedSnapshot = activeSnap
            )
        }
        return executeSingleAgentAction(decision, snapshot, bypassApproval)
    }

    /**
     * Waits after leaving chrome://newtab (or any navigation) until GeckoBrowserHost mounts
     * the GeckoSession, the WebExtension bridge port connects, and the page finishes loading.
     */
    private suspend fun waitForActiveWebPageReady(timeoutMs: Long = 10_000L): GeckoSession? {
        val startedAt = System.currentTimeMillis()
        var session: GeckoSession? = null
        while (System.currentTimeMillis() - startedAt < timeoutMs) {
            session = getActiveSession()
            val tab = _uiState.value.activeTab
            val hasPort = session != null && GeckoEngine.hasBridgePort(session)
            val settled = !tab.isLoading && tab.progress >= 90
            if (hasPort && settled) {
                delay(200L)
                return session
            }
            if (hasPort && System.currentTimeMillis() - startedAt > 5_500L) {
                return session
            }
            delay(250L)
        }
        return getActiveSession()
    }

    private suspend fun trySelfHealDomAction(
        session: GeckoSession,
        action: String,
        originalTargetId: Int,
        expectedLabel: String,
        originalElement: com.example.agent.DomElementSnapshot?,
        textToApply: String = ""
    ): SelfHealOutcome? {
        if (expectedLabel.isBlank()) return null
        val freshSnap = AgentGeckoBridge.takeSnapshot(session) ?: return null
        val match = AgentActionCacheLogic.findSelfHealElement(
            snapshot = freshSnap,
            expectedLabel = expectedLabel,
            expectedTag = originalElement?.tag.orEmpty(),
            expectedRole = originalElement?.role.orEmpty(),
            expectedType = originalElement?.type.orEmpty(),
            expectedParentContext = originalElement?.parentContext.orEmpty()
        ) ?: return null

        appendAgentMessage(
            "system",
            "Self-healed stale #$originalTargetId -> #${match.element.id} (\"${match.element.label.take(40)}\") (${match.reason}).",
            badge = "SELF-HEAL"
        )
        val retriedStatus = when (action) {
            "click" -> AgentGeckoBridge.clickElementGuarded(
                session = session,
                snapshotId = freshSnap.snapshotId,
                targetId = match.element.id,
                expectedLabel = match.element.label
            )
            "type" -> AgentGeckoBridge.typeIntoElementGuarded(
                session = session,
                snapshotId = freshSnap.snapshotId,
                targetId = match.element.id,
                text = textToApply,
                expectedLabel = match.element.label
            )
            "select" -> AgentGeckoBridge.selectOptionGuarded(
                session = session,
                snapshotId = freshSnap.snapshotId,
                targetId = match.element.id,
                valueOrLabel = textToApply,
                expectedLabel = match.element.label
            )
            else -> return null
        }
        return SelfHealOutcome(retriedStatus, freshSnap, match.element)
    }

    private fun scrubFeedback(list: List<String>): List<String> {
        val profile = _uiState.value.autofillProfile
        return list.map { AgentAutofillLogic.redactVaultSecrets(it, profile) }
    }

    private suspend fun executeSingleAgentAction(
        decision: AgentStepAction,
        snapshot: PageDomSnapshot?,
        bypassApproval: Boolean
    ): AgentActionResult {
        val session = getActiveSession()
        val targetEl = snapshot?.elements?.firstOrNull { it.id == decision.targetId }
        val targetLabel = targetEl?.label ?: decision.text.ifBlank { decision.url }

        if (!bypassApproval) {
            val req = AgentSafetyGuard.evaluateApprovalRequirement(
                action = decision.action,
                targetLabel = targetLabel,
                targetUrl = decision.url
            )
            if (req != null) {
                pendingApprovalAction = decision
                pendingApprovalSnapshot = snapshot
                _uiState.update {
                    it.copy(
                        agentRunning = false,
                        agentPendingApproval = PendingAgentApproval(
                            action = decision.action,
                            targetLabel = targetLabel.take(80),
                            category = req.category,
                            reason = req.reason
                        )
                    )
                }
                appendAgentMessage("safety", "Waiting for approval before ${req.category.label}.", badge = "APPROVAL")
                return AgentActionResult.PausedOrBlocked
            }
        }

        val beforeFp = if (session != null && !InternalUrls.isInternal(_uiState.value.activeTab.url)) {
            AgentGeckoBridge.captureFingerprint(session)
        } else {
            null
        }

        return when (decision.action) {
            "back" -> {
                goBack()
                delay(250L)
                val active = getActiveSession()
                val outcome = active?.let { AgentGeckoBridge.waitForDomStableWithFeedback(it, maxWaitMs = 3500L, quietMs = 450L) }
                AgentActionResult.Executed(
                    AgentSafetyGuard.verifyActionOutcome(
                        action = "navigate",
                        before = beforeFp,
                        after = outcome?.fingerprint,
                        formErrors = scrubFeedback(outcome?.formErrors.orEmpty()),
                        toasts = scrubFeedback(outcome?.toasts.orEmpty())
                    )
                )
            }
            "forward" -> {
                goForward()
                delay(250L)
                val active = getActiveSession()
                val outcome = active?.let { AgentGeckoBridge.waitForDomStableWithFeedback(it, maxWaitMs = 3500L, quietMs = 450L) }
                AgentActionResult.Executed(
                    AgentSafetyGuard.verifyActionOutcome(
                        action = "navigate",
                        before = beforeFp,
                        after = outcome?.fingerprint,
                        formErrors = scrubFeedback(outcome?.formErrors.orEmpty()),
                        toasts = scrubFeedback(outcome?.toasts.orEmpty())
                    )
                )
            }
            "reload" -> {
                reloadOrStop()
                delay(250L)
                val active = getActiveSession()
                val outcome = active?.let { AgentGeckoBridge.waitForDomStableWithFeedback(it, maxWaitMs = 4000L, quietMs = 450L) }
                AgentActionResult.Executed(
                    AgentSafetyGuard.verifyActionOutcome(
                        action = "navigate",
                        before = beforeFp,
                        after = outcome?.fingerprint,
                        formErrors = scrubFeedback(outcome?.formErrors.orEmpty()),
                        toasts = scrubFeedback(outcome?.toasts.orEmpty())
                    )
                )
            }
            "read_page" -> {
                if (session == null) {
                    AgentActionResult.Executed(
                        AgentSafetyGuard.ActionVerification(changed = false, summary = "No active web page to read.")
                    )
                } else {
                    val readable = AgentGeckoBridge.readPageClean(session)
                    if (readable == null) {
                        AgentActionResult.Executed(
                            AgentSafetyGuard.ActionVerification(changed = false, summary = "Could not extract main content.")
                        )
                    } else {
                        activeExtractedText = AgentAutofillLogic.redactVaultSecrets(readable.text, _uiState.value.autofillProfile)
                        AgentActionResult.Executed(
                            AgentSafetyGuard.ActionVerification(
                                changed = true,
                                summary = "Extracted ${readable.chars} clean chars via Readability."
                            )
                        )
                    }
                }
            }
            "press_key" -> {
                if (session == null) {
                    AgentActionResult.PausedOrBlocked
                } else {
                    when (val status = AgentGeckoBridge.pressKey(session, decision.key, allowApprovedSubmit = bypassApproval)) {
                        is DomActionStatus.Success -> {
                            val outcome = AgentGeckoBridge.waitForDomStableWithFeedback(session, maxWaitMs = 3000L, quietMs = 420L)
                            AgentActionResult.Executed(
                                AgentSafetyGuard.verifyActionOutcome(
                                    action = "press_key",
                                    before = beforeFp,
                                    after = outcome.fingerprint,
                                    formErrors = scrubFeedback(outcome.formErrors),
                                    toasts = scrubFeedback(outcome.toasts)
                                )
                            )
                        }
                        is DomActionStatus.ApprovalRequired -> {
                            pendingApprovalAction = AgentStepAction(action = "press_key", key = decision.key, text = status.label)
                            pendingApprovalSnapshot = snapshot
                            _uiState.update {
                                it.copy(
                                    agentRunning = false,
                                    agentPendingApproval = PendingAgentApproval(
                                        action = "press_key (${decision.key})",
                                        targetLabel = status.label,
                                        category = AgentSafetyGuard.RiskCategory.SEND,
                                        reason = "Pressing Enter would submit \"${status.label}\"."
                                    )
                                )
                            }
                            AgentActionResult.PausedOrBlocked
                        }
                        else -> handleDomGuardFailure(action = "press_key", targetId = -1, status = status)
                    }
                }
            }
            "navigate" -> {
                if (!AgentSafetyGuard.isSafeNavigationUrl(decision.url)) {
                    appendAgentMessage("safety", "Blocked unsafe URL scheme: ${decision.url}", badge = "BLOCKED")
                    AgentActionResult.PausedOrBlocked
                } else if (AgentWorkflowTools.isDomainBlockedByUser(decision.url, _uiState.value.settings.agentBlockedDomains)) {
                    val host = AgentAutofillLogic.normalizeDomain(decision.url)
                    appendAgentMessage("safety", "Blocked navigation to $host (listed in 'Never Run Agent Here').", badge = "BLOCKED SITE")
                    recordAgentAudit(status = "BLOCKED", summary = "Navigation blocked to $host")
                    AgentActionResult.PausedOrBlocked
                } else {
                    val beforeTabUrl = _uiState.value.activeTab.url
                    navigate(decision.url)
                    val activeSession = waitForActiveWebPageReady(timeoutMs = 10_000L)
                    val afterTabUrl = _uiState.value.activeTab.url
                    val outcome = activeSession?.takeIf { GeckoEngine.hasBridgePort(it) }?.let {
                        AgentGeckoBridge.waitForDomStableWithFeedback(it, maxWaitMs = 3500L, quietMs = 450L)
                    }
                    val urlActuallyChanged = !InternalUrls.isInternal(afterTabUrl) &&
                        !afterTabUrl.equals(beforeTabUrl, ignoreCase = true)
                    val verification = if (urlActuallyChanged && (beforeFp == null || outcome?.fingerprint == null)) {
                        AgentSafetyGuard.ActionVerification(
                            changed = true,
                            summary = "Opened $afterTabUrl"
                        )
                    } else {
                        AgentSafetyGuard.verifyActionOutcome(
                            action = "navigate",
                            before = beforeFp,
                            after = outcome?.fingerprint,
                            formErrors = scrubFeedback(outcome?.formErrors.orEmpty()),
                            toasts = scrubFeedback(outcome?.toasts.orEmpty())
                        )
                    }
                    AgentActionResult.Executed(verification)
                }
            }
            "scroll" -> {
                if (session == null) {
                    AgentActionResult.PausedOrBlocked
                } else {
                    val ok = AgentGeckoBridge.scrollPage(session, decision.direction)
                    if (!ok) {
                        AgentActionResult.Executed(
                            AgentSafetyGuard.ActionVerification(changed = false, summary = "Scroll command failed.")
                        )
                    } else {
                        val afterFp = AgentGeckoBridge.waitForDomStable(session, maxWaitMs = 2500L, quietMs = 420L)
                        AgentActionResult.Executed(
                            AgentSafetyGuard.verifyActionOutcome(
                                action = "scroll",
                                before = beforeFp,
                                after = afterFp
                            )
                        )
                    }
                }
            }
            "click_xy" -> {
                if (session == null || decision.x !in 0f..1f || decision.y !in 0f..1f) {
                    AgentActionResult.Executed(
                        AgentSafetyGuard.ActionVerification(changed = false, summary = "Invalid visual click coordinates.")
                    )
                } else {
                    when (val status = AgentGeckoBridge.clickAtPoint(session, decision.x, decision.y)) {
                        is DomActionStatus.Success -> {
                            val outcome = AgentGeckoBridge.waitForDomStableWithFeedback(session, maxWaitMs = 4000L, quietMs = 480L)
                            AgentActionResult.Executed(
                                AgentSafetyGuard.verifyActionOutcome(
                                    action = "click",
                                    before = beforeFp,
                                    after = outcome.fingerprint,
                                    formErrors = scrubFeedback(outcome.formErrors),
                                    toasts = scrubFeedback(outcome.toasts)
                                )
                            )
                        }
                        else -> handleDomGuardFailure(action = "click_xy", targetId = -1, status = status)
                    }
                }
            }
            "click" -> {
                if (session == null) {
                    AgentActionResult.PausedOrBlocked
                } else {
                    val beforeTabId = _uiState.value.activeTabId
                    val expectedLabel = decision.expectedLabel.ifBlank { targetEl?.label.orEmpty() }
                    var activeTargetId = decision.targetId
                    var activeTargetEl = targetEl
                    var updatedSnap: PageDomSnapshot? = null
                    var status = AgentGeckoBridge.clickElementGuarded(
                        session = session,
                        snapshotId = snapshot?.snapshotId ?: 0L,
                        targetId = activeTargetId,
                        expectedLabel = expectedLabel
                    )
                    if (status is DomActionStatus.StaleSnapshot || status is DomActionStatus.NotFound || status is DomActionStatus.LabelMismatch) {
                        trySelfHealDomAction(session, "click", activeTargetId, expectedLabel, targetEl)?.let { healed ->
                            status = healed.status
                            updatedSnap = healed.freshSnapshot
                            activeTargetEl = healed.matchedElement
                            activeTargetId = healed.matchedElement.id
                        }
                    }
                    when (status) {
                        is DomActionStatus.Success -> {
                            if (activeTargetEl?.tag == "input" && activeTargetEl.type.equals("file", ignoreCase = true)) {
                                activeAgentHistory.add("click(#$activeTargetId file_input) -> Opened file picker")
                                enterHumanHandover(
                                    reason = "ফাইল পিকার খোলা হয়েছে — ফাইল সিলেক্ট করে Hand Back চাপুন।",
                                    badge = "FILE PICKER",
                                    baselineUrl = _uiState.value.activeTab.url,
                                    hadCaptcha = false,
                                    hadSensitive = false,
                                    hadFileInput = true
                                )
                                return AgentActionResult.PausedOrBlocked
                            }
                            delay(250L)
                            val openedNewTab = _uiState.value.activeTabId != beforeTabId
                            if (openedNewTab) {
                                val nextSession = waitForActiveWebPageReady(timeoutMs = 8_000L)
                                val nextUrl = _uiState.value.activeTab.url
                                val outcome = nextSession?.takeIf { GeckoEngine.hasBridgePort(it) }?.let {
                                    AgentGeckoBridge.waitForDomStableWithFeedback(it, maxWaitMs = 3500L, quietMs = 450L)
                                }
                                return AgentActionResult.Executed(
                                    verification = AgentSafetyGuard.ActionVerification(
                                        changed = true,
                                        summary = "Opened new tab at ${nextUrl.take(120)} and switched agent to it." +
                                            if (outcome?.formErrors.orEmpty().isNotEmpty()) " | FORM_ERRORS: ${scrubFeedback(outcome?.formErrors.orEmpty()).joinToString("; ")}" else ""
                                    ),
                                    updatedSnapshot = null
                                )
                            }
                            val outcome = AgentGeckoBridge.waitForDomStableWithFeedback(session, maxWaitMs = 4000L, quietMs = 480L)
                            AgentActionResult.Executed(
                                verification = AgentSafetyGuard.verifyActionOutcome(
                                    action = "click",
                                    before = beforeFp,
                                    after = outcome.fingerprint,
                                    formErrors = scrubFeedback(outcome.formErrors),
                                    toasts = scrubFeedback(outcome.toasts)
                                ),
                                updatedSnapshot = updatedSnap
                            )
                        }
                        else -> handleDomGuardFailure(action = "click", targetId = activeTargetId, status = status)
                    }
                }
            }
            "type" -> {
                if (targetEl != null && (targetEl.sensitive || AgentSafetyGuard.isSensitiveField(type = targetEl.type, ariaLabel = targetEl.label))) {
                    appendAgentMessage("safety", "Blocked typing into sensitive field (password/OTP/card).", badge = "BLOCKED")
                    return AgentActionResult.PausedOrBlocked
                }
                if (session == null) {
                    AgentActionResult.PausedOrBlocked
                } else {
                    val activePageUrl = snapshot?.url?.ifBlank { _uiState.value.activeTab.url } ?: _uiState.value.activeTab.url
                    val resolution = AgentAutofillLogic.resolveVaultPlaceholders(
                        rawText = decision.text,
                        pageUrl = activePageUrl,
                        profile = _uiState.value.autofillProfile
                    )
                    if (resolution is AgentAutofillLogic.VaultResolution.Blocked) {
                        appendAgentMessage("safety", resolution.reason, badge = "VAULT GUARD")
                        return AgentActionResult.Executed(
                            AgentSafetyGuard.ActionVerification(changed = false, summary = resolution.reason)
                        )
                    }
                    val resolved = resolution as AgentAutofillLogic.VaultResolution.Resolved
                    val textToInject = if (targetEl?.type.equals("date", ignoreCase = true)) {
                        AgentSafetyGuard.normalizeDateForHtmlInput(resolved.valueToType) ?: resolved.valueToType
                    } else {
                        resolved.valueToType
                    }
                    if (resolved.keysUsed.isNotEmpty()) {
                        appendAgentMessage(
                            "system",
                            "Injected ${resolved.keysUsed.joinToString(", ") { "{{VAULT:$it}}" }} locally on-device (LLM never saw raw value).",
                            badge = "VAULT"
                        )
                    }

                    val expectedLabel = decision.expectedLabel.ifBlank { targetEl?.label.orEmpty() }
                    var activeTargetId = decision.targetId
                    var updatedSnap: PageDomSnapshot? = null
                    val beforeLen = AgentGeckoBridge.getInputLength(session, activeTargetId)
                    var status = AgentGeckoBridge.typeIntoElementGuarded(
                        session = session,
                        snapshotId = snapshot?.snapshotId ?: 0L,
                        targetId = activeTargetId,
                        text = textToInject,
                        expectedLabel = expectedLabel
                    )
                    if (status is DomActionStatus.StaleSnapshot || status is DomActionStatus.NotFound || status is DomActionStatus.LabelMismatch) {
                        trySelfHealDomAction(session, "type", activeTargetId, expectedLabel, targetEl, textToApply = textToInject)?.let { healed ->
                            status = healed.status
                            updatedSnap = healed.freshSnapshot
                            activeTargetId = healed.matchedElement.id
                        }
                    }
                    when (status) {
                        is DomActionStatus.Success -> {
                            val outcome = AgentGeckoBridge.waitForDomStableWithFeedback(session, maxWaitMs = 2200L, quietMs = 400L)
                            val afterLen = AgentGeckoBridge.getInputLength(session, activeTargetId)
                            AgentActionResult.Executed(
                                verification = AgentSafetyGuard.verifyActionOutcome(
                                    action = "type",
                                    before = beforeFp,
                                    after = outcome.fingerprint,
                                    beforeInputLen = beforeLen,
                                    afterInputLen = afterLen,
                                    formErrors = scrubFeedback(outcome.formErrors),
                                    toasts = scrubFeedback(outcome.toasts)
                                ),
                                updatedSnapshot = updatedSnap
                            )
                        }
                        else -> handleDomGuardFailure(action = "type", targetId = activeTargetId, status = status)
                    }
                }
            }
            "select" -> {
                if (targetEl != null && (targetEl.sensitive || AgentSafetyGuard.isSensitiveField(type = targetEl.type, ariaLabel = targetEl.label))) {
                    appendAgentMessage("safety", "Blocked modifying sensitive field (password/OTP/card).", badge = "BLOCKED")
                    return AgentActionResult.PausedOrBlocked
                }
                if (session == null) {
                    AgentActionResult.PausedOrBlocked
                } else {
                    val expectedLabel = decision.expectedLabel.ifBlank { targetEl?.label.orEmpty() }
                    var activeTargetId = decision.targetId
                    var updatedSnap: PageDomSnapshot? = null
                    var status = AgentGeckoBridge.selectOptionGuarded(
                        session = session,
                        snapshotId = snapshot?.snapshotId ?: 0L,
                        targetId = activeTargetId,
                        valueOrLabel = decision.text,
                        expectedLabel = expectedLabel
                    )
                    if (status is DomActionStatus.StaleSnapshot || status is DomActionStatus.NotFound || status is DomActionStatus.LabelMismatch) {
                        trySelfHealDomAction(session, "select", activeTargetId, expectedLabel, targetEl, textToApply = decision.text)?.let { healed ->
                            status = healed.status
                            updatedSnap = healed.freshSnapshot
                            activeTargetId = healed.matchedElement.id
                        }
                    }
                    when (status) {
                        is DomActionStatus.Success -> {
                            val outcome = AgentGeckoBridge.waitForDomStableWithFeedback(session, maxWaitMs = 2200L, quietMs = 400L)
                            AgentActionResult.Executed(
                                verification = AgentSafetyGuard.verifyActionOutcome(
                                    action = "select",
                                    before = beforeFp,
                                    after = outcome.fingerprint,
                                    formErrors = scrubFeedback(outcome.formErrors),
                                    toasts = scrubFeedback(outcome.toasts)
                                ),
                                updatedSnapshot = updatedSnap
                            )
                        }
                        else -> handleDomGuardFailure(action = "select", targetId = activeTargetId, status = status)
                    }
                }
            }
            else -> AgentActionResult.Executed(
                AgentSafetyGuard.ActionVerification(changed = false, summary = "Unknown action '${decision.action}' — no change made.")
            )
        }
    }

    private fun handleDomGuardFailure(
        action: String,
        targetId: Int,
        status: DomActionStatus
    ): AgentActionResult {
        return when (status) {
            is DomActionStatus.BlockedSensitive -> {
                appendAgentMessage("safety", status.reason, badge = "BLOCKED")
                AgentActionResult.PausedOrBlocked
            }
            is DomActionStatus.ApprovalRequired -> {
                appendAgentMessage("safety", "Approval required before submitting \"${status.label}\".", badge = "APPROVAL")
                AgentActionResult.PausedOrBlocked
            }
            is DomActionStatus.UnsupportedKey -> {
                appendAgentMessage("safety", "Blocked unsupported key '${status.key}'.", badge = "KEY GUARD")
                AgentActionResult.Executed(
                    AgentSafetyGuard.ActionVerification(changed = false, summary = "UNSUPPORTED_KEY: '${status.key}' is not allowed.")
                )
            }
            is DomActionStatus.StaleSnapshot -> {
                appendAgentMessage("safety", "Blocked stale $action on #$targetId — DOM changed. Refreshing snapshot.", badge = "STALE REF")
                AgentActionResult.Executed(
                    AgentSafetyGuard.ActionVerification(
                        changed = false,
                        summary = "STALE_SNAPSHOT: DOM updated since last snapshot; pick element from the fresh snapshot."
                    )
                )
            }
            is DomActionStatus.LabelMismatch -> {
                appendAgentMessage(
                    "safety",
                    "Blocked misclick on #$targetId: expected \"${status.expected.take(40)}\" but found \"${status.actual.take(40)}\".",
                    badge = "LABEL MISMATCH"
                )
                AgentActionResult.Executed(
                    AgentSafetyGuard.ActionVerification(
                        changed = false,
                        summary = "LABEL_MISMATCH: target #$targetId is now \"${status.actual.take(50)}\" instead of \"${status.expected.take(50)}\" — re-read the snapshot."
                    )
                )
            }
            is DomActionStatus.Occluded -> {
                appendAgentMessage("safety", "Blocked $action on #$targetId — covered by ${status.blocker}.", badge = "OCCLUDED")
                AgentActionResult.Executed(
                    AgentSafetyGuard.ActionVerification(
                        changed = false,
                        summary = "OCCLUDED: element #$targetId is covered by ${status.blocker}. Dismiss the overlay/banner or scroll first."
                    ),
                    needsVisionRetry = true
                )
            }
            is DomActionStatus.Disabled -> {
                appendAgentMessage("safety", "Element #$targetId is disabled right now.", badge = "DISABLED")
                AgentActionResult.Executed(
                    AgentSafetyGuard.ActionVerification(
                        changed = false,
                        summary = "DISABLED: element #$targetId is disabled. Fill required fields or choose another control first."
                    )
                )
            }
            is DomActionStatus.OptionNotFound -> {
                appendAgentMessage("system", "Option \"${status.requested}\" not found in dropdown #$targetId.")
                AgentActionResult.Executed(
                    AgentSafetyGuard.ActionVerification(
                        changed = false,
                        summary = "OPTION_NOT_FOUND: \"${status.requested.take(40)}\" is not listed in select #$targetId."
                    )
                )
            }
            is DomActionStatus.NotFound -> {
                appendAgentMessage("system", "Element #$targetId not found.")
                AgentActionResult.Executed(
                    AgentSafetyGuard.ActionVerification(
                        changed = false,
                        summary = "Element #$targetId was not found or is hidden — take a fresh DOM snapshot."
                    ),
                    needsVisionRetry = true
                )
            }
            is DomActionStatus.Success -> AgentActionResult.Executed(
                AgentSafetyGuard.ActionVerification(changed = true, summary = "Completed $action.")
            )
        }
    }

    // --- Remote MCP Bridge Controller (FastMCP / mcp-kotlin-sdk over wss://) ---
    private var mcpTransport: McpWebSocketTransport? = null
    private var pendingMcpDecision: CompletableDeferred<Boolean>? = null
    private var mcpReconnectJob: Job? = null
    private var mcpWakeJob: Job? = null
    private val _museWebSession = MutableStateFlow<GeckoSession?>(null)
    val museWebSession: StateFlow<GeckoSession?> = _museWebSession.asStateFlow()
    private var mcpReconnectAttempt: Int = 0
    private var mcpManualDisconnect: Boolean = true
    private var mcpUserStoppedThisSession: Boolean = false
    private var mcpAutoPausedByBackground: Boolean = false

    private fun updateMcpConfig(transform: (McpBridgeConfig) -> McpBridgeConfig) {
        _uiState.update { state ->
            val updated = transform(state.mcpBridge.config)
            McpBridgeVault.save(getApplication(), updated)
            state.copy(mcpBridge = state.mcpBridge.copy(config = updated))
        }
    }

    fun updateMcpEndpoint(url: String) = updateMcpConfig { it.copy(endpointUrl = url) }
    fun setMcpAutoAllowRead(enabled: Boolean) = updateMcpConfig { it.copy(autoAllowReadTools = enabled) }
    fun setMcpAlwaysAskWrite(enabled: Boolean) = updateMcpConfig { it.copy(alwaysAskWriteActions = enabled) }
    fun setMcpVaultMasking(enabled: Boolean) = updateMcpConfig { it.copy(vaultMaskingEnabled = enabled) }
    fun setMcpAllowBackground(enabled: Boolean) {
        updateMcpConfig { it.copy(allowBackgroundBridge = enabled) }
        syncMcpKeepAliveService()
    }
    fun setMcpAutoWakeOnLaunch(enabled: Boolean) = updateMcpConfig { it.copy(autoWakeOnLaunch = enabled) }
    fun setMuseWebUrl(rawUrl: String) = updateMcpConfig {
        it.copy(museWebUrl = McpBridgeLogic.normalizeMuseWebUrl(rawUrl))
    }

    /**
     * Lazily creates the isolated GeckoSession used for the embedded Muse Live chat inside
     * the Agent Panel. Deliberately NOT stored in `uiState.tabs` or `sessions` so MCP browser
     * tools can never read or click Muse's own login/chat DOM.
     */
    fun ensureMuseWebSession() {
        val state = _uiState.value
        val existing = _museWebSession.value
        if (existing != null) {
            existing.setActive(true)
            return
        }
        val targetUrl = McpBridgeLogic.normalizeMuseWebUrl(state.mcpBridge.config.museWebUrl)
        val created = GeckoEngine.createSession(
            context = getApplication(),
            settings = state.settings,
            isIncognito = false,
            isDesktopSite = false
        )
        created.loadUri(targetUrl)
        _museWebSession.value = created
    }

    /** Destroys the embedded Muse Live GeckoSession to reclaim RAM on 4GB devices. */
    fun sleepMuseWebSession() {
        val current = _museWebSession.value ?: return
        _museWebSession.value = null
        GeckoEngine.detachSession(current)
    }

    /** Wakes the Render MCP bridge automatically when the user opens Muse Live in Agent Panel. */
    fun onMusePanelOpened() {
        val bridge = _uiState.value.mcpBridge
        if (bridge.config.endpointUrl.isNotBlank() &&
            (bridge.status == McpConnectionStatus.OFFLINE || bridge.status == McpConnectionStatus.ERROR)
        ) {
            wakeMcpServerAndConnect(bridge.config.endpointUrl)
        }
    }

    /**
     * Wakes a sleeping Render free-tier bridge via an unauthenticated GET /health ping,
     * then automatically establishes the authenticated wss:// WebSocket bridge once awake.
     */
    fun wakeMcpServerAndConnect(
        rawEndpoint: String = _uiState.value.mcpBridge.config.endpointUrl,
        resetAttempt: Boolean = true
    ) {
        val trimmed = rawEndpoint.trim()
        val healthUrl = McpBridgeLogic.buildHealthCheckUrl(trimmed) ?: return
        val status = _uiState.value.mcpBridge.status
        if (status == McpConnectionStatus.ONLINE || status == McpConnectionStatus.CONNECTING) return
        if (mcpWakeJob?.isActive == true) return

        mcpManualDisconnect = false
        mcpUserStoppedThisSession = false
        if (resetAttempt) mcpReconnectAttempt = 0
        mcpWakeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    mcpBridge = it.mcpBridge.copy(
                        status = McpConnectionStatus.CONNECTING,
                        statusDetail = "Waking server (Render cold start)…"
                    )
                )
            }
            val awake = withContext(Dispatchers.IO) {
                runCatching {
                    val conn = (java.net.URL(healthUrl).openConnection() as java.net.HttpURLConnection).apply {
                        requestMethod = "GET"
                        instanceFollowRedirects = false
                        connectTimeout = 10_000
                        readTimeout = 50_000
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("Cache-Control", "no-cache")
                    }
                    try {
                        val code = conn.responseCode
                        code in 200..299
                    } finally {
                        conn.disconnect()
                    }
                }.getOrDefault(false)
            }
            // Clear handle before calling connectMcpBridge so it never cancels itself.
            mcpWakeJob = null
            if (mcpUserStoppedThisSession || mcpManualDisconnect) return@launch
            if (awake) {
                connectMcpBridge(trimmed, isAutoReconnect = true, cancelWakeJob = false)
            } else {
                _uiState.update {
                    it.copy(
                        mcpBridge = it.mcpBridge.copy(
                            status = McpConnectionStatus.OFFLINE,
                            statusDetail = "Server sleeping or unreachable — tap Connect to retry."
                        )
                    )
                }
            }
        }
    }

    /**
     * Queues an instruction from the Agent Panel onto the authenticated Render MCP bridge (`/prompt`).
     * Muse picks it up via `check_pending_prompt`, executes browser tools on Pip Pip, and reports back
     * via `complete_pending_prompt` (live `prompt/status` notification).
     */
    fun sendPromptToMuse(rawPrompt: String) {
        val cleanPrompt = rawPrompt.trim().take(2000)
        if (cleanPrompt.isEmpty()) return
        val state = _uiState.value
        val config = state.mcpBridge.config
        val promptUrl = McpBridgeLogic.buildPromptQueueUrl(config.endpointUrl)
        val activeTab = state.activeTab

        appendAgentMessage(role = "user", text = cleanPrompt, badge = "→ Muse")
        if (promptUrl == null || config.token.isBlank()) {
            appendAgentMessage(
                role = "system",
                text = "Render MCP bridge is not configured yet. Set your wss://.../ws URL in chrome://mcp-bridge or use 'Share to Muse / WhatsApp'.",
                badge = "Muse"
            )
            return
        }

        // Ensure WebSocket bridge wakes/connects so Muse can run tools & push live updates back.
        if (state.mcpBridge.status == McpConnectionStatus.OFFLINE || state.mcpBridge.status == McpConnectionStatus.ERROR) {
            wakeMcpServerAndConnect(config.endpointUrl)
        }

        viewModelScope.launch {
            val payload = JSONObject()
                .put("prompt", cleanPrompt)
                .put("activeUrl", if (McpBridgeLogic.isSafeNavigationUrl(activeTab.url)) activeTab.url else "")
                .put("activeTitle", activeTab.title.take(120))
                .toString()

            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val conn = (java.net.URL(promptUrl).openConnection() as java.net.HttpURLConnection).apply {
                        requestMethod = "POST"
                        doOutput = true
                        instanceFollowRedirects = false
                        connectTimeout = 10_000
                        readTimeout = 50_000
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("Authorization", "Bearer ${config.token.replace(Regex("[\\r\\n]"), "").trim()}")
                    }
                    try {
                        conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                        val code = conn.responseCode
                        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                        code to body
                    } finally {
                        conn.disconnect()
                    }
                }
            }

            result.onSuccess { (code, body) ->
                if (code in 200..299) {
                    val pid = runCatching { JSONObject(body).optString("id") }.getOrDefault("").ifBlank { "queued" }
                    recordMcpActivity("prompt_queue", McpBridgeLogic.extractHostLabel(activeTab.url), "queued $pid", McpActivityStatus.OK)
                    appendAgentMessage(
                        role = "agent",
                        text = "Muse queue-তে পাঠানো হয়েছে (#$pid)। এখন Muse-এ \"run my Pip Pip task\" বলুন (অথবা শিডিউলড টাস্ক চালু থাকলে নিজেই নেবে)। তাৎক্ষণিক চালাতে চাইলে Share to Muse / WhatsApp ব্যবহার করুন।",
                        badge = "Muse MCP"
                    )
                } else {
                    val msg = if (code == 401 || code == 403) {
                        "Token rejected ($code). Check PIP_PIP_BRIDGE_TOKEN in Render."
                    } else {
                        "Server returned HTTP $code while queuing prompt."
                    }
                    appendAgentMessage(role = "system", text = msg, badge = "Muse")
                }
            }.onFailure { err ->
                appendAgentMessage(
                    role = "system",
                    text = "Could not reach Render bridge (${err.message?.take(80) ?: "network error"}). Try again or use Share to Muse / WhatsApp.",
                    badge = "Muse"
                )
            }
        }
    }

    fun setMcpShowLiveOverlay(show: Boolean) {
        _uiState.update { it.copy(mcpBridge = it.mcpBridge.copy(showLiveOverlay = show)) }
    }

    fun rotateMcpToken() {
        disconnectMcpBridge(reason = "Token rotated — reconnect server with new token")
        val fresh = McpBridgeVault.rotateToken(getApplication(), _uiState.value.mcpBridge.config)
        _uiState.update {
            it.copy(
                mcpBridge = it.mcpBridge.copy(
                    config = fresh,
                    status = McpConnectionStatus.OFFLINE,
                    statusDetail = "New pairing token generated. Copy it into your server config."
                ),
                snackbarMessage = "MCP pairing token rotated"
            )
        }
    }

    private fun scheduleMcpReconnect(reason: String) {
        if (mcpManualDisconnect) return
        val isAuthRejected = reason.contains(" 401") || reason.contains(" 403") || reason.contains("4401")
        if (isAuthRejected) {
            mcpManualDisconnect = true
            mcpUserStoppedThisSession = true
            mcpReconnectJob?.cancel()
            mcpReconnectJob = null
            _uiState.update {
                it.copy(
                    mcpBridge = it.mcpBridge.copy(
                        status = McpConnectionStatus.ERROR,
                        statusDetail = "Token rejected (401/403). Check PIP_PIP_BRIDGE_TOKEN on server."
                    )
                )
            }
            syncMcpKeepAliveService()
            return
        }
        val bridgeConfig = _uiState.value.mcpBridge.config
        val endpoint = bridgeConfig.endpointUrl
        if (endpoint.isBlank()) return
        val delayMs = McpBridgeLogic.nextReconnectDelayMs(mcpReconnectAttempt)
        mcpReconnectAttempt = (mcpReconnectAttempt + 1).coerceAtMost(5)
        mcpReconnectJob?.cancel()
        mcpReconnectJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    mcpBridge = it.mcpBridge.copy(
                        status = McpConnectionStatus.ERROR,
                        statusDetail = "$reason · retrying in ${delayMs / 1000}s…"
                    )
                )
            }
            syncMcpKeepAliveService()
            delay(delayMs)
            if (!mcpManualDisconnect) {
                if (bridgeConfig.autoWakeOnLaunch && McpBridgeLogic.buildHealthCheckUrl(endpoint) != null) {
                    wakeMcpServerAndConnect(endpoint, resetAttempt = false)
                } else {
                    connectMcpBridge(endpoint, isAutoReconnect = true)
                }
            }
        }
    }

    fun connectMcpBridge(
        rawEndpoint: String = _uiState.value.mcpBridge.config.endpointUrl,
        isAutoReconnect: Boolean = false,
        cancelWakeJob: Boolean = true
    ) {
        val parsed = McpBridgeLogic.normalizeAndValidateEndpoint(rawEndpoint)
        if (parsed.isFailure) {
            val msg = parsed.exceptionOrNull()?.message ?: "Invalid server URL."
            mcpManualDisconnect = true
            mcpReconnectJob?.cancel()
            _uiState.update {
                it.copy(
                    mcpBridge = it.mcpBridge.copy(
                        status = McpConnectionStatus.ERROR,
                        statusDetail = msg
                    )
                )
            }
            return
        }
        val endpoint = parsed.getOrThrow()
        mcpManualDisconnect = false
        mcpUserStoppedThisSession = false
        if (cancelWakeJob) {
            mcpWakeJob?.cancel()
            mcpWakeJob = null
        }
        mcpReconnectJob?.cancel()
        if (!isAutoReconnect) {
            mcpReconnectAttempt = 0
            updateMcpConfig { it.copy(endpointUrl = rawEndpoint.trim()) }
        }
        val old = mcpTransport
        mcpTransport = null
        if (old != null) {
            viewModelScope.launch(Dispatchers.IO) { old.close("Reconnecting") }
        }
        pendingMcpDecision?.complete(false)
        pendingMcpDecision = null
        mcpAutoPausedByBackground = false

        _uiState.update {
            it.copy(
                mcpBridge = it.mcpBridge.copy(
                    status = McpConnectionStatus.CONNECTING,
                    statusDetail = "Connecting to ${endpoint.host}…",
                    pendingApproval = null,
                    showLiveOverlay = true
                )
            )
        }

        val token = _uiState.value.mcpBridge.config.token
        lateinit var transport: McpWebSocketTransport
        transport = McpWebSocketTransport(
            endpoint = endpoint,
            bearerToken = token,
            onOpen = {
                viewModelScope.launch(Dispatchers.Main) {
                    if (mcpTransport !== transport) return@launch
                    mcpReconnectAttempt = 0
                    _uiState.update {
                        it.copy(
                            mcpBridge = it.mcpBridge.copy(
                                status = McpConnectionStatus.ONLINE,
                                statusDetail = "Connected to ${endpoint.host}"
                            )
                        )
                    }
                    syncMcpKeepAliveService()
                }
            },
            onHeartbeat = { rttMs ->
                viewModelScope.launch(Dispatchers.Main) {
                    if (mcpTransport !== transport) return@launch
                    val cur = _uiState.value.mcpBridge
                    if (cur.status == McpConnectionStatus.ONLINE) {
                        _uiState.update {
                            it.copy(
                                mcpBridge = it.mcpBridge.copy(
                                    statusDetail = "Connected to ${endpoint.host} · ${rttMs}ms"
                                )
                            )
                        }
                    }
                }
            },
            onMessage = { raw ->
                viewModelScope.launch(Dispatchers.IO) {
                    if (mcpTransport !== transport) return@launch
                    handleIncomingMcpMessage(raw, transport)
                }
            },
            onClosed = { reason ->
                viewModelScope.launch(Dispatchers.Main) {
                    if (mcpTransport !== transport) return@launch
                    pendingMcpDecision?.complete(false)
                    pendingMcpDecision = null
                    mcpTransport = null
                    if (mcpManualDisconnect) {
                        _uiState.update {
                            it.copy(
                                mcpBridge = it.mcpBridge.copy(
                                    status = McpConnectionStatus.OFFLINE,
                                    statusDetail = reason,
                                    pendingApproval = null
                                )
                            )
                        }
                    } else {
                        scheduleMcpReconnect(reason)
                    }
                }
            },
            onFailure = { err ->
                viewModelScope.launch(Dispatchers.Main) {
                    if (mcpTransport !== transport) return@launch
                    pendingMcpDecision?.complete(false)
                    pendingMcpDecision = null
                    mcpTransport = null
                    if (mcpManualDisconnect) {
                        _uiState.update {
                            it.copy(
                                mcpBridge = it.mcpBridge.copy(
                                    status = McpConnectionStatus.ERROR,
                                    statusDetail = err,
                                    pendingApproval = null
                                )
                            )
                        }
                    } else {
                        scheduleMcpReconnect(err)
                    }
                }
            }
        )
        mcpTransport = transport
        transport.connect()
    }

    fun disconnectMcpBridge(reason: String = "Disconnected by user") {
        mcpManualDisconnect = true
        mcpUserStoppedThisSession = true
        mcpReconnectAttempt = 0
        mcpWakeJob?.cancel()
        mcpWakeJob = null
        mcpReconnectJob?.cancel()
        mcpReconnectJob = null
        mcpAutoPausedByBackground = false
        pendingMcpDecision?.complete(false)
        pendingMcpDecision = null
        val t = mcpTransport
        mcpTransport = null
        if (t != null) {
            viewModelScope.launch(Dispatchers.IO) { t.close(reason) }
        }
        _uiState.update {
            it.copy(
                mcpBridge = it.mcpBridge.copy(
                    status = McpConnectionStatus.OFFLINE,
                    statusDetail = reason,
                    pendingApproval = null
                )
            )
        }
        syncMcpKeepAliveService()
    }

    private fun onMcpNetworkRestored() {
        val bridge = _uiState.value.mcpBridge
        if (bridge.config.endpointUrl.isBlank() || mcpUserStoppedThisSession || mcpManualDisconnect) return
        if (bridge.status == McpConnectionStatus.OFFLINE || bridge.status == McpConnectionStatus.ERROR) {
            mcpReconnectAttempt = 0
            mcpReconnectJob?.cancel()
            mcpReconnectJob = null
            if (bridge.config.autoWakeOnLaunch && McpBridgeLogic.buildHealthCheckUrl(bridge.config.endpointUrl) != null) {
                wakeMcpServerAndConnect(bridge.config.endpointUrl, resetAttempt = true)
            } else {
                connectMcpBridge(bridge.config.endpointUrl, isAutoReconnect = true)
            }
        }
    }

    private fun syncMcpKeepAliveService() {
        val bridge = _uiState.value.mcpBridge
        val isRetrying = bridge.status == McpConnectionStatus.ERROR &&
            !mcpManualDisconnect && !mcpUserStoppedThisSession && bridge.config.endpointUrl.isNotBlank()
        val shouldKeepAlive = bridge.config.allowBackgroundBridge &&
            (bridge.status == McpConnectionStatus.ONLINE ||
                bridge.status == McpConnectionStatus.PAUSED ||
                bridge.status == McpConnectionStatus.CONNECTING ||
                isRetrying)
        if (shouldKeepAlive) {
            val host = McpBridgeLogic.extractHostLabel(bridge.config.endpointUrl).ifBlank { "server" }
            val text = when {
                bridge.status == McpConnectionStatus.PAUSED -> "Paused — remote commands blocked ($host)"
                bridge.status == McpConnectionStatus.CONNECTING -> "Connecting to $host…"
                isRetrying -> "Reconnecting to $host…"
                else -> bridge.statusDetail.ifBlank { "Connected to $host" }
            }
            McpKeepAliveService.startOrUpdate(
                context = getApplication(),
                statusText = text,
                isPaused = bridge.status == McpConnectionStatus.PAUSED
            )
        } else {
            McpKeepAliveService.stop(getApplication())
        }
    }

    fun toggleMcpPause() {
        val current = _uiState.value.mcpBridge.status
        if (current == McpConnectionStatus.ONLINE) {
            mcpAutoPausedByBackground = false
            pendingMcpDecision?.complete(false)
            pendingMcpDecision = null
            _uiState.update {
                it.copy(
                    mcpBridge = it.mcpBridge.copy(
                        status = McpConnectionStatus.PAUSED,
                        statusDetail = "Paused — remote commands blocked",
                        pendingApproval = null
                    )
                )
            }
        } else if (current == McpConnectionStatus.PAUSED) {
            mcpAutoPausedByBackground = false
            _uiState.update {
                it.copy(
                    mcpBridge = it.mcpBridge.copy(
                        status = McpConnectionStatus.ONLINE,
                        statusDetail = "Resumed"
                    )
                )
            }
        }
        syncMcpKeepAliveService()
    }

    fun takeControlFromMcp() {
        pendingMcpDecision?.complete(false)
        pendingMcpDecision = null
        val current = _uiState.value.mcpBridge.status
        val nextStatus = if (current == McpConnectionStatus.ONLINE || current == McpConnectionStatus.CONNECTING) {
            McpConnectionStatus.PAUSED
        } else {
            current
        }
        _uiState.update {
            it.copy(
                mcpBridge = it.mcpBridge.copy(
                    status = nextStatus,
                    statusDetail = "Manual control active",
                    pendingApproval = null
                ),
                snackbarMessage = "You now have control of Pip Pip"
            )
        }
    }

    fun approvePendingMcpAction() {
        pendingMcpDecision?.complete(true)
    }

    fun denyPendingMcpAction() {
        pendingMcpDecision?.complete(false)
    }

    fun clearMcpActivityLog() {
        _uiState.update {
            it.copy(mcpBridge = it.mcpBridge.copy(activityLog = emptyList()))
        }
    }

    fun onAppBackgroundChanged(inBackground: Boolean) {
        if (!inBackground) {
            sessions[_uiState.value.activeTabId]?.let { active ->
                runCatching { active.setActive(true) }
            }
            if (_uiState.value.showAgentPanel) {
                _museWebSession.value?.let { muse ->
                    runCatching { muse.setActive(true) }
                }
            }
        }
        val bridge = _uiState.value.mcpBridge
        if (inBackground && !bridge.config.allowBackgroundBridge && bridge.status == McpConnectionStatus.ONLINE) {
            mcpAutoPausedByBackground = true
            pendingMcpDecision?.complete(false)
            pendingMcpDecision = null
            _uiState.update {
                it.copy(
                    mcpBridge = it.mcpBridge.copy(
                        status = McpConnectionStatus.PAUSED,
                        statusDetail = "Auto-paused in background",
                        pendingApproval = null
                    )
                )
            }
        } else if (!inBackground && mcpAutoPausedByBackground && bridge.status == McpConnectionStatus.PAUSED) {
            mcpAutoPausedByBackground = false
            _uiState.update {
                it.copy(
                    mcpBridge = it.mcpBridge.copy(
                        status = McpConnectionStatus.ONLINE,
                        statusDetail = "Active in foreground"
                    )
                )
            }
        } else if (!inBackground &&
            bridge.config.autoWakeOnLaunch &&
            bridge.config.endpointUrl.isNotBlank() &&
            (bridge.status == McpConnectionStatus.OFFLINE || bridge.status == McpConnectionStatus.ERROR) &&
            !mcpUserStoppedThisSession
        ) {
            wakeMcpServerAndConnect(bridge.config.endpointUrl)
        }
        syncMcpKeepAliveService()
    }

    private fun recordMcpActivity(tool: String, host: String, summary: String, status: McpActivityStatus): String {
        val entry = McpActivityEntry(
            toolName = tool,
            host = host.ifBlank { "active tab" },
            summary = summary,
            status = status
        )
        _uiState.update { state ->
            val updated = (listOf(entry) + state.mcpBridge.activityLog).take(McpBridgeLogic.MAX_LOG_ENTRIES)
            state.copy(mcpBridge = state.mcpBridge.copy(activityLog = updated))
        }
        return entry.id
    }

    private fun updateMcpActivityStatus(entryId: String, status: McpActivityStatus, summary: String? = null) {
        _uiState.update { state ->
            val updated = state.mcpBridge.activityLog.map { entry ->
                if (entry.id == entryId) {
                    entry.copy(status = status, summary = summary ?: entry.summary)
                } else {
                    entry
                }
            }
            state.copy(mcpBridge = state.mcpBridge.copy(activityLog = updated))
        }
    }

    private suspend fun sendMcpText(transport: McpWebSocketTransport, payload: String): Boolean =
        withContext(Dispatchers.IO) {
            transport.sendText(payload)
        }

    private suspend fun handleIncomingMcpMessage(raw: String, transport: McpWebSocketTransport) {
        if (mcpTransport !== transport) return
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val id = if (json.has("id") && !json.isNull("id")) json.opt("id") else null
        val method = json.optString("method").trim()
        if (method.isEmpty()) return

        try {

        // Standard MCP lifecycle & discovery methods
        if (method == "notifications/initialized" || method == "bridge/pong" || method == "bridge/ping") return
        if (method == "prompt/status") {
            val params = json.optJSONObject("params") ?: JSONObject()
            val promptId = params.optString("id").trim()
            val pStatus = params.optString("status").trim().lowercase()
            val summary = params.optString("summary").trim()
            if (pStatus == "picked_up") {
                appendAgentMessage(
                    role = "system",
                    text = "Muse আপনার নির্দেশ (#$promptId) গ্রহণ করেছে — ব্রাউজারে কাজ শুরু হচ্ছে…",
                    badge = "Muse MCP"
                )
            } else if (pStatus == "completed") {
                appendAgentMessage(
                    role = "agent",
                    text = summary.ifBlank { "Muse আপনার নির্দেশ (#$promptId) সম্পন্ন করেছে।" },
                    badge = "Muse MCP"
                )
            }
            return
        }
        if (method == "initialize") {
            val reqVersion = json.optJSONObject("params")?.optString("protocolVersion")?.ifBlank { null }
                ?: "2024-11-05"
            sendMcpText(transport, 
                McpBridgeLogic.buildJsonRpcResult(id, McpBridgeLogic.buildInitializeResult(reqVersion))
            )
            return
        }
        if (method == "tools/list") {
            sendMcpText(transport, 
                McpBridgeLogic.buildJsonRpcResult(id, McpBridgeLogic.buildToolsListResult())
            )
            return
        }

        val toolName: String
        val args: JSONObject
        if (method == "tools/call") {
            val params = json.optJSONObject("params") ?: JSONObject()
            toolName = params.optString("name").trim().lowercase()
            args = params.optJSONObject("arguments") ?: JSONObject()
        } else {
            toolName = method.lowercase()
            args = json.optJSONObject("params") ?: JSONObject()
        }

        if (toolName == "ping") {
            sendMcpText(transport, McpBridgeLogic.buildJsonRpcResult(id, JSONObject().put("ok", true).put("client", "pip-pip")))
            return
        }

        val state = _uiState.value
        val requestedTabId = args.optString("tabId").trim()
        val resolvedTab = if (requestedTabId.isNotEmpty()) {
            state.tabs.find { it.id == requestedTabId }
        } else {
            state.activeTab
        }
        if (requestedTabId.isNotEmpty() && resolvedTab == null && toolName != "list_tabs" && toolName != "open_new_tab") {
            recordMcpActivity(toolName, "tab", "unknown tabId", McpActivityStatus.ERROR)
            sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32004, "Browser tab '$requestedTabId' not found."))
            return
        }
        val targetTab = resolvedTab ?: state.activeTab
        val activeUrl = targetTab.url
        val activeHost = McpBridgeLogic.extractHostLabel(activeUrl)
        val rawUrlArg = args.optString("url").trim()
        val searchQueryArg = args.optString("query").trim().take(300)
        val searchUrlArg = if (toolName == "search_web" && searchQueryArg.isNotEmpty()) {
            state.settings.searchEngine.buildSearchUrl(searchQueryArg)
        } else {
            ""
        }
        val targetUrl = if (toolName == "search_web") searchUrlArg else rawUrlArg
        val effectiveHost = when {
            toolName == "open_url" || toolName == "navigate" || toolName == "search_web" -> {
                McpBridgeLogic.extractHostLabel(targetUrl)
            }
            toolName == "open_new_tab" -> {
                if (targetUrl.isNotEmpty()) McpBridgeLogic.extractHostLabel(targetUrl) else "new tab"
            }
            else -> activeHost
        }

        // Reject invalid/unsafe navigation requests BEFORE prompting the user for approval
        if ((toolName == "open_url" || toolName == "navigate") && !McpBridgeLogic.isSafeNavigationUrl(targetUrl)) {
            recordMcpActivity(toolName, effectiveHost, "unsafe URL", McpActivityStatus.BLOCKED)
            sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32602, "Only http:// and https:// URLs are allowed."))
            return
        }
        if (toolName == "open_new_tab" && rawUrlArg.isNotEmpty() && !McpBridgeLogic.isSafeNavigationUrl(rawUrlArg)) {
            recordMcpActivity(toolName, effectiveHost, "unsafe URL", McpActivityStatus.BLOCKED)
            sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32602, "Only http:// and https:// URLs are allowed."))
            return
        }
        if (toolName == "search_web" && searchQueryArg.isEmpty()) {
            recordMcpActivity(toolName, effectiveHost, "empty query", McpActivityStatus.ERROR)
            sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32602, "Search query cannot be empty."))
            return
        }
        if (toolName == "switch_tab" && requestedTabId.isEmpty()) {
            recordMcpActivity(toolName, effectiveHost, "missing tabId", McpActivityStatus.ERROR)
            sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32602, "tabId is required for switch_tab."))
            return
        }

        if (state.mcpBridge.status == McpConnectionStatus.PAUSED) {
            recordMcpActivity(toolName, effectiveHost, "paused", McpActivityStatus.BLOCKED)
            sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32001, "Bridge is paused by user."))
            return
        }

        // Enforce "Never Run Agent Here" domain blocklist on both active/target tab and navigation URLs
        val exemptFromActiveBlock = toolName == "list_tabs" ||
            toolName == "get_active_tab" ||
            toolName == "close_tab" ||
            toolName == "switch_tab" ||
            toolName == "open_new_tab"
        val blocked = (!exemptFromActiveBlock && AgentWorkflowTools.isDomainBlockedByUser(activeUrl, state.settings.agentBlockedDomains)) ||
            (targetUrl.isNotEmpty() && AgentWorkflowTools.isDomainBlockedByUser(targetUrl, state.settings.agentBlockedDomains))
        if (blocked) {
            recordMcpActivity(toolName, effectiveHost, "blocked domain", McpActivityStatus.BLOCKED)
            sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32002, "Blocked by user domain policy on $effectiveHost."))
            return
        }

        val rawTextArg = when (toolName) {
            "search_web" -> searchQueryArg
            else -> args.optString("text", "").ifBlank { args.optString("value", "") }.ifBlank { args.optString("key", "") }
        }
        val labelArg = when (toolName) {
            "search_web" -> state.settings.searchEngine.label
            "switch_tab", "close_tab" -> targetTab.title.ifBlank { effectiveHost }
            else -> args.optString("expectedLabel", args.optString("label", ""))
        }
        val needsApproval = McpBridgeLogic.requiresApproval(
            toolName = toolName,
            alwaysAskAllWrites = state.mcpBridge.config.alwaysAskWriteActions,
            autoAllowReadTools = state.mcpBridge.config.autoAllowReadTools,
            targetLabel = labelArg,
            targetUrl = activeUrl,
            rawText = rawTextArg,
            keyArg = args.optString("key", "")
        )
        val logId = recordMcpActivity(
            tool = toolName,
            host = effectiveHost,
            summary = if (needsApproval) "waiting approval" else "running",
            status = if (needsApproval) McpActivityStatus.WAITING_APPROVAL else McpActivityStatus.OK
        )

        if (needsApproval) {
            val safePreview = if (state.mcpBridge.config.vaultMaskingEnabled) {
                AgentAutofillLogic.redactVaultSecrets(rawTextArg, state.autofillProfile)
            } else {
                rawTextArg
            }
            val desc = McpBridgeLogic.buildApprovalDescription(
                toolName = toolName,
                targetHost = effectiveHost,
                expectedLabel = labelArg,
                url = targetUrl,
                maskedText = safePreview
            )
            val approved = requestMcpUserApproval(
                requestId = id?.toString() ?: logId,
                toolName = toolName,
                targetHost = effectiveHost,
                description = desc
            )
            if (!approved) {
                updateMcpActivityStatus(logId, McpActivityStatus.DENIED, "denied by user")
                sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32003, "User denied action."))
                return
            }
        }

        executeMcpTool(
            id = id,
            logId = logId,
            toolName = toolName,
            args = args,
            host = effectiveHost,
            approvedByUser = needsApproval,
            transport = transport
        )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            runCatching {
                sendMcpText(
                    transport,
                    McpBridgeLogic.buildJsonRpcError(id, -32603, t.message?.take(140) ?: "Internal bridge error")
                )
            }
        }
    }

    private suspend fun requestMcpUserApproval(
        requestId: String,
        toolName: String,
        targetHost: String,
        description: String
    ): Boolean {
        val decision = CompletableDeferred<Boolean>()
        pendingMcpDecision?.complete(false)
        pendingMcpDecision = decision
        _uiState.update {
            it.copy(
                mcpBridge = it.mcpBridge.copy(
                    pendingApproval = PendingMcpApproval(
                        requestId = requestId,
                        toolName = toolName,
                        targetHost = targetHost,
                        description = description
                    ),
                    showLiveOverlay = true
                )
            )
        }
        val approved = withTimeoutOrNull(90_000L) { decision.await() } ?: false
        if (pendingMcpDecision === decision) pendingMcpDecision = null
        _uiState.update {
            it.copy(mcpBridge = it.mcpBridge.copy(pendingApproval = null))
        }
        return approved
    }

    private suspend fun executeMcpTool(
        id: Any?,
        logId: String,
        toolName: String,
        args: JSONObject,
        host: String,
        approvedByUser: Boolean,
        transport: McpWebSocketTransport
    ) {
        val state = _uiState.value
        val maskSecrets = state.mcpBridge.config.vaultMaskingEnabled
        val profile = state.autofillProfile
        fun redact(s: String): String = if (maskSecrets) AgentAutofillLogic.redactVaultSecrets(s, profile) else s

        val requestedTabId = args.optString("tabId").trim()
        val targetTab = if (requestedTabId.isNotEmpty()) {
            state.tabs.find { it.id == requestedTabId }
        } else {
            state.activeTab
        } ?: state.activeTab
        // Strictly resolves only main browser tab sessions; embedded Muse Live session is never exposed.
        val session = sessions[targetTab.id] ?: if (requestedTabId.isEmpty()) getActiveSession() else null
        when (toolName) {
            "get_active_tab" -> {
                val res = JSONObject()
                    .put("id", targetTab.id)
                    .put("url", targetTab.url)
                    .put("title", redact(targetTab.title))
                    .put("isLoading", targetTab.isLoading)
                updateMcpActivityStatus(logId, McpActivityStatus.OK, if (requestedTabId.isEmpty()) "active tab" else "tab ${targetTab.id.take(6)}")
                sendMcpText(transport, McpBridgeLogic.buildJsonRpcResult(id, res))
            }
            "list_tabs" -> {
                val arr = JSONArray()
                state.tabs.forEach { t ->
                    arr.put(
                        JSONObject()
                            .put("id", t.id)
                            .put("url", t.url)
                            .put("title", redact(t.title))
                            .put("active", t.id == state.activeTabId)
                    )
                }
                updateMcpActivityStatus(logId, McpActivityStatus.OK, "${state.tabs.size} tabs")
                sendMcpText(transport, McpBridgeLogic.buildJsonRpcResult(id, JSONObject().put("tabs", arr)))
            }
            "open_url", "navigate" -> {
                val url = args.optString("url").trim()
                if (!McpBridgeLogic.isSafeNavigationUrl(url)) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "unsafe URL")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32602, "Only http:// and https:// URLs are allowed."))
                    return
                }
                withContext(Dispatchers.Main) {
                    if (requestedTabId.isNotEmpty()) {
                        selectTab(targetTab.id)
                    }
                    navigate(url)
                }
                updateMcpActivityStatus(logId, McpActivityStatus.OK, "opened")
                sendMcpText(transport, 
                    McpBridgeLogic.buildJsonRpcResult(
                        id,
                        JSONObject().put("ok", true).put("tabId", targetTab.id).put("url", url)
                    )
                )
            }
            "open_new_tab" -> {
                val rawUrl = args.optString("url").trim()
                val switchToTab = args.optBoolean("switchToTab", true)
                val isIncognito = args.optBoolean("isIncognito", false)
                if (rawUrl.isNotEmpty() && !McpBridgeLogic.isSafeNavigationUrl(rawUrl)) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "unsafe URL")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32602, "Only http:// and https:// URLs are allowed."))
                    return
                }
                val finalUrl = if (rawUrl.isNotEmpty()) rawUrl else InternalUrls.NEW_TAB
                val createdTabId = withContext(Dispatchers.Main) {
                    if (switchToTab) {
                        openNewTab(url = finalUrl, isIncognito = isIncognito)
                        _uiState.value.activeTabId
                    } else {
                        val title = when {
                            rawUrl.isNotEmpty() -> ContentBlocker.extractHost(rawUrl).ifEmpty { rawUrl }
                            isIncognito -> "New Incognito tab"
                            else -> "New tab"
                        }
                        val bgTab = BrowserTab(
                            url = finalUrl,
                            title = title,
                            isIncognito = isIncognito,
                            isLoading = rawUrl.isNotEmpty(),
                            progress = if (rawUrl.isNotEmpty()) 10 else 0
                        )
                        if (rawUrl.isNotEmpty()) {
                            val bgSession = GeckoEngine.createSession(
                                context = getApplication(),
                                settings = _uiState.value.settings,
                                isIncognito = isIncognito,
                                isDesktopSite = false
                            )
                            val bgId = bgTab.id
                            bgSession.progressDelegate = object : GeckoSession.ProgressDelegate {
                                override fun onPageStart(s: GeckoSession, url: String) {
                                    if (!InternalUrls.isInternal(url)) {
                                        updateTabState(bgId, url = url, isLoading = true, progress = 12)
                                    }
                                }
                                override fun onProgressChange(s: GeckoSession, progress: Int) {
                                    updateTabState(bgId, progress = progress.coerceIn(0, 100))
                                }
                                override fun onPageStop(s: GeckoSession, success: Boolean) {
                                    updateTabState(bgId, isLoading = false, progress = 100)
                                }
                            }
                            bgSession.contentDelegate = object : GeckoSession.ContentDelegate {
                                override fun onTitleChange(s: GeckoSession, title: String?) {
                                    if (!title.isNullOrBlank()) {
                                        updateTabState(bgId, title = title.trim())
                                    }
                                }
                            }
                            sessions[bgId] = bgSession
                            bgSession.loadUri(rawUrl)
                        }
                        _uiState.update { current ->
                            current.copy(tabs = current.tabs + bgTab)
                        }
                        bgTab.id
                    }
                }
                updateMcpActivityStatus(logId, McpActivityStatus.OK, if (switchToTab) "new tab" else "bg tab")
                sendMcpText(transport, 
                    McpBridgeLogic.buildJsonRpcResult(
                        id,
                        JSONObject()
                            .put("ok", true)
                            .put("tabId", createdTabId)
                            .put("url", finalUrl)
                            .put("active", switchToTab)
                            .put("isIncognito", isIncognito)
                    )
                )
            }
            "switch_tab" -> {
                if (requestedTabId.isEmpty()) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "missing tabId")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32602, "tabId is required for switch_tab."))
                    return
                }
                withContext(Dispatchers.Main) {
                    selectTab(targetTab.id)
                }
                updateMcpActivityStatus(logId, McpActivityStatus.OK, "switched")
                sendMcpText(transport, 
                    McpBridgeLogic.buildJsonRpcResult(
                        id,
                        JSONObject()
                            .put("ok", true)
                            .put("tabId", targetTab.id)
                            .put("url", targetTab.url)
                            .put("title", redact(targetTab.title))
                    )
                )
            }
            "close_tab" -> {
                val closedId = targetTab.id
                val afterState = withContext(Dispatchers.Main) {
                    closeTab(closedId)
                    _uiState.value
                }
                updateMcpActivityStatus(logId, McpActivityStatus.OK, "closed tab")
                sendMcpText(transport, 
                    McpBridgeLogic.buildJsonRpcResult(
                        id,
                        JSONObject()
                            .put("ok", true)
                            .put("closedTabId", closedId)
                            .put("activeTabId", afterState.activeTabId)
                            .put("remainingTabs", afterState.tabs.size)
                    )
                )
            }
            "search_web" -> {
                val query = args.optString("query").trim().take(300)
                if (query.isEmpty()) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "empty query")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32602, "Search query cannot be empty."))
                    return
                }
                val newTab = args.optBoolean("newTab", false)
                val engine = state.settings.searchEngine
                val searchUrl = engine.buildSearchUrl(query)
                val resultTabId = withContext(Dispatchers.Main) {
                    if (newTab) {
                        openNewTab(url = searchUrl, isIncognito = state.activeTab.isIncognito)
                        _uiState.value.activeTabId
                    } else {
                        if (requestedTabId.isNotEmpty()) {
                            selectTab(targetTab.id)
                        }
                        navigate(searchUrl)
                        targetTab.id
                    }
                }
                updateMcpActivityStatus(logId, McpActivityStatus.OK, "searched")
                sendMcpText(transport, 
                    McpBridgeLogic.buildJsonRpcResult(
                        id,
                        JSONObject()
                            .put("ok", true)
                            .put("tabId", resultTabId)
                            .put("query", redact(query))
                            .put("engine", engine.label)
                            .put("url", searchUrl)
                    )
                )
            }
            "go_back" -> {
                val didNavigate = withContext(Dispatchers.Main) {
                    if (requestedTabId.isNotEmpty() && requestedTabId != _uiState.value.activeTabId) {
                        if (!InternalUrls.isInternal(targetTab.url) && session != null && targetTab.canGoBack) {
                            session.goBack()
                            true
                        } else {
                            false
                        }
                    } else {
                        val canLeave = (!InternalUrls.isInternal(targetTab.url) && session != null && targetTab.canGoBack) ||
                            targetTab.url != InternalUrls.NEW_TAB
                        if (canLeave) goBack()
                        canLeave
                    }
                }
                updateMcpActivityStatus(logId, McpActivityStatus.OK, if (didNavigate) "back" else "at start")
                sendMcpText(transport, 
                    McpBridgeLogic.buildJsonRpcResult(
                        id,
                        JSONObject()
                            .put("ok", didNavigate)
                            .put("tabId", targetTab.id)
                            .put("url", targetTab.url)
                            .put("canGoBack", targetTab.canGoBack)
                    )
                )
            }
            "go_forward" -> {
                val didNavigate = withContext(Dispatchers.Main) {
                    if (!InternalUrls.isInternal(targetTab.url) && session != null && targetTab.canGoForward) {
                        session.goForward()
                        true
                    } else {
                        false
                    }
                }
                updateMcpActivityStatus(logId, McpActivityStatus.OK, if (didNavigate) "forward" else "at end")
                sendMcpText(transport, 
                    McpBridgeLogic.buildJsonRpcResult(
                        id,
                        JSONObject()
                            .put("ok", didNavigate)
                            .put("tabId", targetTab.id)
                            .put("url", targetTab.url)
                            .put("canGoForward", targetTab.canGoForward)
                    )
                )
            }
            "reload" -> {
                val didReload = withContext(Dispatchers.Main) {
                    if (!InternalUrls.isInternal(targetTab.url) && session != null) {
                        _uiState.update { s ->
                            s.copy(
                                tabs = s.tabs.map {
                                    if (it.id == targetTab.id) it.copy(blockedCount = 0, connectedDomains = emptySet()) else it
                                }
                            )
                        }
                        session.reload()
                        true
                    } else {
                        false
                    }
                }
                updateMcpActivityStatus(logId, McpActivityStatus.OK, if (didReload) "reloaded" else "internal page")
                sendMcpText(transport, 
                    McpBridgeLogic.buildJsonRpcResult(
                        id,
                        JSONObject()
                            .put("ok", didReload)
                            .put("tabId", targetTab.id)
                            .put("url", targetTab.url)
                    )
                )
            }
            "snapshot" -> {
                if (session == null) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "no web tab")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32004, "No active web tab."))
                    return
                }
                val snap = AgentGeckoBridge.takeSnapshot(session)
                if (snap == null) {
                    val portReady = GeckoEngine.hasBridgePort(session)
                    val summary = if (portReady) "bridge timeout" else "page bridge loading"
                    val errMsg = if (portReady) {
                        "Failed to capture DOM snapshot (bridge timeout)."
                    } else {
                        "Page bridge is still connecting; please retry snapshot shortly."
                    }
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, summary)
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32005, errMsg))
                    return
                }
                val res = JSONObject()
                    .put("snapshotId", snap.snapshotId)
                    .put("url", snap.url)
                    .put("title", redact(snap.title))
                    .put("captchaDetected", snap.captchaDetected)
                    .put("elementCount", snap.elements.size)
                    .put("compactDom", redact(snap.toCompactRefText(maxTextChars = 1200)))
                updateMcpActivityStatus(logId, McpActivityStatus.OK, "${snap.elements.size} fields")
                sendMcpText(transport, McpBridgeLogic.buildJsonRpcResult(id, res))
            }
            "read_page" -> {
                if (session == null) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "no web tab")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32004, "No active web tab."))
                    return
                }
                val page = AgentGeckoBridge.readPageClean(session)
                if (page == null) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "unreadable")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32005, "Page text unavailable."))
                    return
                }
                val safeText = redact(page.text.take(6000))
                val res = JSONObject()
                    .put("url", page.url)
                    .put("title", redact(page.title))
                    .put("chars", safeText.length)
                    .put("text", safeText)
                updateMcpActivityStatus(logId, McpActivityStatus.OK, "${safeText.length} chars")
                sendMcpText(transport, McpBridgeLogic.buildJsonRpcResult(id, res))
            }
            "extract_tables" -> {
                if (session == null) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "no web tab")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32004, "No active web tab."))
                    return
                }
                val table = AgentGeckoBridge.extractTables(session)
                if (table == null) {
                    updateMcpActivityStatus(logId, McpActivityStatus.OK, "no table")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcResult(id, JSONObject().put("found", false)))
                    return
                }
                val csv = redact(AgentWorkflowTools.toCsv(table))
                updateMcpActivityStatus(logId, McpActivityStatus.OK, "${table.totalRows} rows")
                sendMcpText(transport, 
                    McpBridgeLogic.buildJsonRpcResult(
                        id,
                        JSONObject()
                            .put("found", true)
                            .put("title", redact(table.title))
                            .put("rows", table.totalRows)
                            .put("csv", csv)
                    )
                )
            }
            "click", "click_element", "submit_form" -> {
                if (session == null) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "no web tab")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32004, "No active web tab."))
                    return
                }
                val snapId = args.optLong("snapshotId", 0L)
                val targetId = args.optInt("targetId", -1)
                val expected = args.optString("expectedLabel", args.optString("label", ""))
                val status = AgentGeckoBridge.clickElementGuarded(session, snapId, targetId, expected)
                val ok = status is DomActionStatus.Success
                updateMcpActivityStatus(logId, if (ok) McpActivityStatus.OK else McpActivityStatus.ERROR, if (ok) "clicked" else status.toString().take(24))
                sendMcpText(transport, McpBridgeLogic.buildJsonRpcResult(id, JSONObject().put("ok", ok).put("status", if (ok) "OK" else status.toString().take(60))))
            }
            "type", "type_text" -> {
                if (session == null) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "no web tab")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32004, "No active web tab."))
                    return
                }
                val rawText = args.optString("text", "")
                val resolution = AgentAutofillLogic.resolveVaultPlaceholders(rawText, targetTab.url, profile)
                if (resolution is AgentAutofillLogic.VaultResolution.Blocked) {
                    updateMcpActivityStatus(logId, McpActivityStatus.BLOCKED, "vault scope")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32006, resolution.reason))
                    return
                }
                val resolved = resolution as AgentAutofillLogic.VaultResolution.Resolved
                val status = AgentGeckoBridge.typeIntoElementGuarded(
                    session = session,
                    snapshotId = args.optLong("snapshotId", 0L),
                    targetId = args.optInt("targetId", -1),
                    text = resolved.valueToType,
                    expectedLabel = args.optString("expectedLabel", args.optString("label", ""))
                )
                val ok = status is DomActionStatus.Success
                val summary = if (resolved.keysUsed.isNotEmpty()) "vault ref" else if (ok) "typed" else "failed"
                updateMcpActivityStatus(logId, if (ok) McpActivityStatus.OK else McpActivityStatus.ERROR, summary)
                sendMcpText(transport, McpBridgeLogic.buildJsonRpcResult(id, JSONObject().put("ok", ok).put("masked", resolved.displayMasked)))
            }
            "select", "select_option" -> {
                if (session == null) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "no web tab")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32004, "No active web tab."))
                    return
                }
                val status = AgentGeckoBridge.selectOptionGuarded(
                    session = session,
                    snapshotId = args.optLong("snapshotId", 0L),
                    targetId = args.optInt("targetId", -1),
                    valueOrLabel = args.optString("value", args.optString("text", "")),
                    expectedLabel = args.optString("expectedLabel", args.optString("label", ""))
                )
                val ok = status is DomActionStatus.Success
                updateMcpActivityStatus(logId, if (ok) McpActivityStatus.OK else McpActivityStatus.ERROR, if (ok) "selected" else "failed")
                sendMcpText(transport, McpBridgeLogic.buildJsonRpcResult(id, JSONObject().put("ok", ok)))
            }
            "press_key" -> {
                if (session == null) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "no web tab")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32004, "No active web tab."))
                    return
                }
                val key = args.optString("key", "Enter")
                var status = AgentGeckoBridge.pressKey(session, key, allowApprovedSubmit = approvedByUser)
                if (status is DomActionStatus.ApprovalRequired && !approvedByUser) {
                    val submitLabel = status.label.ifBlank { "Submit" }
                    updateMcpActivityStatus(logId, McpActivityStatus.WAITING_APPROVAL, "confirm submit")
                    val approved = requestMcpUserApproval(
                        requestId = id?.toString() ?: logId,
                        toolName = toolName,
                        targetHost = host,
                        description = "Submit \"$submitLabel\" on $host?"
                    )
                    if (!approved) {
                        updateMcpActivityStatus(logId, McpActivityStatus.DENIED, "denied by user")
                        sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32003, "User denied submit action."))
                        return
                    }
                    status = AgentGeckoBridge.pressKey(session, key, allowApprovedSubmit = true)
                }
                val ok = status is DomActionStatus.Success
                updateMcpActivityStatus(logId, if (ok) McpActivityStatus.OK else McpActivityStatus.ERROR, if (ok) "key sent" else "blocked")
                sendMcpText(transport, McpBridgeLogic.buildJsonRpcResult(id, JSONObject().put("ok", ok)))
            }
            "scroll" -> {
                if (session == null) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "no web tab")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32004, "No active web tab."))
                    return
                }
                val ok = AgentGeckoBridge.scrollPage(session, args.optString("direction", "down"))
                updateMcpActivityStatus(logId, if (ok) McpActivityStatus.OK else McpActivityStatus.ERROR, "scrolled")
                sendMcpText(transport, McpBridgeLogic.buildJsonRpcResult(id, JSONObject().put("ok", ok)))
            }
            "capture_screenshot" -> {
                if (session == null) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "no web tab")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32004, "No active web tab."))
                    return
                }
                val scale = args.optDouble("scale", 0.5).let { if (it.isNaN()) 0.5f else it.toFloat().coerceIn(0.25f, 0.85f) }
                val jpegB64 = GeckoEngine.captureViewportJpegBase64(session, scale = scale, jpegQuality = 62)
                if (jpegB64.isNullOrBlank()) {
                    updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "capture failed")
                    sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32005, "Could not capture viewport screenshot."))
                    return
                }
                updateMcpActivityStatus(logId, McpActivityStatus.OK, "screenshot sent")
                sendMcpText(transport, 
                    McpBridgeLogic.buildJsonRpcResult(
                        id,
                        JSONObject()
                            .put("mimeType", "image/jpeg")
                            .put("url", targetTab.url)
                            .put("dataBase64", jpegB64)
                    )
                )
            }
            else -> {
                updateMcpActivityStatus(logId, McpActivityStatus.ERROR, "unknown tool")
                sendMcpText(transport, McpBridgeLogic.buildJsonRpcError(id, -32601, "Unsupported tool: $toolName"))
            }
        }
    }

    override fun onCleared() {
        mcpManualDisconnect = true
        mcpUserStoppedThisSession = true
        mcpWakeJob?.cancel()
        mcpWakeJob = null
        mcpReconnectJob?.cancel()
        mcpReconnectJob = null
        pendingMcpDecision?.complete(false)
        pendingMcpDecision = null
        McpKeepAliveService.actionListener = null
        McpKeepAliveService.stop(getApplication())
        val transportToClose = mcpTransport
        mcpTransport = null
        if (transportToClose != null) {
            Thread { runCatching { transportToClose.close("App closed") } }.apply {
                name = "pippip-mcp-close"
                isDaemon = true
                start()
            }
        }
        agentJob?.cancel()
        handoverWatchJob?.cancel()
        activeBgSessions.forEach { GeckoEngine.detachSession(it) }
        activeBgSessions.clear()
        _museWebSession.value?.let { GeckoEngine.detachSession(it) }
        _museWebSession.value = null
        sessions.values.forEach { GeckoEngine.detachSession(it) }
        sessions.clear()
        savedSessionStates.clear()
        super.onCleared()
    }
}
