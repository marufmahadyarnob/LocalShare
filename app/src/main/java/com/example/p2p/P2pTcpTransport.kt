package com.example.p2p

import com.example.hotspot.HotspotErrorCode
import com.example.security.SecurityValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class P2pGuestConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR,
}

data class P2pGuestConnectionInfo(
    val status: P2pGuestConnectionStatus = P2pGuestConnectionStatus.DISCONNECTED,
    val hostIp: String? = null,
    val hostPort: Int? = null,
    val hostId: String? = null,
    val hostName: String? = null,
    val sessionToken: String? = null,
    val maxUploadBytes: Long = 0L,
    val connectedAtMs: Long? = null,
    val lastPongAtMs: Long? = null,
    val errorCode: HotspotErrorCode = HotspotErrorCode.NONE,
    val errorMessage: String? = null,
)

class P2pHostServer(
    private val pairingManager: P2pPairingManager,
    private val hostNameProvider: () -> String,
    private val maxUploadBytesProvider: () -> Long,
    private val onControlFrame: (
        session: P2pPeerSession,
        type: String,
        payload: JSONObject,
        replyWriter: (String, JSONObject) -> Unit,
    ) -> Unit = { _, _, _, _ -> },
    private val onBinaryStreamAccepted: (
        (socket: Socket, input: DataInputStream, output: DataOutputStream, remoteIp: String) -> Unit
    )? = null,
    private val onPeerConnected: (P2pPeerSession) -> Unit = {},
    private val onPeerDisconnected: (P2pPeerSession) -> Unit = {},
) {
    companion object {
        private const val HANDSHAKE_TIMEOUT_MS = 10_000
        private const val CONTROL_IDLE_TIMEOUT_MS = 45_000
        private const val BINARY_SOCKET_TIMEOUT_MS = 30_000
        private const val MAX_CONCURRENT_SOCKETS = 32
    }

    private data class ActiveControlConnection(
        val session: P2pPeerSession,
        val socket: Socket,
        val output: DataOutputStream,
    )

    private val running = AtomicBoolean(false)
    private val activeSocketsCount = AtomicInteger(0)

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var workerPool: ExecutorService? = null

    private val activeControls = ConcurrentHashMap<String, ActiveControlConnection>()

    val isRunning: Boolean
        get() = running.get() && serverSocket?.isClosed == false

    val boundPort: Int?
        get() = serverSocket?.takeIf { !it.isClosed }?.localPort?.takeIf { it > 0 }

    @Synchronized
    @Throws(IOException::class)
    fun start(desiredPort: Int = P2pProtocol.DEFAULT_TCP_PORT, maxPortOffset: Int = 10): Int {
        if (isRunning) {
            return boundPort ?: desiredPort
        }
        stop()

        val candidates = if (desiredPort == 0) {
            listOf(0)
        } else {
            val safeDesired = if (SecurityValidator.isValidPort(desiredPort)) desiredPort else P2pProtocol.DEFAULT_TCP_PORT
            (safeDesired..minOf(65535, safeDesired + maxPortOffset)).toList()
        }

        var bound: ServerSocket? = null
        var lastError: IOException? = null
        val wildcard = InetAddress.getByAddress(byteArrayOf(0, 0, 0, 0))

        for (candidatePort in candidates) {
            val ss = ServerSocket()
            try {
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(wildcard, candidatePort), 32)
                bound = ss
                break
            } catch (e: BindException) {
                runCatching { ss.close() }
                lastError = e
            } catch (e: IOException) {
                runCatching { ss.close() }
                lastError = e
                if (e.message?.contains("Address already in use", ignoreCase = true) != true) {
                    break
                }
            }
        }

        val activeServer = bound ?: throw (lastError ?: IOException("Failed to bind TCP server socket"))
        serverSocket = activeServer
        running.set(true)
        workerPool = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "LocalShare-P2pWorker").apply { isDaemon = true }
        }

        val thread = Thread({ acceptLoop(activeServer) }, "LocalShare-P2pAccept").apply {
            isDaemon = true
            start()
        }
        acceptThread = thread
        return activeServer.localPort
    }

    @Synchronized
    fun stop() {
        running.set(false)
        val ss = serverSocket
        serverSocket = null
        runCatching { ss?.close() }

        activeControls.values.forEach { conn ->
            runCatching { conn.socket.close() }
        }
        activeControls.clear()

        workerPool?.shutdownNow()
        workerPool = null
        acceptThread = null
        activeSocketsCount.set(0)
    }

    fun sendToPeer(sessionToken: String, type: String, payload: JSONObject = JSONObject()): Boolean {
        val conn = activeControls[sessionToken] ?: return false
        return runCatching {
            P2pProtocol.writeControlFrame(conn.output, type, payload)
            true
        }.getOrElse {
            runCatching { conn.socket.close() }
            false
        }
    }

    fun broadcastToPeers(type: String, payload: JSONObject = JSONObject()): Int {
        var sent = 0
        for (conn in activeControls.values) {
            val ok = runCatching {
                P2pProtocol.writeControlFrame(conn.output, type, payload)
                true
            }.getOrDefault(false)
            if (ok) sent++ else runCatching { conn.socket.close() }
        }
        return sent
    }

    fun disconnectPeerByIp(remoteIp: String) {
        val norm = normalizeIp(remoteIp)
        activeControls.values
            .filter { it.session.remoteIp == norm }
            .forEach { conn ->
                runCatching {
                    P2pProtocol.writeControlFrame(
                        conn.output,
                        P2pProtocol.TYPE_DISCONNECT,
                        JSONObject().put("reason", "Disconnected by Host"),
                    )
                }
                runCatching { conn.socket.close() }
            }
    }

    private fun acceptLoop(activeServer: ServerSocket) {
        while (running.get() && !activeServer.isClosed) {
            val client = try {
                activeServer.accept()
            } catch (_: SocketException) {
                break
            } catch (_: IOException) {
                if (!running.get() || activeServer.isClosed) break
                continue
            }

            if (!running.get()) {
                runCatching { client.close() }
                break
            }

            if (activeSocketsCount.get() >= MAX_CONCURRENT_SOCKETS) {
                runCatching { client.close() }
                continue
            }

            val pool = workerPool
            if (pool == null || pool.isShutdown) {
                runCatching { client.close() }
                break
            }

            activeSocketsCount.incrementAndGet()
            runCatching {
                pool.execute {
                    try {
                        handleClientSocket(client)
                    } finally {
                        activeSocketsCount.decrementAndGet()
                    }
                }
            }.onFailure {
                activeSocketsCount.decrementAndGet()
                runCatching { client.close() }
            }
        }
    }

    private fun handleClientSocket(socket: Socket) {
        val remoteIp = normalizeIp(socket.inetAddress?.hostAddress.orEmpty())
        if (!SecurityValidator.isLocalNetworkIp(remoteIp)) {
            runCatching { socket.close() }
            return
        }

        var acceptedSession: P2pPeerSession? = null
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = HANDSHAKE_TIMEOUT_MS
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

            val firstWord = try {
                input.readInt()
            } catch (_: EOFException) {
                return
            }

            if (firstWord == P2pProtocol.STREAM_MAGIC) {
                val handler = onBinaryStreamAccepted
                if (handler != null) {
                    socket.soTimeout = BINARY_SOCKET_TIMEOUT_MS
                    handler(socket, input, output, remoteIp)
                }
                return
            }

            val helloFrame = readFirstControlFrame(input, firstWord)
            if (helloFrame.optString("type") != P2pProtocol.TYPE_PAIR_HELLO) {
                val rejection = P2pProtocol.buildPairResult(
                    accepted = false,
                    errorCode = HotspotErrorCode.PAIRING_FAILED,
                    reason = "Expected PAIR_HELLO handshake frame",
                    hostId = pairingManager.hostId,
                    hostName = hostNameProvider(),
                )
                P2pProtocol.writeControlFrame(output, P2pProtocol.TYPE_PAIR_RESULT, rejection)
                return
            }

            val guestId = helloFrame.optString("guestId", "")
            val guestName = helloFrame.optString("guestName", "Android Guest")
            val pairingToken = helloFrame.optString("pairingToken", "").takeIf { it.isNotBlank() }
            val sessionToken = helloFrame.optString("sessionToken", "").takeIf { it.isNotBlank() }

            when (
                val decision = pairingManager.authenticateGuest(
                    guestId = guestId,
                    guestName = guestName,
                    remoteIp = remoteIp,
                    presentedPairingToken = pairingToken,
                    presentedSessionToken = sessionToken,
                )
            ) {
                is PairingAuthDecision.Rejected -> {
                    val resultPayload = P2pProtocol.buildPairResult(
                        accepted = false,
                        errorCode = HotspotErrorCode.PAIRING_FAILED,
                        reason = decision.reason,
                        hostId = pairingManager.hostId,
                        hostName = hostNameProvider(),
                    )
                    P2pProtocol.writeControlFrame(output, P2pProtocol.TYPE_PAIR_RESULT, resultPayload)
                    return
                }
                is PairingAuthDecision.Accepted -> {
                    val session = decision.session
                    acceptedSession = session

                    // Replace any stale open control socket for the same token cleanly
                    activeControls.remove(session.sessionToken)?.let { oldConn ->
                        runCatching { oldConn.socket.close() }
                    }
                    activeControls[session.sessionToken] = ActiveControlConnection(session, socket, output)

                    val maxBytes = maxUploadBytesProvider()
                    val resultPayload = P2pProtocol.buildPairResult(
                        accepted = true,
                        errorCode = HotspotErrorCode.NONE,
                        reason = "Paired",
                        hostId = pairingManager.hostId,
                        hostName = hostNameProvider(),
                        sessionToken = session.sessionToken,
                        expiresAtMs = session.expiresAtMs,
                        maxUploadBytes = maxBytes,
                    )
                    P2pProtocol.writeControlFrame(output, P2pProtocol.TYPE_PAIR_RESULT, resultPayload)
                    onPeerConnected(session)

                    socket.soTimeout = CONTROL_IDLE_TIMEOUT_MS
                    val writer: (String, JSONObject) -> Unit = { replyType, replyPayload ->
                        P2pProtocol.writeControlFrame(output, replyType, replyPayload)
                    }

                    while (running.get() && !socket.isClosed) {
                        val frame = P2pProtocol.readControlFrame(input) ?: break
                        val validSession = pairingManager.validateSession(session.sessionToken, remoteIp)
                        if (validSession == null) {
                            runCatching {
                                P2pProtocol.writeControlFrame(
                                    output,
                                    P2pProtocol.TYPE_DISCONNECT,
                                    JSONObject().put("reason", "Session expired or revoked"),
                                )
                            }
                            break
                        }

                        when (val type = frame.optString("type", "")) {
                            P2pProtocol.TYPE_PING -> {
                                pairingManager.touchPeer(validSession.sessionToken)
                                P2pProtocol.writeControlFrame(
                                    output,
                                    P2pProtocol.TYPE_PONG,
                                    JSONObject().put("ts", System.currentTimeMillis()),
                                )
                            }
                            P2pProtocol.TYPE_DISCONNECT -> break
                            else -> onControlFrame(validSession, type, frame, writer)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Connection dropped or timed out; cleaned up in finally
        } finally {
            acceptedSession?.let { session ->
                activeControls.remove(session.sessionToken)?.let { removed ->
                    if (removed.socket !== socket) {
                        activeControls[session.sessionToken] = removed
                    }
                }
                pairingManager.markPeerOffline(session.sessionToken)
                onPeerDisconnected(session)
            }
            runCatching { socket.close() }
        }
    }

    @Throws(IOException::class)
    private fun readFirstControlFrame(input: DataInputStream, len: Int): JSONObject {
        if (len <= 0 || len > P2pProtocol.MAX_CONTROL_FRAME_BYTES) {
            throw IOException("Invalid initial frame length: $len")
        }
        val buf = ByteArray(len)
        input.readFully(buf)
        val obj = runCatching { JSONObject(String(buf, Charsets.UTF_8)) }.getOrNull()
            ?: throw IOException("Malformed control frame JSON")
        if (obj.optString("proto") != P2pProtocol.PROTOCOL_ID) {
            throw IOException("Unsupported protocol: ${obj.optString("proto")}")
        }
        return obj
    }

    private fun normalizeIp(rawIp: String): String {
        val trimmed = rawIp.trim().substringBefore('%')
        return if (trimmed.startsWith("::ffff:", ignoreCase = true)) {
            trimmed.substring(7)
        } else {
            trimmed
        }
    }
}

class P2pGuestClient(
    private val guestId: String,
    private val guestNameProvider: () -> String,
    private val onControlFrame: (type: String, payload: JSONObject) -> Unit = { _, _ -> },
    private val onDisconnected: (errorCode: HotspotErrorCode, reason: String?) -> Unit = { _, _ -> },
) {
    companion object {
        private const val DEFAULT_CONNECT_TIMEOUT_MS = 6_000
        private const val HANDSHAKE_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 45_000
        private const val HEARTBEAT_INTERVAL_MS = 15_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connectionInfo = MutableStateFlow(P2pGuestConnectionInfo())
    val connectionInfo: StateFlow<P2pGuestConnectionInfo> = _connectionInfo.asStateFlow()

    @Volatile
    private var controlSocket: Socket? = null

    @Volatile
    private var controlOutput: DataOutputStream? = null

    @Volatile
    private var readerJob: Job? = null

    @Volatile
    private var heartbeatJob: Job? = null

    @Synchronized
    fun connect(
        hostIp: String,
        port: Int,
        pairingToken: String? = null,
        sessionToken: String? = null,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    ): P2pGuestConnectionInfo {
        disconnectInternal(errorCode = HotspotErrorCode.NONE, errorMessage = null, notifyDisconnectFrame = true)

        val cleanIp = hostIp.trim().substringBefore('%')
        if (!SecurityValidator.isLocalNetworkIp(cleanIp)) {
            val failed = P2pGuestConnectionInfo(
                status = P2pGuestConnectionStatus.ERROR,
                hostIp = cleanIp,
                hostPort = port,
                errorCode = HotspotErrorCode.PAIRING_FAILED,
                errorMessage = "Only local network IP addresses are allowed ($cleanIp)",
            )
            _connectionInfo.value = failed
            return failed
        }
        if (!SecurityValidator.isValidPort(port)) {
            val failed = P2pGuestConnectionInfo(
                status = P2pGuestConnectionStatus.ERROR,
                hostIp = cleanIp,
                hostPort = port,
                errorCode = HotspotErrorCode.PAIRING_FAILED,
                errorMessage = "Invalid TCP port: $port",
            )
            _connectionInfo.value = failed
            return failed
        }

        _connectionInfo.value = P2pGuestConnectionInfo(
            status = P2pGuestConnectionStatus.CONNECTING,
            hostIp = cleanIp,
            hostPort = port,
            errorCode = HotspotErrorCode.NONE,
            errorMessage = null,
        )

        val sock = Socket()
        return try {
            sock.tcpNoDelay = true
            sock.connect(InetSocketAddress(cleanIp, port), connectTimeoutMs)
            sock.soTimeout = HANDSHAKE_TIMEOUT_MS

            val input = DataInputStream(BufferedInputStream(sock.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(sock.getOutputStream()))

            val hello = P2pProtocol.buildPairHello(
                guestId = guestId,
                guestName = guestNameProvider(),
                pairingToken = pairingToken,
                sessionToken = sessionToken,
            )
            P2pProtocol.writeControlFrame(output, P2pProtocol.TYPE_PAIR_HELLO, hello)

            val resultFrame = P2pProtocol.readControlFrame(input)
                ?: throw IOException("Host closed connection during pairing")
            if (resultFrame.optString("type") != P2pProtocol.TYPE_PAIR_RESULT) {
                throw IOException("Unexpected pairing response from Host")
            }

            val accepted = resultFrame.optBoolean("accepted", false)
            if (!accepted) {
                val reason = resultFrame.optString("reason", "Pairing rejected by Host")
                runCatching { sock.close() }
                val failed = P2pGuestConnectionInfo(
                    status = P2pGuestConnectionStatus.ERROR,
                    hostIp = cleanIp,
                    hostPort = port,
                    errorCode = HotspotErrorCode.PAIRING_FAILED,
                    errorMessage = reason,
                )
                _connectionInfo.value = failed
                return failed
            }

            val issuedToken = resultFrame.optString("sessionToken", "").takeIf { it.isNotBlank() }
                ?: throw IOException("Host did not issue a session token")

            sock.soTimeout = READ_TIMEOUT_MS
            controlSocket = sock
            controlOutput = output

            val connectedInfo = P2pGuestConnectionInfo(
                status = P2pGuestConnectionStatus.CONNECTED,
                hostIp = cleanIp,
                hostPort = port,
                hostId = resultFrame.optString("hostId", ""),
                hostName = resultFrame.optString("hostName", "LocalShare Host"),
                sessionToken = issuedToken,
                maxUploadBytes = resultFrame.optLong("maxUploadBytes", 0L),
                connectedAtMs = System.currentTimeMillis(),
                lastPongAtMs = System.currentTimeMillis(),
                errorCode = HotspotErrorCode.NONE,
                errorMessage = null,
            )
            _connectionInfo.value = connectedInfo
            startLoops(sock, input, output)
            connectedInfo
        } catch (e: SocketTimeoutException) {
            runCatching { sock.close() }
            val failed = P2pGuestConnectionInfo(
                status = P2pGuestConnectionStatus.ERROR,
                hostIp = cleanIp,
                hostPort = port,
                errorCode = HotspotErrorCode.CONNECTION_TIMEOUT,
                errorMessage = "Connection timed out while reaching $cleanIp:$port",
            )
            _connectionInfo.value = failed
            failed
        } catch (e: Exception) {
            runCatching { sock.close() }
            val failed = P2pGuestConnectionInfo(
                status = P2pGuestConnectionStatus.ERROR,
                hostIp = cleanIp,
                hostPort = port,
                errorCode = HotspotErrorCode.CONNECTION_TIMEOUT,
                errorMessage = e.message ?: "Unable to connect to $cleanIp:$port",
            )
            _connectionInfo.value = failed
            failed
        }
    }

    fun sendControlFrame(type: String, payload: JSONObject = JSONObject()): Boolean {
        val output = controlOutput ?: return false
        val sock = controlSocket ?: return false
        if (sock.isClosed || _connectionInfo.value.status != P2pGuestConnectionStatus.CONNECTED) {
            return false
        }
        return runCatching {
            P2pProtocol.writeControlFrame(output, type, payload)
            true
        }.getOrElse { err ->
            disconnect(
                errorCode = HotspotErrorCode.CONNECTION_TIMEOUT,
                reason = err.message ?: "Control connection lost",
            )
            false
        }
    }

    fun sendPing(): Boolean = sendControlFrame(P2pProtocol.TYPE_PING, JSONObject())

    @Throws(IOException::class)
    fun openBinaryStreamSocket(connectTimeoutMs: Int = 8_000): Triple<Socket, DataInputStream, DataOutputStream> {
        val info = _connectionInfo.value
        val hostIp = info.hostIp
        val port = info.hostPort
        if (info.status != P2pGuestConnectionStatus.CONNECTED || hostIp.isNullOrBlank() || port == null) {
            throw IOException("Not connected to a paired Hotspot Host")
        }
        val sock = Socket()
        try {
            sock.tcpNoDelay = true
            sock.connect(InetSocketAddress(hostIp, port), connectTimeoutMs)
            sock.soTimeout = 30_000
            val input = DataInputStream(BufferedInputStream(sock.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(sock.getOutputStream()))
            output.writeInt(P2pProtocol.STREAM_MAGIC)
            output.flush()
            return Triple(sock, input, output)
        } catch (e: Exception) {
            runCatching { sock.close() }
            throw (e as? IOException ?: IOException(e.message ?: "Binary stream connect failed", e))
        }
    }

    fun disconnect(
        errorCode: HotspotErrorCode = HotspotErrorCode.NONE,
        reason: String? = null,
    ) {
        disconnectInternal(errorCode = errorCode, errorMessage = reason, notifyDisconnectFrame = true)
    }

    @Synchronized
    private fun disconnectInternal(
        errorCode: HotspotErrorCode,
        errorMessage: String?,
        notifyDisconnectFrame: Boolean,
    ) {
        heartbeatJob?.cancel()
        heartbeatJob = null
        readerJob?.cancel()
        readerJob = null

        val out = controlOutput
        val sock = controlSocket
        controlOutput = null
        controlSocket = null

        if (notifyDisconnectFrame && out != null && sock != null && !sock.isClosed) {
            runCatching {
                P2pProtocol.writeControlFrame(out, P2pProtocol.TYPE_DISCONNECT, JSONObject())
            }
        }
        runCatching { sock?.close() }

        val prev = _connectionInfo.value
        _connectionInfo.value = P2pGuestConnectionInfo(
            status = if (errorCode == HotspotErrorCode.NONE) {
                P2pGuestConnectionStatus.DISCONNECTED
            } else {
                P2pGuestConnectionStatus.ERROR
            },
            hostIp = prev.hostIp,
            hostPort = prev.hostPort,
            hostId = null,
            hostName = null,
            sessionToken = null,
            maxUploadBytes = 0L,
            connectedAtMs = null,
            lastPongAtMs = null,
            errorCode = errorCode,
            errorMessage = errorMessage,
        )
    }

    private fun startLoops(sock: Socket, input: DataInputStream, output: DataOutputStream) {
        heartbeatJob = scope.launch {
            while (isActive && controlSocket === sock && !sock.isClosed) {
                delay(HEARTBEAT_INTERVAL_MS)
                if (controlSocket !== sock || sock.isClosed) break
                val sent = runCatching {
                    P2pProtocol.writeControlFrame(output, P2pProtocol.TYPE_PING, JSONObject())
                    true
                }.getOrDefault(false)
                if (!sent) {
                    handleConnectionLost(sock, HotspotErrorCode.CONNECTION_TIMEOUT, "Heartbeat send failed")
                    break
                }
            }
        }

        readerJob = scope.launch {
            var disconnectReason: String? = null
            var disconnectCode = HotspotErrorCode.CONNECTION_TIMEOUT
            try {
                while (isActive && controlSocket === sock && !sock.isClosed) {
                    val frame = P2pProtocol.readControlFrame(input) ?: run {
                        disconnectReason = "Host closed connection"
                        break
                    }
                    when (val type = frame.optString("type", "")) {
                        P2pProtocol.TYPE_PONG -> {
                            val current = _connectionInfo.value
                            if (current.status == P2pGuestConnectionStatus.CONNECTED) {
                                _connectionInfo.value = current.copy(lastPongAtMs = System.currentTimeMillis())
                            }
                        }
                        P2pProtocol.TYPE_DISCONNECT -> {
                            disconnectCode = HotspotErrorCode.PAIRING_FAILED
                            disconnectReason = frame.optString("reason", "Disconnected by Host")
                            break
                        }
                        else -> onControlFrame(type, frame)
                    }
                }
            } catch (_: SocketTimeoutException) {
                disconnectReason = "Connection timed out waiting for Host"
            } catch (e: Exception) {
                disconnectReason = e.message ?: "Connection lost"
            }

            if (controlSocket === sock) {
                handleConnectionLost(sock, disconnectCode, disconnectReason)
            }
        }
    }

    @Synchronized
    private fun handleConnectionLost(
        expectedSocket: Socket,
        code: HotspotErrorCode,
        reason: String?,
    ) {
        if (controlSocket !== expectedSocket) return
        disconnectInternal(errorCode = code, errorMessage = reason, notifyDisconnectFrame = false)
        onDisconnected(code, reason)
    }
}
