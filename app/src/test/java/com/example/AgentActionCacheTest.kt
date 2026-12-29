package com.example

import com.example.agent.AgentActionCacheLogic
import com.example.agent.CachedAgentAction
import com.example.agent.DomElementSnapshot
import com.example.agent.PageDomSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentActionCacheTest {

    @Test
    fun cacheKey_normalizesHostAndMultilingualGoal() {
        val keyA = AgentActionCacheLogic.cacheKey(
            "https://www.Example.COM/search?q=test",
            "Open Settings!"
        )
        val keyB = AgentActionCacheLogic.cacheKey(
            "https://example.com/other",
            "  open   settings  "
        )
        assertEquals("example.com|open settings", keyA)
        assertEquals(keyA, keyB)

        val bnKey = AgentActionCacheLogic.cacheKey(
            "https://www.example.org/",
            "সেটিংস খুলুন!"
        )
        assertEquals("example.org|সেটিংস খুলুন", bnKey)
        assertEquals("", AgentActionCacheLogic.cacheKey("not a url", "test"))
        assertEquals("", AgentActionCacheLogic.cacheKey("https://example.com", "!!!"))
    }

    @Test
    fun putLookupEvict_tracksHitsRejectsNonClickAndEnforcesMaxEntries() {
        val first = CachedAgentAction(
            host = "example.com",
            goalKey = "open menu",
            action = "click",
            expectedLabel = "Menu",
            tag = "button",
            updatedAt = 100L
        )
        val afterFirst = AgentActionCacheLogic.put(emptyList(), first, maxEntries = 2)
        assertEquals(1, afterFirst.size)
        assertEquals(1, afterFirst.first().hitCount)

        val duplicate = first.copy(updatedAt = 200L)
        val afterDup = AgentActionCacheLogic.put(afterFirst, duplicate, maxEntries = 2)
        assertEquals(1, afterDup.size)
        assertEquals(2, afterDup.first().hitCount)

        val nonClick = first.copy(goalKey = "fill password", action = "type", expectedLabel = "Password")
        val afterNonClick = AgentActionCacheLogic.put(afterDup, nonClick, maxEntries = 2)
        assertEquals(1, afterNonClick.size)

        val second = first.copy(goalKey = "open docs", expectedLabel = "Docs", updatedAt = 300L)
        val third = first.copy(goalKey = "open blog", expectedLabel = "Blog", updatedAt = 400L)
        val afterCap = AgentActionCacheLogic.put(
            AgentActionCacheLogic.put(afterNonClick, second, maxEntries = 2),
            third,
            maxEntries = 2
        )
        assertEquals(2, afterCap.size)
        assertNotNull(AgentActionCacheLogic.lookup(afterCap, "https://www.example.com", "Open Blog"))
        assertNull(AgentActionCacheLogic.lookup(afterCap, "https://example.com", "Open Menu"))

        val evicted = AgentActionCacheLogic.evict(afterCap, "https://example.com", "open blog")
        assertEquals(1, evicted.size)
        assertNull(AgentActionCacheLogic.lookup(evicted, "https://example.com", "open blog"))
    }

    @Test
    fun resolveCachedElement_matchesSafeElementAndRejectsUnsafeOnes() {
        val entry = CachedAgentAction(
            host = "example.com",
            goalKey = "open settings",
            action = "click",
            expectedLabel = "Settings",
            tag = "button"
        )
        val snapshot = PageDomSnapshot(
            url = "https://example.com",
            title = "Home",
            captchaDetected = false,
            textExcerpt = "",
            elements = listOf(
                DomElementSnapshot(id = 1, tag = "button", type = "button", label = "Settings", sensitive = true, requiresApproval = false),
                DomElementSnapshot(id = 2, tag = "button", type = "button", label = "Settings", sensitive = false, requiresApproval = true),
                DomElementSnapshot(id = 3, tag = "button", type = "button", label = "Settings", sensitive = false, requiresApproval = false, disabled = true),
                DomElementSnapshot(id = 4, tag = "a", type = "", label = "Settings", sensitive = false, requiresApproval = false),
                DomElementSnapshot(id = 5, tag = "button", type = "button", label = "Settings!", sensitive = false, requiresApproval = false)
            )
        )

        val resolved = AgentActionCacheLogic.resolveCachedElement(entry, snapshot)
        assertNotNull(resolved)
        assertEquals(5, resolved?.id)

        val unsafeOnly = snapshot.copy(elements = snapshot.elements.take(3))
        assertNull(AgentActionCacheLogic.resolveCachedElement(entry, unsafeOnly))
    }

    @Test
    fun compressHistory_keepsShortVerbatimAndFoldsLongHistory() {
        val shortHistory = (1..8).map { "step $it -> OK" }
        assertEquals(shortHistory, AgentActionCacheLogic.compressHistory(shortHistory, maxRecent = 8))

        val longHistory = listOf(
            "step 1: click A -> OK",
            "step 2: scroll -> OK (moved)",
            "step 3: click B -> NO_CHANGE",
            "step 4: click C -> OK"
        ) + (5..12).map { "step $it -> OK" }

        val compressed = AgentActionCacheLogic.compressHistory(longHistory, maxRecent = 8)
        assertEquals(9, compressed.size)
        assertTrue(compressed.first().startsWith("Earlier (4 steps: 3 ok, 1 no_change):"))
        assertEquals("step 5 -> OK", compressed[1])
        assertEquals("step 12 -> OK", compressed.last())
    }

    @Test
    fun findSelfHealElement_disambiguatesByParentContextAndRejectsUnsafeElements() {
        val snapshot = PageDomSnapshot(
            url = "https://example.com/form",
            title = "Application",
            captchaDetected = false,
            textExcerpt = "",
            elements = listOf(
                DomElementSnapshot(
                    id = 10,
                    tag = "input",
                    type = "tel",
                    label = "Phone",
                    sensitive = false,
                    requiresApproval = false,
                    parentContext = "Applicant Info"
                ),
                DomElementSnapshot(
                    id = 11,
                    tag = "input",
                    type = "tel",
                    label = "Phone",
                    sensitive = false,
                    requiresApproval = false,
                    parentContext = "Nominee Info"
                ),
                DomElementSnapshot(
                    id = 12,
                    tag = "button",
                    type = "button",
                    label = "Submit Application",
                    sensitive = false,
                    requiresApproval = true,
                    parentContext = "Actions"
                ),
                DomElementSnapshot(
                    id = 13,
                    tag = "input",
                    type = "password",
                    label = "PIN",
                    sensitive = true,
                    requiresApproval = false,
                    parentContext = "Security"
                )
            )
        )

        val nomineeMatch = AgentActionCacheLogic.findSelfHealElement(
            snapshot = snapshot,
            expectedLabel = "Phone",
            expectedTag = "input",
            expectedType = "tel",
            expectedParentContext = "Nominee Info"
        )
        assertNotNull(nomineeMatch)
        assertEquals(11, nomineeMatch?.element?.id)

        assertNull(
            AgentActionCacheLogic.findSelfHealElement(
                snapshot = snapshot,
                expectedLabel = "Submit Application",
                expectedTag = "button"
            )
        )
        assertNull(
            AgentActionCacheLogic.findSelfHealElement(
                snapshot = snapshot,
                expectedLabel = "PIN",
                expectedTag = "input"
            )
        )
    }
}
