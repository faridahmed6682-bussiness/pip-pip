package com.example.ui.components

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Environment
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.BrowserExtension
import com.example.data.BrowserSettings
import com.example.data.BrowserTab
import com.example.data.InternalUrls
import com.example.engine.ContentBlocker
import java.io.ByteArrayInputStream

object ChromeWebViewConfig {
    const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val WV_TOKEN_REGEX = Regex(";\\s*wv\\b")
    private val VERSION_TOKEN_REGEX = Regex("\\s+Version/\\d+(?:\\.\\d+)*")

    /**
     * Produces a Chrome-compatible User-Agent by stripping Android WebView's "; wv"
     * and "Version/X.X" markers while keeping the device's real Chromium version.
     */
    fun buildUserAgent(defaultUserAgent: String, isDesktopSite: Boolean): String {
        if (isDesktopSite) return DESKTOP_USER_AGENT
        val cleaned = defaultUserAgent
            .replace(WV_TOKEN_REGEX, "")
            .replace(VERSION_TOKEN_REGEX, "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        return cleaned.ifEmpty { defaultUserAgent }
    }
}

private sealed interface JsDialogState {
    data class Alert(val message: String, val result: JsResult) : JsDialogState
    data class Confirm(val message: String, val result: JsResult) : JsDialogState
    data class Prompt(val message: String, val defaultValue: String, val result: JsPromptResult) : JsDialogState
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewHost(
    tab: BrowserTab,
    settings: BrowserSettings,
    extensions: List<BrowserExtension>,
    blockerActive: Boolean,
    titaniumActive: Boolean,
    existingWebView: WebView?,
    onRegisterWebView: (String, WebView) -> Unit,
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
    onConsoleLog: (level: String, message: String, source: String, line: Int) -> Unit,
    onFindResult: (activeOrdinal: Int, count: Int) -> Unit,
    onDownloadNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestSettings = rememberUpdatedState(settings)
    val latestExtensions = rememberUpdatedState(extensions)
    val latestBlockerActive = rememberUpdatedState(blockerActive)
    val latestTitaniumActive = rememberUpdatedState(titaniumActive)
    val latestTab = rememberUpdatedState(tab)

    var fileChooserCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var jsDialog by remember { mutableStateOf<JsDialogState?>(null) }
    var promptText by remember { mutableStateOf("") }
    var customVideoView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        val callback = fileChooserCallback
        fileChooserCallback = null
        if (callback == null) return@rememberLauncherForActivityResult
        if (activityResult.resultCode != Activity.RESULT_OK || activityResult.data == null) {
            callback.onReceiveValue(null)
            return@rememberLauncherForActivityResult
        }
        val data = activityResult.data!!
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
        callback.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
    }

    DisposableEffect(Unit) {
        onDispose {
            fileChooserCallback?.onReceiveValue(null)
            fileChooserCallback = null
            when (val dlg = jsDialog) {
                is JsDialogState.Alert -> dlg.result.cancel()
                is JsDialogState.Confirm -> dlg.result.cancel()
                is JsDialogState.Prompt -> dlg.result.cancel()
                null -> Unit
            }
            jsDialog = null
        }
    }

    BackHandler(enabled = customVideoView != null) {
        customViewCallback?.onCustomViewHidden()
        customVideoView = null
        customViewCallback = null
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                // Re-attach cached WebView for instant Chrome-like tab switching with zero reload
                val reusable = existingWebView
                if (reusable != null) {
                    (reusable.parent as? ViewGroup)?.removeView(reusable)
                    reusable.layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    return@AndroidView reusable
                }

                WebView(context).apply {
                    val wv = this
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    onRegisterWebView(tab.id, wv)

                    configureWebView(
                        context = context,
                        webView = wv,
                        isIncognito = tab.isIncognito,
                        settings = latestSettings.value,
                        isDesktopSite = tab.isDesktopSite
                    )

                    setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
                        onFindResult(activeMatchOrdinal, numberOfMatches)
                    }

                    setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                        if (url.startsWith("blob:") || url.startsWith("data:")) {
                            onDownloadNotice("Client-side blob download isn't supported yet — try Open in Chrome tab.")
                            return@setDownloadListener
                        }
                        val currentSettings = latestSettings.value
                        val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                        if (currentSettings.externalDownloadManager && latestTitaniumActive.value) {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            val launched = runCatching { context.startActivity(intent) }.isSuccess
                            onDownloadNotice(
                                if (launched) "Handed off $fileName to external manager"
                                else "No external download manager found; using system downloader"
                            )
                            if (!launched) {
                                enqueueSystemDownload(context, url, userAgent, contentDisposition, mimetype, fileName)
                            }
                        } else {
                            runCatching {
                                enqueueSystemDownload(context, url, userAgent, contentDisposition, mimetype, fileName)
                                onDownloadNotice("Downloading $fileName")
                            }.onFailure {
                                onDownloadNotice("Download failed: ${it.message ?: "error"}")
                            }
                        }
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            onTabUpdated(
                                tab.id,
                                null,
                                null,
                                newProgress < 100,
                                newProgress,
                                view?.canGoBack(),
                                view?.canGoForward()
                            )
                        }

                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            if (!title.isNullOrBlank()) {
                                onTabUpdated(tab.id, null, title, null, null, null, null)
                            }
                        }

                        override fun onShowFileChooser(
                            webView: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>?,
                            fileChooserParams: FileChooserParams?
                        ): Boolean {
                            fileChooserCallback?.onReceiveValue(null)
                            fileChooserCallback = filePathCallback
                            val acceptTypes = fileChooserParams?.acceptTypes
                                ?.filter { it.isNotBlank() }
                                .orEmpty()
                            val allowMultiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE

                            val intent = runCatching { fileChooserParams?.createIntent() }.getOrNull()
                                ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                    type = if (acceptTypes.size == 1) acceptTypes.first() else "*/*"
                                    if (acceptTypes.size > 1) {
                                        putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes.toTypedArray())
                                    }
                                    if (allowMultiple) {
                                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                    }
                                }

                            return runCatching {
                                filePickerLauncher.launch(intent)
                                true
                            }.getOrElse {
                                fileChooserCallback?.onReceiveValue(null)
                                fileChooserCallback = null
                                onDownloadNotice("No file picker available on this device.")
                                false
                            }
                        }

                        override fun onJsAlert(
                            view: WebView?,
                            url: String?,
                            message: String?,
                            result: JsResult?
                        ): Boolean {
                            if (result == null) return false
                            jsDialog = JsDialogState.Alert(message.orEmpty(), result)
                            return true
                        }

                        override fun onJsConfirm(
                            view: WebView?,
                            url: String?,
                            message: String?,
                            result: JsResult?
                        ): Boolean {
                            if (result == null) return false
                            jsDialog = JsDialogState.Confirm(message.orEmpty(), result)
                            return true
                        }

                        override fun onJsPrompt(
                            view: WebView?,
                            url: String?,
                            message: String?,
                            defaultValue: String?,
                            result: JsPromptResult?
                        ): Boolean {
                            if (result == null) return false
                            promptText = defaultValue.orEmpty()
                            jsDialog = JsDialogState.Prompt(message.orEmpty(), defaultValue.orEmpty(), result)
                            return true
                        }

                        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                            if (view == null) {
                                callback?.onCustomViewHidden()
                                return
                            }
                            customVideoView = view
                            customViewCallback = callback
                        }

                        override fun onHideCustomView() {
                            customVideoView = null
                            customViewCallback?.onCustomViewHidden()
                            customViewCallback = null
                        }

                        override fun onCreateWindow(
                            view: WebView?,
                            isDialog: Boolean,
                            isUserGesture: Boolean,
                            resultMsg: Message?
                        ): Boolean {
                            if (view == null || resultMsg == null) return false
                            val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                            val tempWebView = WebView(view.context).apply {
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        popup: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val popupUrl = request?.url?.toString()
                                        if (!popupUrl.isNullOrBlank()) {
                                            view.loadUrl(popupUrl)
                                        }
                                        popup?.destroy()
                                        return true
                                    }
                                }
                            }
                            transport.webView = tempWebView
                            resultMsg.sendToTarget()
                            return true
                        }

                        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                            if (consoleMessage != null) {
                                onConsoleLog(
                                    consoleMessage.messageLevel().name,
                                    consoleMessage.message(),
                                    consoleMessage.sourceId() ?: "page",
                                    consoleMessage.lineNumber()
                                )
                            }
                            return super.onConsoleMessage(consoleMessage)
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val targetUri = request?.url ?: return false
                            val rawUrl = targetUri.toString()
                            val scheme = targetUri.scheme?.lowercase() ?: ""
                            if (scheme == "http" || scheme == "https" || scheme == "about") {
                                return false
                            }
                            // Handle intent:// URLs (heavily used by Facebook, Instagram, YouTube, etc.)
                            if (scheme == "intent") {
                                return runCatching {
                                    val parsed = Intent.parseUri(rawUrl, Intent.URI_INTENT_SCHEME).apply {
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
                                        view?.loadUrl(fallbackUrl)
                                    }
                                    true
                                }.getOrDefault(true)
                            }
                            // External schemes like fb://, whatsapp://, tel:, mailto:
                            return runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, targetUri).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                                true
                            }.getOrDefault(true)
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString() ?: return null
                            if (!reqUrl.startsWith("http")) return null
                            val pageHost = ContentBlocker.extractHost(latestTab.value.url)
                            val blocked = ContentBlocker.shouldBlock(
                                requestUrl = reqUrl,
                                pageHost = pageHost,
                                mode = latestSettings.value.filteringMode,
                                blockerEnabledForProfile = latestBlockerActive.value,
                                disabledHosts = latestSettings.value.disabledHosts,
                                isForMainFrame = request.isForMainFrame
                            )
                            onNetworkRequest(tab.id, reqUrl, blocked)
                            return if (blocked) {
                                // HTTP 204 No Content + CORS header prevents noisy MIME/CORS errors
                                WebResourceResponse(
                                    "text/plain",
                                    "utf-8",
                                    204,
                                    "No Content",
                                    mapOf(
                                        "X-PipPip-Blocked" to "1",
                                        "Access-Control-Allow-Origin" to "*"
                                    ),
                                    ByteArrayInputStream(ByteArray(0))
                                )
                            } else {
                                super.shouldInterceptRequest(view, request)
                            }
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            if (url != null && !InternalUrls.isInternal(url)) {
                                onTabUpdated(tab.id, url, null, true, 15, view?.canGoBack(), view?.canGoForward())
                            }
                            val s = latestSettings.value
                            if (s.doNotTrack) {
                                view?.evaluateJavascript(ContentBlocker.DO_NOT_TRACK_JS, null)
                            }
                            val webrtcJs = ContentBlocker.webRtcPolicyScript(s.webRtcPolicy)
                            if (webrtcJs.isNotEmpty()) {
                                view?.evaluateJavascript(webrtcJs, null)
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (view == null || url == null) return
                            onTabUpdated(
                                tab.id,
                                url,
                                view.title?.ifBlank { ContentBlocker.extractHost(url) },
                                false,
                                100,
                                view.canGoBack(),
                                view.canGoForward()
                            )
                            onPageVisited(tab.id, view.title ?: "", url)

                            val s = latestSettings.value
                            if (s.enhancedDarkMode && latestTitaniumActive.value) {
                                view.evaluateJavascript(ContentBlocker.ENHANCED_DARK_MODE_JS, null)
                            } else {
                                view.evaluateJavascript(ContentBlocker.REMOVE_DARK_MODE_JS, null)
                            }

                            // Run user-installed custom extension scripts honoring Incognito allowance
                            latestExtensions.value
                                .filter { it.enabled && it.customScript.isNotBlank() && (!tab.isIncognito || it.allowInIncognito) }
                                .forEach { ext ->
                                    view.evaluateJavascript(ext.customScript, null)
                                }
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true) {
                                onDownloadNotice("Could not load page: ${error?.description ?: "network error"}")
                            }
                        }

                        override fun onReceivedSslError(
                            view: WebView?,
                            handler: SslErrorHandler?,
                            error: SslError?
                        ) {
                            handler?.cancel()
                            onDownloadNotice("Blocked insecure SSL certificate.")
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?
                        ): Boolean {
                            onDownloadNotice("Page renderer restarted safely.")
                            view?.reload()
                            return true
                        }
                    }

                    if (!InternalUrls.isInternal(tab.url)) {
                        loadUrl(tab.url)
                    }
                }
            },
            update = { wv ->
                wv.settings.apply {
                    javaScriptEnabled = settings.javaScriptEnabled
                    domStorageEnabled = true
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
                    textZoom = 100
                    val expectedUa = ChromeWebViewConfig.buildUserAgent(
                        defaultUserAgent = WebSettings.getDefaultUserAgent(wv.context),
                        isDesktopSite = tab.isDesktopSite
                    )
                    if (userAgentString != expectedUa) {
                        userAgentString = expectedUa
                    }
                }
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(wv, !settings.blockThirdPartyCookies && !tab.isIncognito)
                val currentLoaded = wv.url
                if (!InternalUrls.isInternal(tab.url) && currentLoaded == null) {
                    wv.loadUrl(tab.url)
                }
            },
            onRelease = { wv ->
                (wv.parent as? ViewGroup)?.removeView(wv)
            }
        )

        // Fullscreen HTML5 video container overlay
        customVideoView?.let { videoView ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = {
                        (videoView.parent as? ViewGroup)?.removeView(videoView)
                        videoView
                    }
                )
            }
        }
    }

    // Native Material 3 dialogs for JavaScript alert(), confirm(), and prompt()
    when (val dlg = jsDialog) {
        is JsDialogState.Alert -> {
            AlertDialog(
                onDismissRequest = {
                    dlg.result.cancel()
                    jsDialog = null
                },
                text = { Text(dlg.message) },
                confirmButton = {
                    TextButton(onClick = {
                        dlg.result.confirm()
                        jsDialog = null
                    }) { Text("OK") }
                }
            )
        }
        is JsDialogState.Confirm -> {
            AlertDialog(
                onDismissRequest = {
                    dlg.result.cancel()
                    jsDialog = null
                },
                text = { Text(dlg.message) },
                confirmButton = {
                    TextButton(onClick = {
                        dlg.result.confirm()
                        jsDialog = null
                    }) { Text("OK") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        dlg.result.cancel()
                        jsDialog = null
                    }) { Text("Cancel") }
                }
            )
        }
        is JsDialogState.Prompt -> {
            AlertDialog(
                onDismissRequest = {
                    dlg.result.cancel()
                    jsDialog = null
                },
                text = {
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        label = { Text(dlg.message.ifBlank { "Input" }) },
                        singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        dlg.result.confirm(promptText)
                        jsDialog = null
                    }) { Text("OK") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        dlg.result.cancel()
                        jsDialog = null
                    }) { Text("Cancel") }
                }
            )
        }
        null -> Unit
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureWebView(
    context: Context,
    webView: WebView,
    isIncognito: Boolean,
    settings: BrowserSettings,
    isDesktopSite: Boolean
) {
    webView.settings.apply {
        javaScriptEnabled = settings.javaScriptEnabled
        domStorageEnabled = true
        @Suppress("DEPRECATION")
        databaseEnabled = true
        loadsImagesAutomatically = true
        mediaPlaybackRequiresUserGesture = false
        javaScriptCanOpenWindowsAutomatically = true
        setSupportMultipleWindows(true)

        useWideViewPort = true
        loadWithOverviewMode = true
        layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
        textZoom = 100
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false

        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        cacheMode = if (isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
        userAgentString = ChromeWebViewConfig.buildUserAgent(
            defaultUserAgent = WebSettings.getDefaultUserAgent(context),
            isDesktopSite = isDesktopSite
        )
        if (isIncognito) {
            @Suppress("DEPRECATION")
            saveFormData = false
        }
    }
    CookieManager.getInstance().setAcceptCookie(true)
    CookieManager.getInstance().setAcceptThirdPartyCookies(webView, !settings.blockThirdPartyCookies && !isIncognito)
}

private fun enqueueSystemDownload(
    context: Context,
    url: String,
    userAgent: String,
    contentDisposition: String,
    mimetype: String,
    fileName: String
) {
    val request = DownloadManager.Request(Uri.parse(url)).apply {
        setMimeType(mimetype)
        addRequestHeader("User-Agent", userAgent)
        setDescription("Downloading via Pip Pip")
        setTitle(fileName)
        setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
    }
    val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    dm.enqueue(request)
}
