package com.example.ui.components

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.os.Message
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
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

    AndroidView(
        modifier = modifier.fillMaxSize(),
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
                        val scheme = targetUri.scheme?.lowercase() ?: ""
                        if (scheme == "http" || scheme == "https" || scheme == "about") {
                            return false
                        }
                        return runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, targetUri).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                            true
                        }.getOrDefault(false)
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
                            disabledHosts = latestSettings.value.disabledHosts
                        )
                        onNetworkRequest(tab.id, reqUrl, blocked)
                        return if (blocked) {
                            // Use HTTP 204 No Content instead of 200 text/plain to avoid SPA MIME errors
                            WebResourceResponse(
                                "text/plain",
                                "utf-8",
                                204,
                                "No Content",
                                mapOf("X-PipPip-Blocked" to "1"),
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
            // Detach cleanly when switching tabs so cached WebView can re-attach instantaneously
            (wv.parent as? ViewGroup)?.removeView(wv)
        }
    )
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
        // Modern SPAs (ChatGPT, Google AI Studio, Next.js, Angular) crash to a blank screen
        // if DOM storage is disabled. Always enable it; clear Incognito cache/history on tab close.
        domStorageEnabled = true
        @Suppress("DEPRECATION")
        databaseEnabled = true
        loadsImagesAutomatically = true
        mediaPlaybackRequiresUserGesture = false
        javaScriptCanOpenWindowsAutomatically = true
        setSupportMultipleWindows(true)

        // Chrome Mobile parity for <meta name="viewport">, CSS flex/grid, and fixed sidebars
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
