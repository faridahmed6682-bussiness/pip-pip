package com.example

import com.example.ui.components.ChromeWebViewConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChromeWebViewConfigTest {

    @Test
    fun mobileUserAgentStripsWebViewMarkersAndKeepsChromeVersion() {
        val raw = "Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.200 Mobile Safari/537.36"
        val result = ChromeWebViewConfig.buildUserAgent(raw, isDesktopSite = false)
        assertFalse(result.contains("; wv"))
        assertFalse(result.contains("Version/4.0"))
        assertTrue(result.contains("Chrome/131.0.6778.200"))
        assertTrue(result.contains("Mobile Safari/537.36"))
    }

    @Test
    fun desktopUserAgentReturnsDesktopChromeString() {
        val raw = "Mozilla/5.0 (Linux; Android 14; wv) AppleWebKit/537.36 Version/4.0 Chrome/131.0.0.0 Mobile Safari/537.36"
        assertEquals(
            ChromeWebViewConfig.DESKTOP_USER_AGENT,
            ChromeWebViewConfig.buildUserAgent(raw, isDesktopSite = true)
        )
    }
}
