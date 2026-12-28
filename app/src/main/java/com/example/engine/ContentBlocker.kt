package com.example.engine

import android.net.Uri
import com.example.data.FilteringMode
import com.example.data.WebRtcPolicy

object ContentBlocker {

    private val basicBlockedDomains = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "ads.yahoo.com",
        "adnxs.com",
        "criteo.com",
        "taboola.com",
        "outbrain.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "exoclick.com",
        "coinhive.com",
        "coin-hive.com",
        "cryptoloot.pro",
        "jsecoin.com",
        "minero.cc"
    )

    private val optimalExtraDomains = setOf(
        "google-analytics.com",
        "googletagmanager.com",
        "analytics.google.com",
        "connect.facebook.net",
        "pixel.facebook.com",
        "bat.bing.com",
        "sc-static.net",
        "analytics.tiktok.com",
        "ads-twitter.com",
        "scorecardresearch.com",
        "quantserve.com",
        "hotjar.com",
        "mixpanel.com",
        "segment.io",
        "segment.com",
        "amplitude.com",
        "newrelic.com",
        "nr-data.net",
        "bugsnag.com",
        "clarity.ms",
        "fullstory.com",
        "mouseflow.com",
        "crazyegg.com",
        "amazon-adsystem.com",
        "media.net",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "casalemedia.com",
        "moatads.com"
    )

    private val completeExtraKeywords = listOf(
        "/telemetry",
        "/beacon",
        "/pagead/",
        "/ads/track",
        "/pixel.gif",
        "/collect?",
        "/matomo.js",
        "/analytics.js"
    )

    fun extractHost(url: String): String {
        return runCatching {
            val host = java.net.URI(url).host ?: Uri.parse(url).host ?: ""
            host.lowercase().removePrefix("www.")
        }.getOrDefault("")
    }

    fun shouldBlock(
        requestUrl: String,
        pageHost: String,
        mode: FilteringMode,
        blockerEnabledForProfile: Boolean,
        disabledHosts: Set<String>,
        isForMainFrame: Boolean = false
    ): Boolean {
        if (isForMainFrame) return false
        if (!blockerEnabledForProfile) return false
        if (mode == FilteringMode.OFF) return false
        if (pageHost.isNotEmpty() && disabledHosts.contains(pageHost)) return false

        val host = extractHost(requestUrl)
        if (host.isEmpty()) return false

        // Never break first-party companion scripts (e.g. connect.facebook.net on facebook.com)
        if (isFirstPartyCompanion(pageHost = pageHost, requestHost = host)) return false

        if (mode.level >= FilteringMode.BASIC.level) {
            if (matchesDomain(host, basicBlockedDomains)) return true
        }
        if (mode.level >= FilteringMode.OPTIMAL.level) {
            if (matchesDomain(host, optimalExtraDomains)) return true
        }
        if (mode.level >= FilteringMode.COMPLETE.level) {
            val lowerUrl = requestUrl.lowercase()
            if (completeExtraKeywords.any { lowerUrl.contains(it) }) return true
        }
        return false
    }

    private fun isFirstPartyCompanion(pageHost: String, requestHost: String): Boolean {
        if (pageHost.isEmpty()) return false
        if (requestHost == pageHost || requestHost.endsWith(".$pageHost")) return true

        val onMetaSite = isSubdomainOrExact(pageHost, "facebook.com") ||
            isSubdomainOrExact(pageHost, "fb.com") ||
            isSubdomainOrExact(pageHost, "messenger.com") ||
            isSubdomainOrExact(pageHost, "instagram.com")
        if (onMetaSite && isSubdomainOrExact(requestHost, "connect.facebook.net")) {
            return true
        }
        return false
    }

    private fun isSubdomainOrExact(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }

    private fun matchesDomain(host: String, blockList: Set<String>): Boolean {
        if (blockList.contains(host)) return true
        return blockList.any { blocked -> host.endsWith(".$blocked") }
    }

    /**
     * Requests native dark rendering via CSS color-scheme without applying filter on <html>,
     * which would otherwise create a containing block that breaks position:fixed drawers/sidebars.
     */
    const val ENHANCED_DARK_MODE_JS = """
        (function() {
            var id = '__pippip_dark_mode_style__';
            if (document.getElementById(id)) return;
            var style = document.createElement('style');
            style.id = id;
            style.textContent = ':root { color-scheme: dark !important; } html, body { background-color: #14161a; }';
            (document.head || document.documentElement).appendChild(style);
        })();
    """

    const val REMOVE_DARK_MODE_JS = """
        (function() {
            var el = document.getElementById('__pippip_dark_mode_style__') || document.getElementById('__munsi_dark_mode_style__');
            if (el) el.remove();
        })();
    """

    /**
     * Applies WebRTC IP policy hint at JS layer inside WebView pages.
     */
    fun webRtcPolicyScript(policy: WebRtcPolicy): String {
        return when (policy) {
            WebRtcPolicy.DISABLE_NON_PROXIED_UDP -> """
                (function() {
                    if (window.__munsiWebRtcPatched) return;
                    window.__munsiWebRtcPatched = true;
                    const OrigPC = window.RTCPeerConnection || window.webkitRTCPeerConnection;
                    if (!OrigPC) return;
                    window.RTCPeerConnection = function(config, constraints) {
                        const safeConfig = Object.assign({}, config || {}, { iceTransportPolicy: 'relay' });
                        return new OrigPC(safeConfig, constraints);
                    };
                    window.RTCPeerConnection.prototype = OrigPC.prototype;
                    if (window.webkitRTCPeerConnection) window.webkitRTCPeerConnection = window.RTCPeerConnection;
                })();
            """.trimIndent()
            WebRtcPolicy.DEFAULT_PUBLIC_INTERFACE_ONLY -> """
                (function() {
                    if (window.__munsiWebRtcPatched) return;
                    window.__munsiWebRtcPatched = true;
                    const OrigPC = window.RTCPeerConnection || window.webkitRTCPeerConnection;
                    if (!OrigPC) return;
                    window.RTCPeerConnection = function(config, constraints) {
                        const safeConfig = Object.assign({}, config || {}, { iceCandidatePoolSize: 0 });
                        return new OrigPC(safeConfig, constraints);
                    };
                    window.RTCPeerConnection.prototype = OrigPC.prototype;
                })();
            """.trimIndent()
            WebRtcPolicy.DEFAULT -> ""
        }
    }

    const val DO_NOT_TRACK_JS = """
        (function() {
            try {
                Object.defineProperty(navigator, 'doNotTrack', { get: function() { return '1'; } });
                Object.defineProperty(window, 'doNotTrack', { get: function() { return '1'; } });
            } catch (e) {}
        })();
    """
}
