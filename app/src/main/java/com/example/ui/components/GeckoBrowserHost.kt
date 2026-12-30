package com.example.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.filled.BookmarkAdd
import com.example.data.BrowserSettings
import com.example.data.BrowserTab
import com.example.data.InternalUrls
import com.example.data.OfflineQueueItem
import com.example.engine.BrowserCompatPolicy
import com.example.engine.ContentBlocker
import com.example.engine.GeckoEngine
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse

private sealed interface GeckoPromptDialog {
    data class Alert(
        val title: String,
        val message: String,
        val result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>,
        val prompt: GeckoSession.PromptDelegate.AlertPrompt
    ) : GeckoPromptDialog

    data class Confirm(
        val title: String,
        val message: String,
        val result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>,
        val prompt: GeckoSession.PromptDelegate.ButtonPrompt
    ) : GeckoPromptDialog

    data class TextInput(
        val title: String,
        val message: String,
        val result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>,
        val prompt: GeckoSession.PromptDelegate.TextPrompt
    ) : GeckoPromptDialog

    data class BeforeUnload(
        val result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>,
        val prompt: GeckoSession.PromptDelegate.RepostConfirmPrompt
    ) : GeckoPromptDialog

    data class SingleChoice(
        val title: String,
        val choices: List<GeckoSession.PromptDelegate.ChoicePrompt.Choice>,
        val result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>,
        val prompt: GeckoSession.PromptDelegate.ChoicePrompt
    ) : GeckoPromptDialog
}

private data class PendingContentPermission(
    val uri: String,
    val label: String,
    val result: GeckoResult<Int>
)

@Composable
fun GeckoBrowserHost(
    tab: BrowserTab,
    settings: BrowserSettings,
    existingSession: GeckoSession?,
    savedSessionState: GeckoSession.SessionState? = null,
    onSessionStateChanged: (String, GeckoSession.SessionState) -> Unit = { _, _ -> },
    onRegisterSession: (String, GeckoSession) -> Unit,
    onReplaceSession: (String, GeckoSession) -> Unit,
    onOpenPopupSession: (isIncognito: Boolean) -> GeckoSession,
    onCloseSessionTab: (String) -> Unit,
    onTabUpdated: (
        tabId: String,
        url: String?,
        title: String?,
        isLoading: Boolean?,
        progress: Int?,
        canGoBack: Boolean?,
        canGoForward: Boolean?
    ) -> Unit,
    onPageVisited: (tabId: String, title: String, url: String) -> Unit,
    onNetworkRequest: (tabId: String, requestUrl: String, blocked: Boolean) -> Unit,
    onFullScreenChanged: (Boolean) -> Unit,
    onNotice: (String) -> Unit,
    isOffline: Boolean = false,
    isDarkMode: Boolean = true,
    offlineQueue: List<OfflineQueueItem> = emptyList(),
    onSaveForLater: (String) -> Unit = {},
    onOpenQueued: (String) -> Unit = {},
    onRemoveQueued: (String) -> Unit = {},
    onDownloadStarted: (downloadManagerId: Long, fileName: String, url: String, mimeType: String) -> Unit = { _, _, _, _ -> },
    useTextureView: Boolean = true,
    renderRecoveryKey: Int = 0,
    modifier: Modifier = Modifier
) {
    val latestSettings = rememberUpdatedState(settings)
    val latestTab = rememberUpdatedState(tab)
    val scope = rememberCoroutineScope()

    var activePrompt by remember { mutableStateOf<GeckoPromptDialog?>(null) }
    var textPromptValue by remember { mutableStateOf("") }
    var pendingPermDialog by remember { mutableStateOf<PendingContentPermission?>(null) }
    var pageErrorMessage by remember(tab.id) { mutableStateOf<String?>(null) }
    var pageErrorUrl by remember(tab.id) { mutableStateOf<String?>(null) }
    var pageErrorCode by remember(tab.id) { mutableStateOf<Int?>(null) }
    var isFullScreen by remember { mutableStateOf(false) }

    var pendingFilePrompt by remember {
        mutableStateOf<Pair<GeckoSession.PromptDelegate.FilePrompt, GeckoResult<GeckoSession.PromptDelegate.PromptResponse>>?>(null)
    }
    var pendingAndroidPermCallback by remember {
        mutableStateOf<GeckoSession.PermissionDelegate.Callback?>(null)
    }
    var pendingMediaPerm by remember { mutableStateOf<PendingMediaPermission?>(null) }
    var pendingMediaAwaitingAndroid by remember { mutableStateOf<PendingMediaPermission?>(null) }
    var pendingAuthPrompt by remember { mutableStateOf<PendingAuthPrompt?>(null) }
    var pendingDateTimePrompt by remember { mutableStateOf<PendingDateTimePrompt?>(null) }
    var attachedContext by remember { mutableStateOf<Context?>(null) }

    val mediaPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val pending = pendingMediaAwaitingAndroid
        pendingMediaAwaitingAndroid = null
        if (pending != null) {
            if (grants.values.all { it }) {
                pendingMediaPerm = pending
            } else {
                pending.callback.reject()
                onNotice("Camera or microphone permission denied.")
            }
        }
    }

    val androidPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val cb = pendingAndroidPermCallback
        pendingAndroidPermCallback = null
        if (cb != null) {
            if (grants.values.all { it }) cb.grant() else cb.reject()
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        val pending = pendingFilePrompt
        pendingFilePrompt = null
        val ctx = attachedContext
        if (pending == null) return@rememberLauncherForActivityResult
        val (prompt, result) = pending
        val data = activityResult.data
        if (activityResult.resultCode != Activity.RESULT_OK || data == null || ctx == null) {
            result.complete(prompt.dismiss())
            return@rememberLauncherForActivityResult
        }
        val uris = buildList {
            val clipData = data.clipData
            if (clipData != null && clipData.itemCount > 0) {
                for (i in 0 until clipData.itemCount) {
                    clipData.getItemAt(i)?.uri?.let { add(it) }
                }
            } else {
                data.data?.let { add(it) }
            }
        }
        if (uris.isEmpty()) {
            result.complete(prompt.dismiss())
        } else {
            runCatching {
                result.complete(prompt.confirm(ctx, uris.toTypedArray()))
            }.onFailure {
                result.complete(prompt.dismiss())
            }
        }
    }

    BackHandler(enabled = isFullScreen) {
        existingSession?.exitFullScreen()
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFilePrompt?.let { (p, r) -> r.complete(p.dismiss()) }
            pendingFilePrompt = null
            pendingAndroidPermCallback?.reject()
            pendingAndroidPermCallback = null
            pendingMediaPerm?.callback?.reject()
            pendingMediaPerm = null
            pendingMediaAwaitingAndroid?.callback?.reject()
            pendingMediaAwaitingAndroid = null
            pendingAuthPrompt?.let { it.result.complete(it.prompt.dismiss()) }
            pendingAuthPrompt = null
            pendingDateTimePrompt?.let { it.result.complete(it.prompt.dismiss()) }
            pendingDateTimePrompt = null
            pendingPermDialog?.result?.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
            pendingPermDialog = null
            if (isFullScreen) {
                onFullScreenChanged(false)
            }
        }
    }

    fun attachDelegates(context: Context, session: GeckoSession) {
        var darkModeInjectedForLoad = false
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                darkModeInjectedForLoad = false
                pageErrorMessage = null
                pageErrorUrl = null
                pageErrorCode = null
                if (!InternalUrls.isInternal(url)) {
                    onTabUpdated(tab.id, url, null, true, 12, null, null)
                }
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                onTabUpdated(tab.id, null, null, false, 100, null, null)
                if (success) {
                    val s = latestSettings.value
                    if (s.enhancedDarkMode) {
                        scope.launch {
                            GeckoEngine.sendBridgeCommand(
                                session = session,
                                cmd = "dark_mode",
                                args = JSONObject().put("enabled", true)
                            )
                        }
                    }
                }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                if (progress >= 25 && !darkModeInjectedForLoad && latestSettings.value.enhancedDarkMode) {
                    darkModeInjectedForLoad = true
                    scope.launch {
                        GeckoEngine.sendBridgeCommand(
                            session = session,
                            cmd = "dark_mode",
                            args = JSONObject().put("enabled", true)
                        )
                    }
                }
                onTabUpdated(
                    tab.id,
                    null,
                    null,
                    progress < 100,
                    progress.coerceIn(0, 100),
                    null,
                    null
                )
            }

            override fun onSessionStateChange(
                session: GeckoSession,
                sessionState: GeckoSession.SessionState
            ) {
                onSessionStateChanged(tab.id, sessionState)
            }
        }

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                if (!url.isNullOrBlank() && !InternalUrls.isInternal(url) && url != "about:blank") {
                    GeckoEngine.markUrlRequested(session, url)
                    GeckoEngine.applySiteTrackingProtection(
                        session = session,
                        url = url,
                        settings = latestSettings.value
                    )
                    onTabUpdated(tab.id, url, null, null, null, null, null)
                    onPageVisited(tab.id, latestTab.value.title, url)
                }
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                onTabUpdated(tab.id, null, null, null, null, canGoBack, null)
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                onTabUpdated(tab.id, null, null, null, null, null, canGoForward)
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny> {
                val uri = Uri.parse(request.uri)
                val scheme = uri.scheme?.lowercase().orEmpty()
                if (scheme in setOf("http", "https", "about", "data", "blob", "javascript")) {
                    return GeckoResult.allow()
                }
                if (scheme == "intent") {
                    runCatching {
                        val parsed = Intent.parseUri(request.uri, Intent.URI_INTENT_SCHEME).apply {
                            addCategory(Intent.CATEGORY_BROWSABLE)
                            component = null
                            selector = null
                        }
                        val fallbackUrl = parsed.getStringExtra("browser_fallback_url")
                        val resolved = parsed.resolveActivity(context.packageManager)
                        if (resolved != null) {
                            parsed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(parsed)
                        } else if (!fallbackUrl.isNullOrBlank() &&
                            (fallbackUrl.startsWith("https://") || fallbackUrl.startsWith("http://"))
                        ) {
                            session.loadUri(fallbackUrl)
                        }
                    }
                    return GeckoResult.deny()
                }
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
                return GeckoResult.deny()
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
                val allowed = BrowserCompatPolicy.shouldAllowNewSession(
                    targetUri = uri,
                    openerUri = latestTab.value.url,
                    blockPopups = latestSettings.value.blockPopups
                )
                if (!allowed) {
                    onNotice("Blocked pop-up window")
                    return GeckoResult.fromValue(null)
                }
                // Real multi-tab GeckoSession preserving window.opener for Google Sign-In, OAuth, payments & target=_blank
                val popupSession = onOpenPopupSession(latestTab.value.isIncognito)
                return GeckoResult.fromValue(popupSession)
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError
            ): GeckoResult<String>? {
                pageErrorUrl = uri ?: latestTab.value.url
                pageErrorCode = error.code
                pageErrorMessage = describeWebError(error.code)
                onTabUpdated(tab.id, null, null, false, 0, null, null)
                return null
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                if (!title.isNullOrBlank()) {
                    onTabUpdated(tab.id, null, title, null, null, null, null)
                }
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                isFullScreen = fullScreen
                onFullScreenChanged(fullScreen)
            }

            override fun onCloseRequest(session: GeckoSession) {
                onCloseSessionTab(tab.id)
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                enqueueSmartDownload(
                    context = context,
                    scope = scope,
                    response = response,
                    refererFallback = latestTab.value.url,
                    onDownloadStarted = onDownloadStarted,
                    onNotice = onNotice
                )
            }

            override fun onCrash(session: GeckoSession) {
                onNotice("Tab renderer crashed — recovering safely.")
                val fresh = GeckoEngine.createSession(
                    context = context,
                    settings = latestSettings.value,
                    isIncognito = latestTab.value.isIncognito,
                    isDesktopSite = latestTab.value.isDesktopSite
                )
                attachDelegates(context, fresh)
                onReplaceSession(tab.id, fresh)
                val targetUrl = latestTab.value.url
                if (!InternalUrls.isInternal(targetUrl)) {
                    GeckoEngine.markUrlRequested(fresh, targetUrl)
                    fresh.loadUri(targetUrl)
                }
            }

            override fun onKill(session: GeckoSession) {
                onCrash(session)
            }
        }

        session.contentBlockingDelegate = object : ContentBlocking.Delegate {
            override fun onContentBlocked(session: GeckoSession, event: ContentBlocking.BlockEvent) {
                onNetworkRequest(tab.id, event.uri, true)
            }

            override fun onContentLoaded(session: GeckoSession, event: ContentBlocking.BlockEvent) {
                onNetworkRequest(tab.id, event.uri, false)
            }
        }

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback
            ) {
                if (permissions.isNullOrEmpty()) {
                    callback.grant()
                    return
                }
                pendingAndroidPermCallback?.reject()
                pendingAndroidPermCallback = callback
                androidPermLauncher.launch(permissions.map { it }.toTypedArray())
            }

            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission
            ): GeckoResult<Int> {
                val label = when (perm.permission) {
                    GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> "location"
                    GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> "notifications"
                    GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> "persistent storage"
                    GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> "protected media playback (DRM)"
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE,
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE ->
                        return GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW)
                    else -> "site permission"
                }
                val result = GeckoResult<Int>()
                val host = ContentBlocker.extractHost(perm.uri).ifBlank { perm.uri }
                pendingPermDialog?.result?.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
                pendingPermDialog = PendingContentPermission(uri = host, label = label, result = result)
                return result
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback
            ) {
                val chosenVideo = video?.firstOrNull()
                val chosenAudio = audio?.firstOrNull()
                if (chosenVideo == null && chosenAudio == null) {
                    callback.reject()
                    return
                }
                val host = ContentBlocker.extractHost(uri).ifBlank { uri }
                val pending = PendingMediaPermission(
                    host = host,
                    video = chosenVideo,
                    audio = chosenAudio,
                    callback = callback
                )
                val needed = buildList {
                    if (chosenVideo != null &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
                    ) {
                        add(Manifest.permission.CAMERA)
                    }
                    if (chosenAudio != null &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                    ) {
                        add(Manifest.permission.RECORD_AUDIO)
                    }
                }
                if (needed.isNotEmpty()) {
                    pendingMediaAwaitingAndroid?.callback?.reject()
                    pendingMediaAwaitingAndroid = pending
                    mediaPermLauncher.launch(needed.toTypedArray())
                } else {
                    pendingMediaPerm?.callback?.reject()
                    pendingMediaPerm = pending
                }
            }
        }

        session.promptDelegate = object : GeckoSession.PromptDelegate {
            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AlertPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                activePrompt = GeckoPromptDialog.Alert(
                    title = prompt.title.orEmpty(),
                    message = prompt.message.orEmpty(),
                    result = result,
                    prompt = prompt
                )
                return result
            }

            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ButtonPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                activePrompt = GeckoPromptDialog.Confirm(
                    title = prompt.title.orEmpty(),
                    message = prompt.message.orEmpty(),
                    result = result,
                    prompt = prompt
                )
                return result
            }

            override fun onTextPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.TextPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                textPromptValue = prompt.defaultValue.orEmpty()
                activePrompt = GeckoPromptDialog.TextInput(
                    title = prompt.title.orEmpty(),
                    message = prompt.message.orEmpty(),
                    result = result,
                    prompt = prompt
                )
                return result
            }

            override fun onChoicePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ChoicePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                activePrompt = GeckoPromptDialog.SingleChoice(
                    title = prompt.title.orEmpty().ifBlank { "Choose an option" },
                    choices = prompt.choices.toList(),
                    result = result,
                    prompt = prompt
                )
                return result
            }

            override fun onFilePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FilePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                pendingFilePrompt?.let { (p, r) -> r.complete(p.dismiss()) }
                pendingFilePrompt = prompt to result

                val mimeTypes = prompt.mimeTypes?.filter { it.isNotBlank() }.orEmpty()
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = if (mimeTypes.size == 1) mimeTypes.first() else "*/*"
                    if (mimeTypes.size > 1) {
                        putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes.toTypedArray())
                    }
                    if (prompt.type == GeckoSession.PromptDelegate.FilePrompt.Type.MULTIPLE) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                }
                runCatching {
                    filePickerLauncher.launch(intent)
                }.onFailure {
                    pendingFilePrompt = null
                    result.complete(prompt.dismiss())
                    onNotice("No file picker available on this device.")
                }
                return result
            }

            override fun onRepostConfirmPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.RepostConfirmPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                activePrompt = GeckoPromptDialog.BeforeUnload(
                    result = result,
                    prompt = prompt
                )
                return result
            }

            override fun onAuthPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AuthPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val options = prompt.authOptions
                val passwordOnly = (options.flags and GeckoSession.PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD) != 0
                pendingAuthPrompt?.let { it.result.complete(it.prompt.dismiss()) }
                pendingAuthPrompt = PendingAuthPrompt(
                    title = prompt.title.orEmpty(),
                    message = prompt.message.orEmpty().ifBlank { options.uri.orEmpty() },
                    passwordOnly = passwordOnly,
                    initialUser = options.username.orEmpty(),
                    result = result,
                    prompt = prompt
                )
                return result
            }

            override fun onDateTimePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.DateTimePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                pendingDateTimePrompt?.let { it.result.complete(it.prompt.dismiss()) }
                pendingDateTimePrompt = PendingDateTimePrompt(
                    type = prompt.type,
                    title = prompt.title.orEmpty(),
                    defaultValue = prompt.defaultValue.orEmpty(),
                    result = result,
                    prompt = prompt
                )
                return result
            }

            override fun onPopupPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.PopupPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val allowed = BrowserCompatPolicy.shouldAllowNewSession(
                    targetUri = prompt.targetUri.orEmpty(),
                    openerUri = latestTab.value.url,
                    blockPopups = latestSettings.value.blockPopups
                )
                return if (allowed) {
                    GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))
                } else {
                    onNotice("Blocked pop-up window")
                    GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))
                }
            }
        }

        // Delegate attachment is pure; loadUri/restoreState runs strictly after setSession + setActive(true).
    }

    Box(modifier = modifier.fillMaxSize()) {
        val lastRecoveryKey = remember(tab.id) { intArrayOf(renderRecoveryKey) }
        val targetBackend = if (useTextureView) GeckoView.BACKEND_TEXTURE_VIEW else GeckoView.BACKEND_SURFACE_VIEW
        val lastBackend = remember(tab.id) { intArrayOf(targetBackend) }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                attachedContext = context
                GeckoView(context).apply {
                    setBackgroundColor(if (isDarkMode) 0xFF14161A.toInt() else android.graphics.Color.WHITE)
                    runCatching { setViewBackend(targetBackend) }
                    val isNew = existingSession == null
                    val session = existingSession ?: GeckoEngine.createSession(
                        context = context,
                        settings = latestSettings.value,
                        isIncognito = tab.isIncognito,
                        isDesktopSite = tab.isDesktopSite
                    ).also { created ->
                        onRegisterSession(tab.id, created)
                    }
                    attachDelegates(
                        context = context,
                        session = session
                    )
                    setSession(session)
                    runCatching { session.setActive(true) }
                    GeckoEngine.registerView(session, this)
                    val targetUrl = latestTab.value.url
                    if (!InternalUrls.isInternal(targetUrl) && targetUrl != "about:blank") {
                        if (isNew && savedSessionState != null && !GeckoEngine.wasUrlRequested(session, targetUrl)) {
                            runCatching {
                                session.restoreState(savedSessionState)
                                GeckoEngine.markUrlRequested(session, targetUrl)
                            }.onFailure {
                                GeckoEngine.markUrlRequested(session, targetUrl)
                                session.loadUri(targetUrl)
                            }
                        } else if (!GeckoEngine.wasUrlRequested(session, targetUrl)) {
                            GeckoEngine.markUrlRequested(session, targetUrl)
                            runCatching { session.loadUri(targetUrl) }
                        }
                    }
                }
            },
            update = { geckoView ->
                if (lastBackend[0] != targetBackend) {
                    lastBackend[0] = targetBackend
                    runCatching { geckoView.setViewBackend(targetBackend) }
                }
                val targetSession = existingSession
                val needsRecover = lastRecoveryKey[0] != renderRecoveryKey
                if (targetSession != null && (geckoView.session !== targetSession || needsRecover)) {
                    lastRecoveryKey[0] = renderRecoveryKey
                    attachDelegates(geckoView.context, targetSession)
                    runCatching {
                        geckoView.releaseSession()
                        geckoView.setSession(targetSession)
                        targetSession.setActive(true)
                        geckoView.requestLayout()
                        geckoView.invalidate()
                    }
                    GeckoEngine.registerView(targetSession, geckoView)
                } else if (targetSession != null) {
                    GeckoEngine.registerView(targetSession, geckoView)
                }
                val desiredUrl = latestTab.value.url
                if (targetSession != null &&
                    !InternalUrls.isInternal(desiredUrl) &&
                    desiredUrl != "about:blank" &&
                    !GeckoEngine.wasUrlRequested(targetSession, desiredUrl)
                ) {
                    GeckoEngine.markUrlRequested(targetSession, desiredUrl)
                    runCatching {
                        targetSession.setActive(true)
                        targetSession.loadUri(desiredUrl)
                    }
                }
            },
            onRelease = { geckoView ->
                GeckoEngine.unregisterView(geckoView)
                geckoView.releaseSession()
            }
        )

        // Friendly offline companion OR scratching-head smart error screen
        pageErrorMessage?.let { errText ->
            val showOfflineCompanion = isOffline ||
                pageErrorCode == WebRequestError.ERROR_OFFLINE ||
                pageErrorCode == WebRequestError.ERROR_UNKNOWN_HOST
            if (showOfflineCompanion) {
                OfflineCompanionScreen(
                    failedUrl = pageErrorUrl ?: tab.url,
                    message = errText,
                    offlineQueue = offlineQueue,
                    mascotAnimationMode = settings.mascotAnimationMode,
                    isDarkMode = isDarkMode,
                    isIncognito = tab.isIncognito,
                    onRetry = {
                        val retryUrl = pageErrorUrl ?: tab.url
                        pageErrorMessage = null
                        pageErrorUrl = null
                        pageErrorCode = null
                        existingSession?.loadUri(retryUrl)
                    },
                    onSaveForLater = onSaveForLater,
                    onOpenQueued = onOpenQueued,
                    onRemoveQueued = onRemoveQueued
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 4.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            PipPipMascot(
                                size = 122.dp,
                                mood = MascotMood.SCRATCHING_HEAD,
                                animationMode = settings.mascotAnimationMode,
                                isDarkMode = isDarkMode,
                                isIncognito = tab.isIncognito,
                                contentDescriptionText = "Cat scratching head because page could not load"
                            )
                            Text(
                                text = "Hmm, couldn't open this page",
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = errText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        val retryUrl = pageErrorUrl ?: tab.url
                                        pageErrorMessage = null
                                        pageErrorUrl = null
                                        pageErrorCode = null
                                        existingSession?.loadUri(retryUrl)
                                    }
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Retry")
                                }
                                if (!(pageErrorUrl ?: tab.url).isBlank()) {
                                    OutlinedButton(
                                        onClick = { onSaveForLater(pageErrorUrl ?: tab.url) }
                                    ) {
                                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Save")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Site permission prompt (Geolocation, Notifications, DRM, Persistent Storage)
    pendingPermDialog?.let { perm ->
        AlertDialog(
            onDismissRequest = {
                perm.result.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
                pendingPermDialog = null
            },
            title = { Text("Permission request") },
            text = { Text("${perm.uri} wants to use ${perm.label}.") },
            confirmButton = {
                TextButton(onClick = {
                    perm.result.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW)
                    pendingPermDialog = null
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = {
                    perm.result.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
                    pendingPermDialog = null
                }) { Text("Deny") }
            }
        )
    }

    pendingMediaPerm?.let { media ->
        GeckoMediaPermissionDialog(
            pending = media,
            onAllow = {
                media.callback.grant(media.video, media.audio)
                pendingMediaPerm = null
            },
            onDeny = {
                media.callback.reject()
                pendingMediaPerm = null
            }
        )
    }

    pendingAuthPrompt?.let { auth ->
        GeckoAuthPromptDialog(
            pending = auth,
            onDismiss = {
                auth.result.complete(auth.prompt.dismiss())
                pendingAuthPrompt = null
            },
            onSubmit = { user, pass ->
                val resp = if (auth.passwordOnly) {
                    auth.prompt.confirm(pass)
                } else {
                    auth.prompt.confirm(user, pass)
                }
                auth.result.complete(resp)
                pendingAuthPrompt = null
            }
        )
    }

    pendingDateTimePrompt?.let { dt ->
        GeckoDateTimePromptDialog(
            pending = dt,
            onDismiss = {
                dt.result.complete(dt.prompt.dismiss())
                pendingDateTimePrompt = null
            },
            onConfirm = { formatted ->
                dt.result.complete(dt.prompt.confirm(formatted))
                pendingDateTimePrompt = null
            }
        )
    }

    // Native Material 3 dialogs for JavaScript alert, confirm, prompt, select, and repost confirmation
    when (val dlg = activePrompt) {
        is GeckoPromptDialog.Alert -> {
            AlertDialog(
                onDismissRequest = {
                    dlg.result.complete(dlg.prompt.dismiss())
                    activePrompt = null
                },
                title = if (dlg.title.isNotBlank()) ({ Text(dlg.title) }) else null,
                text = { Text(dlg.message) },
                confirmButton = {
                    TextButton(onClick = {
                        dlg.result.complete(dlg.prompt.dismiss())
                        activePrompt = null
                    }) { Text("OK") }
                }
            )
        }
        is GeckoPromptDialog.Confirm -> {
            AlertDialog(
                onDismissRequest = {
                    dlg.result.complete(dlg.prompt.dismiss())
                    activePrompt = null
                },
                title = if (dlg.title.isNotBlank()) ({ Text(dlg.title) }) else null,
                text = { Text(dlg.message) },
                confirmButton = {
                    TextButton(onClick = {
                        dlg.result.complete(dlg.prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE))
                        activePrompt = null
                    }) { Text("OK") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        dlg.result.complete(dlg.prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.NEGATIVE))
                        activePrompt = null
                    }) { Text("Cancel") }
                }
            )
        }
        is GeckoPromptDialog.TextInput -> {
            AlertDialog(
                onDismissRequest = {
                    dlg.result.complete(dlg.prompt.dismiss())
                    activePrompt = null
                },
                title = if (dlg.title.isNotBlank()) ({ Text(dlg.title) }) else null,
                text = {
                    OutlinedTextField(
                        value = textPromptValue,
                        onValueChange = { textPromptValue = it },
                        label = { Text(dlg.message.ifBlank { "Input" }) },
                        singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        dlg.result.complete(dlg.prompt.confirm(textPromptValue))
                        activePrompt = null
                    }) { Text("OK") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        dlg.result.complete(dlg.prompt.dismiss())
                        activePrompt = null
                    }) { Text("Cancel") }
                }
            )
        }
        is GeckoPromptDialog.SingleChoice -> {
            AlertDialog(
                onDismissRequest = {
                    dlg.result.complete(dlg.prompt.dismiss())
                    activePrompt = null
                },
                title = { Text(dlg.title) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        dlg.choices.take(25).forEach { choice ->
                            TextButton(
                                onClick = {
                                    dlg.result.complete(dlg.prompt.confirm(choice))
                                    activePrompt = null
                                },
                                enabled = !choice.disabled
                            ) {
                                Text(choice.label, textAlign = TextAlign.Start)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        dlg.result.complete(dlg.prompt.dismiss())
                        activePrompt = null
                    }) { Text("Cancel") }
                }
            )
        }
        is GeckoPromptDialog.BeforeUnload -> {
            AlertDialog(
                onDismissRequest = {
                    dlg.result.complete(dlg.prompt.dismiss())
                    activePrompt = null
                },
                title = { Text("Confirm form resubmission") },
                text = { Text("This page asks to resend form data. Continue?") },
                confirmButton = {
                    TextButton(onClick = {
                        dlg.result.complete(dlg.prompt.confirm(AllowOrDeny.ALLOW))
                        activePrompt = null
                    }) { Text("Continue") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        dlg.result.complete(dlg.prompt.confirm(AllowOrDeny.DENY))
                        activePrompt = null
                    }) { Text("Cancel") }
                }
            )
        }
        null -> Unit
    }
}

private fun describeWebError(code: Int): String = when (code) {
    WebRequestError.ERROR_OFFLINE -> "You appear to be offline. Check your internet connection."
    WebRequestError.ERROR_UNKNOWN_HOST -> "Server address could not be found."
    WebRequestError.ERROR_CONNECTION_REFUSED -> "The server refused the connection."
    WebRequestError.ERROR_NET_TIMEOUT -> "The connection timed out."
    WebRequestError.ERROR_SECURITY_SSL,
    WebRequestError.ERROR_SECURITY_BAD_CERT -> "Blocked due to an untrusted SSL certificate."
    WebRequestError.ERROR_HTTPS_ONLY -> "Blocked insecure HTTP connection (HTTPS-Only mode is enabled in Settings)."
    WebRequestError.ERROR_SAFEBROWSING_MALWARE_URI,
    WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI -> "Blocked by Safe Browsing for your protection."
    else -> "Unable to open this page right now (code $code)."
}
