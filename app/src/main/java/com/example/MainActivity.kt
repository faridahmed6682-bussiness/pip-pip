package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.InternalUrls
import com.example.ui.BrowserUiState
import com.example.ui.BrowserViewModel
import android.app.Activity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.ui.components.AgentPanelOverlay
import com.example.ui.components.BrowserToolbar
import com.example.ui.components.FindInPageBar
import com.example.ui.components.GeckoBrowserHost
import com.example.ui.components.ShieldPopupDialog
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.ChromeUrlsScreen
import com.example.ui.screens.DevToolsScreen
import com.example.ui.screens.ExtensionsScreen
import com.example.ui.screens.FlagsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.NewTabScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TabSwitcherScreen
import com.example.ui.screens.TaskManagerScreen
import com.example.ui.theme.MunsiBrowserTheme

class MainActivity : ComponentActivity() {

    private val viewModel: BrowserViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            MunsiBrowserTheme(
                themeMode = state.settings.themeMode,
                isIncognito = state.activeTab.isIncognito
            ) {
                MunsiBrowserApp(
                    state = state,
                    viewModel = viewModel
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val data = intent.dataString
            if (!data.isNullOrBlank() && (data.startsWith("http://") || data.startsWith("https://"))) {
                viewModel.navigate(data)
            }
        }
    }
}

@Composable
private fun MunsiBrowserApp(
    state: BrowserUiState,
    viewModel: BrowserViewModel
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val activeTab = state.activeTab
    var isFullScreenVideo by remember { mutableStateOf(false) }

    LaunchedEffect(isFullScreenVideo) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (isFullScreenVideo) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeMessage()
        }
    }

    BackHandler(
        enabled = state.showAgentPanel ||
            state.showTabSwitcher ||
            state.showShieldPopup ||
            state.showMenu ||
            state.showFindBar ||
            state.selectedExtensionId != null ||
            activeTab.canGoBack ||
            activeTab.url != InternalUrls.NEW_TAB
    ) {
        when {
            state.showShieldPopup -> viewModel.setShowShieldPopup(false)
            state.showMenu -> viewModel.setShowMenu(false)
            state.showFindBar -> viewModel.setShowFindBar(false)
            state.showAgentPanel -> viewModel.setShowAgentPanel(false)
            state.showTabSwitcher -> viewModel.setShowTabSwitcher(false)
            state.selectedExtensionId != null -> viewModel.selectExtensionDetails(null)
            else -> viewModel.goBack()
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentWindowInsets = if (isFullScreenVideo) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val showWideControls = maxWidth >= 600.dp

            if (state.showTabSwitcher) {
                TabSwitcherScreen(
                    tabs = state.tabs,
                    activeTabId = state.activeTabId,
                    showingIncognito = state.isIncognitoSwitcherFilter,
                    onSetFilter = viewModel::setSwitcherIncognitoFilter,
                    onSelectTab = viewModel::selectTab,
                    onCloseTab = viewModel::closeTab,
                    onCloseAll = viewModel::closeAllTabs,
                    onNewTab = { incognito -> viewModel.openNewTab(isIncognito = incognito) },
                    onDismiss = { viewModel.setShowTabSwitcher(false) }
                )
            } else {
                val toolbarContent: @Composable () -> Unit = {
                    BrowserToolbar(
                        tabs = state.tabs,
                        tab = activeTab,
                        isBookmarked = state.isCurrentBookmarked,
                        blockerActive = state.isBlockerActiveInCurrentTab,
                        agentRunning = state.agentRunning,
                        showMenu = state.showMenu,
                        showWideControls = showWideControls,
                        onSelectTab = viewModel::selectTab,
                        onCloseTab = viewModel::closeTab,
                        onHome = { viewModel.navigate(InternalUrls.NEW_TAB) },
                        onBack = viewModel::goBack,
                        onForward = viewModel::goForward,
                        onReloadOrStop = viewModel::reloadOrStop,
                        onSubmitUrl = viewModel::navigate,
                        onToggleBookmark = viewModel::toggleBookmarkCurrentPage,
                        onOpenShieldPopup = { viewModel.setShowShieldPopup(true) },
                        onToggleAgentPanel = viewModel::toggleAgentPanel,
                        onOpenExtensions = { viewModel.navigate(InternalUrls.EXTENSIONS) },
                        onOpenTabSwitcher = { viewModel.setShowTabSwitcher(true) },
                        onSetMenuExpanded = viewModel::setShowMenu,
                        onNewTab = { viewModel.openNewTab(isIncognito = false) },
                        onNewIncognitoTab = { viewModel.openNewTab(isIncognito = true) },
                        onOpenBookmarks = { viewModel.navigate(InternalUrls.BOOKMARKS) },
                        onOpenHistory = { viewModel.navigate(InternalUrls.HISTORY) },
                        onOpenFlags = { viewModel.navigate(InternalUrls.FLAGS) },
                        onOpenTaskManager = { viewModel.navigate(InternalUrls.TASK_MANAGER) },
                        onOpenDevTools = { viewModel.navigate(InternalUrls.DEVTOOLS) },
                        onOpenSettings = { viewModel.navigate(InternalUrls.SETTINGS) },
                        onToggleDesktopSite = viewModel::toggleDesktopSite,
                        onOpenFindInPage = { viewModel.setShowFindBar(true) },
                        onSharePage = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, activeTab.title)
                                putExtra(Intent.EXTRA_TEXT, activeTab.url)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(shareIntent, "Share page"))
                            }
                        },
                        onOpenInChromeTab = {
                            val url = activeTab.url
                            if (!InternalUrls.isInternal(url) &&
                                (url.startsWith("https://") || url.startsWith("http://"))
                            ) {
                                val customTabIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
                                    val extras = android.os.Bundle().apply {
                                        putBinder("android.support.customtabs.extra.SESSION", null)
                                    }
                                    putExtras(extras)
                                    putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", android.graphics.Color.parseColor("#202227"))
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching {
                                    context.startActivity(customTabIntent)
                                }.onFailure {
                                    viewModel.showMessage("No browser available to open this page externally.")
                                }
                            }
                        }
                    )
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    if (!state.settings.bottomToolbar && !isFullScreenVideo) {
                        toolbarContent()
                    }

                    FindInPageBar(
                        visible = state.showFindBar,
                        query = state.findQuery,
                        matchLabel = state.findMatches,
                        onQueryChange = viewModel::updateFindQuery,
                        onPrev = { viewModel.findNext(false) },
                        onNext = { viewModel.findNext(true) },
                        onClose = { viewModel.setShowFindBar(false) }
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        when (activeTab.url) {
                            InternalUrls.NEW_TAB -> NewTabScreen(
                                isIncognito = activeTab.isIncognito,
                                searchEngine = state.settings.searchEngine,
                                filteringMode = state.settings.filteringMode,
                                totalBlocked = state.settings.totalBlockedSinceInstall,
                                activeExtensionsCount = state.extensions.count {
                                    it.enabled && (!activeTab.isIncognito || it.allowInIncognito)
                                },
                                bookmarks = state.bookmarks,
                                onNavigate = viewModel::navigate
                            )

                            InternalUrls.EXTENSIONS -> ExtensionsScreen(
                                extensions = state.extensions,
                                settings = state.settings,
                                selectedExtensionId = state.selectedExtensionId,
                                onSelectExtension = viewModel::selectExtensionDetails,
                                onToggleDeveloperMode = viewModel::setDeveloperMode,
                                onToggleEnabled = viewModel::toggleExtensionEnabled,
                                onToggleAllowInIncognito = viewModel::toggleExtensionIncognito,
                                onTogglePin = viewModel::toggleExtensionPinned,
                                onRemove = viewModel::removeExtension,
                                onInstallFromUri = { uri -> viewModel.installExtensionFromUri(context, uri) },
                                onSetEnhancedDarkMode = viewModel::setEnhancedDarkMode,
                                onSetExternalDownloadManager = viewModel::setExternalDownloadManager,
                                onNavigate = viewModel::navigate,
                                onShowMessage = viewModel::showMessage
                            )

                            InternalUrls.TASK_MANAGER -> TaskManagerScreen(
                                tabs = state.tabs,
                                extensions = state.extensions,
                                onEndProcess = viewModel::endTask
                            )

                            InternalUrls.DEVTOOLS -> DevToolsScreen(
                                inspectedDom = state.inspectedDom,
                                inspectedStorage = state.inspectedStorage,
                                consoleLogs = state.consoleLogs,
                                networkLogs = state.networkLogs,
                                onRefreshSnapshot = viewModel::refreshDevToolsSnapshot,
                                onRunJs = viewModel::runConsoleJs
                            )

                            InternalUrls.FLAGS -> FlagsScreen(
                                flags = state.flags,
                                onToggleFlag = viewModel::toggleFlag,
                                onResetAll = viewModel::resetAllFlags
                            )

                            InternalUrls.CHROME_URLS -> ChromeUrlsScreen(
                                onNavigate = viewModel::navigate
                            )

                            InternalUrls.BOOKMARKS -> BookmarksScreen(
                                bookmarks = state.bookmarks,
                                onOpenUrl = viewModel::navigate,
                                onDelete = viewModel::deleteBookmark
                            )

                            InternalUrls.HISTORY -> HistoryScreen(
                                history = state.history,
                                onOpenUrl = viewModel::navigate,
                                onDelete = viewModel::deleteHistoryItem,
                                onClearAll = viewModel::clearHistory
                            )

                            InternalUrls.SETTINGS -> SettingsScreen(
                                settings = state.settings,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetSearchEngine = viewModel::setSearchEngine,
                                onSetWebRtcPolicy = viewModel::setWebRtcPolicy,
                                onSetEnhancedDarkMode = viewModel::setEnhancedDarkMode,
                                onSetBottomToolbar = viewModel::setBottomToolbar,
                                onSetExternalDownloadManager = viewModel::setExternalDownloadManager,
                                onSetBlockThirdPartyCookies = viewModel::setBlockThirdPartyCookies,
                                onSetDoNotTrack = viewModel::setDoNotTrack,
                                onSetHttpsOnly = viewModel::setHttpsOnly,
                                onSetJavaScriptEnabled = viewModel::setJavaScriptEnabled,
                                onSetJavaScriptOptimizer = viewModel::setJavaScriptOptimizer,
                                onSetPinExtensionsButton = viewModel::setPinExtensionsButton,
                                onClearAllBrowsingData = { viewModel.clearAllBrowsingData(context) },
                                onNavigate = viewModel::navigate
                            )

                            else -> androidx.compose.runtime.key(activeTab.id) {
                                GeckoBrowserHost(
                                    tab = activeTab,
                                    settings = state.settings,
                                    existingSession = viewModel.getSession(activeTab.id),
                                    onRegisterSession = viewModel::registerSession,
                                    onReplaceSession = viewModel::replaceSession,
                                    onOpenPopupSession = viewModel::openPopupSession,
                                    onCloseSessionTab = viewModel::closeTab,
                                    onTabUpdated = viewModel::updateTabState,
                                    onPageVisited = viewModel::recordPageVisit,
                                    onNetworkRequest = viewModel::recordNetworkRequest,
                                    onFullScreenChanged = { fs -> isFullScreenVideo = fs },
                                    onNotice = viewModel::showMessage
                                )
                            }
                        }
                    }

                    if (state.settings.bottomToolbar && !isFullScreenVideo) {
                        toolbarContent()
                    }
                }
            }

            if (state.showAgentPanel && !state.showTabSwitcher) {
                AgentPanelOverlay(
                    messages = state.agentMessages,
                    isRunning = state.agentRunning,
                    currentStep = state.agentStep,
                    captchaHandover = state.agentCaptchaHandover,
                    pendingApproval = state.agentPendingApproval,
                    onRunGoal = viewModel::runAgentGoal,
                    onStop = viewModel::stopAgent,
                    onResumeAfterCaptcha = viewModel::resumeAgentAfterCaptcha,
                    onApprovePending = viewModel::approvePendingAgentAction,
                    onDenyPending = viewModel::denyPendingAgentAction,
                    onQuickSnapshot = viewModel::quickAgentSnapshot,
                    onQuickScroll = viewModel::quickAgentScroll,
                    onClose = { viewModel.setShowAgentPanel(false) },
                    modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
                )
            }

            if (state.showShieldPopup) {
                ShieldPopupDialog(
                    tab = activeTab,
                    blockerEnabled = state.isBlockerActiveInCurrentTab,
                    filteringMode = state.settings.filteringMode,
                    disabledHosts = state.settings.disabledHosts,
                    totalBlockedSinceInstall = state.settings.totalBlockedSinceInstall,
                    onToggleHost = viewModel::toggleBlockerForHost,
                    onChangeFilteringMode = viewModel::setFilteringMode,
                    onOpenDashboard = {
                        viewModel.setShowShieldPopup(false)
                        viewModel.navigate(InternalUrls.EXTENSIONS)
                    },
                    onOpenSettings = {
                        viewModel.setShowShieldPopup(false)
                        viewModel.navigate(InternalUrls.SETTINGS)
                    },
                    onDismiss = { viewModel.setShowShieldPopup(false) }
                )
            }
        }
    }
}
