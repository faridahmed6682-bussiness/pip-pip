package com.example

import com.example.data.BrowserSettings
import com.example.data.FilteringMode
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
}
