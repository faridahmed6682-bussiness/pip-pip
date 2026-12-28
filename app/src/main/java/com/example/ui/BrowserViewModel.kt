package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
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
import com.example.engine.ContentBlocker
import com.example.engine.ExtensionInstaller
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.URLEncoder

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
    val initialized: Boolean = false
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
            val shield = extensions.firstOrNull { it.id == "cjpalhdlnbpafiamejdnhcphjbkeiagm" }
                ?: return false
            if (!shield.enabled) return false
            if (activeTab.isIncognito && !shield.allowInIncognito) return false
            return true
        }

    val isTitaniumExtensionActiveInCurrentTab: Boolean
        get() {
            val ext = extensions.firstOrNull { it.id == "titaniumextandroid0000000000001" }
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

    private val webViews = mutableMapOf<String, WebView>()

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

    fun registerWebView(tabId: String, webView: WebView) {
        webViews[tabId] = webView
    }

    fun unregisterWebView(tabId: String) {
        webViews.remove(tabId)
    }

    fun getWebView(tabId: String): WebView? = webViews[tabId]

    fun getActiveWebView(): WebView? = webViews[_uiState.value.activeTabId]

    fun resolveInputToUrl(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return InternalUrls.NEW_TAB
        if (InternalUrls.isInternal(trimmed)) return trimmed.lowercase()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        if (!trimmed.contains(" ") && trimmed.contains(".")) {
            val scheme = if (_uiState.value.settings.httpsOnly) "https://" else "http://"
            return scheme + trimmed
        }
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        return _uiState.value.settings.searchEngine.queryTemplate.replace("%s", encoded)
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
            webViews[tab.id]?.loadUrl(url)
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
        val closing = state.tabs.firstOrNull { it.id == tabId }
        webViews.remove(tabId)?.apply {
            stopLoading()
            destroy()
        }
        val remaining = state.tabs.filterNot { it.id == tabId }
        if (closing?.isIncognito == true && remaining.none { it.isIncognito }) {
            // Wipe ephemeral cookies/cache when last Incognito tab closes
            runCatching { CookieManager.getInstance().flush() }
        }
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
            webViews.remove(t.id)?.apply {
                stopLoading()
                destroy()
            }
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
        val wv = webViews[tab.id]
        if (!InternalUrls.isInternal(tab.url) && wv != null && wv.canGoBack()) {
            wv.goBack()
        } else if (tab.url != InternalUrls.NEW_TAB) {
            navigate(InternalUrls.NEW_TAB)
        }
    }

    fun goForward() {
        val tab = _uiState.value.activeTab
        val wv = webViews[tab.id]
        if (!InternalUrls.isInternal(tab.url) && wv != null && wv.canGoForward()) {
            wv.goForward()
        }
    }

    fun reloadOrStop() {
        val tab = _uiState.value.activeTab
        if (InternalUrls.isInternal(tab.url)) return
        val wv = webViews[tab.id] ?: return
        if (tab.isLoading) {
            wv.stopLoading()
            updateTabState(tab.id, isLoading = false, progress = 0)
        } else {
            _uiState.update { s ->
                s.copy(
                    tabs = s.tabs.map { if (it.id == tab.id) it.copy(blockedCount = 0, connectedDomains = emptySet()) else it }
                )
            }
            wv.reload()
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
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            webViews.values.forEach {
                it.clearCache(true)
                it.clearFormData()
                it.clearHistory()
            }
            context.cacheDir.deleteRecursively()
        }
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
        webViews[tab.id]?.let { wv ->
            wv.settings.userAgentString = if (next) {
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            } else {
                null
            }
            wv.settings.useWideViewPort = next
            wv.settings.loadWithOverviewMode = next
            wv.reload()
        }
    }

    fun setThemeMode(mode: ThemeMode) = updateSettings { it.copy(themeMode = mode) }

    fun setSearchEngine(engine: SearchEngine) = updateSettings { it.copy(searchEngine = engine) }

    fun setWebRtcPolicy(policy: WebRtcPolicy) {
        updateSettings { it.copy(webRtcPolicy = policy) }
        showMessage("WebRTC IP policy: ${policy.label}")
    }

    fun setFilteringMode(mode: FilteringMode) {
        updateSettings { it.copy(filteringMode = mode) }
    }

    fun toggleBlockerForHost(host: String) {
        if (host.isBlank()) return
        val disabled = _uiState.value.settings.disabledHosts
        val next = if (disabled.contains(host)) disabled - host else disabled + host
        updateSettings { it.copy(disabledHosts = next) }
        getActiveWebView()?.reload()
    }

    fun setEnhancedDarkMode(enabled: Boolean) {
        updateSettings { it.copy(enhancedDarkMode = enabled) }
        toggleFlagInternal("darken-websites-checkbox-in-themes-setting", enabled)
        val js = if (enabled) ContentBlocker.ENHANCED_DARK_MODE_JS else ContentBlocker.REMOVE_DARK_MODE_JS
        webViews.values.forEach { it.evaluateJavascript(js, null) }
    }

    fun setBottomToolbar(enabled: Boolean) {
        updateSettings { it.copy(bottomToolbar = enabled) }
        toggleFlagInternal("android-bottom-bar", enabled)
    }

    fun setExternalDownloadManager(enabled: Boolean) = updateSettings { it.copy(externalDownloadManager = enabled) }
    fun setBlockThirdPartyCookies(enabled: Boolean) {
        updateSettings { it.copy(blockThirdPartyCookies = enabled) }
        webViews.values.forEach {
            CookieManager.getInstance().setAcceptThirdPartyCookies(it, !enabled)
        }
    }
    fun setDoNotTrack(enabled: Boolean) = updateSettings { it.copy(doNotTrack = enabled) }
    fun setHttpsOnly(enabled: Boolean) = updateSettings { it.copy(httpsOnly = enabled) }
    fun setJavaScriptEnabled(enabled: Boolean) {
        updateSettings { it.copy(javaScriptEnabled = enabled) }
        webViews.values.forEach { it.settings.javaScriptEnabled = enabled }
    }
    fun setJavaScriptOptimizer(enabled: Boolean) = updateSettings { it.copy(javaScriptOptimizer = enabled) }
    fun setDeveloperMode(enabled: Boolean) = updateSettings { it.copy(developerMode = enabled) }
    fun setPinExtensionsButton(enabled: Boolean) = updateSettings { it.copy(pinExtensionsButton = enabled) }

    private fun updateSettings(transform: (BrowserSettings) -> BrowserSettings) {
        _uiState.update { state ->
            val updated = transform(state.settings)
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
        if (!show) getActiveWebView()?.clearMatches()
    }

    fun updateFindQuery(query: String) {
        _uiState.update { it.copy(findQuery = query) }
        val wv = getActiveWebView() ?: return
        if (query.isBlank()) {
            wv.clearMatches()
            _uiState.update { it.copy(findMatches = "") }
        } else {
            wv.findAllAsync(query)
        }
    }

    fun findNext(forward: Boolean) {
        getActiveWebView()?.findNext(forward)
    }

    fun updateFindMatches(activeOrdinal: Int, count: Int) {
        val label = if (count == 0) "0/0" else "${activeOrdinal + 1}/$count"
        _uiState.update { it.copy(findMatches = label) }
    }

    fun refreshDevToolsSnapshot() {
        val targetTab = _uiState.value.tabs.firstOrNull { !InternalUrls.isInternal(it.url) }
        val wv = targetTab?.let { webViews[it.id] }
        if (wv == null) {
            _uiState.update {
                it.copy(
                    inspectedDom = "<!-- Open a web page first, then reopen devtools://devtools to inspect its live DOM. -->",
                    inspectedStorage = "No active web page loaded."
                )
            }
            return
        }

        wv.evaluateJavascript("document.documentElement.outerHTML.slice(0, 6000)") { raw ->
            val unescaped = decodeJsString(raw)
            _uiState.update { it.copy(inspectedDom = unescaped.ifBlank { "<html><!-- Empty document --></html>" }) }
        }

        wv.evaluateJavascript(
            "(function(){try{var ls=[];for(var i=0;i<localStorage.length;i++){var k=localStorage.key(i);ls.push(k+' = '+localStorage.getItem(k));}return 'Cookies:\\n'+(document.cookie||'(none)')+'\\n\\nlocalStorage:\\n'+(ls.length?ls.join('\\n'):'(empty)');}catch(e){return 'Storage unavailable: '+e.message;}})()"
        ) { raw ->
            _uiState.update { it.copy(inspectedStorage = decodeJsString(raw)) }
        }
    }

    fun runConsoleJs(expression: String) {
        if (expression.isBlank()) return
        val targetTab = _uiState.value.tabs.firstOrNull { !InternalUrls.isInternal(it.url) }
        val wv = targetTab?.let { webViews[it.id] }
        recordConsoleMessage("CMD", "> $expression", "devtools", 0)
        if (wv == null) {
            recordConsoleMessage("WARN", "Open an HTTP/HTTPS tab to execute JavaScript.", "devtools", 0)
            return
        }
        wv.evaluateJavascript(expression) { result ->
            recordConsoleMessage("LOG", decodeJsString(result).ifEmpty { "undefined" }, "devtools", 0)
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

    override fun onCleared() {
        webViews.values.forEach { it.destroy() }
        webViews.clear()
        super.onCleared()
    }
}
