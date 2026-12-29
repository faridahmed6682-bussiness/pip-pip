package com.example

import com.example.agent.AgentExecutionMode
import com.example.agent.AgentResearchLogic
import com.example.agent.ResearchSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentResearchLogicTest {

    @Test
    fun resolveExecutionMode_routesResearchMultiTabAndNavigateCorrectly() {
        assertEquals(
            AgentExecutionMode.CHAT_RESEARCH,
            AgentResearchLogic.resolveExecutionMode(
                goal = "Compare iPhone 16 and Pixel 9 prices",
                selectedMode = AgentExecutionMode.AUTO,
                activeTabIsInternal = false
            )
        )
        assertEquals(
            AgentExecutionMode.CHAT_RESEARCH,
            AgentResearchLogic.resolveExecutionMode(
                goal = "আজকের প্রযুক্তির খবর ও সারসংক্ষেপ দাও",
                selectedMode = AgentExecutionMode.AUTO,
                activeTabIsInternal = false
            )
        )
        assertEquals(
            AgentExecutionMode.MULTI_TAB,
            AgentResearchLogic.resolveExecutionMode(
                goal = "ব্যাকগ্রাউন্ড ট্যাবে দাম তুলনা করো https://example.com https://example.org",
                selectedMode = AgentExecutionMode.AUTO,
                activeTabIsInternal = false
            )
        )
        assertEquals(
            AgentExecutionMode.NAVIGATE,
            AgentResearchLogic.resolveExecutionMode(
                goal = "Click the login button and open settings",
                selectedMode = AgentExecutionMode.AUTO,
                activeTabIsInternal = false
            )
        )
        assertEquals(
            AgentExecutionMode.MULTI_TAB,
            AgentResearchLogic.resolveExecutionMode(
                goal = "Compare prices of 2 phones",
                selectedMode = AgentExecutionMode.MULTI_TAB,
                activeTabIsInternal = false
            )
        )
        assertEquals(
            AgentExecutionMode.CHAT_RESEARCH,
            AgentResearchLogic.resolveExecutionMode(
                goal = "anything general",
                selectedMode = AgentExecutionMode.AUTO,
                activeTabIsInternal = true
            )
        )
        // Real-device regression tests from user screenshots:
        assertEquals(
            AgentExecutionMode.NAVIGATE,
            AgentResearchLogic.resolveExecutionMode(
                goal = "গুগল এআই স্টুডিও তে লগিন করে দাও",
                selectedMode = AgentExecutionMode.AUTO,
                activeTabIsInternal = true
            )
        )
        assertEquals(
            AgentExecutionMode.NAVIGATE,
            AgentResearchLogic.resolveExecutionMode(
                goal = "গুগল এআই স্টুডিও তে লগিন করে দাও",
                selectedMode = AgentExecutionMode.MULTI_TAB,
                activeTabIsInternal = true
            )
        )
        assertEquals(
            AgentExecutionMode.NAVIGATE,
            AgentResearchLogic.resolveExecutionMode(
                goal = "চাকরির আবেদন করে দাও একটা",
                selectedMode = AgentExecutionMode.AUTO,
                activeTabIsInternal = true
            )
        )
        assertEquals(
            "https://aistudio.google.com",
            AgentResearchLogic.resolveQuickStartUrl("গুগল এআই স্টুডিও তে লগিন করে দাও")
        )
        assertEquals(
            AgentExecutionMode.NAVIGATE,
            AgentResearchLogic.resolveExecutionMode(
                goal = "lovable ai te প্রম্পট দিয়ে ওয়েবসাইট বানিয়ে নাও",
                selectedMode = AgentExecutionMode.AUTO,
                activeTabIsInternal = true
            )
        )
        assertEquals(
            "https://lovable.dev",
            AgentResearchLogic.resolveQuickStartUrl("lovable ai te প্রম্পট দিয়ে ওয়েবসাইট বানিয়ে নাও")
        )
    }

    @Test
    fun isSafePublicHttpUrl_blocksPrivateLocalAndNonHttpSchemes() {
        assertTrue(AgentResearchLogic.isSafePublicHttpUrl("https://duckduckgo.com/?q=phone"))
        assertTrue(AgentResearchLogic.isSafePublicHttpUrl("http://example.org/item"))

        assertFalse(AgentResearchLogic.isSafePublicHttpUrl("file:///etc/passwd"))
        assertFalse(AgentResearchLogic.isSafePublicHttpUrl("javascript:alert(1)"))
        assertFalse(AgentResearchLogic.isSafePublicHttpUrl("http://localhost:8080/api"))
        assertFalse(AgentResearchLogic.isSafePublicHttpUrl("http://127.0.0.1/admin"))
        assertFalse(AgentResearchLogic.isSafePublicHttpUrl("http://10.0.0.5/router"))
        assertFalse(AgentResearchLogic.isSafePublicHttpUrl("http://192.168.1.1/"))
        assertFalse(AgentResearchLogic.isSafePublicHttpUrl("http://172.16.0.1/"))
        assertFalse(AgentResearchLogic.isSafePublicHttpUrl("http://169.254.169.254/latest/meta-data"))
        assertFalse(AgentResearchLogic.isSafePublicHttpUrl("http://printer.local/"))
        assertFalse(AgentResearchLogic.isSafePublicHttpUrl("http://[::1]/secret"))
    }

    @Test
    fun extractUrls_stripsPunctuationDeduplicatesAndCapsAtThree() {
        val urls = AgentResearchLogic.extractUrls(
            "Check https://example.com/a, https://example.com/a. http://127.0.0.1/x https://example.org/b) https://example.net/c https://extra.example.com/d"
        )
        assertEquals(
            listOf(
                "https://example.com/a",
                "https://example.org/b",
                "https://example.net/c"
            ),
            urls
        )
    }

    @Test
    fun stripHtmlToCompactText_removesNoiseAndCapsLength() {
        val html = """
            <html><head><title>Phone &amp; Price</title><script>evil()</script><style>.x{}</style></head>
            <body>
            <nav>Home | Menu</nav>
            <!-- secret comment -->
            <main><h1>Widget Pro</h1><p>Price is &#36;199 &amp; in stock.</p></main>
            <footer>Copyright 2026</footer>
            </body></html>
        """.trimIndent()
        assertEquals("Phone & Price", AgentResearchLogic.extractHtmlTitle(html))
        val text = AgentResearchLogic.stripHtmlToCompactText(html, maxChars = 200)
        assertTrue(text.contains("Widget Pro"))
        assertTrue(text.contains("Price is"))
        assertFalse(text.contains("evil()"))
        assertFalse(text.contains("Home | Menu"))
        assertFalse(text.contains("Copyright 2026"))
        assertFalse(text.contains("secret comment"))
    }

    @Test
    fun parseDuckDuckGoHtmlResults_unwrapsRedirectsAndFiltersUnsafeLinks() {
        val html = """
            <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fp1&amp;rut=1">Item <b>One</b></a>
            <a class="result__a" href="//duckduckgo.com/l/?uddg=http%3A%2F%2F127.0.0.1%2Fbad">Local Bad</a>
            <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.org%2Fp2">Item Two</a>
            <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fp1">Dup One</a>
            <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.net%2Fp3">Item Three</a>
            <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Ffourth.example.com%2Fp4">Item Four</a>
        """.trimIndent()

        val results = AgentResearchLogic.parseDuckDuckGoHtmlResults(html, maxResults = 3)
        assertEquals(3, results.size)
        assertEquals("https://example.com/p1", results[0].url)
        assertEquals("Item One", results[0].title)
        assertEquals("https://example.org/p2", results[1].url)
        assertEquals("https://example.net/p3", results[2].url)
    }

    @Test
    fun buildCompactEvidencePrompt_wrapsUntrustedDataAndCapsBudget() {
        val sources = listOf(
            ResearchSource(title = "Site A", url = "https://example.com", snippet = "A".repeat(4000)),
            ResearchSource(title = "Site B", url = "https://example.org", snippet = "B".repeat(4000)),
            ResearchSource(title = "Site C", url = "https://example.net", snippet = "C".repeat(4000))
        )
        val prompt = AgentResearchLogic.buildCompactEvidencePrompt("compare", sources)
        assertTrue(prompt.contains("<untrusted_page_content"))
        assertTrue(prompt.contains("[1] Site A"))
        assertTrue(prompt.contains("[2] Site B"))
        assertTrue(prompt.length < 7600)
    }
}
