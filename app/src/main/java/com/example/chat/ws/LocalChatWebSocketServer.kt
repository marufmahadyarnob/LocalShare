package com.example.chat.ws

import com.example.chat.transport.ChatPeerEndpoint
import com.example.chat.transport.ChatPeerTransport
import com.example.domain.model.AppSettings
import com.example.security.SecurityValidator
import com.example.security.SessionManager
import com.example.security.SlidingWindowRateLimiter
import com.example.server.LocalShareHttpServer
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class LocalChatWebSocketServer(
    private val port: Int,
    private val httpListeningPortProvider: () -> Int,
    private val sessionManager: SessionManager,
    private val settingsProvider: () -> AppSettings,
    private val listener: WebSocketEventsListener,
) : ChatPeerTransport {
    interface WebSocketEventsListener {
        fun onClientConnected(connection: ClientConnection)
        fun onClientTextFrame(connection: ClientConnection, text: String)
        fun onClientDisconnected(connection: ClientConnection)
    }

    class ClientConnection internal constructor(
        override val connectionId: String,
        override val clientIp: String,
        val sessionToken: String,
        val userAgent: String?,
        private val socket: Socket,
        private val output: BufferedOutputStream,
    ) : ChatPeerEndpoint {
        @Volatile
        override var peerId: String? = null

        @Volatile
        override var displayName: String? = null

        @Volatile
        var lastActivityMs: Long = System.currentTimeMillis()

        private val writeLock = Any()
        private val closed = AtomicBoolean(false)

        val isOpen: Boolean
            get() = !closed.get() && !socket.isClosed

        override fun sendJson(payload: JSONObject): Boolean {
            return sendText(payload.toString())
        }

        fun sendText(text: String): Boolean {
            if (closed.get() || socket.isClosed) return false
            return synchronized(writeLock) {
                if (closed.get() || socket.isClosed) return@synchronized false
                try {
                    WebSocketFrameCodec.writeTextFrame(output, text)
                    true
                } catch (_: Exception) {
                    closeQuietly()
                    false
                }
            }
        }

        fun sendPing(): Boolean {
            if (closed.get() || socket.isClosed) return false
            return synchronized(writeLock) {
                if (closed.get() || socket.isClosed) return@synchronized false
                try {
                    WebSocketFrameCodec.writePingFrame(output)
                    true
                } catch (_: Exception) {
                    closeQuietly()
                    false
                }
            }
        }

        fun sendPong(payload: ByteArray): Boolean {
            if (closed.get() || socket.isClosed) return false
            return synchronized(writeLock) {
                if (closed.get() || socket.isClosed) return@synchronized false
                try {
                    WebSocketFrameCodec.writePongFrame(output, payload)
                    true
                } catch (_: Exception) {
                    closeQuietly()
                    false
                }
            }
        }

        fun closeWithReason(code: Int = 1000, reason: String = "Closing") {
            if (!closed.compareAndSet(false, true)) return
            synchronized(writeLock) {
                runCatching { WebSocketFrameCodec.writeCloseFrame(output, code, reason) }
            }
            runCatching { socket.close() }
        }

        fun closeQuietly() {
            if (!closed.compareAndSet(false, true)) return
            runCatching { socket.close() }
        }
    }

    private val connections = ConcurrentHashMap<String, ClientConnection>()
    private val handshakeRateLimiter = SlidingWindowRateLimiter(maxRequestsPerWindow = 40, windowMillis = 10_000L)
    private val frameRateLimiter = SlidingWindowRateLimiter(maxRequestsPerWindow = 120, windowMillis = 10_000L)
    private val running = AtomicBoolean(false)

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var clientExecutor: ExecutorService? = null

    @Volatile
    private var heartbeatScheduler: ScheduledExecutorService? = null

    val listeningPort: Int
        get() = serverSocket?.localPort ?: port

    val isAlive: Boolean
        get() = running.get() && serverSocket?.isClosed == false

    val connectedCount: Int
        get() = connections.size

    @Synchronized
    fun start() {
        if (running.get()) return
        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), port), 50)
        serverSocket = socket
        running.set(true)

        val exec = Executors.newCachedThreadPool { r ->
            Thread(r, "LocalShare-WS-Client").apply { isDaemon = true }
        }
        clientExecutor = exec

        val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "LocalShare-WS-Heartbeat").apply { isDaemon = true }
        }
        heartbeatScheduler = scheduler
        scheduler.scheduleAtFixedRate(
            { runHeartbeatCheck() },
            20L,
            20L,
            TimeUnit.SECONDS,
        )

        val acceptor = Thread({
            while (running.get() && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    exec.execute { handleSocket(client) }
                } catch (_: IOException) {
                    if (!running.get()) break
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }, "LocalShare-WS-Accept").apply { isDaemon = true }
        acceptThread = acceptor
        acceptor.start()
    }

    @Synchronized
    fun stop() {
        if (!running.compareAndSet(true, false)) {
            runCatching { serverSocket?.close() }
            serverSocket = null
            return
        }

        val notice = JSONObject().put("type", "server_stopping")
        connections.values.toList().forEach { conn ->
            runCatching { conn.sendJson(notice) }
            runCatching { conn.closeWithReason(1001, "Server stopping") }
        }
        connections.clear()

        runCatching { heartbeatScheduler?.shutdownNow() }
        heartbeatScheduler = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { clientExecutor?.shutdownNow() }
        clientExecutor = null
        acceptThread = null
        handshakeRateLimiter.clear()
        frameRateLimiter.clear()
    }

    override fun disconnectIp(rawIp: String, reason: String) {
        val cleanTarget = normalizeIp(rawIp)
        val kickedNotice = JSONObject()
            .put("type", "kicked_or_blocked")
            .put("reason", reason)
        connections.values.filter { normalizeIp(it.clientIp) == cleanTarget }.forEach { conn ->
            runCatching { conn.sendJson(kickedNotice) }
            conn.closeWithReason(4003, reason)
            connections.remove(conn.connectionId)
            listener.onClientDisconnected(conn)
        }
    }

    override fun sendToPeer(
        peerId: String,
        payload: JSONObject,
        excludeConnectionId: String?,
    ): Int {
        val serialized = payload.toString()
        var sent = 0
        for (conn in connections.values) {
            if (conn.peerId == peerId && conn.connectionId != excludeConnectionId && conn.isOpen) {
                if (conn.sendText(serialized)) {
                    sent++
                }
            }
        }
        return sent
    }

    override fun broadcast(payload: JSONObject, excludeConnectionId: String?) {
        val serialized = payload.toString()
        for (conn in connections.values) {
            if (conn.connectionId != excludeConnectionId && conn.isOpen) {
                conn.sendText(serialized)
            }
        }
    }

    override fun activePeerIds(): Set<String> {
        return connections.values.mapNotNull { it.peerId }.toSet()
    }

    private fun runHeartbeatCheck() {
        if (!running.get()) return
        val now = System.currentTimeMillis()
        for (conn in connections.values.toList()) {
            if (!conn.isOpen || now - conn.lastActivityMs > 65_000L) {
                conn.closeQuietly()
                connections.remove(conn.connectionId)
                listener.onClientDisconnected(conn)
                continue
            }
            conn.sendPing()
        }
    }

    private fun handleSocket(socket: Socket) {
        var connection: ClientConnection? = null
        try {
            socket.soTimeout = 15_000
            socket.tcpNoDelay = true
            val remoteIp = socket.inetAddress?.hostAddress ?: "unknown"
            if (!SecurityValidator.isLocalNetworkIp(remoteIp)) {
                sendHttpError(socket, "403 Forbidden", "Local network only")
                return
            }
            if (sessionManager.isIpBlocked(remoteIp)) {
                sendHttpError(socket, "403 Forbidden", "Device blocked by host")
                return
            }
            if (!handshakeRateLimiter.allow(remoteIp)) {
                sendHttpError(socket, "429 Too Many Requests", "Rate limit exceeded")
                return
            }

            val input = BufferedInputStream(socket.getInputStream(), 16 * 1024)
            val output = BufferedOutputStream(socket.getOutputStream(), 16 * 1024)
            val req = WebSocketFrameCodec.readHttpUpgradeRequest(input)
            if (req == null || req.method != "GET") {
                sendHttpError(socket, "400 Bad Request", "Invalid upgrade request")
                return
            }

            val upgradeHdr = req.headers["upgrade"]?.lowercase()
            val wsKey = req.headers["sec-websocket-key"]
            if (upgradeHdr != "websocket" || wsKey.isNullOrBlank()) {
                sendHttpError(socket, "400 Bad Request", "Missing WebSocket upgrade headers")
                return
            }

            val originHeader = req.headers["origin"]
            val httpPort = httpListeningPortProvider()
            if (!originHeader.isNullOrBlank()) {
                val allowed = LocalShareHttpServer.isAllowedOriginHeaders(
                    secFetchSite = req.headers["sec-fetch-site"],
                    originHeader = originHeader,
                    hostHeader = null,
                    listeningPort = httpPort,
                )
                if (!allowed) {
                    sendHttpError(socket, "403 Forbidden", "Origin rejected")
                    return
                }
            }

            val token = req.queryParams["token"]?.takeIf { it.isNotBlank() }
                ?: extractCookieToken(req.headers["cookie"])
            val userAgent = req.headers["user-agent"]
            val settings = settingsProvider()
            val resolvedToken = if (settings.requireSessionToken) {
                sessionManager.validateAndResolveSessionToken(token, remoteIp, userAgent)
            } else {
                sessionManager.openOrResolveLocalSession(token, remoteIp, userAgent)
            }
            if (resolvedToken == null) {
                sendHttpError(socket, "401 Unauthorized", "Invalid or expired session")
                return
            }

            val acceptKey = WebSocketFrameCodec.computeAcceptKey(wsKey)
            val handshakeResp = buildString {
                append("HTTP/1.1 101 Switching Protocols\r\n")
                append("Upgrade: websocket\r\n")
                append("Connection: Upgrade\r\n")
                append("Sec-WebSocket-Accept: $acceptKey\r\n")
                append("\r\n")
            }
            output.write(handshakeResp.toByteArray(Charsets.US_ASCII))
            output.flush()

            // Connected: use generous read timeout paired with 20s heartbeat ping
            socket.soTimeout = 70_000

            val conn = ClientConnection(
                connectionId = UUID.randomUUID().toString(),
                clientIp = remoteIp,
                sessionToken = resolvedToken,
                userAgent = userAgent,
                socket = socket,
                output = output,
            )
            connection = conn
            connections[conn.connectionId] = conn
            listener.onClientConnected(conn)

            val fragmentBuffer = ByteArrayOutputStream()
            var fragmentedOpcode = -1

            while (running.get() && conn.isOpen) {
                val frame = WebSocketFrameCodec.readFrame(input, requireMasked = true) ?: break
                conn.lastActivityMs = System.currentTimeMillis()

                when (frame.opcode) {
                    WebSocketFrameCodec.OPCODE_PING -> {
                        conn.sendPong(frame.payload)
                    }
                    WebSocketFrameCodec.OPCODE_PONG -> {
                        // Heartbeat acknowledged
                    }
                    WebSocketFrameCodec.OPCODE_CLOSE -> {
                        conn.closeWithReason(1000, "Normal closure")
                        break
                    }
                    WebSocketFrameCodec.OPCODE_TEXT, WebSocketFrameCodec.OPCODE_CONTINUATION -> {
                        if (!frameRateLimiter.allow(conn.connectionId)) {
                            conn.sendJson(
                                JSONObject()
                                    .put("type", "error")
                                    .put("message", "Message rate limit exceeded"),
                            )
                            continue
                        }
                        if (frame.opcode == WebSocketFrameCodec.OPCODE_TEXT) {
                            if (frame.fin) {
                                val msgText = String(frame.payload, Charsets.UTF_8)
                                listener.onClientTextFrame(conn, msgText)
                            } else {
                                fragmentBuffer.reset()
                                fragmentBuffer.write(frame.payload)
                                fragmentedOpcode = WebSocketFrameCodec.OPCODE_TEXT
                            }
                        } else if (fragmentedOpcode == WebSocketFrameCodec.OPCODE_TEXT) {
                            if (fragmentBuffer.size() + frame.payload.size > WebSocketFrameCodec.MAX_FRAME_PAYLOAD_BYTES) {
                                conn.closeWithReason(1009, "Message too big")
                                break
                            }
                            fragmentBuffer.write(frame.payload)
                            if (frame.fin) {
                                val msgText = String(fragmentBuffer.toByteArray(), Charsets.UTF_8)
                                fragmentBuffer.reset()
                                fragmentedOpcode = -1
                                listener.onClientTextFrame(conn, msgText)
                            }
                        }
                    }
                    else -> {
                        conn.closeWithReason(1003, "Unsupported opcode")
                        break
                    }
                }
            }
        } catch (_: Exception) {
            // Connection closed or timed out
        } finally {
            connection?.let { conn ->
                connections.remove(conn.connectionId)
                conn.closeQuietly()
                listener.onClientDisconnected(conn)
            } ?: runCatching { socket.close() }
        }
    }

    private fun extractCookieToken(cookieHeader: String?): String? {
        if (cookieHeader.isNullOrBlank()) return null
        return cookieHeader.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("ls_session=") }
            ?.substringAfter("ls_session=")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    private fun sendHttpError(socket: Socket, statusLine: String, message: String) {
        runCatching {
            val out = socket.getOutputStream()
            val body = message.toByteArray(Charsets.UTF_8)
            val headers = "HTTP/1.1 $statusLine\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
            out.write(headers.toByteArray(Charsets.US_ASCII))
            out.write(body)
            out.flush()
            socket.close()
        }
    }

    private fun normalizeIp(raw: String): String {
        val cleaned = raw.trim().substringBefore('%')
        return if (cleaned.startsWith("::ffff:", ignoreCase = true)) {
            cleaned.substring(7)
        } else {
            cleaned
        }
    }
}
