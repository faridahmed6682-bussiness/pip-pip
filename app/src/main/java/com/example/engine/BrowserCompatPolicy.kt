package com.example.engine

import com.example.data.BrowserSettings
import com.example.data.FilteringMode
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
}
