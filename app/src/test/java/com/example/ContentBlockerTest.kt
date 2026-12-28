package com.example

import com.example.data.FilteringMode
import com.example.engine.ContentBlocker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentBlockerTest {

    @Test
    fun facebookFirstPartySdkIsAllowedOnFacebookButBlockedOnThirdPartySites() {
        assertFalse(
            ContentBlocker.shouldBlock(
                requestUrl = "https://connect.facebook.net/en_US/sdk.js",
                pageHost = "m.facebook.com",
                mode = FilteringMode.OPTIMAL,
                blockerEnabledForProfile = true,
                disabledHosts = emptySet(),
                isForMainFrame = false
            )
        )
        assertTrue(
            ContentBlocker.shouldBlock(
                requestUrl = "https://connect.facebook.net/en_US/sdk.js",
                pageHost = "news.example.com",
                mode = FilteringMode.OPTIMAL,
                blockerEnabledForProfile = true,
                disabledHosts = emptySet(),
                isForMainFrame = false
            )
        )
    }

    @Test
    fun mainFrameNavigationsAreNeverBlocked() {
        assertFalse(
            ContentBlocker.shouldBlock(
                requestUrl = "https://www.facebook.com/login",
                pageHost = "facebook.com",
                mode = FilteringMode.COMPLETE,
                blockerEnabledForProfile = true,
                disabledHosts = emptySet(),
                isForMainFrame = true
            )
        )
    }
}
