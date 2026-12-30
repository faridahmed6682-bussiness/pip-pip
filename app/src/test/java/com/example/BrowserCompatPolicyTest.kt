package com.example

import com.example.data.BrowserSettings
import com.example.data.BrowserTab
import com.example.data.DohMode
import com.example.data.DohProvider
import com.example.data.FilteringMode
import com.example.data.InternalUrls
import com.example.data.WebRtcPolicy
import com.example.engine.BrowserCompatPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserCompatPolicyTest {

    @Test
    fun shouldAllowNewSession_allowsGoogleOAuthPaymentsAndBlankRedirect() {
        assertTrue(BrowserCompatPolicy.shouldAllowNewSession("about:blank", "https://example.com", blockPopups = true))
        assertTrue(BrowserCompatPolicy.shouldAllowNewSession("", "https://example.com", blockPopups = true))
        assertTrue(
            BrowserCompatPolicy.shouldAllowNewSession(
                "https://accounts.google.com/o/oauth2/v2/auth?client_id=abc",
                "https://example.com",
                blockPopups = true
            )
        )
        assertTrue(
            BrowserCompatPolicy.shouldAllowNewSession(
                "https://securepay.sslcommerz.com/gwprocess/v4/api.php",
                "https://shop.com.bd",
                blockPopups = true
            )
        )
        assertTrue(
            BrowserCompatPolicy.shouldAllowNewSession(
                "https://checkout.stripe.com/c/pay/cs_test",
                "https://example.com",
                blockPopups = true
            )
        )
    }

    @Test
    fun shouldAllowNewSession_blocksAdPopundersWhenEnabled() {
        assertFalse(
            BrowserCompatPolicy.shouldAllowNewSession(
                "https://srv.popads.net/pop.php",
                "https://news.example.com",
                blockPopups = true
            )
        )
        assertFalse(
            BrowserCompatPolicy.shouldAllowNewSession(
                "https://track.doubleclick.net/click",
                "https://example.com",
                blockPopups = true
            )
        )
        // Allowed only when user explicitly turns popup blocking off
        assertTrue(
            BrowserCompatPolicy.shouldAllowNewSession(
                "https://srv.popads.net/pop.php",
                "https://news.example.com",
                blockPopups = false
            )
        )
    }

    @Test
    fun isSameSite_handlesSubdomainsAndTwoLevelCcTlds() {
        assertTrue(BrowserCompatPolicy.isSameSite("www.example.com", "sub.example.com"))
        assertTrue(BrowserCompatPolicy.isSameSite("pay.shop.com.bd", "www.shop.com.bd"))
        assertFalse(BrowserCompatPolicy.isSameSite("a.com.bd", "b.com.bd"))
    }

    @Test
    fun isTrackingProtectionEnabled_respectsDisabledHostsAndFilteringMode() {
        val settings = BrowserSettings(
            filteringMode = FilteringMode.OPTIMAL,
            disabledHosts = setOf("bank.example.com", "docs.local")
        )
        assertFalse(BrowserCompatPolicy.isTrackingProtectionEnabled("https://bank.example.com/login", settings))
        assertFalse(BrowserCompatPolicy.isTrackingProtectionEnabled("https://sub.bank.example.com/home", settings))
        assertTrue(BrowserCompatPolicy.isTrackingProtectionEnabled("https://news.example.com/", settings))
        assertFalse(
            BrowserCompatPolicy.isTrackingProtectionEnabled(
                "https://news.example.com/",
                settings.copy(filteringMode = FilteringMode.OFF)
            )
        )
        assertFalse(
            BrowserCompatPolicy.isTrackingProtectionEnabled(
                "https://news.example.com/",
                settings,
                blockerActiveForTab = false
            )
        )
    }

    @Test
    fun sanitizeDownloadFileName_removesTraversalAndInvalidChars() {
        assertEquals("report_2026.pdf", BrowserCompatPolicy.sanitizeDownloadFileName("dir/sub/report_2026.pdf"))
        assertEquals("file_name_.png", BrowserCompatPolicy.sanitizeDownloadFileName("file:name*.png"))
        assertEquals("download.bin", BrowserCompatPolicy.sanitizeDownloadFileName("..."))
    }

    @Test
    fun geckoSecurityMappings_matchExpectedConstants() {
        assertEquals(BrowserCompatPolicy.GECKO_HTTPS_ONLY, BrowserCompatPolicy.toGeckoAllowInsecureConnections(true))
        assertEquals(BrowserCompatPolicy.GECKO_ALLOW_ALL, BrowserCompatPolicy.toGeckoAllowInsecureConnections(false))

        assertEquals(BrowserCompatPolicy.GECKO_TRR_MODE_OFF, BrowserCompatPolicy.toGeckoTrrMode(DohMode.OFF))
        assertEquals(BrowserCompatPolicy.GECKO_TRR_MODE_FIRST, BrowserCompatPolicy.toGeckoTrrMode(DohMode.AUTO_FIRST))
        assertEquals(BrowserCompatPolicy.GECKO_TRR_MODE_ONLY, BrowserCompatPolicy.toGeckoTrrMode(DohMode.STRICT_ONLY))

        assertTrue(BrowserCompatPolicy.isValidDohUri("https://dns.quad9.net/dns-query"))
        assertFalse(BrowserCompatPolicy.isValidDohUri("http://dns.quad9.net/dns-query"))
        assertFalse(BrowserCompatPolicy.isValidDohUri("javascript:alert(1)"))
        assertEquals(DohProvider.CLOUDFLARE.uri, BrowserCompatPolicy.normalizeDohUri("http://insecure.example/dns-query"))
        assertEquals("https://dns.quad9.net/dns-query", BrowserCompatPolicy.normalizeDohUri(" https://dns.quad9.net/dns-query "))
    }

    @Test
    fun webRtcPrefsForPolicy_enforceExpectedLeakProtection() {
        val strict = BrowserCompatPolicy.webRtcPrefsForPolicy(WebRtcPolicy.DISABLE_NON_PROXIED_UDP)
        assertTrue(strict.proxyOnlyIfBehindProxy)
        assertTrue(strict.noHost)
        assertTrue(strict.defaultAddressOnly)

        val pubOnly = BrowserCompatPolicy.webRtcPrefsForPolicy(WebRtcPolicy.DEFAULT_PUBLIC_INTERFACE_ONLY)
        assertFalse(pubOnly.proxyOnlyIfBehindProxy)
        assertTrue(pubOnly.noHost)
        assertTrue(pubOnly.defaultAddressOnly)

        val open = BrowserCompatPolicy.webRtcPrefsForPolicy(WebRtcPolicy.DEFAULT)
        assertFalse(open.proxyOnlyIfBehindProxy)
        assertFalse(open.noHost)
        assertFalse(open.defaultAddressOnly)
    }

    @Test
    fun selectTabsToHibernate_hibernatesOldestBackgroundTabsUnderPressure() {
        val active = BrowserTab(id = "active", url = "https://example.com/a", lastActiveAt = 5000L)
        val old1 = BrowserTab(id = "old1", url = "https://example.com/1", lastActiveAt = 1000L)
        val old2 = BrowserTab(id = "old2", url = "https://example.com/2", lastActiveAt = 2000L)
        val recent = BrowserTab(id = "recent", url = "https://example.com/3", lastActiveAt = 4000L)
        val loading = BrowserTab(id = "loading", url = "https://example.com/load", isLoading = true, lastActiveAt = 500L)
        val internal = BrowserTab(id = "internal", url = InternalUrls.SETTINGS, lastActiveAt = 100L)
        val alreadySleeping = BrowserTab(id = "sleep", url = "https://example.com/s", isHibernated = true, lastActiveAt = 50L)

        val all = listOf(active, old1, old2, recent, loading, internal, alreadySleeping)
        val sessions = setOf("active", "old1", "old2", "recent", "loading", "internal")

        // TRIM_MEMORY_RUNNING_MODERATE (5) keeps 2 warm background tabs -> hibernates oldest 1 (old1)
        assertEquals(
            listOf("old1"),
            BrowserCompatPolicy.selectTabsToHibernate(all, "active", trimLevel = 5, sessionTabIds = sessions)
        )

        // TRIM_MEMORY_RUNNING_LOW (10) keeps 1 warm background tab -> hibernates old1, old2
        assertEquals(
            listOf("old1", "old2"),
            BrowserCompatPolicy.selectTabsToHibernate(all, "active", trimLevel = 10, sessionTabIds = sessions)
        )

        // TRIM_MEMORY_RUNNING_CRITICAL (15) keeps 0 warm background tabs -> hibernates all idle web bg tabs
        assertEquals(
            listOf("old1", "old2", "recent"),
            BrowserCompatPolicy.selectTabsToHibernate(all, "active", trimLevel = 15, sessionTabIds = sessions)
        )

        // Below threshold (< 5) -> does not hibernate
        assertEquals(
            emptyList<String>(),
            BrowserCompatPolicy.selectTabsToHibernate(all, "active", trimLevel = 0, sessionTabIds = sessions)
        )
    }

    @Test
    fun selectWarmTabsToHibernate_capsWarmBackgroundSessions() {
        val active = BrowserTab(id = "active", url = "https://example.com/a", lastActiveAt = 9000L)
        val oldest = BrowserTab(id = "t1", url = "https://example.com/1", lastActiveAt = 1000L)
        val middle = BrowserTab(id = "t2", url = "https://example.com/2", lastActiveAt = 2000L)
        val newer = BrowserTab(id = "t3", url = "https://example.com/3", lastActiveAt = 3000L)
        val newest = BrowserTab(id = "t4", url = "https://example.com/4", lastActiveAt = 4000L)
        val loading = BrowserTab(id = "loading", url = "https://example.com/load", isLoading = true, lastActiveAt = 100L)
        val internal = BrowserTab(id = "internal", url = InternalUrls.NEW_TAB, lastActiveAt = 50L)

        val tabs = listOf(active, oldest, middle, newer, newest, loading, internal)
        val sessions = setOf("active", "t1", "t2", "t3", "t4", "loading", "internal")

        // Default cap = 2 warm background sessions -> hibernates oldest 2 (t1, t2)
        assertEquals(
            listOf("t1", "t2"),
            BrowserCompatPolicy.selectWarmTabsToHibernate(
                tabs = tabs,
                activeTabId = "active",
                sessionTabIds = sessions
            )
        )

        // Protected tab is excluded from candidates [t2, t3, t4] -> cap 2 hibernates only t2
        assertEquals(
            listOf("t2"),
            BrowserCompatPolicy.selectWarmTabsToHibernate(
                tabs = tabs,
                activeTabId = "active",
                sessionTabIds = sessions,
                maxWarmBackgroundTabs = 2,
                protectedTabIds = setOf("t1")
            )
        )
    }
}
