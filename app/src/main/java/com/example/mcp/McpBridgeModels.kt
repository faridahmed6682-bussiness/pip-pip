package com.example.mcp

import com.example.agent.AgentAutofillLogic
import com.example.agent.AgentSafetyGuard
import org.json.JSONObject
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class McpConnectionStatus(val label: String) {
    OFFLINE("Offline"),
    CONNECTING("Connecting"),
    ONLINE("Online"),
    PAUSED("Paused"),
    ERROR("Error")
}

enum class McpToolKind {
    READ,
    WRITE
}

enum class McpActivityStatus(val label: String) {
    OK("OK"),
    WAITING_APPROVAL("Waiting approval"),
    DENIED("Denied"),
    BLOCKED("Blocked"),
    ERROR("Error")
}

data class McpBridgeConfig(
    val endpointUrl: String = "",
    val token: String = "",
    val autoAllowReadTools: Boolean = true,
    val alwaysAskWriteActions: Boolean = false,
    val vaultMaskingEnabled: Boolean = true,
    val allowBackgroundBridge: Boolean = false,
    val autoWakeOnLaunch: Boolean = true,
    val museWebUrl: String = McpBridgeLogic.DEFAULT_MUSE_WEB_URL
)

data class McpActivityEntry(
    val id: String = UUID.randomUUID().toString(),
    val toolName: String,
    val host: String,
    val summary: String,
    val status: McpActivityStatus,
    val timestampMs: Long = System.currentTimeMillis()
)

data class PendingMcpApproval(
    val requestId: String,
    val toolName: String,
    val targetHost: String,
    val description: String,
    val argsSummary: String = ""
)

data class NormalizedWsEndpoint(
    val wsUri: URI,
    val host: String,
    val port: Int,
    val isTls: Boolean,
    val pathWithQuery: String
)

data class McpBridgeUiState(
    val config: McpBridgeConfig = McpBridgeConfig(),
    val status: McpConnectionStatus = McpConnectionStatus.OFFLINE,
    val statusDetail: String = "",
    val activityLog: List<McpActivityEntry> = emptyList(),
    val pendingApproval: PendingMcpApproval? = null,
    val showLiveOverlay: Boolean = true
) {
    val isActive: Boolean
        get() = status == McpConnectionStatus.ONLINE ||
            status == McpConnectionStatus.PAUSED ||
            status == McpConnectionStatus.CONNECTING ||
            pendingApproval != null
}

/**
 * Pure Kotlin helpers for the Pip Pip Remote MCP Bridge (zero Android dependencies
 * so JVM unit tests run directly).
 */
object McpBridgeLogic {

    const val MAX_LOG_ENTRIES = 50
    const val DEFAULT_MUSE_WEB_URL = "https://muse.ai"
    const val PING_INTERVAL_MS = 15_000L
    const val PONG_TIMEOUT_MS = 45_000L
    private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    private val BRIDGE_PONG_REGEX = Regex(""""method"\s*:\s*"bridge/pong"""")
    private val BRIDGE_PING_REGEX = Regex(""""method"\s*:\s*"bridge/ping"""")
    private val secureRandom = SecureRandom()

    fun buildBridgePingMessage(timestampMs: Long = System.currentTimeMillis()): String {
        return """{"jsonrpc":"2.0","method":"bridge/ping","params":{"ts":$timestampMs}}"""
    }

    fun isBridgePongMessage(raw: String): Boolean {
        return raw.contains("bridge/pong") && BRIDGE_PONG_REGEX.containsMatchIn(raw)
    }

    fun isBridgePingMessage(raw: String): Boolean {
        return raw.contains("bridge/ping") && BRIDGE_PING_REGEX.containsMatchIn(raw)
    }

    fun isPongTimedOut(
        awaitingPong: Boolean,
        lastPingSentAtMs: Long,
        lastInboundAtMs: Long,
        nowMs: Long,
        pongTimeoutMs: Long = PONG_TIMEOUT_MS
    ): Boolean {
        if (!awaitingPong || lastPingSentAtMs <= 0L) return false
        if (lastInboundAtMs >= lastPingSentAtMs) return false
        return (nowMs - lastPingSentAtMs) > pongTimeoutMs
    }

    fun parseCloseFrameReason(payload: ByteArray): String {
        if (payload.size < 2) return "Server disconnected"
        val code = ((payload[0].toInt() and 0xFF) shl 8) or (payload[1].toInt() and 0xFF)
        val reason = if (payload.size > 2) {
            runCatching { String(payload, 2, payload.size - 2, Charsets.UTF_8).trim() }
                .getOrDefault("")
                .take(80)
        } else {
            ""
        }
        return if (reason.isNotEmpty()) {
            "Server closed ($code): $reason"
        } else {
            "Server closed ($code)"
        }
    }

    private val READ_TOOLS = setOf(
        "read_page",
        "snapshot",
        "extract_tables",
        "get_active_tab",
        "list_tabs",
        "ping"
    )

    fun generateSecureToken(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return "pip_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun maskToken(token: String): String {
        val clean = token.trim()
        if (clean.isEmpty()) return "Not set"
        if (clean.length <= 8) return "••••••••"
        return "${clean.take(4)}••••${clean.takeLast(4)}"
    }

    fun classifyTool(toolName: String): McpToolKind {
        return if (toolName.trim().lowercase(Locale.ROOT) in READ_TOOLS) {
            McpToolKind.READ
        } else {
            McpToolKind.WRITE
        }
    }

    /**
     * Risk-based approval gate matching Muse's own browser defaults:
     *  - Read tools follow [autoAllowReadTools].
     *  - When [alwaysAskAllWrites] (Strict Mode) is enabled, every write tool prompts.
     *  - In default Smart Mode, browsing/tabs/search/scroll/normal clicks & typing run
     *    silently; approval is only requested for high-risk actions (pay, delete, send,
     *    explicit submit, vault/sensitive fields, screenshots, and unknown tools).
     *  - `press_key("Enter")` is allowed upfront and guarded by the live DOM safety net.
     */
    fun requiresApproval(
        toolName: String,
        alwaysAskAllWrites: Boolean,
        autoAllowReadTools: Boolean,
        targetLabel: String = "",
        targetUrl: String = "",
        rawText: String = "",
        keyArg: String = ""
    ): Boolean {
        val norm = toolName.trim().lowercase(Locale.ROOT)
        if (classifyTool(norm) == McpToolKind.READ) {
            return !autoAllowReadTools
        }
        if (alwaysAskAllWrites) return true

        return when (norm) {
            "capture_screenshot", "submit_form" -> true
            "type", "type_text" -> {
                rawText.contains("{{VAULT:", ignoreCase = true) ||
                    AgentSafetyGuard.isSensitiveField(type = "", ariaLabel = targetLabel)
            }
            "click", "click_element" -> {
                AgentSafetyGuard.evaluateApprovalRequirement(norm, targetLabel, targetUrl = "") != null
            }
            "select", "select_option" -> {
                AgentSafetyGuard.evaluateApprovalRequirement(norm, "$targetLabel $rawText", targetUrl = "") != null
            }
            "press_key" -> false
            "open_url", "navigate",
            "open_new_tab", "switch_tab", "close_tab",
            "search_web", "go_back", "go_forward", "reload",
            "scroll" -> false
            else -> true
        }
    }

    /**
     * Normalizes an endpoint URL entered by the user (`https://...` -> `wss://...`).
     * Enforces TLS (`wss://`) for public hosts; plaintext `ws://` is allowed strictly
     * for local loopback or RFC1918 LAN development hosts.
     */
    fun normalizeAndValidateEndpoint(raw: String): Result<NormalizedWsEndpoint> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter your Remote MCP server URL first."))
        }
        val upgraded = when {
            trimmed.startsWith("https://", ignoreCase = true) -> "wss://" + trimmed.substring(8)
            trimmed.startsWith("http://", ignoreCase = true) -> "ws://" + trimmed.substring(7)
            trimmed.startsWith("wss://", ignoreCase = true) -> trimmed
            trimmed.startsWith("ws://", ignoreCase = true) -> trimmed
            else -> return Result.failure(
                IllegalArgumentException("URL must start with wss:// or https://")
            )
        }
        val uri = runCatching { URI(upgraded) }.getOrElse {
            return Result.failure(IllegalArgumentException("Invalid server URL format."))
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        val host = uri.host?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (host.isEmpty()) {
            return Result.failure(IllegalArgumentException("Server URL is missing a valid host."))
        }
        val isTls = scheme == "wss"
        if (!isTls && !isLocalDevHost(host)) {
            return Result.failure(
                IllegalArgumentException("Use wss:// or https:// for remote servers (ws:// is only allowed for localhost/LAN).")
            )
        }
        val port = if (uri.port > 0) uri.port else if (isTls) 443 else 80
        val rawPath = uri.rawPath.takeUnless { it.isNullOrBlank() } ?: "/"
        val pathWithQuery = if (!uri.rawQuery.isNullOrBlank()) "$rawPath?${uri.rawQuery}" else rawPath
        return Result.success(
            NormalizedWsEndpoint(
                wsUri = uri,
                host = host,
                port = port,
                isTls = isTls,
                pathWithQuery = pathWithQuery
            )
        )
    }

    /**
     * Converts a normalized MCP bridge WebSocket endpoint (e.g. `wss://app.onrender.com/ws`)
     * into its public HTTPS `/health` liveness URL so Render free-tier servers wake up on app launch.
     * Never appends query parameters or credentials.
     */
    fun buildHealthCheckUrl(rawEndpoint: String): String? {
        val parsed = normalizeAndValidateEndpoint(rawEndpoint).getOrNull() ?: return null
        val scheme = if (parsed.isTls) "https" else "http"
        val defaultPort = if (parsed.isTls) 443 else 80
        val portSuffix = if (parsed.port == defaultPort) "" else ":${parsed.port}"
        val formattedHost = if (parsed.host.contains(':') && !parsed.host.startsWith('[')) {
            "[${parsed.host}]"
        } else {
            parsed.host
        }
        return "$scheme://$formattedHost$portSuffix/health"
    }

    /**
     * Converts a normalized MCP bridge endpoint (e.g. `wss://app.onrender.com/ws`)
     * into its authenticated HTTPS `/prompt` queue endpoint for Agent Panel -> Muse handoff.
     * Never appends query parameters or credentials.
     */
    fun buildPromptQueueUrl(rawEndpoint: String): String? {
        val health = buildHealthCheckUrl(rawEndpoint) ?: return null
        return health.removeSuffix("/health") + "/prompt"
    }

    /**
     * Validates and normalizes the embedded Muse Web portal URL shown inside the Agent Panel.
     * Strictly enforces HTTPS so login cookies and Meta accounts are never loaded over plaintext HTTP.
     */
    fun normalizeMuseWebUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return DEFAULT_MUSE_WEB_URL
        val candidate = when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
            trimmed.contains("://") -> return DEFAULT_MUSE_WEB_URL
            else -> "https://$trimmed"
        }
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return DEFAULT_MUSE_WEB_URL
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return DEFAULT_MUSE_WEB_URL
        if (scheme != "https" || uri.host.isNullOrBlank()) return DEFAULT_MUSE_WEB_URL
        return candidate
    }

    /**
     * Formats an instruction + active browser page context to share straight into Muse App / WhatsApp.
     */
    fun formatMuseShareMessage(prompt: String, activeUrl: String, activeTitle: String): String {
        val cleanPrompt = prompt.trim()
        val cleanUrl = activeUrl.trim()
        val cleanTitle = activeTitle.trim()
        return buildString {
            append(cleanPrompt)
            if (isSafeNavigationUrl(cleanUrl)) {
                append("\n\nActive Pip Pip tab")
                if (cleanTitle.isNotEmpty()) append(": ").append(cleanTitle.take(80))
                append("\n").append(cleanUrl)
            }
        }
    }

    fun isLocalDevHost(host: String): Boolean {
        val h = host.trim().lowercase(Locale.ROOT).removeSurrounding("[", "]")
        if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h == "10.0.2.2") return true
        if (h.startsWith("192.168.") || h.startsWith("10.")) return true
        val match172 = Regex("""^172\.(\d{1,3})\.\d{1,3}\.\d{1,3}$""").matchEntire(h)
        if (match172 != null) {
            val second = match172.groupValues[1].toIntOrNull() ?: return false
            if (second in 16..31) return true
        }
        return false
    }

    fun isSafeNavigationUrl(rawUrl: String): Boolean {
        val clean = rawUrl.trim()
        if (clean.isEmpty()) return false
        val uri = runCatching { URI(clean) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false
        return !uri.host.isNullOrBlank()
    }

    fun extractHostLabel(url: String): String {
        if (url.isBlank()) return "active tab"
        return AgentAutofillLogic.normalizeDomain(url).ifBlank { url.take(28) }
    }

    fun buildApprovalDescription(
        toolName: String,
        targetHost: String,
        expectedLabel: String,
        url: String,
        maskedText: String
    ): String {
        val site = targetHost.ifBlank { "this site" }
        return when (toolName.lowercase(Locale.ROOT)) {
            "open_url", "navigate" -> "Open ${extractHostLabel(url)} in Pip Pip?"
            "open_new_tab" -> {
                if (url.isNotBlank()) "Open new tab at ${extractHostLabel(url)} in Pip Pip?"
                else "Open a new tab in Pip Pip?"
            }
            "switch_tab" -> {
                val label = expectedLabel.ifBlank { "another tab" }
                "Switch active tab to \"$label\"?"
            }
            "close_tab" -> {
                val label = expectedLabel.ifBlank { site }
                "Close tab \"$label\"?"
            }
            "search_web" -> {
                val engine = expectedLabel.ifBlank { "the web" }
                val preview = maskedText.take(48)
                "Search $engine for \"$preview\"?"
            }
            "go_back" -> "Navigate back on $site?"
            "go_forward" -> "Navigate forward on $site?"
            "reload" -> "Reload $site in Pip Pip?"
            "click", "click_element" -> {
                val target = expectedLabel.ifBlank { "element" }
                "Click \"$target\" on $site?"
            }
            "submit_form" -> "Submit form on $site?"
            "type", "type_text" -> {
                val target = expectedLabel.ifBlank { "field" }
                val preview = maskedText.take(40)
                "Type \"$preview\" into \"$target\" on $site?"
            }
            "select", "select_option" -> {
                val target = expectedLabel.ifBlank { "dropdown" }
                "Select \"${maskedText.take(32)}\" in \"$target\" on $site?"
            }
            "press_key" -> "Press key \"${maskedText.take(16)}\" on $site?"
            "scroll" -> "Scroll page on $site?"
            "capture_screenshot" -> "Share a screenshot of $site with your MCP server?"
            else -> "Allow MCP tool \"$toolName\" on $site?"
        }
    }

    fun nextReconnectDelayMs(attempt: Int): Long {
        val safeAttempt = attempt.coerceIn(0, 5)
        return (2_000L shl safeAttempt).coerceAtMost(30_000L)
    }

    fun buildInitializeResult(protocolVersion: String = "2024-11-05"): JSONObject {
        return JSONObject()
            .put("protocolVersion", protocolVersion)
            .put(
                "capabilities",
                JSONObject().put("tools", JSONObject().put("listChanged", false))
            )
            .put(
                "serverInfo",
                JSONObject()
                    .put("name", "pip-pip-android-bridge")
                    .put("version", "1.1.0")
            )
    }

    data class McpToolSpec(
        val name: String,
        val description: String,
        val requiredArgs: List<String> = emptyList(),
        val argTypes: Map<String, String> = emptyMap()
    )

    val TOOL_SPECS: List<McpToolSpec> = listOf(
        McpToolSpec("ping", "Check bridge connectivity."),
        McpToolSpec(
            name = "get_active_tab",
            description = "Return URL, title, and loading state of the active browser tab (or tabId).",
            argTypes = mapOf("tabId" to "string")
        ),
        McpToolSpec("list_tabs", "List all open main browser tabs (excludes embedded Muse Web chat)."),
        McpToolSpec(
            name = "snapshot",
            description = "Capture compact interactive DOM element refs on the active tab or tabId.",
            argTypes = mapOf("tabId" to "string")
        ),
        McpToolSpec(
            name = "read_page",
            description = "Extract clean readable text from the active tab or tabId.",
            argTypes = mapOf("tabId" to "string")
        ),
        McpToolSpec(
            name = "extract_tables",
            description = "Extract structured HTML tables as CSV from the active tab or tabId.",
            argTypes = mapOf("tabId" to "string")
        ),
        McpToolSpec(
            name = "capture_screenshot",
            description = "Capture a scaled JPEG viewport screenshot of the active tab or tabId (approval-gated).",
            argTypes = mapOf("scale" to "number", "tabId" to "string")
        ),
        McpToolSpec(
            name = "open_url",
            description = "Navigate the active tab (or tabId) to an http/https URL.",
            requiredArgs = listOf("url"),
            argTypes = mapOf("url" to "string", "tabId" to "string")
        ),
        McpToolSpec(
            name = "open_new_tab",
            description = "Open a new browser tab (optionally loading an http/https URL without losing the current tab).",
            argTypes = mapOf("url" to "string", "switchToTab" to "boolean", "isIncognito" to "boolean")
        ),
        McpToolSpec(
            name = "switch_tab",
            description = "Switch the active browser tab by tabId.",
            requiredArgs = listOf("tabId"),
            argTypes = mapOf("tabId" to "string")
        ),
        McpToolSpec(
            name = "close_tab",
            description = "Close a browser tab by tabId (or the active tab if omitted).",
            argTypes = mapOf("tabId" to "string")
        ),
        McpToolSpec(
            name = "search_web",
            description = "Search using Pip Pip's configured search engine in the current or a new tab.",
            requiredArgs = listOf("query"),
            argTypes = mapOf("query" to "string", "newTab" to "boolean", "tabId" to "string")
        ),
        McpToolSpec(
            name = "go_back",
            description = "Navigate back in history on the active tab or tabId.",
            argTypes = mapOf("tabId" to "string")
        ),
        McpToolSpec(
            name = "go_forward",
            description = "Navigate forward in history on the active tab or tabId.",
            argTypes = mapOf("tabId" to "string")
        ),
        McpToolSpec(
            name = "reload",
            description = "Reload the active tab or tabId.",
            argTypes = mapOf("tabId" to "string")
        ),
        McpToolSpec(
            name = "click_element",
            description = "Click an element by snapshotId, targetId, and expectedLabel (optional tabId).",
            requiredArgs = listOf("snapshotId", "targetId", "expectedLabel"),
            argTypes = mapOf("snapshotId" to "integer", "targetId" to "integer", "expectedLabel" to "string", "tabId" to "string")
        ),
        McpToolSpec(
            name = "type_text",
            description = "Type text or {{VAULT:key}} token into a field (optional tabId).",
            requiredArgs = listOf("snapshotId", "targetId", "text", "expectedLabel"),
            argTypes = mapOf(
                "snapshotId" to "integer",
                "targetId" to "integer",
                "text" to "string",
                "expectedLabel" to "string",
                "tabId" to "string"
            )
        ),
        McpToolSpec(
            name = "select_option",
            description = "Select an option in a native <select> or custom combobox (optional tabId).",
            requiredArgs = listOf("snapshotId", "targetId", "value", "expectedLabel"),
            argTypes = mapOf(
                "snapshotId" to "integer",
                "targetId" to "integer",
                "value" to "string",
                "expectedLabel" to "string",
                "tabId" to "string"
            )
        ),
        McpToolSpec(
            name = "press_key",
            description = "Send a safe key (Enter, Escape, Tab, Backspace, ArrowDown, ArrowUp).",
            requiredArgs = listOf("key"),
            argTypes = mapOf("key" to "string", "tabId" to "string")
        ),
        McpToolSpec(
            name = "scroll",
            description = "Scroll the active page or tabId (down, up, top, bottom).",
            argTypes = mapOf("direction" to "string", "tabId" to "string")
        )
    )

    fun buildToolsListResult(): JSONObject {
        val list = org.json.JSONArray()
        TOOL_SPECS.forEach { spec ->
            val props = JSONObject()
            spec.argTypes.forEach { (arg, type) ->
                props.put(arg, JSONObject().put("type", type))
            }
            val schema = JSONObject()
                .put("type", "object")
                .put("properties", props)
            if (spec.requiredArgs.isNotEmpty()) {
                schema.put("required", org.json.JSONArray(spec.requiredArgs))
            }
            list.put(
                JSONObject()
                    .put("name", spec.name)
                    .put("description", spec.description)
                    .put("inputSchema", schema)
            )
        }
        return JSONObject().put("tools", list)
    }

    fun buildFastMcpEnvSnippet(endpointUrl: String): String {
        val cleanUrl = endpointUrl.trim().ifBlank { "wss://bridge.mydomain.com/mcp" }
        return buildString {
            appendLine("# Paste your copied pairing token into your server environment:")
            appendLine("PIP_PIP_BRIDGE_URL=\"$cleanUrl\"")
            appendLine("PIP_PIP_BRIDGE_TOKEN=\"<PASTE_COPIED_TOKEN_HERE>\"")
            appendLine("# Send header on WebSocket upgrade:")
            append("Authorization: Bearer \$PIP_PIP_BRIDGE_TOKEN")
        }
    }

    fun buildJsonRpcResult(id: Any?, result: JSONObject): String {
        return JSONObject().apply {
            put("jsonrpc", "2.0")
            if (id != null) put("id", id) else put("id", JSONObject.NULL)
            put("result", result)
        }.toString()
    }

    fun buildJsonRpcError(id: Any?, code: Int, message: String): String {
        return JSONObject().apply {
            put("jsonrpc", "2.0")
            if (id != null) put("id", id) else put("id", JSONObject.NULL)
            put(
                "error",
                JSONObject().apply {
                    put("code", code)
                    put("message", message.take(240))
                }
            )
        }.toString()
    }

    val HELLO_TOOLS: List<String> = listOf(
        "ping",
        "get_active_tab",
        "list_tabs",
        "snapshot",
        "read_page",
        "extract_tables",
        "capture_screenshot",
        "open_url",
        "open_new_tab",
        "switch_tab",
        "close_tab",
        "search_web",
        "go_back",
        "go_forward",
        "reload",
        "click_element",
        "type_text",
        "select_option",
        "submit_form",
        "press_key",
        "scroll"
    )

    fun buildHelloMessage(appVersion: String = "1.0.0"): String {
        val tools = org.json.JSONArray(HELLO_TOOLS)
        return JSONObject().apply {
            put("jsonrpc", "2.0")
            put("method", "bridge/hello")
            put(
                "params",
                JSONObject().apply {
                    put("client", "pip-pip-android")
                    put("version", appVersion)
                    put("tools", tools)
                }
            )
        }.toString()
    }

    fun computeWebSocketAccept(clientKey: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
        val hash = digest.digest((clientKey.trim() + WS_GUID).toByteArray(Charsets.US_ASCII))
        return Base64.getEncoder().encodeToString(hash)
    }

    fun formatTimestamp(timestampMs: Long): String {
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestampMs))
    }
}
