package com.example

import com.example.mcp.McpBridgeConfig
import com.example.mcp.McpBridgeLogic
import com.example.mcp.McpToolKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class McpBridgeLogicTest {

    @Test
    fun normalizeEndpoint_upgradesHttpsToWss() {
        val result = McpBridgeLogic.normalizeAndValidateEndpoint("https://bridge.example.com/mcp?v=1")
        assertTrue(result.isSuccess)
        val ep = result.getOrThrow()
        assertTrue(ep.isTls)
        assertEquals("bridge.example.com", ep.host)
        assertEquals(443, ep.port)
        assertEquals("/mcp?v=1", ep.pathWithQuery)
    }

    @Test
    fun normalizeEndpoint_rejectsPlaintextRemoteWs() {
        assertTrue(McpBridgeLogic.normalizeAndValidateEndpoint("ws://bridge.example.com/mcp").isFailure)
        assertTrue(McpBridgeLogic.normalizeAndValidateEndpoint("http://public.example.com/mcp").isFailure)
        assertTrue(McpBridgeLogic.normalizeAndValidateEndpoint("javascript:alert(1)").isFailure)
        assertTrue(McpBridgeLogic.normalizeAndValidateEndpoint("").isFailure)
    }

    @Test
    fun normalizeEndpoint_allowsLocalDevWs() {
        val localhost = McpBridgeLogic.normalizeAndValidateEndpoint("ws://localhost:8765/ws")
        assertTrue(localhost.isSuccess)
        assertFalse(localhost.getOrThrow().isTls)
        assertEquals(8765, localhost.getOrThrow().port)

        val lan = McpBridgeLogic.normalizeAndValidateEndpoint("http://192.168.1.42:8080/mcp")
        assertTrue(lan.isSuccess)
        assertEquals("192.168.1.42", lan.getOrThrow().host)
    }

    @Test
    fun tokenGenerationAndMasking_areSecureAndNonEmpty() {
        val t1 = McpBridgeLogic.generateSecureToken()
        val t2 = McpBridgeLogic.generateSecureToken()
        assertTrue(t1.startsWith("pip_"))
        assertTrue(t1.length >= 30)
        assertNotEquals(t1, t2)
        val masked = McpBridgeLogic.maskToken(t1)
        assertTrue(masked.contains("••••"))
        assertFalse(masked == t1)
    }

    @Test
    fun classifyTool_separatesReadAndWrite() {
        assertEquals(McpToolKind.READ, McpBridgeLogic.classifyTool("read_page"))
        assertEquals(McpToolKind.READ, McpBridgeLogic.classifyTool("snapshot"))
        assertEquals(McpToolKind.READ, McpBridgeLogic.classifyTool("extract_tables"))
        assertEquals(McpToolKind.READ, McpBridgeLogic.classifyTool("list_tabs"))
        assertEquals(McpToolKind.WRITE, McpBridgeLogic.classifyTool("click_element"))
        assertEquals(McpToolKind.WRITE, McpBridgeLogic.classifyTool("type_text"))
        assertEquals(McpToolKind.WRITE, McpBridgeLogic.classifyTool("submit_form"))
        assertEquals(McpToolKind.WRITE, McpBridgeLogic.classifyTool("open_url"))
    }

    @Test
    fun isSafeNavigationUrl_blocksDangerousSchemes() {
        assertTrue(McpBridgeLogic.isSafeNavigationUrl("https://example.com/path"))
        assertTrue(McpBridgeLogic.isSafeNavigationUrl("http://example.com"))
        assertFalse(McpBridgeLogic.isSafeNavigationUrl("javascript:alert(1)"))
        assertFalse(McpBridgeLogic.isSafeNavigationUrl("file:///etc/passwd"))
        assertFalse(McpBridgeLogic.isSafeNavigationUrl("data:text/html,hi"))
        assertFalse(McpBridgeLogic.isSafeNavigationUrl("intent://foo"))
    }

    @Test
    fun computeWebSocketAccept_matchesRfc6455Vector() {
        // Official RFC 6455 Section 1.3 test vector
        val accept = McpBridgeLogic.computeWebSocketAccept("dGhlIHNhbXBsZSBub25jZQ==")
        assertEquals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", accept)
    }

    @Test
    fun reconnectBackoff_growsExponentiallyAndCapsAt30s() {
        assertEquals(2_000L, McpBridgeLogic.nextReconnectDelayMs(0))
        assertEquals(4_000L, McpBridgeLogic.nextReconnectDelayMs(1))
        assertEquals(8_000L, McpBridgeLogic.nextReconnectDelayMs(2))
        assertEquals(16_000L, McpBridgeLogic.nextReconnectDelayMs(3))
        assertEquals(30_000L, McpBridgeLogic.nextReconnectDelayMs(4))
        assertEquals(30_000L, McpBridgeLogic.nextReconnectDelayMs(10))
    }

    @Test
    fun mcpDiscoveryAndScreenshotGate_areValid() {
        val names = McpBridgeLogic.TOOL_SPECS.map { it.name }.toSet()
        assertTrue(McpBridgeLogic.TOOL_SPECS.size >= 12)
        assertTrue("capture_screenshot" in names)
        assertTrue("read_page" in names)
        assertTrue("type_text" in names)
        assertTrue("select_option" in names)
        assertEquals(McpToolKind.WRITE, McpBridgeLogic.classifyTool("capture_screenshot"))
        assertTrue(
            McpBridgeLogic.buildApprovalDescription("capture_screenshot", "example.com", "", "", "")
                .contains("screenshot")
        )
        assertTrue(
            McpBridgeLogic.buildApprovalDescription("select_option", "example.com", "City", "", "Dhaka")
                .contains("Dhaka")
        )
    }

    @Test
    fun envSnippet_containsPlaceholderNotRealSecret() {
        val snippet = McpBridgeLogic.buildFastMcpEnvSnippet("wss://bridge.example.com/mcp")
        assertTrue(snippet.contains("wss://bridge.example.com/mcp"))
        assertTrue(snippet.contains("<PASTE_COPIED_TOKEN_HERE>"))
        assertFalse(snippet.contains("pip_"))
    }

    @Test
    fun buildHealthCheckUrl_mapsRenderEndpointsAndStripsSecrets() {
        assertEquals(
            "https://my-app.onrender.com/health",
            McpBridgeLogic.buildHealthCheckUrl("wss://my-app.onrender.com/ws")
        )
        assertEquals(
            "https://my-app.onrender.com/health",
            McpBridgeLogic.buildHealthCheckUrl("https://user:secret@my-app.onrender.com/ws?foo=bar")
        )
        assertEquals(
            "https://my-app.onrender.com:8443/health",
            McpBridgeLogic.buildHealthCheckUrl("wss://my-app.onrender.com:8443/ws")
        )
        assertEquals(
            "http://192.168.1.42:8765/health",
            McpBridgeLogic.buildHealthCheckUrl("ws://192.168.1.42:8765/ws")
        )
        assertEquals(null, McpBridgeLogic.buildHealthCheckUrl("ws://public.example.com/ws"))
        assertEquals(null, McpBridgeLogic.buildHealthCheckUrl(""))
        assertEquals(null, McpBridgeLogic.buildHealthCheckUrl("javascript:alert(1)"))
    }

    @Test
    fun buildPromptQueueUrl_andFormatShareMessage_areSafeAndAccurate() {
        assertEquals(
            "https://my-app.onrender.com/prompt",
            McpBridgeLogic.buildPromptQueueUrl("wss://my-app.onrender.com/ws")
        )
        assertEquals(
            "https://my-app.onrender.com/prompt",
            McpBridgeLogic.buildPromptQueueUrl("https://user:pass@my-app.onrender.com/ws?x=1")
        )
        assertEquals(null, McpBridgeLogic.buildPromptQueueUrl("ws://public.example.com/ws"))

        val withUrl = McpBridgeLogic.formatMuseShareMessage(
            prompt = "Summarize this article",
            activeUrl = "https://example.com/news",
            activeTitle = "Example News"
        )
        assertTrue(withUrl.contains("Summarize this article"))
        assertTrue(withUrl.contains("Example News"))
        assertTrue(withUrl.contains("https://example.com/news"))

        val unsafeUrl = McpBridgeLogic.formatMuseShareMessage(
            prompt = "Check page",
            activeUrl = "javascript:alert(1)",
            activeTitle = "Bad"
        )
        assertEquals("Check page", unsafeUrl)
    }

    @Test
    fun normalizeMuseWebUrl_enforcesHttpsAndDefaultsSafely() {
        assertEquals("https://muse.ai", McpBridgeLogic.normalizeMuseWebUrl(""))
        assertEquals("https://muse.ai", McpBridgeLogic.normalizeMuseWebUrl("muse.ai"))
        assertEquals("https://www.meta.ai", McpBridgeLogic.normalizeMuseWebUrl("http://www.meta.ai"))
        assertEquals("https://muse.ai", McpBridgeLogic.normalizeMuseWebUrl("javascript:alert(1)"))
        assertEquals("https://muse.ai", McpBridgeLogic.normalizeMuseWebUrl("file:///etc/passwd"))
        assertEquals(
            "https://custom.example.com/chat",
            McpBridgeLogic.normalizeMuseWebUrl("https://custom.example.com/chat")
        )
    }

    @Test
    fun toolSpecs_includeOptionalTabIdForBrowserTools() {
        val byName = McpBridgeLogic.TOOL_SPECS.associateBy { it.name }
        val expectedWithTabId = listOf(
            "get_active_tab",
            "snapshot",
            "read_page",
            "extract_tables",
            "capture_screenshot",
            "open_url",
            "click_element",
            "type_text",
            "select_option",
            "press_key",
            "scroll"
        )
        expectedWithTabId.forEach { toolName ->
            val spec = byName[toolName]
            assertTrue("Missing tool spec for $toolName", spec != null)
            assertTrue(
                "Expected tabId arg on $toolName",
                spec!!.argTypes.containsKey("tabId")
            )
        }
    }

    @Test
    fun isPongTimedOut_tracksInboundAndTimeoutAccurately() {
        val sentAt = 10_000L
        assertTrue(McpBridgeLogic.PONG_TIMEOUT_MS >= 45_000L)
        assertFalse(McpBridgeLogic.isPongTimedOut(awaitingPong = false, lastPingSentAtMs = sentAt, lastInboundAtMs = 0L, nowMs = 90_000L))
        // One or two missed 15s heartbeats should not drop a healthy connection
        assertFalse(McpBridgeLogic.isPongTimedOut(awaitingPong = true, lastPingSentAtMs = sentAt, lastInboundAtMs = sentAt - 1L, nowMs = sentAt + 26_000L))
        assertFalse(McpBridgeLogic.isPongTimedOut(awaitingPong = true, lastPingSentAtMs = sentAt, lastInboundAtMs = sentAt - 1L, nowMs = sentAt + 44_000L))
        // Any inbound frame arriving at or after the ping resets the watchdog
        assertFalse(McpBridgeLogic.isPongTimedOut(awaitingPong = true, lastPingSentAtMs = sentAt, lastInboundAtMs = sentAt + 500L, nowMs = sentAt + 90_000L))
        // Exceeding PONG_TIMEOUT_MS without any inbound frame triggers timeout
        assertTrue(McpBridgeLogic.isPongTimedOut(awaitingPong = true, lastPingSentAtMs = sentAt, lastInboundAtMs = sentAt - 1L, nowMs = sentAt + McpBridgeLogic.PONG_TIMEOUT_MS + 1_000L))
    }

    @Test
    fun appLevelHeartbeat_formatsAndDetectsBridgePingPong() {
        val ping = McpBridgeLogic.buildBridgePingMessage(123456789L)
        assertTrue(ping.contains("123456789"))
        assertTrue(McpBridgeLogic.isBridgePingMessage(ping))
        assertFalse(McpBridgeLogic.isBridgePongMessage(ping))

        assertTrue(McpBridgeLogic.isBridgePongMessage("""{"jsonrpc":"2.0","method":"bridge/pong","params":{"ts":123456789}}"""))
        assertTrue(McpBridgeLogic.isBridgePongMessage("""{"method": "bridge/pong"}"""))
        assertFalse(McpBridgeLogic.isBridgePongMessage("""{"jsonrpc":"2.0","method":"bridge/hello","params":{}}"""))
        assertFalse(McpBridgeLogic.isBridgePingMessage("""{"jsonrpc":"2.0","id":1,"method":"tools/call"}"""))
    }

    @Test
    fun parseCloseFrameReason_extractsCloseCodeAndMessage() {
        assertEquals("Server disconnected", McpBridgeLogic.parseCloseFrameReason(ByteArray(0)))
        val unauth = byteArrayOf(0x11, 0x31) // 4401
        assertEquals("Server closed (4401)", McpBridgeLogic.parseCloseFrameReason(unauth))
        val withReason = byteArrayOf(0x03, 0xE8.toByte()) + "Replaced".toByteArray(Charsets.UTF_8)
        assertEquals("Server closed (1000): Replaced", McpBridgeLogic.parseCloseFrameReason(withReason))
    }

    @Test
    fun fullBrowserMcpTools_areRegisteredAndDescribed() {
        val byName = McpBridgeLogic.TOOL_SPECS.associateBy { it.name }
        val newTools = listOf(
            "open_new_tab",
            "switch_tab",
            "close_tab",
            "search_web",
            "go_back",
            "go_forward",
            "reload"
        )
        val helloTools = McpBridgeLogic.HELLO_TOOLS.toSet()
        newTools.forEach { name ->
            assertTrue("Missing tool spec for $name", byName.containsKey(name))
            assertTrue("Hello payload missing tool $name", name in helloTools)
            assertEquals(McpToolKind.WRITE, McpBridgeLogic.classifyTool(name))
        }
        assertTrue(
            McpBridgeLogic.buildApprovalDescription("open_new_tab", "new tab", "", "https://example.com", "")
                .contains("example.com")
        )
        assertTrue(
            McpBridgeLogic.buildApprovalDescription("search_web", "google.com", "Google", "", "Dhaka weather")
                .contains("Dhaka weather")
        )
        assertTrue(
            McpBridgeLogic.buildApprovalDescription("switch_tab", "example.com", "Docs", "", "")
                .contains("Docs")
        )
        assertTrue(
            McpBridgeLogic.buildApprovalDescription("close_tab", "example.com", "News", "", "")
                .contains("News")
        )
        assertTrue(
            McpBridgeLogic.buildApprovalDescription("go_back", "example.com", "", "", "")
                .contains("back")
        )
        assertTrue(
            McpBridgeLogic.buildApprovalDescription("go_forward", "example.com", "", "", "")
                .contains("forward")
        )
        assertTrue(
            McpBridgeLogic.buildApprovalDescription("reload", "example.com", "", "", "")
                .contains("Reload")
        )
    }

    @Test
    fun requiresApproval_smartModeDefaultAndStrictOverride() {
        // Default config uses Smart Mode (alwaysAskWriteActions = false)
        assertFalse(McpBridgeConfig().alwaysAskWriteActions)

        // Read tools follow autoAllowReadTools
        assertFalse(McpBridgeLogic.requiresApproval("read_page", alwaysAskAllWrites = false, autoAllowReadTools = true))
        assertTrue(McpBridgeLogic.requiresApproval("read_page", alwaysAskAllWrites = false, autoAllowReadTools = false))

        // Safe navigation, tab management, search, scroll, press_key auto-allow in Smart Mode
        listOf(
            "open_url", "navigate", "open_new_tab", "switch_tab", "close_tab",
            "search_web", "go_back", "go_forward", "reload", "scroll"
        ).forEach { tool ->
            assertFalse(
                "Expected Smart Mode to auto-allow $tool",
                McpBridgeLogic.requiresApproval(tool, alwaysAskAllWrites = false, autoAllowReadTools = true)
            )
        }
        assertFalse(
            McpBridgeLogic.requiresApproval("press_key", alwaysAskAllWrites = false, autoAllowReadTools = true, keyArg = "Enter")
        )

        // Safe clicks, typing, selects auto-allow (including Close button on a checkout URL)
        assertFalse(
            McpBridgeLogic.requiresApproval("click_element", alwaysAskAllWrites = false, autoAllowReadTools = true, targetLabel = "Next page")
        )
        assertFalse(
            McpBridgeLogic.requiresApproval("click_element", alwaysAskAllWrites = false, autoAllowReadTools = true, targetLabel = "Search")
        )
        assertFalse(
            McpBridgeLogic.requiresApproval(
                "click_element",
                alwaysAskAllWrites = false,
                autoAllowReadTools = true,
                targetLabel = "Close",
                targetUrl = "https://shop.example.com/checkout"
            )
        )
        assertFalse(
            McpBridgeLogic.requiresApproval("type_text", alwaysAskAllWrites = false, autoAllowReadTools = true, targetLabel = "Search", rawText = "laptop")
        )
        assertFalse(
            McpBridgeLogic.requiresApproval("select_option", alwaysAskAllWrites = false, autoAllowReadTools = true, targetLabel = "City", rawText = "Dhaka")
        )

        // Risky clicks (English & Bengali), submit, screenshot, vault/sensitive typing, unknown tools require approval
        listOf("Pay Now", "Delete Account", "Send Message", "অর্ডার করুন", "জমা দিন").forEach { riskyLabel ->
            assertTrue(
                "Expected approval for click label '$riskyLabel'",
                McpBridgeLogic.requiresApproval("click_element", alwaysAskAllWrites = false, autoAllowReadTools = true, targetLabel = riskyLabel)
            )
        }
        assertTrue(McpBridgeLogic.requiresApproval("submit_form", alwaysAskAllWrites = false, autoAllowReadTools = true))
        assertTrue(McpBridgeLogic.requiresApproval("capture_screenshot", alwaysAskAllWrites = false, autoAllowReadTools = true))
        assertTrue(
            McpBridgeLogic.requiresApproval("type_text", alwaysAskAllWrites = false, autoAllowReadTools = true, targetLabel = "ID", rawText = "{{VAULT:nid}}")
        )
        assertTrue(
            McpBridgeLogic.requiresApproval("type_text", alwaysAskAllWrites = false, autoAllowReadTools = true, targetLabel = "Password", rawText = "secret")
        )
        assertTrue(
            McpBridgeLogic.requiresApproval("type_text", alwaysAskAllWrites = false, autoAllowReadTools = true, targetLabel = "OTP", rawText = "123456")
        )
        assertTrue(
            McpBridgeLogic.requiresApproval("select_option", alwaysAskAllWrites = false, autoAllowReadTools = true, targetLabel = "Action", rawText = "Delete account")
        )
        assertTrue(McpBridgeLogic.requiresApproval("future_unknown_tool", alwaysAskAllWrites = false, autoAllowReadTools = true))

        // Strict Mode forces approval on all write tools
        assertTrue(McpBridgeLogic.requiresApproval("scroll", alwaysAskAllWrites = true, autoAllowReadTools = true))
        assertTrue(McpBridgeLogic.requiresApproval("open_new_tab", alwaysAskAllWrites = true, autoAllowReadTools = true))
        assertTrue(McpBridgeLogic.requiresApproval("click_element", alwaysAskAllWrites = true, autoAllowReadTools = true, targetLabel = "Next page"))
    }
}
