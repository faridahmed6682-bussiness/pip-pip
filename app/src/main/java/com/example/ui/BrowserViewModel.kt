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
import com.example.data.ConsoleLogEntry
import com.example.data.DefaultData
import com.example.data.FilteringMode
import com.example.data.HistoryItem
import com.example.data.InternalUrls
import com.example.data.NetworkLogEntry
import com.example.data.SearchEngine
import com.example.data.ThemeMode
import com.example.data.WebRtcPolicy
import com.example.agent.AgentBackendClient
import com.example.agent.AgentGeckoBridge
import com.example.agent.AgentLoopGuard
import com.example.agent.AgentSafetyGuard
import com.example.agent.AgentStepAction
import com.example.agent.DomActionStatus
import com.example.agent.PageDomSnapshot
import com.example.engine.ContentBlocker
import com.example.engine.ExtensionInstaller
import com.example.engine.GeckoEngine
import com.example.ui.components.AgentChatMessage
import com.example.ui.components.PendingAgentApproval
import org.json.JSONObject
import org.mozilla.geckoview.GeckoSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BrowserUiState(
    val tabs: List<BrowserTab> = listOf(BrowserTab()),
    val activeTabId: String = "",
    val settings: BrowserSettings = BrowserSettings(),
    val bookmarks: List<BookmarkItem> = DefaultData.defaultBookmarks,
    val history: List<HistoryItem> = emptyList(),
    val extensions: List<BrowserExtension> = DefaultData.defaultExtensions,
    val flags: List<BrowserFlag> = DefaultData.defaultFlags,
    val consoleLogs: List<ConsoleLogEntry> = emptyList(),
    val networkLogs: List<NetworkLogEntry> = emptyList(),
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
    val agentPendingApproval: PendingAgentApproval? = null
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

    init {
        viewModelScope.launch {
            val settings = store.loadSettings()
            val bookmarks = store.loadBookmarks()
            val history = store.loadHistory()
            val extensions = store.loadExtensions()
            val flags = store.loadFlags()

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
                    initialized = true
                )
            }
        }
    }

    fun registerSession(tabId: String, session: GeckoSession) {
        sessions[tabId] = session
    }

    fun replaceSession(tabId: String, fresh: GeckoSession) {
        sessions.remove(tabId)?.let { GeckoEngine.detachSession(it) }
        sessions[tabId] = fresh
    }

    fun openPopupSession(isIncognito: Boolean): GeckoSession {
        val state = _uiState.value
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
        sessions[newTab.id] = session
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
        val isInternal = InternalUrls.isInternal(url)
        val title = when (url) {
            InternalUrls.NEW_TAB -> if (tab.isIncognito) "New Incognito tab" else "New tab"
            InternalUrls.EXTENSIONS -> "Extensions"
            InternalUrls.CHROME_URLS -> "Chrome URLs"
            InternalUrls.FLAGS -> "Experiments"
            InternalUrls.SETTINGS -> "Settings"
            InternalUrls.BOOKMARKS -> "Bookmarks"
            InternalUrls.HISTORY -> "History"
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
            sessions[tab.id]?.loadUri(url)
            if (url == InternalUrls.DEVTOOLS) refreshDevToolsSnapshot()
        } else if (url == InternalUrls.DEVTOOLS) {
            refreshDevToolsSnapshot()
        }
    }

    fun openNewTab(url: String = InternalUrls.NEW_TAB, isIncognito: Boolean = false) {
        val newTab = BrowserTab(
            url = url,
            title = if (isIncognito) "New Incognito tab" else "New tab",
            isIncognito = isIncognito
        )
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
    }

    fun selectTab(tabId: String) {
        _uiState.update { state ->
            val target = state.tabs.firstOrNull { it.id == tabId } ?: return@update state
            state.copy(
                activeTabId = tabId,
                showTabSwitcher = false,
                showShieldPopup = false,
                showMenu = false,
                isIncognitoSwitcherFilter = target.isIncognito,
                selectedExtensionId = null
            )
        }
    }

    fun closeTab(tabId: String) {
        val state = _uiState.value
        sessions.remove(tabId)?.let { GeckoEngine.detachSession(it) }
        val remaining = state.tabs.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val replacement = BrowserTab(isIncognito = false)
            _uiState.update {
                it.copy(
                    tabs = listOf(replacement),
                    activeTabId = replacement.id,
                    isIncognitoSwitcherFilter = false
                )
            }
        } else {
            val newActive = if (state.activeTabId == tabId) remaining.last().id else state.activeTabId
            _uiState.update {
                it.copy(tabs = remaining, activeTabId = newActive)
            }
        }
    }

    fun closeAllTabs(incognitoOnly: Boolean) {
        val state = _uiState.value
        val toClose = state.tabs.filter { it.isIncognito == incognitoOnly }
        toClose.forEach { t ->
            sessions.remove(t.id)?.let { GeckoEngine.detachSession(it) }
        }
        val remaining = state.tabs.filterNot { it.isIncognito == incognitoOnly }
        if (remaining.isEmpty()) {
            val replacement = BrowserTab()
            _uiState.update {
                it.copy(tabs = listOf(replacement), activeTabId = replacement.id, isIncognitoSwitcherFilter = false)
            }
        } else {
            val nextId = if (remaining.any { it.id == state.activeTabId }) state.activeTabId else remaining.last().id
            _uiState.update { it.copy(tabs = remaining, activeTabId = nextId) }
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
            val updated = state.tabs.map { t ->
                if (t.id == tabId) {
                    t.copy(
                        url = url ?: t.url,
                        title = title ?: t.title,
                        isLoading = isLoading ?: t.isLoading,
                        progress = progress ?: t.progress,
                        canGoBack = canGoBack ?: t.canGoBack,
                        canGoForward = canGoForward ?: t.canGoForward
                    )
                } else t
            }
            val latestWebUrl = if (url != null && !InternalUrls.isInternal(url)) url else state.lastWebUrl
            state.copy(tabs = updated, lastWebUrl = latestWebUrl)
        }
    }

    fun recordPageVisit(tabId: String, title: String, url: String) {
        if (InternalUrls.isInternal(url)) return
        val tab = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        if (tab.isIncognito) return
        val cleanTitle = title.ifBlank { ContentBlocker.extractHost(url).ifBlank { url } }
        val newEntry = HistoryItem(title = cleanTitle, url = url)
        _uiState.update { state ->
            val deduped = state.history.filterNot { it.url == url && System.currentTimeMillis() - it.visitedAt < 60_000 }
            val updated = listOf(newEntry) + deduped
            viewModelScope.launch { store.saveHistory(updated) }
            state.copy(history = updated.take(250))
        }
    }

    fun recordNetworkRequest(tabId: String, requestUrl: String, blocked: Boolean) {
        val host = ContentBlocker.extractHost(requestUrl)
        if (host.isEmpty()) return
        _uiState.update { state ->
            val updatedTabs = state.tabs.map { t ->
                if (t.id == tabId) {
                    t.copy(
                        blockedCount = if (blocked) t.blockedCount + 1 else t.blockedCount,
                        connectedDomains = if (!blocked && t.connectedDomains.size < 60) t.connectedDomains + host else t.connectedDomains
                    )
                } else t
            }
            val newSettings = if (blocked) {
                state.settings.copy(totalBlockedSinceInstall = state.settings.totalBlockedSinceInstall + 1)
            } else state.settings

            if (blocked && newSettings.totalBlockedSinceInstall % 5L == 0L) {
                viewModelScope.launch { store.saveSettings(newSettings) }
            }

            val entry = NetworkLogEntry(url = requestUrl, host = host, blocked = blocked)
            state.copy(
                tabs = updatedTabs,
                settings = newSettings,
                networkLogs = (listOf(entry) + state.networkLogs).take(120)
            )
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
        _uiState.update { state ->
            val updated = if (exists) {
                state.bookmarks.filterNot { it.url.equals(tab.url, ignoreCase = true) }
            } else {
                listOf(BookmarkItem(title = tab.title.ifBlank { tab.url }, url = tab.url)) + state.bookmarks
            }
            viewModelScope.launch { store.saveBookmarks(updated) }
            state.copy(
                bookmarks = updated,
                snackbarMessage = if (exists) "Removed bookmark" else "Bookmarked ${tab.title}"
            )
        }
    }

    fun deleteBookmark(id: String) {
        _uiState.update { state ->
            val updated = state.bookmarks.filterNot { it.id == id }
            viewModelScope.launch { store.saveBookmarks(updated) }
            state.copy(bookmarks = updated)
        }
    }

    fun clearHistory() {
        viewModelScope.launch { store.saveHistory(emptyList()) }
        _uiState.update { it.copy(history = emptyList(), snackbarMessage = "Browsing history cleared") }
    }

    fun deleteHistoryItem(id: String) {
        _uiState.update { state ->
            val updated = state.history.filterNot { it.id == id }
            viewModelScope.launch { store.saveHistory(updated) }
            state.copy(history = updated)
        }
    }

    fun clearAllBrowsingData(context: Context) {
        viewModelScope.launch {
            store.saveHistory(emptyList())
        }
        GeckoEngine.clearAllBrowsingData()
        runCatching { context.cacheDir.deleteRecursively() }
        _uiState.update {
            it.copy(
                history = emptyList(),
                networkLogs = emptyList(),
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
        showMessage("WebRTC / tracking policy: ${policy.label}")
    }

    fun setFilteringMode(mode: FilteringMode) {
        updateSettings { it.copy(filteringMode = mode) }
    }

    fun toggleBlockerForHost(host: String) {
        if (host.isBlank()) return
        val disabled = _uiState.value.settings.disabledHosts
        val next = if (disabled.contains(host)) disabled - host else disabled + host
        updateSettings { it.copy(disabledHosts = next) }
        getActiveSession()?.reload()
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

    private fun updateSettings(transform: (BrowserSettings) -> BrowserSettings) {
        _uiState.update { state ->
            val updated = transform(state.settings)
            GeckoEngine.applyRuntimeSettings(updated)
            viewModelScope.launch { store.saveSettings(updated) }
            state.copy(settings = updated)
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
        _uiState.update { state ->
            val updated = state.flags.map { if (it.id == flagId) it.copy(enabled = enabled) else it }
            viewModelScope.launch { store.saveFlags(updated) }
            state.copy(flags = updated)
        }
    }

    fun resetAllFlags() {
        val reset = DefaultData.defaultFlags
        viewModelScope.launch { store.saveFlags(reset) }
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
        _uiState.update { state ->
            val updated = transform(state.extensions)
            viewModelScope.launch { store.saveExtensions(updated) }
            state.copy(extensions = updated)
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
    private var pendingApprovalAction: AgentStepAction? = null
    private var pendingApprovalSnapshot: PageDomSnapshot? = null
    private var activeAgentGoal: String = ""
    private var activeAgentHistory = mutableListOf<String>()
    private val loopGuard = AgentLoopGuard()

    private sealed interface AgentActionResult {
        data object PausedOrBlocked : AgentActionResult
        data class Executed(val verification: AgentSafetyGuard.ActionVerification) : AgentActionResult
    }

    fun toggleAgentPanel() {
        _uiState.update { it.copy(showAgentPanel = !it.showAgentPanel, showMenu = false) }
    }

    fun setShowAgentPanel(show: Boolean) {
        _uiState.update { it.copy(showAgentPanel = show) }
    }

    private fun appendAgentMessage(role: String, text: String, badge: String = "") {
        _uiState.update { s ->
            s.copy(agentMessages = (s.agentMessages + AgentChatMessage(role = role, text = text, badge = badge)).takeLast(80))
        }
    }

    fun stopAgent() {
        agentJob?.cancel()
        agentJob = null
        pendingApprovalAction = null
        pendingApprovalSnapshot = null
        loopGuard.reset()
        _uiState.update {
            it.copy(
                agentRunning = false,
                agentCaptchaHandover = false,
                agentPendingApproval = null
            )
        }
        appendAgentMessage("system", "Agent stopped.", badge = "STOPPED")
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

        agentJob?.cancel()
        activeAgentGoal = normalizedGoal
        activeAgentHistory.clear()
        loopGuard.reset()
        pendingApprovalAction = null
        pendingApprovalSnapshot = null
        appendAgentMessage("user", normalizedGoal)
        _uiState.update {
            it.copy(
                agentRunning = true,
                agentStep = 0,
                agentCaptchaHandover = false,
                agentPendingApproval = null
            )
        }
        launchAgentLoop(startStep = 1)
    }

    fun resumeAgentAfterCaptcha() {
        _uiState.update { it.copy(agentCaptchaHandover = false, agentRunning = true) }
        appendAgentMessage("system", "Resuming after verification…")
        val next = (_uiState.value.agentStep + 1).coerceAtMost(AgentSafetyGuard.MAX_AGENT_STEPS)
        launchAgentLoop(startStep = next)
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

                    val tab = _uiState.value.activeTab
                    val session = getActiveSession()
                    val snapshot = if (session != null && !InternalUrls.isInternal(tab.url)) {
                        AgentGeckoBridge.takeSnapshot(session)
                    } else {
                        PageDomSnapshot(tab.url, tab.title, false, emptyList(), "")
                    } ?: PageDomSnapshot(tab.url, tab.title, false, emptyList(), "")

                    if (snapshot.captchaDetected) {
                        _uiState.update { it.copy(agentRunning = false, agentCaptchaHandover = true) }
                        appendAgentMessage(
                            "safety",
                            "CAPTCHA detected. Handed over to you — solve it on the page, then tap Resume.",
                            badge = "CAPTCHA"
                        )
                        return@launch
                    }

                    val decision = AgentBackendClient.requestNextAction(
                        goal = activeAgentGoal,
                        stepNumber = step,
                        snapshot = snapshot,
                        historySummaries = activeAgentHistory
                    ).getOrElse { err ->
                        _uiState.update { it.copy(agentRunning = false) }
                        appendAgentMessage("system", err.message ?: "Agent backend error.", badge = "SERVER PROXY")
                        return@launch
                    }

                    val providerBadge = decision.providerUsed.uppercase().ifEmpty { "AGENT" }
                    if (decision.thought.isNotBlank()) {
                        appendAgentMessage("agent", decision.thought, badge = "$providerBadge • $step/${AgentSafetyGuard.MAX_AGENT_STEPS}")
                    }

                    when (decision.action) {
                        "done" -> {
                            _uiState.update { it.copy(agentRunning = false) }
                            return@launch
                        }
                        "handoff" -> {
                            _uiState.update { it.copy(agentRunning = false, agentCaptchaHandover = true) }
                            return@launch
                        }
                        else -> {
                            when (val result = executeAgentAction(decision, snapshot, bypassApproval = false)) {
                                is AgentActionResult.PausedOrBlocked -> {
                                    // Paused on approval card or blocked safely
                                    return@launch
                                }
                                is AgentActionResult.Executed -> {
                                    val verification = result.verification
                                    appendAgentMessage(
                                        role = if (verification.changed) "system" else "safety",
                                        text = verification.summary,
                                        badge = if (verification.changed) "VERIFIED" else "NO CHANGE"
                                    )
                                    val statusTag = if (verification.changed) "OK" else "NO_CHANGE"
                                    activeAgentHistory.add(
                                        "${decision.action}(${decision.targetId},${decision.direction},${decision.url.take(40)}) -> $statusTag: ${verification.summary}"
                                    )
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
                                            _uiState.update { it.copy(agentRunning = false) }
                                            appendAgentMessage("safety", verdict.message, badge = "LOOP GUARD")
                                            return@launch
                                        }
                                        is AgentLoopGuard.Verdict.Warn -> {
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
                _uiState.update { it.copy(agentRunning = false) }
                appendAgentMessage("system", "Stopped after reaching the 25-step limit.", badge = "MAX STEPS")
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    private suspend fun executeAgentAction(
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
            "navigate" -> {
                if (!AgentSafetyGuard.isSafeNavigationUrl(decision.url)) {
                    appendAgentMessage("safety", "Blocked unsafe URL scheme: ${decision.url}", badge = "BLOCKED")
                    AgentActionResult.PausedOrBlocked
                } else {
                    navigate(decision.url)
                    delay(300L)
                    val activeSession = getActiveSession()
                    val afterFp = activeSession?.let { AgentGeckoBridge.waitForDomStable(it, maxWaitMs = 4500L, quietMs = 600L) }
                    val verification = AgentSafetyGuard.verifyActionOutcome(
                        action = "navigate",
                        before = beforeFp,
                        after = afterFp
                    )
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
                        val afterFp = AgentGeckoBridge.waitForDomStable(session, maxWaitMs = 2500L, quietMs = 450L)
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
            "click" -> {
                if (session == null) {
                    AgentActionResult.PausedOrBlocked
                } else {
                    val expectedLabel = decision.expectedLabel.ifBlank { targetEl?.label.orEmpty() }
                    when (
                        val status = AgentGeckoBridge.clickElementGuarded(
                            session = session,
                            snapshotId = snapshot?.snapshotId ?: 0L,
                            targetId = decision.targetId,
                            expectedLabel = expectedLabel
                        )
                    ) {
                        is DomActionStatus.Success -> {
                            val afterFp = AgentGeckoBridge.waitForDomStable(session, maxWaitMs = 4000L, quietMs = 550L)
                            AgentActionResult.Executed(
                                AgentSafetyGuard.verifyActionOutcome(
                                    action = "click",
                                    before = beforeFp,
                                    after = afterFp
                                )
                            )
                        }
                        else -> handleDomGuardFailure(action = "click", targetId = decision.targetId, status = status)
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
                    val expectedLabel = decision.expectedLabel.ifBlank { targetEl?.label.orEmpty() }
                    val beforeLen = AgentGeckoBridge.getInputLength(session, decision.targetId)
                    when (
                        val status = AgentGeckoBridge.typeIntoElementGuarded(
                            session = session,
                            snapshotId = snapshot?.snapshotId ?: 0L,
                            targetId = decision.targetId,
                            text = decision.text,
                            expectedLabel = expectedLabel
                        )
                    ) {
                        is DomActionStatus.Success -> {
                            val afterFp = AgentGeckoBridge.waitForDomStable(session, maxWaitMs = 2200L, quietMs = 450L)
                            val afterLen = AgentGeckoBridge.getInputLength(session, decision.targetId)
                            AgentActionResult.Executed(
                                AgentSafetyGuard.verifyActionOutcome(
                                    action = "type",
                                    before = beforeFp,
                                    after = afterFp,
                                    beforeInputLen = beforeLen,
                                    afterInputLen = afterLen
                                )
                            )
                        }
                        else -> handleDomGuardFailure(action = "type", targetId = decision.targetId, status = status)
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
                    when (
                        val status = AgentGeckoBridge.selectOptionGuarded(
                            session = session,
                            snapshotId = snapshot?.snapshotId ?: 0L,
                            targetId = decision.targetId,
                            valueOrLabel = decision.text,
                            expectedLabel = expectedLabel
                        )
                    ) {
                        is DomActionStatus.Success -> {
                            val afterFp = AgentGeckoBridge.waitForDomStable(session, maxWaitMs = 2200L, quietMs = 450L)
                            AgentActionResult.Executed(
                                AgentSafetyGuard.verifyActionOutcome(
                                    action = "select",
                                    before = beforeFp,
                                    after = afterFp
                                )
                            )
                        }
                        else -> handleDomGuardFailure(action = "select", targetId = decision.targetId, status = status)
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
                    )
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
                    )
                )
            }
            is DomActionStatus.Success -> AgentActionResult.Executed(
                AgentSafetyGuard.ActionVerification(changed = true, summary = "Completed $action.")
            )
        }
    }

    override fun onCleared() {
        agentJob?.cancel()
        sessions.values.forEach { GeckoEngine.detachSession(it) }
        sessions.clear()
        super.onCleared()
    }
}
