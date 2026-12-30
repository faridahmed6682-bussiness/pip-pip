package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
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
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import org.mozilla.geckoview.GeckoView
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.os.Build
import androidx.compose.ui.draw.blur
import com.example.data.ThemeMode
import com.example.ui.components.AgentPanelOverlay
import com.example.ui.components.BrowserToolbar
import com.example.ui.components.FindInPageBar
import com.example.ui.components.FloatingAgentPill
import com.example.ui.components.FloatingBrowserPipCard
import com.example.ui.components.GeckoBrowserHost
import com.example.ui.components.MascotMood
import com.example.ui.components.McpLiveOverlay
import com.example.ui.components.OverflowMenuOverlay
import com.example.ui.components.PipPipMascot
import com.example.ui.components.ReaderModeSheet
import com.example.ui.components.ShieldPopupDialog
import com.example.ui.components.SystemPipStatusOverlay
import com.example.ui.components.SystemPipSupport
import com.example.ui.screens.AiProvidersScreen
import com.example.ui.screens.AutofillProfileScreen
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.ChromeUrlsScreen
import com.example.ui.screens.DevToolsScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.ExtensionsScreen
import com.example.ui.screens.FlagsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.McpBridgeControlScreen
import com.example.ui.screens.NewTabScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TabSwitcherScreen
import com.example.ui.screens.TaskManagerScreen
import com.example.ui.theme.MunsiBrowserTheme
import kotlinx.coroutines.delay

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

    override fun onStart() {
        super.onStart()
        viewModel.onAppBackgroundChanged(inBackground = false)
    }

    override fun onStop() {
        viewModel.onAppBackgroundChanged(inBackground = true)
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        viewModel.onTrimMemory(level)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            val current = viewModel.uiState.value
            if (current.mcpBridge.status == com.example.mcp.McpConnectionStatus.ONLINE) {
                SystemPipSupport.tryEnterPip(
                    activity = this,
                    mcpState = current.mcpBridge,
                    activeTab = current.activeTab,
                    autoEnter = false
                )
            }
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val data = intent.dataString
            if (!data.isNullOrBlank() && (data.startsWith("http://", ignoreCase = true) || data.startsWith("https://", ignoreCase = true))) {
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
    val activity = context as? ComponentActivity
    val snackbarHostState = remember { SnackbarHostState() }
    val activeTab = state.activeTab
    var isFullScreenVideo by remember { mutableStateOf(false) }
    var isAgentFullscreen by remember { mutableStateOf(false) }
    var lastAgentInMuseLive by remember { mutableStateOf(false) }
    var showMuseMiniPill by remember { mutableStateOf(false) }
    var isInPipMode by remember {
        mutableStateOf(activity?.isInPictureInPictureMode == true)
    }
    var pipRecoveryTick by remember { mutableIntStateOf(0) }
    val museWebSession by viewModel.museWebSession.collectAsStateWithLifecycle()
    val isViewingMuseInPip = state.showAgentPanel && lastAgentInMuseLive && museWebSession != null
    val latestIsViewingMuseInPip = rememberUpdatedState(isViewingMuseInPip)
    val latestMuseWebSession = rememberUpdatedState(museWebSession)
    val latestActiveTabId = rememberUpdatedState(activeTab.id)
    val pipSupported = remember(context) { SystemPipSupport.isPipSupported(context) }
    val maxPipActions = remember(activity) { activity?.maxNumPictureInPictureActions ?: 3 }
    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = activeTab.isIncognito ||
        state.settings.themeMode == ThemeMode.DARK ||
        (state.settings.themeMode == ThemeMode.SYSTEM && systemDark)

    // Listen to Android System PiP mode transitions and trigger surface recovery on exit.
    DisposableEffect(activity) {
        if (activity != null) {
            var wasInPip = activity.isInPictureInPictureMode
            val listener = Consumer<PictureInPictureModeChangedInfo> { info ->
                val nowInPip = info.isInPictureInPictureMode
                isInPipMode = nowInPip
                if (wasInPip && !nowInPip) {
                    pipRecoveryTick++
                    runCatching { latestMuseWebSession.value?.setActive(true) }
                    runCatching { viewModel.getSession(latestActiveTabId.value)?.setActive(true) }
                }
                wasInPip = nowInPip
            }
            activity.addOnPictureInPictureModeChangedListener(listener)
            onDispose {
                activity.removeOnPictureInPictureModeChangedListener(listener)
            }
        } else {
            onDispose {}
        }
    }

    // Keep Android PiP RemoteActions, subtitle, and API 31+ auto-enter state in sync
    val shouldAutoEnterPip = state.mcpBridge.status == com.example.mcp.McpConnectionStatus.ONLINE || isFullScreenVideo
    LaunchedEffect(
        activity,
        pipSupported,
        state.mcpBridge.status,
        state.mcpBridge.pendingApproval,
        activeTab.url,
        isViewingMuseInPip,
        maxPipActions,
        shouldAutoEnterPip
    ) {
        if (activity != null && pipSupported) {
            runCatching {
                activity.setPictureInPictureParams(
                    SystemPipSupport.buildParams(
                        context = activity,
                        mcpState = state.mcpBridge,
                        activeTab = activeTab,
                        autoEnter = shouldAutoEnterPip,
                        isMuseLive = isViewingMuseInPip,
                        maxActions = maxPipActions
                    )
                )
            }
        }
    }

    // Securely handle Pause / Resume / Reload / Stop / Approve buttons inside Android PiP window
    DisposableEffect(context) {
        val pipReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != SystemPipSupport.ACTION_PIP_CONTROL) return
                when (intent.getIntExtra(SystemPipSupport.EXTRA_PIP_COMMAND, 0)) {
                    SystemPipSupport.CMD_TOGGLE_PAUSE -> viewModel.toggleMcpPause()
                    SystemPipSupport.CMD_STOP -> viewModel.disconnectMcpBridge("Stopped from PiP")
                    SystemPipSupport.CMD_APPROVE -> viewModel.approvePendingMcpAction()
                    SystemPipSupport.CMD_RELOAD -> {
                        pipRecoveryTick++
                        val museSession = latestMuseWebSession.value
                        if (latestIsViewingMuseInPip.value && museSession != null) {
                            runCatching {
                                museSession.setActive(true)
                                museSession.stop()
                                museSession.reload()
                            }
                        } else {
                            viewModel.forceReloadActiveTab()
                        }
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            pipReceiver,
            IntentFilter(SystemPipSupport.ACTION_PIP_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(pipReceiver) }
        }
    }

    val enterSystemPip: (() -> Unit)? = remember(
        activity,
        pipSupported,
        state.mcpBridge,
        activeTab,
        isViewingMuseInPip,
        maxPipActions,
        shouldAutoEnterPip
    ) {
        if (activity != null && pipSupported) {
            {
                val entered = SystemPipSupport.tryEnterPip(
                    activity = activity,
                    mcpState = state.mcpBridge,
                    activeTab = activeTab,
                    autoEnter = shouldAutoEnterPip,
                    isMuseLive = isViewingMuseInPip,
                    maxActions = maxPipActions
                )
                if (!entered) {
                    viewModel.showMessage("Picture-in-Picture is not available right now.")
                }
            }
        } else {
            null
        }
    }

    // Real connectivity monitor driving Offline Companion & Saved-for-later auto-load
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        fun checkIsOnline(): Boolean {
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }

        viewModel.setConnectivityStatus(offline = !checkIsOnline())

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                (context as? Activity)?.runOnUiThread {
                    viewModel.setConnectivityStatus(offline = false)
                }
            }

            override fun onLost(network: Network) {
                (context as? Activity)?.runOnUiThread {
                    viewModel.setConnectivityStatus(offline = !checkIsOnline())
                }
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val validated = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                (context as? Activity)?.runOnUiThread {
                    viewModel.setConnectivityStatus(offline = !validated)
                }
            }
        }

        runCatching { cm.registerDefaultNetworkCallback(callback) }
        onDispose {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }

    // Real DownloadManager completion listener triggering wave/thumbs-up mascot reaction
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
                val downloadId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                if (downloadId <= 0L) return
                val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val query = DownloadManager.Query().setFilterById(downloadId)
                val succeeded = runCatching {
                    dm.query(query)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val col = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                            col >= 0 && cursor.getInt(col) == DownloadManager.STATUS_SUCCESSFUL
                        } else {
                            false
                        }
                    } ?: false
                }.getOrDefault(false)
                viewModel.markDownloadComplete(downloadId, succeeded)
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    LaunchedEffect(state.downloadReactionFileName) {
        if (state.downloadReactionFileName != null) {
            delay(4200L)
            viewModel.dismissDownloadReaction()
        }
    }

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
        enabled = state.showReaderMode ||
            state.showAgentPanel ||
            state.showTabSwitcher ||
            state.showShieldPopup ||
            state.showMenu ||
            state.showFindBar ||
            state.selectedExtensionId != null ||
            activeTab.canGoBack ||
            activeTab.url != InternalUrls.NEW_TAB
    ) {
        when {
            state.showReaderMode -> viewModel.closeReaderMode()
            state.showShieldPopup -> viewModel.setShowShieldPopup(false)
            state.showMenu -> viewModel.setShowMenu(false)
            state.showFindBar -> viewModel.setShowFindBar(false)
            state.showAgentPanel -> viewModel.setShowAgentPanel(false)
            state.showTabSwitcher -> viewModel.setShowTabSwitcher(false)
            state.selectedExtensionId != null -> viewModel.selectExtensionDetails(null)
            else -> viewModel.goBack()
        }
    }

    if (isInPipMode) {
        val activeMuseSession = museWebSession
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            when {
                isViewingMuseInPip && activeMuseSession != null -> {
                    LaunchedEffect(activeMuseSession, pipRecoveryTick) {
                        runCatching { activeMuseSession.setActive(true) }
                    }
                    androidx.compose.runtime.key("muse_pip_surface") {
                        val lastMusePipRecover = remember(activeMuseSession) { intArrayOf(pipRecoveryTick) }
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                GeckoView(ctx).apply {
                                    // TextureView prevents black SurfaceView frames inside System PiP windows.
                                    runCatching { setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW) }
                                    runCatching {
                                        activeMuseSession.setActive(true)
                                        setSession(activeMuseSession)
                                    }
                                }
                            },
                            update = { gv ->
                                val needsRecover = lastMusePipRecover[0] != pipRecoveryTick
                                if (gv.session !== activeMuseSession || needsRecover) {
                                    lastMusePipRecover[0] = pipRecoveryTick
                                    runCatching {
                                        gv.releaseSession()
                                        activeMuseSession.setActive(true)
                                        gv.setSession(activeMuseSession)
                                        gv.requestLayout()
                                        gv.invalidate()
                                    }
                                }
                            },
                            onRelease = { gv ->
                                runCatching { gv.releaseSession() }
                            }
                        )
                    }
                }
                !InternalUrls.isInternal(activeTab.url) -> {
                    androidx.compose.runtime.key(activeTab.id) {
                        GeckoBrowserHost(
                            tab = activeTab,
                            settings = state.settings,
                            existingSession = viewModel.getSession(activeTab.id),
                            savedSessionState = viewModel.getSavedSessionState(activeTab.id),
                            onSessionStateChanged = viewModel::saveSessionState,
                            onRegisterSession = viewModel::registerSession,
                            onReplaceSession = viewModel::replaceSession,
                            onOpenPopupSession = viewModel::openPopupSession,
                            onCloseSessionTab = viewModel::closeTab,
                            onTabUpdated = viewModel::updateTabState,
                            onPageVisited = viewModel::recordPageVisit,
                            onNetworkRequest = viewModel::recordNetworkRequest,
                            onFullScreenChanged = { fs -> isFullScreenVideo = fs },
                            onNotice = viewModel::showMessage,
                            isOffline = state.isOffline,
                            isDarkMode = isDarkTheme,
                            offlineQueue = state.offlineQueue,
                            onSaveForLater = viewModel::queueOfflineInput,
                            onOpenQueued = viewModel::openOfflineQueueItem,
                            onRemoveQueued = viewModel::removeOfflineQueueItem,
                            onDownloadStarted = viewModel::recordDownloadStarted,
                            useTextureView = true,
                            renderRecoveryKey = pipRecoveryTick
                        )
                    }
                }
                else -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = activeTab.title.ifBlank { "Pip Pip" },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            SystemPipStatusOverlay(
                tab = activeTab,
                mcpState = state.mcpBridge
            )
        }
        return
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
                    onDismiss = { viewModel.setShowTabSwitcher(false) },
                    recentlyClosedTabs = state.recentlyClosedTabs,
                    onReopenClosedTab = viewModel::reopenClosedTab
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
                        onOpenDownloads = { viewModel.navigate(InternalUrls.DOWNLOADS) },
                        onOpenReaderMode = viewModel::openReaderMode,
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
                        },
                        mcpStatus = state.mcpBridge.status,
                        onOpenMcpBridge = {
                            if (state.mcpBridge.isActive && !state.mcpBridge.showLiveOverlay) {
                                viewModel.setMcpShowLiveOverlay(true)
                            } else {
                                viewModel.navigate(InternalUrls.MCP_BRIDGE)
                            }
                        }
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .let { mod ->
                            if (state.showMenu && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                mod.blur(12.dp)
                            } else {
                                mod
                            }
                        }
                ) {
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
                                onNavigate = viewModel::navigate,
                                mascotAnimationMode = state.settings.mascotAnimationMode,
                                isDarkMode = isDarkTheme,
                                isOffline = state.isOffline,
                                offlineQueue = state.offlineQueue,
                                agentRunning = state.agentRunning,
                                onOpenShieldPopup = { viewModel.setShowShieldPopup(true) },
                                onToggleAgentPanel = viewModel::toggleAgentPanel,
                                onSaveForLater = viewModel::queueOfflineInput,
                                onOpenQueued = viewModel::openOfflineQueueItem,
                                onRemoveQueued = viewModel::removeOfflineQueueItem,
                                onNotice = viewModel::showMessage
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
                                onDelete = viewModel::deleteBookmark,
                                mascotAnimationMode = state.settings.mascotAnimationMode,
                                isDarkMode = isDarkTheme,
                                isIncognito = activeTab.isIncognito
                            )

                            InternalUrls.HISTORY -> HistoryScreen(
                                history = state.history,
                                onOpenUrl = viewModel::navigate,
                                onDelete = viewModel::deleteHistoryItem,
                                onClearAll = viewModel::clearHistory,
                                mascotAnimationMode = state.settings.mascotAnimationMode,
                                isDarkMode = isDarkTheme,
                                isIncognito = activeTab.isIncognito
                            )

                            InternalUrls.DOWNLOADS -> DownloadsScreen(
                                downloads = state.downloads,
                                mascotAnimationMode = state.settings.mascotAnimationMode,
                                isDarkMode = isDarkTheme,
                                isIncognito = activeTab.isIncognito,
                                onDelete = viewModel::deleteDownloadRecord,
                                onClearAll = viewModel::clearDownloads,
                                onNotice = viewModel::showMessage
                            )

                            InternalUrls.SETTINGS -> SettingsScreen(
                                settings = state.settings,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetSearchEngine = viewModel::setSearchEngine,
                                onSetWebRtcPolicy = viewModel::setWebRtcPolicy,
                                onSetDohMode = viewModel::setDohMode,
                                onSetDohUri = viewModel::setDohUri,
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
                                onNavigate = viewModel::navigate,
                                onSetMascotAnimationMode = viewModel::setMascotAnimationMode,
                                onSetBlockPopups = viewModel::setBlockPopups,
                                onSetAutoResumeAfterHandover = viewModel::setAutoResumeAfterHandover,
                                onAddAgentBlockedDomain = viewModel::addAgentBlockedDomain,
                                onRemoveAgentBlockedDomain = viewModel::removeAgentBlockedDomain,
                                aiKeyCount = state.aiKeyConfig.configuredCount(),
                                aiRoutingLabel = state.aiKeyConfig.routingPreference.label,
                                autofillFieldCount = state.autofillProfile.filledFieldCount(),
                                mcpStatusLabel = state.mcpBridge.status.label
                            )

                            InternalUrls.AI_PROVIDERS -> AiProvidersScreen(
                                config = state.aiKeyConfig,
                                testingProvider = state.aiTestingProvider,
                                testStatus = state.aiTestStatus,
                                testSucceeded = state.aiTestSucceeded,
                                onSaveConfig = viewModel::saveAiKeyConfig,
                                onClearAllKeys = viewModel::clearAllAiKeys,
                                onTestProvider = viewModel::testAiProvider,
                                onDismissTestStatus = viewModel::dismissAiTestStatus,
                                onBack = { viewModel.navigate(InternalUrls.SETTINGS) }
                            )

                            InternalUrls.AUTOFILL -> AutofillProfileScreen(
                                profile = state.autofillProfile,
                                onSaveProfile = viewModel::saveAutofillProfile,
                                onClearProfile = viewModel::clearAutofillProfile,
                                onBack = { viewModel.navigate(InternalUrls.SETTINGS) }
                            )

                            InternalUrls.MCP_BRIDGE -> McpBridgeControlScreen(
                                bridgeState = state.mcpBridge,
                                blockedDomains = state.settings.agentBlockedDomains,
                                onUpdateEndpoint = viewModel::updateMcpEndpoint,
                                onConnect = viewModel::connectMcpBridge,
                                onDisconnect = { viewModel.disconnectMcpBridge() },
                                onTogglePause = viewModel::toggleMcpPause,
                                onRotateToken = viewModel::rotateMcpToken,
                                onSetAutoAllowRead = viewModel::setMcpAutoAllowRead,
                                onSetAlwaysAskWrite = viewModel::setMcpAlwaysAskWrite,
                                onSetVaultMasking = viewModel::setMcpVaultMasking,
                                onSetAllowBackground = viewModel::setMcpAllowBackground,
                                onSetAutoWakeOnLaunch = viewModel::setMcpAutoWakeOnLaunch,
                                onClearLog = viewModel::clearMcpActivityLog,
                                onAddBlockedDomain = viewModel::addAgentBlockedDomain,
                                onRemoveBlockedDomain = viewModel::removeAgentBlockedDomain,
                                onNotice = viewModel::showMessage,
                                onBack = { viewModel.navigate(InternalUrls.SETTINGS) }
                            )

                            else -> androidx.compose.runtime.key(activeTab.id) {
                                GeckoBrowserHost(
                                    tab = activeTab,
                                    settings = state.settings,
                                    existingSession = viewModel.getSession(activeTab.id),
                                    savedSessionState = viewModel.getSavedSessionState(activeTab.id),
                                    onSessionStateChanged = viewModel::saveSessionState,
                                    onRegisterSession = viewModel::registerSession,
                                    onReplaceSession = viewModel::replaceSession,
                                    onOpenPopupSession = viewModel::openPopupSession,
                                    onCloseSessionTab = viewModel::closeTab,
                                    onTabUpdated = viewModel::updateTabState,
                                    onPageVisited = viewModel::recordPageVisit,
                                    onNetworkRequest = viewModel::recordNetworkRequest,
                                    onFullScreenChanged = { fs -> isFullScreenVideo = fs },
                                    onNotice = viewModel::showMessage,
                                    isOffline = state.isOffline,
                                    isDarkMode = isDarkTheme,
                                    offlineQueue = state.offlineQueue,
                                    onSaveForLater = viewModel::queueOfflineInput,
                                    onOpenQueued = viewModel::openOfflineQueueItem,
                                    onRemoveQueued = viewModel::removeOfflineQueueItem,
                                    onDownloadStarted = viewModel::recordDownloadStarted,
                                    renderRecoveryKey = pipRecoveryTick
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
                    handoverReason = state.agentHandoverReason,
                    handoverReadyToResume = state.agentHandoverReadyToResume,
                    pendingApproval = state.agentPendingApproval,
                    planSteps = state.agentPlanSteps,
                    resumableCheckpoint = state.agentResumableCheckpoint,
                    selectedMode = state.agentMode,
                    bgAgentTabs = state.bgAgentTabs,
                    researchSources = state.agentSources,
                    recipes = state.agentRecipes,
                    auditLog = state.agentAuditLog,
                    onSelectMode = viewModel::setAgentMode,
                    onOpenSourceUrl = { url ->
                        viewModel.setShowAgentPanel(false)
                        viewModel.openNewTab(url = url, isIncognito = activeTab.isIncognito)
                    },
                    onRunGoal = viewModel::runAgentGoal,
                    onStop = viewModel::stopAgent,
                    onResumeAfterCaptcha = viewModel::resumeAgentAfterCaptcha,
                    onResumeSavedTask = viewModel::resumeSavedAgentTask,
                    onDismissSavedTask = viewModel::dismissSavedAgentTask,
                    onApprovePending = viewModel::approvePendingAgentAction,
                    onDenyPending = viewModel::denyPendingAgentAction,
                    onQuickSnapshot = viewModel::quickAgentSnapshot,
                    onQuickReadPage = viewModel::quickAgentReadPage,
                    onQuickExtractTable = viewModel::quickAgentExtractTable,
                    onQuickScroll = viewModel::quickAgentScroll,
                    onSaveRecipe = viewModel::saveAgentRecipe,
                    onDeleteRecipe = viewModel::deleteAgentRecipe,
                    onClearAuditLog = viewModel::clearAgentAuditLog,
                    onOpenKeys = {
                        viewModel.setShowAgentPanel(false)
                        viewModel.navigate(InternalUrls.AI_PROVIDERS)
                    },
                    onOpenAutofill = {
                        viewModel.setShowAgentPanel(false)
                        viewModel.navigate(InternalUrls.AUTOFILL)
                    },
                    mcpStatus = state.mcpBridge.status,
                    mcpEndpointConfigured = state.mcpBridge.config.endpointUrl.isNotBlank(),
                    activePageUrl = activeTab.url,
                    activePageTitle = activeTab.title,
                    museWebSession = museWebSession,
                    museWebUrl = state.mcpBridge.config.museWebUrl,
                    onEnsureMuseSession = viewModel::ensureMuseWebSession,
                    onSleepMuseSession = viewModel::sleepMuseWebSession,
                    onUpdateMuseUrl = viewModel::setMuseWebUrl,
                    onMusePanelOpened = viewModel::onMusePanelOpened,
                    onSendPromptToMuse = viewModel::sendPromptToMuse,
                    onOpenMcpBridge = {
                        viewModel.setShowAgentPanel(false)
                        viewModel.navigate(InternalUrls.MCP_BRIDGE)
                    },
                    startInMuseLive = lastAgentInMuseLive,
                    onMuseModeChanged = { inMuse -> lastAgentInMuseLive = inMuse },
                    onFullscreenChanged = { fs -> isAgentFullscreen = fs },
                    onEnterSystemPip = enterSystemPip,
                    renderRecoveryKey = pipRecoveryTick,
                    onClose = {
                        isAgentFullscreen = false
                        viewModel.setShowAgentPanel(false)
                    },
                    modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
                )

                // In-app Reverse PiP: floating mini browser preview while Agent/Muse Live is fullscreen
                if (isAgentFullscreen) {
                    FloatingBrowserPipCard(
                        tab = activeTab,
                        mcpStatus = state.mcpBridge.status,
                        onSwitchToBrowser = {
                            isAgentFullscreen = false
                            showMuseMiniPill = true
                            viewModel.setShowAgentPanel(false)
                        }
                    )
                }
            }

            val hasActiveBgTabs = state.bgAgentTabs.any {
                it.status == com.example.agent.BgAgentTabProgress.Status.LOADING ||
                    it.status == com.example.agent.BgAgentTabProgress.Status.EXTRACTING
            }
            val showAgentPipPill = !state.showAgentPanel && !state.showTabSwitcher && (
                state.agentRunning ||
                    state.agentCaptchaHandover ||
                    hasActiveBgTabs ||
                    (showMuseMiniPill && !(state.mcpBridge.isActive && state.mcpBridge.showLiveOverlay))
                )
            if (showAgentPipPill) {
                FloatingAgentPill(
                    isRunning = state.agentRunning,
                    currentStep = state.agentStep,
                    captchaHandover = state.agentCaptchaHandover,
                    handoverReadyToResume = state.agentHandoverReadyToResume,
                    bgAgentTabs = state.bgAgentTabs,
                    museLiveActive = lastAgentInMuseLive || showMuseMiniPill,
                    mcpStatus = state.mcpBridge.status,
                    onExpand = {
                        showMuseMiniPill = false
                        viewModel.setShowAgentPanel(true)
                    },
                    onHandBack = viewModel::resumeAgentAfterCaptcha,
                    onStop = viewModel::stopAgent,
                    onDismiss = { showMuseMiniPill = false }
                )
            }

            if (!state.showTabSwitcher && !state.showAgentPanel && activeTab.url != InternalUrls.MCP_BRIDGE) {
                McpLiveOverlay(
                    bridgeState = state.mcpBridge,
                    onTogglePause = viewModel::toggleMcpPause,
                    onTakeControl = viewModel::takeControlFromMcp,
                    onApprove = viewModel::approvePendingMcpAction,
                    onDeny = viewModel::denyPendingMcpAction,
                    onOpenSettings = { viewModel.navigate(InternalUrls.MCP_BRIDGE) },
                    onEnterPip = enterSystemPip,
                    onMinimize = { viewModel.setMcpShowLiveOverlay(false) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = if (state.settings.bottomToolbar && !isFullScreenVideo) 104.dp else 0.dp)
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

            if (state.showReaderMode) {
                ReaderModeSheet(
                    content = state.readerContent,
                    isLoading = state.readerLoading,
                    isDarkTheme = isDarkTheme,
                    mascotAnimationMode = state.settings.mascotAnimationMode,
                    onClose = viewModel::closeReaderMode
                )
            }

            // Elevated glassmorphic overflow menu with dimmed/blurred background
            OverflowMenuOverlay(
                visible = state.showMenu,
                tab = activeTab,
                isBookmarked = state.isCurrentBookmarked,
                agentRunning = state.agentRunning,
                activeExtensionsCount = state.extensions.count {
                    it.enabled && (!activeTab.isIncognito || it.allowInIncognito)
                },
                isDarkMode = isDarkTheme,
                onDismiss = { viewModel.setShowMenu(false) },
                onHome = { viewModel.navigate(InternalUrls.NEW_TAB) },
                onBack = viewModel::goBack,
                onForward = viewModel::goForward,
                onReload = viewModel::reloadOrStop,
                onToggleBookmark = viewModel::toggleBookmarkCurrentPage,
                onOpenAgent = viewModel::toggleAgentPanel,
                onNewTab = { viewModel.openNewTab(isIncognito = false) },
                onNewIncognitoTab = { viewModel.openNewTab(isIncognito = true) },
                onOpenBookmarks = { viewModel.navigate(InternalUrls.BOOKMARKS) },
                onOpenHistory = { viewModel.navigate(InternalUrls.HISTORY) },
                onOpenDownloads = { viewModel.navigate(InternalUrls.DOWNLOADS) },
                onOpenReaderMode = viewModel::openReaderMode,
                onOpenExtensions = { viewModel.navigate(InternalUrls.EXTENSIONS) },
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
                            putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", android.graphics.Color.parseColor("#101420"))
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching {
                            context.startActivity(customTabIntent)
                        }.onFailure {
                            viewModel.showMessage("No browser available to open this page externally.")
                        }
                    }
                },
                onEnterPip = enterSystemPip
            )

            // Animated wave / thumbs-up mascot reaction banner on completed download
            AnimatedVisibility(
                visible = state.downloadReactionFileName != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 18.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 8.dp,
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PipPipMascot(
                            size = 56.dp,
                            mood = MascotMood.WAVE_THUMBS_UP,
                            animationMode = state.settings.mascotAnimationMode,
                            isDarkMode = isDarkTheme,
                            isIncognito = activeTab.isIncognito,
                            contentDescriptionText = "Cat waving to celebrate completed download"
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = "Download complete!",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = state.downloadReactionFileName.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        TextButton(
                            onClick = {
                                viewModel.dismissDownloadReaction()
                                viewModel.navigate(InternalUrls.DOWNLOADS)
                            }
                        ) {
                            Text("View")
                        }
                    }
                }
            }
        }
    }
}
