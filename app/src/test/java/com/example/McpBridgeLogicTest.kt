package com.example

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
}
