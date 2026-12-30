package com.example.engine

import com.example.data.BrowserSettings
import com.example.data.BrowserTab
import com.example.data.DohMode
import com.example.data.DohProvider
import com.example.data.FilteringMode
import com.example.data.InternalUrls
import com.example.data.WebRtcPolicy
import java.net.URI

/**
 * Pure-Kotlin browser compatibility helpers shared by GeckoEngine, GeckoBrowserHost,
 * and JVM unit tests:
 *  - Smart popup policy (allows Google/OAuth/payment & same-site target=_blank popups, blocks ad pop-unders)
 *  - Per-site Tracking Protection exception matching
 *  - Safe download filename sanitization
 */
object BrowserCompatPolicy {

    private val blockedPopupDomains = setOf(
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "exoclick.com",
        "clickadu.com",
        "hilltopads.net",
        "juicyads.com",
        "adsterra.com",
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "adnxs.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com"
    )

    private val authAndPaymentDomains = setOf(
        "accounts.google.com",
        "accounts.youtube.com",
        "myaccount.google.com",
        "appleid.apple.com",
        "login.microsoftonline.com",
        "login.live.com",
        "account.live.com",
        "auth0.com",
        "okta.com",
        "checkout.stripe.com",
        "js.stripe.com",
        "paypal.com",
        "sandbox.paypal.com",
        "securepay.sslcommerz.com",
        "sandbox.sslcommerz.com",
        "tokenized.pay.bka.sh",
        "payment.bkash.com",
        "checkout.pay.bka.sh",
        "nagad.com.bd",
        "api.mynagad.com"
    )

    private val authPathHints = listOf(
        "/oauth",
        "/o/oauth2",
        "/signin",
        "/sign-in",
        "/login",
        "/log-in",
        "/sso",
        "/dialog/oauth",
        "/auth/",
        "/checkout"
    )

    fun extractHostPure(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            val host = URI(trimmed).host ?: return@runCatching ""
            host.lowercase().removePrefix("www.")
        }.getOrDefault("")
    }

    fun isSameSite(hostA: String, hostB: String): Boolean {
        val a = hostA.lowercase().removePrefix("www.")
        val b = hostB.lowercase().removePrefix("www.")
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        val rootA = registrableDomain(a)
        val rootB = registrableDomain(b)
        return rootA.isNotEmpty() && rootA == rootB
    }

    private fun registrableDomain(host: String): String {
        val parts = host.split('.').filter { it.isNotEmpty() }
        if (parts.size <= 2) return host
        val lastTwo = "${parts[parts.size - 2]}.${parts.last()}"
        // Handle common 2-level ccTLDs (e.g. .com.bd, .co.uk, .com.au)
        val isTwoLevelTld = lastTwo in setOf("com.bd", "gov.bd", "edu.bd", "co.uk", "org.uk", "com.au", "co.in", "co.jp")
        return if (isTwoLevelTld && parts.size >= 3) {
            parts.takeLast(3).joinToString(".")
        } else {
            lastTwo
        }
    }

    fun isBlockedPopupDomain(host: String): Boolean {
        val clean = host.lowercase().removePrefix("www.")
        if (clean.isEmpty()) return false
        return blockedPopupDomains.any { clean == it || clean.endsWith(".$it") }
    }

    fun isAuthOrPaymentUrl(url: String, host: String = extractHostPure(url)): Boolean {
        val cleanHost = host.lowercase().removePrefix("www.")
        if (cleanHost.isNotEmpty() && authAndPaymentDomains.any { cleanHost == it || cleanHost.endsWith(".$it") }) {
            return true
        }
        val lower = url.lowercase()
        return authPathHints.any { lower.contains(it) }
    }

    /**
     * Decides whether a `window.open` / `target=_blank` popup session should be allowed.
     *  - Always allows when user turned off popup blocking.
     *  - Always allows `about:blank` / empty URI (used by Google Sign-In & payment JS redirects).
     *  - Always blocks known ad / pop-under domains.
     *  - Always allows OAuth / SSO / payment / same-site links.
     */
    fun shouldAllowNewSession(
        targetUri: String,
        openerUri: String,
        blockPopups: Boolean
    ): Boolean {
        if (!blockPopups) return true
        val trimmed = targetUri.trim()
        if (trimmed.isEmpty() || trimmed.equals("about:blank", ignoreCase = true)) {
            return true
        }
        val lower = trimmed.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return false
        }
        val targetHost = extractHostPure(trimmed)
        if (isBlockedPopupDomain(targetHost)) return false
        if (isAuthOrPaymentUrl(trimmed, targetHost)) return true
        val openerHost = extractHostPure(openerUri)
        if (isSameSite(targetHost, openerHost)) return true
        // Allow genuine user-initiated external http(s) target=_blank tabs; ad pop-unders were denied above
        return true
    }

    /**
     * Computes whether GeckoView's per-session Tracking Protection should be enabled for [url].
     */
    fun isTrackingProtectionEnabled(
        url: String,
        settings: BrowserSettings,
        blockerActiveForTab: Boolean = true
    ): Boolean {
        if (!blockerActiveForTab) return false
        if (settings.filteringMode == FilteringMode.OFF) return false
        val host = extractHostPure(url)
        if (host.isEmpty()) return true
        return settings.disabledHosts.none { disabled ->
            val clean = disabled.lowercase().removePrefix("www.")
            clean.isNotEmpty() && (host == clean || host.endsWith(".$clean"))
        }
    }

    fun sanitizeDownloadFileName(rawName: String, fallback: String = "download.bin"): String {
        val base = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace("..", "_")
            .replace(Regex("""[<>:"|?*\u0000-\u001F]"""), "_")
            .trim()
            .trim('.')
        return if (base.none { it.isLetterOrDigit() }) fallback else base.take(120)
    }

    /**
     * Maps Pip Pip's HTTPS-Only toggle to GeckoRuntimeSettings.allowInsecureConnections values
     * (0 = ALLOW_ALL, 2 = HTTPS_ONLY).
     */
    fun toGeckoAllowInsecureConnections(httpsOnly: Boolean): Int {
        return if (httpsOnly) GECKO_HTTPS_ONLY else GECKO_ALLOW_ALL
    }

    /**
     * Maps Pip Pip's DoH mode to GeckoRuntimeSettings TRR constants
     * (0 = TRR_MODE_OFF, 2 = TRR_MODE_FIRST, 3 = TRR_MODE_ONLY).
     */
    fun toGeckoTrrMode(dohMode: DohMode): Int = when (dohMode) {
        DohMode.OFF -> GECKO_TRR_MODE_OFF
        DohMode.AUTO_FIRST -> GECKO_TRR_MODE_FIRST
        DohMode.STRICT_ONLY -> GECKO_TRR_MODE_ONLY
    }

    /**
     * Validates and normalizes a DNS-over-HTTPS resolver URL. Only https:// URLs with a host are accepted.
     */
    fun normalizeDohUri(rawUri: String): String {
        val trimmed = rawUri.trim()
        if (trimmed.isEmpty()) return DohProvider.CLOUDFLARE.uri
        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return DohProvider.CLOUDFLARE.uri
        val scheme = parsed.scheme?.lowercase().orEmpty()
        if (scheme != "https" || parsed.host.isNullOrBlank()) return DohProvider.CLOUDFLARE.uri
        return trimmed
    }

    fun isValidDohUri(rawUri: String): Boolean {
        val trimmed = rawUri.trim()
        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return false
        return parsed.scheme?.equals("https", ignoreCase = true) == true && !parsed.host.isNullOrBlank()
    }

    data class WebRtcGeckoPrefs(
        val proxyOnlyIfBehindProxy: Boolean,
        val noHost: Boolean,
        val defaultAddressOnly: Boolean
    )

    /**
     * Maps WebRtcPolicy to Firefox/GeckoView `media.peerconnection.ice.*` preference values.
     */
    fun webRtcPrefsForPolicy(policy: WebRtcPolicy): WebRtcGeckoPrefs = when (policy) {
        WebRtcPolicy.DISABLE_NON_PROXIED_UDP -> WebRtcGeckoPrefs(
            proxyOnlyIfBehindProxy = true,
            noHost = true,
            defaultAddressOnly = true
        )
        WebRtcPolicy.DEFAULT_PUBLIC_INTERFACE_ONLY -> WebRtcGeckoPrefs(
            proxyOnlyIfBehindProxy = false,
            noHost = true,
            defaultAddressOnly = true
        )
        WebRtcPolicy.DEFAULT -> WebRtcGeckoPrefs(
            proxyOnlyIfBehindProxy = false,
            noHost = false,
            defaultAddressOnly = false
        )
    }

    /**
     * Computes which background tab IDs should be hibernated under Android `onTrimMemory(level)`.
     * Never hibernates the active tab, loading tabs, internal chrome:// tabs, or protected tabs.
     * Targets smooth behavior on 4 GB RAM devices by releasing oldest inactive tabs first.
     */
    fun selectTabsToHibernate(
        tabs: List<BrowserTab>,
        activeTabId: String,
        trimLevel: Int,
        sessionTabIds: Set<String>,
        protectedTabIds: Set<String> = emptySet()
    ): List<String> {
        val maxWarmBackgroundTabs = when {
            trimLevel >= TRIM_LEVEL_COMPLETE -> 0
            trimLevel >= TRIM_LEVEL_MODERATE -> 0
            trimLevel >= TRIM_LEVEL_UI_HIDDEN -> 1
            trimLevel >= TRIM_LEVEL_RUNNING_CRITICAL -> 0
            trimLevel >= TRIM_LEVEL_RUNNING_LOW -> 1
            trimLevel >= TRIM_LEVEL_RUNNING_MODERATE -> 2
            else -> return emptyList()
        }

        val candidates = tabs
            .filter { tab ->
                tab.id != activeTabId &&
                    tab.id in sessionTabIds &&
                    tab.id !in protectedTabIds &&
                    !tab.isHibernated &&
                    !tab.isLoading &&
                    !InternalUrls.isInternal(tab.url) &&
                    tab.url != "about:blank"
            }
            .sortedBy { it.lastActiveAt }

        val excessCount = (candidates.size - maxWarmBackgroundTabs).coerceAtLeast(0)
        return candidates.take(excessCount).map { it.id }
    }

    /**
     * Enforces a steady-state warm background session cap (default 2) on tab switches
     * so low-RAM devices (e.g., 4 GB) avoid holding too many live Gecko renderers.
     */
    fun selectWarmTabsToHibernate(
        tabs: List<BrowserTab>,
        activeTabId: String,
        sessionTabIds: Set<String>,
        maxWarmBackgroundTabs: Int = DEFAULT_MAX_WARM_BG_SESSIONS,
        protectedTabIds: Set<String> = emptySet()
    ): List<String> {
        val cap = maxWarmBackgroundTabs.coerceAtLeast(0)
        val candidates = tabs
            .filter { tab ->
                tab.id != activeTabId &&
                    tab.id in sessionTabIds &&
                    tab.id !in protectedTabIds &&
                    !tab.isHibernated &&
                    !tab.isLoading &&
                    !InternalUrls.isInternal(tab.url) &&
                    tab.url != "about:blank"
            }
            .sortedBy { it.lastActiveAt }

        val excessCount = (candidates.size - cap).coerceAtLeast(0)
        return candidates.take(excessCount).map { it.id }
    }

    const val DEFAULT_MAX_WARM_BG_SESSIONS = 2

    const val GECKO_ALLOW_ALL = 0
    const val GECKO_HTTPS_ONLY = 2
    const val GECKO_TRR_MODE_OFF = 0
    const val GECKO_TRR_MODE_FIRST = 2
    const val GECKO_TRR_MODE_ONLY = 3

    // Match ComponentCallbacks2 constants without importing Android framework into JVM unit tests
    private const val TRIM_LEVEL_RUNNING_MODERATE = 5
    private const val TRIM_LEVEL_RUNNING_LOW = 10
    private const val TRIM_LEVEL_RUNNING_CRITICAL = 15
    private const val TRIM_LEVEL_UI_HIDDEN = 20
    private const val TRIM_LEVEL_MODERATE = 60
    private const val TRIM_LEVEL_COMPLETE = 80
}
