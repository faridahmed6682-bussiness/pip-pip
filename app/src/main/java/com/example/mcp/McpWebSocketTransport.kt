package com.example.mcp

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Self-contained RFC 6455 WebSocket client for connecting Pip Pip to a user-owned
 * Remote MCP bridge server (FastMCP / mcp-kotlin-sdk) with zero extra dependencies.
 *
 * Security guarantees:
 *  - TLS hostname verification + SNI enabled for all `wss://` endpoints
 *  - Bearer pairing token sent via `Authorization` header (never in URL query strings)
 *  - Strict `Sec-WebSocket-Accept` handshake validation
 *  - Client-to-server masking on every outbound frame + 4 MiB inbound payload cap
 */
class McpWebSocketTransport(
    private val endpoint: NormalizedWsEndpoint,
    private val bearerToken: String,
    private val onOpen: () -> Unit,
    private val onMessage: (String) -> Unit,
    private val onClosed: (String) -> Unit,
    private val onFailure: (String) -> Unit,
    private val onHeartbeat: (Long) -> Unit = {}
) {
    private val running = AtomicBoolean(false)
    private val writeLock = Any()
    private val rng = SecureRandom()

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var output: OutputStream? = null

    @Volatile
    private var worker: Thread? = null

    @Volatile
    private var pingThread: Thread? = null

    @Volatile
    private var lastInboundAtMs: Long = 0L

    @Volatile
    private var lastPingSentAtMs: Long = 0L

    @Volatile
    private var awaitingSinceMs: Long = 0L

    @Volatile
    private var awaitingPong: Boolean = false

    fun connect() {
        if (!running.compareAndSet(false, true)) return
        worker = Thread(
            {
                try {
                    openAndLoop()
                } catch (ex: Exception) {
                    if (running.getAndSet(false)) {
                        onFailure(ex.message?.take(140) ?: "Connection failed")
                    }
                } finally {
                    closeSocketQuietly()
                }
            },
            "pippip-mcp-ws"
        ).apply {
            isDaemon = true
            start()
        }
    }

    fun sendText(text: String): Boolean {
        if (!running.get()) return false
        val payload = text.toByteArray(Charsets.UTF_8)
        return runCatching {
            writeFrame(opcode = 0x1, payload = payload)
            true
        }.getOrElse {
            if (running.getAndSet(false)) {
                onFailure("Failed to send frame: ${it.message?.take(80) ?: "closed"}")
            }
            closeSocketQuietly()
            false
        }
    }

    fun close(reason: String = "Client disconnected") {
        if (!running.getAndSet(false)) return
        runCatching {
            val codeBytes = byteArrayOf(0x03, 0xE8.toByte()) // 1000 normal closure
            writeFrame(opcode = 0x8, payload = codeBytes)
        }
        closeSocketQuietly()
        onClosed(reason)
    }

    private fun openAndLoop() {
        val rawSocket = Socket()
        rawSocket.tcpNoDelay = true
        rawSocket.keepAlive = true
        socket = rawSocket
        if (!running.get()) {
            closeSocketQuietly()
            return
        }
        rawSocket.connect(InetSocketAddress(endpoint.host, endpoint.port), CONNECT_TIMEOUT_MS)
        rawSocket.soTimeout = READ_TIMEOUT_MS
        if (!running.get()) {
            closeSocketQuietly()
            return
        }

        val activeSocket: Socket = if (endpoint.isTls) {
            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val ssl = sslFactory.createSocket(
                rawSocket,
                endpoint.host,
                endpoint.port,
                true
            ) as SSLSocket
            socket = ssl
            val params = SSLParameters().apply {
                endpointIdentificationAlgorithm = "HTTPS"
                val cleanHost = endpoint.host.removeSurrounding("[", "]")
                val isIpLiteral = cleanHost.contains(':') || cleanHost.matches(Regex("""^\d{1,3}(\.\d{1,3}){3}$"""))
                if (!isIpLiteral && cleanHost.contains('.')) {
                    serverNames = listOf(SNIHostName(cleanHost))
                }
            }
            ssl.sslParameters = params
            ssl.startHandshake()
            ssl
        } else {
            rawSocket
        }

        socket = activeSocket
        if (!running.get()) {
            closeSocketQuietly()
            return
        }
        val input = BufferedInputStream(activeSocket.getInputStream())
        val out = activeSocket.getOutputStream()
        output = out

        val clientKeyBytes = ByteArray(16).also { rng.nextBytes(it) }
        val clientKey = Base64.getEncoder().encodeToString(clientKeyBytes)
        val expectedAccept = McpBridgeLogic.computeWebSocketAccept(clientKey)

        val defaultPort = if (endpoint.isTls) 443 else 80
        val hostHeader = if (endpoint.port == defaultPort) endpoint.host else "${endpoint.host}:${endpoint.port}"
        val cleanToken = bearerToken.replace(Regex("[\\r\\n]"), "").trim()

        val req = buildString {
            append("GET ${endpoint.pathWithQuery} HTTP/1.1\r\n")
            append("Host: $hostHeader\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: $clientKey\r\n")
            append("Sec-WebSocket-Version: 13\r\n")
            if (cleanToken.isNotEmpty()) {
                append("Authorization: Bearer $cleanToken\r\n")
            }
            append("X-Pip-Pip-Bridge: 1.0\r\n")
            append("\r\n")
        }
        out.write(req.toByteArray(Charsets.US_ASCII))
        out.flush()

        val statusLine = readHttpLine(input)
        if (!statusLine.startsWith("HTTP/1.1 101") && !statusLine.startsWith("HTTP/1.0 101")) {
            error("Server rejected upgrade: ${statusLine.ifBlank { "no response" }}")
        }
        var acceptHeader = ""
        while (true) {
            val line = readHttpLine(input)
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                val name = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                if (name == "sec-websocket-accept") {
                    acceptHeader = value
                }
            }
        }
        if (acceptHeader != expectedAccept) {
            error("Invalid WebSocket handshake verification from server.")
        }

        // Keepalive ping/pong monitor handles half-open TCP detection; secondary soTimeout guards stuck reads.
        activeSocket.soTimeout = SOCKET_IDLE_TIMEOUT_MS
        val connectedAt = System.currentTimeMillis()
        lastInboundAtMs = connectedAt
        lastPingSentAtMs = connectedAt
        awaitingSinceMs = 0L
        awaitingPong = false
        onOpen()
        sendText(McpBridgeLogic.buildHelloMessage())
        startKeepalivePing()

        val fragmentBuffer = ByteArrayOutputStream()
        while (running.get()) {
            val b0 = input.read()
            if (b0 < 0) {
                if (running.getAndSet(false)) onClosed("Server closed connection")
                return
            }
            val b1 = input.read()
            if (b1 < 0) throw EOFException("Unexpected end of frame header")

            val fin = (b0 and 0x80) != 0
            val opcode = b0 and 0x0F
            val masked = (b1 and 0x80) != 0
            var length = (b1 and 0x7F).toLong()
            if (length == 126L) {
                val hi = readByteOrThrow(input)
                val lo = readByteOrThrow(input)
                length = ((hi shl 8) or lo).toLong()
            } else if (length == 127L) {
                length = 0L
                repeat(8) {
                    length = (length shl 8) or readByteOrThrow(input).toLong()
                }
            }
            if (length < 0 || length > MAX_FRAME_BYTES) {
                error("Incoming frame exceeded 4 MiB limit.")
            }

            val maskKey = if (masked) ByteArray(4).also { readFully(input, it) } else null
            val payload = ByteArray(length.toInt())
            if (length > 0) {
                readFully(input, payload)
                if (maskKey != null) {
                    for (i in payload.indices) {
                        payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                    }
                }
            }

            // Any received frame proves the downstream link is still alive.
            val nowMs = System.currentTimeMillis()
            lastInboundAtMs = nowMs

            when (opcode) {
                0x1, 0x0 -> { // text or continuation
                    if (fragmentBuffer.size() + payload.size > MAX_FRAME_BYTES) {
                        error("Fragmented message exceeded 4 MiB limit.")
                    }
                    fragmentBuffer.write(payload)
                    if (fin) {
                        val text = fragmentBuffer.toString(Charsets.UTF_8.name())
                        fragmentBuffer.reset()
                        // Any inbound text frame proves the server path is alive and resets the watchdog.
                        val sentAt = lastPingSentAtMs
                        val wasAwaiting = awaitingPong
                        awaitingPong = false
                        awaitingSinceMs = 0L
                        when {
                            McpBridgeLogic.isBridgePongMessage(text) -> {
                                if (wasAwaiting && sentAt > 0L) {
                                    onHeartbeat((nowMs - sentAt).coerceAtLeast(0L))
                                }
                            }
                            McpBridgeLogic.isBridgePingMessage(text) -> {
                                runCatching {
                                    val pong = """{"jsonrpc":"2.0","method":"bridge/pong"}"""
                                    writeFrame(opcode = 0x1, payload = pong.toByteArray(Charsets.UTF_8))
                                }
                            }
                            else -> onMessage(text)
                        }
                    }
                }
                0x9 -> { // WS ping from server/proxy -> respond with RFC 6455 pong
                    runCatching { writeFrame(opcode = 0xA, payload = payload) }
                }
                0xA -> { // optional WS pong if proxy forwards it -> clear watchdog as bonus
                    val sentAt = lastPingSentAtMs
                    val wasAwaiting = awaitingPong
                    awaitingPong = false
                    awaitingSinceMs = 0L
                    if (wasAwaiting && sentAt > 0L) {
                        onHeartbeat((nowMs - sentAt).coerceAtLeast(0L))
                    }
                }
                0x8 -> { // close -> preserve server close code (e.g. 4401 Unauthorized)
                    val closeReason = McpBridgeLogic.parseCloseFrameReason(payload)
                    if (running.getAndSet(false)) onClosed(closeReason)
                    return
                }
                else -> Unit // ignore binary/extension frames
            }
        }
    }

    private fun writeFrame(opcode: Int, payload: ByteArray) {
        val out = output ?: error("Socket not connected")
        val mask = ByteArray(4).also { rng.nextBytes(it) }
        synchronized(writeLock) {
            out.write(0x80 or (opcode and 0x0F))
            when {
                payload.size < 126 -> out.write(0x80 or payload.size)
                payload.size <= 0xFFFF -> {
                    out.write(0x80 or 126)
                    out.write((payload.size ushr 8) and 0xFF)
                    out.write(payload.size and 0xFF)
                }
                else -> {
                    out.write(0x80 or 127)
                    val len = payload.size.toLong()
                    for (shift in 56 downTo 0 step 8) {
                        out.write(((len ushr shift) and 0xFFL).toInt())
                    }
                }
            }
            out.write(mask)
            val masked = ByteArray(payload.size)
            for (i in payload.indices) {
                masked[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            }
            out.write(masked)
            out.flush()
        }
    }

    private fun readHttpLine(input: InputStream): String {
        val buf = ByteArrayOutputStream()
        while (true) {
            val ch = input.read()
            if (ch < 0) throw EOFException("Unexpected EOF during handshake")
            if (ch == '\n'.code) break
            if (ch != '\r'.code) buf.write(ch)
            if (buf.size() > 8192) error("Handshake header line too long")
        }
        return buf.toString(Charsets.US_ASCII.name())
    }

    private fun readByteOrThrow(input: InputStream): Int {
        val b = input.read()
        if (b < 0) throw EOFException("Unexpected EOF reading WebSocket frame")
        return b
    }

    private fun readFully(input: InputStream, target: ByteArray) {
        var offset = 0
        while (offset < target.size) {
            val read = input.read(target, offset, target.size - offset)
            if (read < 0) throw EOFException("Unexpected EOF reading WebSocket payload")
            offset += read
        }
    }

    private fun startKeepalivePing() {
        pingThread?.interrupt()
        pingThread = Thread(
            {
                while (running.get()) {
                    try {
                        Thread.sleep(PING_CHECK_INTERVAL_MS)
                        if (!running.get()) break
                        val now = System.currentTimeMillis()
                        if (
                            McpBridgeLogic.isPongTimedOut(
                                awaitingPong = awaitingPong,
                                lastPingSentAtMs = awaitingSinceMs,
                                lastInboundAtMs = lastInboundAtMs,
                                nowMs = now,
                                pongTimeoutMs = McpBridgeLogic.PONG_TIMEOUT_MS
                            )
                        ) {
                            if (running.getAndSet(false)) {
                                onFailure("Connection lost (heartbeat timeout)")
                            }
                            closeSocketQuietly()
                            break
                        }
                        if (now - lastPingSentAtMs >= McpBridgeLogic.PING_INTERVAL_MS) {
                            lastPingSentAtMs = now
                            if (!awaitingPong) {
                                awaitingSinceMs = now
                                awaitingPong = true
                            }
                            val pingJson = McpBridgeLogic.buildBridgePingMessage(now)
                            writeFrame(opcode = 0x1, payload = pingJson.toByteArray(Charsets.UTF_8))
                        }
                    } catch (_: InterruptedException) {
                        break
                    } catch (_: Exception) {
                        if (running.getAndSet(false)) {
                            onFailure("Keepalive ping failed")
                        }
                        closeSocketQuietly()
                        break
                    }
                }
            },
            "pippip-mcp-ping"
        ).apply {
            isDaemon = true
            start()
        }
    }

    private fun closeSocketQuietly() {
        pingThread?.interrupt()
        pingThread = null
        awaitingPong = false
        awaitingSinceMs = 0L
        runCatching { socket?.close() }
        socket = null
        output = null
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 12_000
        private const val PING_CHECK_INTERVAL_MS = 5_000L
        private const val SOCKET_IDLE_TIMEOUT_MS = 75_000
        private const val MAX_FRAME_BYTES = 4 * 1024 * 1024
    }
}
