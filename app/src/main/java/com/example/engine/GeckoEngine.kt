package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import com.example.data.BrowserSettings
import com.example.data.DohMode
import com.example.data.FilteringMode
import com.example.data.ThemeMode
import com.example.data.WebRtcPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Manages the process-wide Mozilla GeckoView engine, built-in Tracking Protection,
 * isolated Private (Incognito) browsing, and the CSP-safe WebExtension bridge.
 */
object GeckoEngine {

    private const val TAG = "GeckoEngine"
    private const val BRIDGE_LOCATION = "resource://android/assets/extensions/pip_pip_gecko_bridge/"
    private const val BRIDGE_ID = "pippip-bridge@farid.pippip"
    private const val NATIVE_APP_NAME = "pippip_bridge"

    @Volatile
    private var runtime: GeckoRuntime? = null

    @Volatile
    private var bridgeExtension: WebExtension? = null

    private val sessionPorts = ConcurrentHashMap<GeckoSession, WebExtension.Port>()
    private val sessionViews = ConcurrentHashMap<GeckoSession, WeakReference<GeckoView>>()
    private val sessionRequestedUrls = ConcurrentHashMap<GeckoSession, String>()
    private val pendingRequests = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val pendingSessionAttachments = ConcurrentHashMap.newKeySet<GeckoSession>()

    @Volatile
    private var bridgeObserverActive: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    fun markUrlRequested(session: GeckoSession, url: String) {
        if (url.isNotBlank()) sessionRequestedUrls[session] = url
    }

    fun clearUrlRequested(session: GeckoSession) {
        sessionRequestedUrls.remove(session)
    }

    fun wasUrlRequested(session: GeckoSession, url: String): Boolean {
        return sessionRequestedUrls[session] == url
    }

    fun preWarmRuntime(context: Context, initialSettings: BrowserSettings) {
        if (runtime != null) return
        runCatching { getOrCreateRuntime(context, initialSettings) }
            .onFailure { Log.w(TAG, "Idle GeckoRuntime pre-warm skipped", it) }
    }

    fun setBridgeObserverActive(active: Boolean) {
        if (bridgeObserverActive == active) return
        bridgeObserverActive = active
        val msg = JSONObject().put("cmd", "set_observer_active").put("active", active)
        val ports = sessionPorts.values.toList()
        if (ports.isEmpty()) return
        runOnMain {
            ports.forEach { port ->
                runCatching { port.postMessage(msg) }
            }
        }
    }

    fun getOrCreateRuntime(context: Context, initialSettings: BrowserSettings): GeckoRuntime {
        runtime?.let { return it }
        synchronized(this) {
            runtime?.let { return it }
            val resolvedDohUri = BrowserCompatPolicy.normalizeDohUri(initialSettings.dohUri)
            val runtimeSettings = GeckoRuntimeSettings.Builder()
                .contentBlocking(buildContentBlocking(initialSettings))
                .javaScriptEnabled(initialSettings.javaScriptEnabled)
                .preferredColorScheme(toGeckoColorScheme(initialSettings.themeMode))
                .globalPrivacyControlEnabled(initialSettings.doNotTrack)
                .allowInsecureConnections(BrowserCompatPolicy.toGeckoAllowInsecureConnections(initialSettings.httpsOnly))
                .trustedRecursiveResolverMode(BrowserCompatPolicy.toGeckoTrrMode(initialSettings.dohMode))
                .trustedRecursiveResolverUri(resolvedDohUri)
                .doubleTapZoomingEnabled(true)
                .loginAutofillEnabled(true)
                .lowMemoryDetection(true)
                .consoleOutput(false)
                .aboutConfigEnabled(false)
                .automaticFontSizeAdjustment(true)
                .build()
            val created = GeckoRuntime.create(context.applicationContext, runtimeSettings)
            runtime = created
            applyWebRtcPolicy(initialSettings.webRtcPolicy)
            installBridgeExtension(created)
            return created
        }
    }

    fun createSession(
        context: Context,
        settings: BrowserSettings,
        isIncognito: Boolean,
        isDesktopSite: Boolean
    ): GeckoSession {
        val rt = getOrCreateRuntime(context, settings)
        val sessionSettings = GeckoSessionSettings.Builder()
            .usePrivateMode(isIncognito)
            .userAgentMode(
                if (isDesktopSite) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            )
            .viewportMode(
                if (isDesktopSite) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
            )
            .suspendMediaWhenInactive(true)
            .allowJavascript(settings.javaScriptEnabled)
            .build()
        val session = GeckoSession(sessionSettings)
        session.open(rt)
        attachBridgeToSession(session)
        return session
    }

    fun applyRuntimeSettings(settings: BrowserSettings) {
        val rt = runtime ?: return
        runCatching {
            rt.settings.javaScriptEnabled = settings.javaScriptEnabled
            rt.settings.setPreferredColorScheme(toGeckoColorScheme(settings.themeMode))
            rt.settings.setGlobalPrivacyControl(settings.doNotTrack)
            rt.settings.setAllowInsecureConnections(
                BrowserCompatPolicy.toGeckoAllowInsecureConnections(settings.httpsOnly)
            )
            rt.settings.setTrustedRecursiveResolverMode(
                BrowserCompatPolicy.toGeckoTrrMode(settings.dohMode)
            )
            rt.settings.setTrustedRecursiveResolverUri(
                BrowserCompatPolicy.normalizeDohUri(settings.dohUri)
            )
            rt.settings.setDohAutoselectEnabled(settings.dohMode == DohMode.AUTO_FIRST)
            val cb = rt.settings.contentBlocking
            when (settings.filteringMode) {
                FilteringMode.OFF -> {
                    cb.setAntiTracking(ContentBlocking.AntiTracking.NONE)
                    cb.setCookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_ALL)
                    cb.setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.NONE)
                }
                FilteringMode.BASIC -> {
                    cb.setAntiTracking(
                        ContentBlocking.AntiTracking.CRYPTOMINING or
                            ContentBlocking.AntiTracking.FINGERPRINTING
                    )
                    cb.setCookieBehavior(
                        if (settings.blockThirdPartyCookies) ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS
                        else ContentBlocking.CookieBehavior.ACCEPT_ALL
                    )
                    cb.setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.DEFAULT)
                }
                FilteringMode.OPTIMAL -> {
                    cb.setAntiTracking(ContentBlocking.AntiTracking.DEFAULT)
                    cb.setCookieBehavior(
                        if (settings.blockThirdPartyCookies) ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
                        else ContentBlocking.CookieBehavior.ACCEPT_ALL
                    )
                    cb.setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.DEFAULT)
                }
                FilteringMode.COMPLETE -> {
                    cb.setAntiTracking(ContentBlocking.AntiTracking.STRICT)
                    cb.setCookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS)
                    cb.setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.STRICT)
                }
            }
            cb.setSafeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
        }.onFailure {
            Log.w(TAG, "Could not update runtime settings", it)
        }
        applyWebRtcPolicy(settings.webRtcPolicy)
    }

    /**
     * Applies real Gecko `media.peerconnection.ice.*` WebRTC IP-leak protection preferences
     * via GeckoPreferenceController on the main handler thread.
     */
    fun applyWebRtcPolicy(policy: WebRtcPolicy) {
        if (runtime == null) return
        val prefs = BrowserCompatPolicy.webRtcPrefsForPolicy(policy)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyWebRtcPrefsOnMain(prefs)
        } else {
            Handler(Looper.getMainLooper()).post { applyWebRtcPrefsOnMain(prefs) }
        }
    }

    @androidx.annotation.OptIn(ExperimentalGeckoViewApi::class)
    private fun applyWebRtcPrefsOnMain(prefs: BrowserCompatPolicy.WebRtcGeckoPrefs) {
        runCatching {
            val updates = listOf(
                GeckoPreferenceController.SetGeckoPreference.setBoolPref(
                    "media.peerconnection.ice.proxy_only_if_behind_proxy",
                    prefs.proxyOnlyIfBehindProxy,
                    GeckoPreferenceController.PREF_BRANCH_USER
                ),
                GeckoPreferenceController.SetGeckoPreference.setBoolPref(
                    "media.peerconnection.ice.no_host",
                    prefs.noHost,
                    GeckoPreferenceController.PREF_BRANCH_USER
                ),
                GeckoPreferenceController.SetGeckoPreference.setBoolPref(
                    "media.peerconnection.ice.default_address_only",
                    prefs.defaultAddressOnly,
                    GeckoPreferenceController.PREF_BRANCH_USER
                )
            )
            GeckoPreferenceController.setGeckoPrefs(updates)
        }.onFailure {
            Log.w(TAG, "Could not apply WebRTC ICE prefs", it)
        }
    }

    /**
     * Flushes session state and closes a background GeckoSession to free renderer RAM on
     * memory-constrained (e.g., 4 GB) devices. Caller should keep saved SessionState to restore later.
     */
    fun hibernateSession(session: GeckoSession) {
        runCatching {
            session.setActive(false)
            session.flushSessionState()
        }
        detachSession(session)
    }

    fun applySiteTrackingProtection(
        session: GeckoSession,
        url: String,
        settings: BrowserSettings,
        blockerActiveForTab: Boolean = true
    ) {
        runCatching {
            val enabled = BrowserCompatPolicy.isTrackingProtectionEnabled(
                url = url,
                settings = settings,
                blockerActiveForTab = blockerActiveForTab
            )
            session.settings.useTrackingProtection = enabled
        }
    }

    private fun toGeckoColorScheme(themeMode: ThemeMode): Int = when (themeMode) {
        ThemeMode.DARK -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
        ThemeMode.LIGHT -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
        ThemeMode.SYSTEM -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
    }

    fun applyDesktopMode(session: GeckoSession, isDesktopSite: Boolean) {
        runCatching {
            session.settings.userAgentMode =
                if (isDesktopSite) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            session.settings.viewportMode =
                if (isDesktopSite) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
            session.reload()
        }
    }

    fun clearAllBrowsingData() {
        val rt = runtime ?: return
        runCatching {
            rt.storageController.clearData(StorageController.ClearFlags.ALL)
        }
    }

    fun registerView(session: GeckoSession, view: GeckoView) {
        sessionViews[session] = WeakReference(view)
    }

    fun unregisterView(view: GeckoView) {
        sessionViews.entries.removeIf { it.value.get() === view || it.value.get() == null }
    }

    /**
     * Captures a scaled-down JPEG screenshot of the active GeckoView viewport on the Main thread
     * for hybrid vision fallback when DOM-only navigation gets stuck or occluded.
     */
    suspend fun captureViewportJpegBase64(
        session: GeckoSession,
        scale: Float = 0.5f,
        jpegQuality: Int = 60,
        timeoutMs: Long = 2500L
    ): String? {
        val view = sessionViews[session]?.get() ?: return null
        val rawBitmap: Bitmap = withContext(Dispatchers.Main.immediate) {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine<Bitmap?> { cont ->
                    runCatching {
                        view.capturePixels().accept(
                            { bmp -> if (cont.isActive) cont.resume(bmp) },
                            { _ -> if (cont.isActive) cont.resume(null) }
                        )
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        } ?: return null

        return withContext(Dispatchers.Default) {
            runCatching {
                val safeScale = scale.coerceIn(0.25f, 1.0f)
                val targetW = (rawBitmap.width * safeScale).toInt().coerceAtLeast(1)
                val targetH = (rawBitmap.height * safeScale).toInt().coerceAtLeast(1)
                val scaled = if (safeScale < 0.99f && rawBitmap.width > 1 && rawBitmap.height > 1) {
                    Bitmap.createScaledBitmap(rawBitmap, targetW, targetH, true).also {
                        if (it !== rawBitmap) rawBitmap.recycle()
                    }
                } else {
                    rawBitmap
                }
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(35, 85), out)
                scaled.recycle()
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            }.getOrNull()
        }
    }

    fun detachSession(session: GeckoSession) {
        pendingSessionAttachments.remove(session)
        sessionViews.remove(session)
        sessionRequestedUrls.remove(session)
        sessionPorts.remove(session)?.disconnect()
        runCatching { session.close() }
    }

    fun hasBridgePort(session: GeckoSession): Boolean = sessionPorts.containsKey(session)

    suspend fun sendBridgeCommand(
        session: GeckoSession,
        cmd: String,
        args: JSONObject = JSONObject(),
        timeoutMs: Long = 5000L
    ): JSONObject? {
        val port = sessionPorts[session] ?: run {
            val waitBudgetMs = minOf(1500L, (timeoutMs / 2L).coerceAtLeast(300L))
            var waited = 0L
            var found: WebExtension.Port? = null
            while (waited < waitBudgetMs) {
                delay(100L)
                waited += 100L
                found = sessionPorts[session]
                if (found != null) break
            }
            found
        }
        if (port == null) {
            Log.w(TAG, "Bridge port not connected for command: $cmd")
            return null
        }
        val reqId = UUID.randomUUID().toString()
        val message = JSONObject().apply {
            put("reqId", reqId)
            put("cmd", cmd)
            val keys = args.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                put(k, args.get(k))
            }
        }
        val deferred = CompletableDeferred<JSONObject>()
        pendingRequests[reqId] = deferred
        return try {
            // WebExtension.Port.postMessage is @UiThread; calling it on Dispatchers.IO fails silently.
            withContext(Dispatchers.Main.immediate) {
                port.postMessage(message)
            }
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Bridge command failed: $cmd", t)
            null
        } finally {
            pendingRequests.remove(reqId)
        }
    }

    private fun buildContentBlocking(settings: BrowserSettings): ContentBlocking.Settings {
        val antiTracking = when (settings.filteringMode) {
            FilteringMode.OFF -> ContentBlocking.AntiTracking.NONE
            FilteringMode.BASIC ->
                ContentBlocking.AntiTracking.CRYPTOMINING or
                    ContentBlocking.AntiTracking.FINGERPRINTING
            FilteringMode.OPTIMAL -> ContentBlocking.AntiTracking.DEFAULT
            FilteringMode.COMPLETE -> ContentBlocking.AntiTracking.STRICT
        }
        val cookieBehavior = if (settings.blockThirdPartyCookies && settings.filteringMode != FilteringMode.OFF) {
            ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
        } else {
            ContentBlocking.CookieBehavior.ACCEPT_ALL
        }
        val etpLevel = when (settings.filteringMode) {
            FilteringMode.OFF -> ContentBlocking.EtpLevel.NONE
            FilteringMode.COMPLETE -> ContentBlocking.EtpLevel.STRICT
            else -> ContentBlocking.EtpLevel.DEFAULT
        }
        return ContentBlocking.Settings.Builder()
            .antiTracking(antiTracking)
            .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
            .cookieBehavior(cookieBehavior)
            .enhancedTrackingProtectionLevel(etpLevel)
            .build()
    }

    private fun installBridgeExtension(rt: GeckoRuntime) {
        rt.webExtensionController
            .ensureBuiltIn(BRIDGE_LOCATION, BRIDGE_ID)
            .accept(
                { ext ->
                    if (ext != null) {
                        bridgeExtension = ext
                        pendingSessionAttachments.forEach { session ->
                            registerMessageDelegate(session, ext)
                        }
                        pendingSessionAttachments.clear()
                    }
                },
                { err ->
                    Log.e(TAG, "Failed to install Gecko bridge extension", err)
                }
            )
    }

    private fun attachBridgeToSession(session: GeckoSession) {
        val ext = bridgeExtension
        if (ext != null) {
            registerMessageDelegate(session, ext)
        } else {
            pendingSessionAttachments.add(session)
        }
    }

    private fun registerMessageDelegate(session: GeckoSession, ext: WebExtension) {
        runCatching {
            session.webExtensionController.setMessageDelegate(
                ext,
                object : WebExtension.MessageDelegate {
                    override fun onConnect(port: WebExtension.Port) {
                        sessionPorts[session] = port
                        port.setDelegate(object : WebExtension.PortDelegate {
                            override fun onPortMessage(message: Any, port: WebExtension.Port) {
                                val obj = message as? JSONObject ?: return
                                val reqId = obj.optString("reqId")
                                val payload = obj.optJSONObject("payload") ?: JSONObject()
                                if (reqId.isNotEmpty()) {
                                    pendingRequests.remove(reqId)?.complete(payload)
                                }
                            }

                            override fun onDisconnect(port: WebExtension.Port) {
                                sessionPorts.remove(session, port)
                            }
                        })
                        if (bridgeObserverActive) {
                            runCatching {
                                port.postMessage(JSONObject().put("cmd", "set_observer_active").put("active", true))
                            }
                        }
                    }

                    override fun onMessage(
                        nativeApp: String,
                        message: Any,
                        sender: WebExtension.MessageSender
                    ): GeckoResult<Any>? {
                        return null
                    }
                },
                NATIVE_APP_NAME
            )
        }.onFailure {
            Log.w(TAG, "Failed to register message delegate on session", it)
        }
    }
}
