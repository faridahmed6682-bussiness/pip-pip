package com.example

import com.example.data.CompanionLogic
import com.example.data.DownloadRecord
import com.example.data.DownloadStatus
import com.example.data.InternalUrls
import com.example.data.MascotAnimationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionModelsTest {

    @Test
    fun mascotEffectiveModeRespectsLifecycleAndReducedMotion() {
        assertEquals(
            MascotAnimationMode.OFF,
            MascotAnimationMode.resolveEffective(MascotAnimationMode.ON, isLifecycleStarted = false, systemReducedMotion = false)
        )
        assertEquals(
            MascotAnimationMode.OFF,
            MascotAnimationMode.resolveEffective(MascotAnimationMode.OFF, isLifecycleStarted = true, systemReducedMotion = false)
        )
        assertEquals(
            MascotAnimationMode.REDUCED,
            MascotAnimationMode.resolveEffective(MascotAnimationMode.ON, isLifecycleStarted = true, systemReducedMotion = true)
        )
        assertEquals(
            MascotAnimationMode.REDUCED,
            MascotAnimationMode.resolveEffective(MascotAnimationMode.REDUCED, isLifecycleStarted = true, systemReducedMotion = false)
        )
        assertEquals(
            MascotAnimationMode.ON,
            MascotAnimationMode.resolveEffective(MascotAnimationMode.ON, isLifecycleStarted = true, systemReducedMotion = false)
        )
    }

    @Test
    fun offlineQueueDeduplicatesAndPopsNextItem() {
        val q1 = CompanionLogic.addOfflineItem(
            queue = emptyList(),
            input = "kotlin docs",
            resolvedUrl = "https://www.google.com/search?q=kotlin+docs",
            title = "kotlin docs"
        )
        val q2 = CompanionLogic.addOfflineItem(
            queue = q1,
            input = "https://wikipedia.org",
            resolvedUrl = "https://wikipedia.org",
            title = "wikipedia.org"
        )
        assertEquals(2, q2.size)

        // Adding same URL moves it to front without duplicating
        val q3 = CompanionLogic.addOfflineItem(
            queue = q2,
            input = "kotlin docs again",
            resolvedUrl = "https://www.google.com/search?q=kotlin+docs",
            title = "kotlin docs"
        )
        assertEquals(2, q3.size)
        assertEquals("kotlin docs", q3.first().title)

        val (popped, remaining) = CompanionLogic.popNextOfflineItem(q3)
        assertEquals("kotlin docs", popped?.title)
        assertEquals(1, remaining.size)
        assertEquals("https://wikipedia.org", remaining.first().resolvedUrl)
    }

    @Test
    fun downloadRecordStatusUpdatesByManagerId() {
        val records = listOf(
            DownloadRecord(downloadManagerId = 101L, fileName = "guide.pdf", url = "https://example.com/guide.pdf"),
            DownloadRecord(downloadManagerId = 202L, fileName = "notes.txt", url = "https://example.com/notes.txt")
        )

        val (matched, updated) = CompanionLogic.updateDownloadStatus(records, downloadManagerId = 101L, succeeded = true)
        assertEquals("guide.pdf", matched?.fileName)
        assertEquals(DownloadStatus.COMPLETED, updated.first { it.downloadManagerId == 101L }.status)
        assertEquals(DownloadStatus.QUEUED, updated.first { it.downloadManagerId == 202L }.status)

        val (missing, unchanged) = CompanionLogic.updateDownloadStatus(updated, downloadManagerId = 999L, succeeded = false)
        assertNull(missing)
        assertEquals(updated, unchanged)
    }

    @Test
    fun downloadsInternalUrlIsRegistered() {
        assertTrue(InternalUrls.isInternal(InternalUrls.DOWNLOADS))
        assertTrue(InternalUrls.ALL_URLS.any { it.first == InternalUrls.DOWNLOADS })
    }
}
