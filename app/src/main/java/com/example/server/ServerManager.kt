package com.example.server

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.chat.ChatManager
import com.example.chat.storage.ChatMediaStorage
import com.example.chat.ws.LocalChatWebSocketServer
import com.example.domain.model.AppSettings
import com.example.domain.model.ConnectionMode
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.ServerState
import com.example.domain.model.ServerStatus
import com.example.network.NetworkManager
import com.example.security.SecurityValidator
import com.example.security.SessionManager
import com.example.service.LocalShareService
import com.example.storage.FileManager
import com.example.storage.SettingsRepository
import com.example.storage.TextShareRepository
import com.example.transfer.TransferManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.BindException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class ServerManager(
    private val context: Context,
    private val networkManager: NetworkManager,
    private val sessionManager: SessionManager,
    private val fileManager: FileManager,
    private val textShareRepository: TextShareRepository,
    private val transferManager: TransferManager,
    private val settingsRepository: SettingsRepository,
    private val chatManager: ChatManager,
    private val chatMediaStorage: ChatMediaStorage? = null,
    private val onSettingsSnapshot: (AppSettings) -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "LocalShare-Lifecycle").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private val _serverState = MutableStateFlow(ServerState(isLoading = true))
    val serverState: StateFlow<ServerState> = _serverState.asStateFlow()

    private val stopRequested = AtomicBoolean(false)
    private val restartQueued = AtomicBoolean(false)
    private val serviceGenerationCounter = AtomicLong(0L)
    private val expectedServiceGeneration = AtomicLong(0L)

    @Volatile
    private var maintenanceJob: Job? = null

    @Volatile
    private var currentSettings: AppSettings = AppSettings()

    @Volatile
    private var httpServer: LocalShareHttpServer? = null

    @Volatile
    private var wsServer: LocalChatWebSocketServer? = null

    @Volatile
    private var lastObservedIp: String? = null

    @Volatile
    private var lastObservedInterface: String? = null

    @Volatile
    private var lastObservedDisplayUrl: String? = null

    @Volatile
    private var initialized = false

    @Volatile
    private var settingsObserved = false

    @Synchronized
    fun initialize() {
        if (initialized) return
        initialized = true
        networkManager.startMonitoring()

        scope.launch {
            settingsRepository.settings.collect { newSettings ->
                scope.launch(lifecycleDispatcher) {
                    handleSettingsChange(newSettings)
                }
            }
        }

        scope.launch {
            networkManager.networkState.collect { snapshot ->
                scope.launch(lifecycleDispatcher) {
                    handleWifiNetworkChange(snapshot)
                }
            }
        }
    }

    private suspend fun handleSettingsChange(newSettings: AppSettings) {
        val prevSettings = currentSettings
        val firstLoad = !settingsObserved
        settingsObserved = true
        val portChanged = prevSettings.port != newSettings.port
        val tokenModeChanged = prevSettings.requireSessionToken != newSettings.requireSessionToken
        val customTokenChanged = prevSettings.customSessionToken != newSettings.customSessionToken
        val interfaceModeChanged = prevSettings.interfaceMode != newSettings.interfaceMode

        currentSettings = newSettings
        onSettingsSnapshot(newSettings)
        sessionManager.updateTimeoutMinutes(newSettings.sessionTimeoutMinutes)

        if (!firstLoad && interfaceModeChanged) {
            chatManager.onInterfaceModeChanged(newSettings.interfaceMode)
        }

        val current = _serverState.value
        val isRunningOrStarting =
            current.status == ServerStatus.RUNNING || current.status == ServerStatus.STARTING

        if (newSettings.connectionMode != ConnectionMode.WIFI_BROWSER) {
            if (isRunningOrStarting) {
                stopRequested.set(true)
                stopInternal(errorReason = null)
            }
            return
        }

        if (isRunningOrStarting) {
            when {
                portChanged -> restartServerInternal()
                tokenModeChanged && newSettings.requireSessionToken -> restartServerInternal()
                customTokenChanged && newSettings.requireSessionToken -> restartServerInternal()
                tokenModeChanged -> updateRunningEndpoint(current.ipAddress)
            }
        } else {
            val target = resolveActiveTarget(refreshTarget = firstLoad)
            if (current.status == ServerStatus.STOPPED) {
                _serverState.value = current.copy(
                    port = newSettings.port,
                    ipAddress = target.ipv4Address,
                    isLoading = false,
                )
            }
        }
    }

    private suspend fun handleWifiNetworkChange(snapshot: NetworkSnapshot) {
        if (currentSettings.connectionMode != ConnectionMode.WIFI_BROWSER) return
        val target = ServerEndpointResolver.resolveTarget(wifiSnapshot = snapshot)
        handleActiveTargetChange(target)
    }

    private suspend fun handleActiveTargetChange(target: ActiveNetworkTarget) {
        val current = _serverState.value
        if (!target.isReady) {
            lastObservedIp = null
            lastObservedInterface = null
            if (current.status == ServerStatus.RUNNING || current.status == ServerStatus.STARTING) {
                stopRequested.set(true)
                stopInternal(errorReason = target.unavailableMessage)
            } else {
                _serverState.value = current.copy(
                    port = currentSettings.port,
                    wsPort = null,
                    ipAddress = null,
                    accessUrl = null,
                    qrPayload = null,
                    isLoading = false,
                )
            }
            return
        }

        val newIp = target.ipv4Address
        val newIface = target.interfaceName
        val switchedNetwork = ServerEndpointResolver.hasNetworkIdentityChanged(
            previousIp = lastObservedIp,
            previousInterface = lastObservedInterface,
            nextIp = newIp,
            nextInterface = newIface,
        )
        lastObservedIp = newIp
        lastObservedInterface = newIface

        if (current.status == ServerStatus.RUNNING && httpServer?.isAlive == true) {
            if (switchedNetwork) {
                restartServerInternal()
            } else {
                updateRunningEndpoint(newIp)
            }
        } else if (current.status == ServerStatus.ERROR) {
            _serverState.value = ServerState(
                status = ServerStatus.STOPPED,
                port = currentSettings.port,
                ipAddress = newIp,
                isLoading = false,
            )
        } else {
            _serverState.value = current.copy(
                port = currentSettings.port,
                ipAddress = newIp,
                isLoading = false,
            )
        }
    }

    fun startServer() {
        stopRequested.set(false)
        scope.launch(lifecycleDispatcher) {
            startServerInternal()
        }
    }

    private suspend fun startServerInternal() {
        if (stopRequested.get()) {
            stopInternal(errorReason = null)
            return
        }

        if (!settingsObserved) {
            val loaded = runCatching { settingsRepository.settings.first() }.getOrNull()
            if (loaded != null) {
                currentSettings = loaded
                onSettingsSnapshot(loaded)
                sessionManager.updateTimeoutMinutes(loaded.sessionTimeoutMinutes)
            }
            settingsObserved = true
        }

        if (currentSettings.connectionMode != ConnectionMode.WIFI_BROWSER) {
            return
        }

        val target = resolveActiveTarget(refreshTarget = true)
        if (!target.isReady || target.ipv4Address.isNullOrBlank()) {
            lastObservedIp = null
            lastObservedInterface = null
            _serverState.value = ServerState(
                status = ServerStatus.ERROR,
                port = currentSettings.port,
                ipAddress = null,
                accessUrl = null,
                qrPayload = null,
                errorMessage = target.unavailableMessage ?: "Connect to Wi-Fi to share.",
                isLoading = false,
            )
            return
        }

        val ip = target.ipv4Address
        lastObservedIp = ip
        lastObservedInterface = target.interfaceName

        val desiredPort = if (SecurityValidator.isValidPort(currentSettings.port)) currentSettings.port else 8080
        val existingServer = httpServer
        if (existingServer != null) {
            if (existingServer.isAlive && existingServer.listeningPort == desiredPort) {
                if (wsServer?.isAlive != true) {
                    startWebSocketServer(httpPort = desiredPort)
                }
                updateRunningEndpoint(ip)
                return
            }
            httpServer = null
            runCatching { existingServer.stop() }
        }
        stopWebSocketServer()

        _serverState.value = _serverState.value.copy(
            status = ServerStatus.STARTING,
            port = desiredPort,
            wsPort = null,
            ipAddress = ip,
            errorMessage = null,
            portFallbackNotice = null,
            isLoading = true,
        )

        var boundServer: LocalShareHttpServer? = null
        var boundPort = desiredPort
        var lastError: Exception? = null

        for (candidate in desiredPort..minOf(65535, desiredPort + 10)) {
            if (stopRequested.get()) {
                break
            }
            val server = LocalShareHttpServer(
                context = context,
                port = candidate,
                sessionManager = sessionManager,
                fileManager = fileManager,
                textShareRepository = textShareRepository,
                transferManager = transferManager,
                settingsProvider = { currentSettings },
                chatManager = chatManager,
                chatMediaStorage = chatMediaStorage,
                wsServerProvider = { wsServer },
            )
            try {
                server.start(30_000, false)
                if (!server.isAlive || stopRequested.get()) {
                    runCatching { server.stop() }
                    if (stopRequested.get()) break
                    lastError = IOException("Server socket did not become active")
                    continue
                }
                boundServer = server
                boundPort = candidate
                break
            } catch (e: SecurityException) {
                runCatching { server.stop() }
                _serverState.value = ServerState(
                    status = ServerStatus.ERROR,
                    port = desiredPort,
                    ipAddress = ip,
                    errorMessage = "Network permission denied (${e.message ?: "SecurityException"})",
                    isLoading = false,
                )
                return
            } catch (e: BindException) {
                runCatching { server.stop() }
                lastError = e
            } catch (e: IOException) {
                runCatching { server.stop() }
                lastError = e
                if (e.message?.contains("Address already in use", ignoreCase = true) != true) {
                    break
                }
            }
        }

        if (stopRequested.get()) {
            runCatching { boundServer?.stop() }
            stopInternal(errorReason = null)
            return
        }

        if (boundServer == null || !boundServer.isAlive) {
            _serverState.value = ServerState(
                status = ServerStatus.ERROR,
                port = desiredPort,
                ipAddress = ip,
                errorMessage = "Port $desiredPort unavailable: ${lastError?.message ?: "startup failed"}",
                isLoading = false,
            )
            return
        }

        httpServer = boundServer
        val boundWs = startWebSocketServer(httpPort = boundPort)

        val token = sessionManager.rotateMasterToken(
            timeoutMinutes = currentSettings.sessionTimeoutMinutes,
            customToken = currentSettings.customSessionToken,
        )
        val displayUrl = ServerEndpointResolver.buildDisplayUrl(ip, boundPort)
        val publicUrl = ServerEndpointResolver.buildPublicAccessUrl(
            ip = ip,
            port = boundPort,
            token = token,
            requireSessionToken = currentSettings.requireSessionToken,
        )
        val fallbackNote = if (boundPort != desiredPort) {
            "Port $desiredPort busy; using $boundPort"
        } else null

        _serverState.value = ServerState(
            status = ServerStatus.RUNNING,
            port = boundPort,
            wsPort = boundWs?.listeningPort,
            ipAddress = ip,
            accessUrl = publicUrl,
            qrPayload = publicUrl,
            sessionToken = if (currentSettings.requireSessionToken) token else null,
            startedAtMs = System.currentTimeMillis(),
            portFallbackNotice = fallbackNote,
            errorMessage = null,
            isLoading = false,
        )

        startMaintenanceLoop()
        lastObservedDisplayUrl = displayUrl
        val generation = serviceGenerationCounter.incrementAndGet()
        expectedServiceGeneration.set(generation)
        startForegroundService(displayUrl, generation)
    }

    private fun startWebSocketServer(httpPort: Int): LocalChatWebSocketServer? {
        stopWebSocketServer()
        if (httpPort >= 65535) return null
        val startWsPort = httpPort + 1
        val endWsPort = minOf(65535, httpPort + 25)

        for (candidate in startWsPort..endWsPort) {
            if (stopRequested.get()) break
            val ws = LocalChatWebSocketServer(
                port = candidate,
                httpListeningPortProvider = { httpServer?.listeningPort ?: httpPort },
                sessionManager = sessionManager,
                settingsProvider = { currentSettings },
                listener = chatManager,
            )
            try {
                ws.start()
                if (ws.isAlive && !stopRequested.get()) {
                    wsServer = ws
                    chatManager.attachWebSocketServer(ws)
                    return ws
                }
                runCatching { ws.stop() }
            } catch (_: SecurityException) {
                runCatching { ws.stop() }
                return null
            } catch (_: BindException) {
                runCatching { ws.stop() }
            } catch (_: IOException) {
                runCatching { ws.stop() }
            }
        }
        return null
    }

    private fun stopWebSocketServer() {
        chatManager.attachWebSocketServer(null)
        val existing = wsServer
        wsServer = null
        runCatching { existing?.stop() }
    }

    fun stopServer() {
        stopRequested.set(true)
        scope.launch(lifecycleDispatcher) {
            stopInternal(errorReason = null)
        }
    }

    fun onServiceDestroyed(serviceGeneration: Long = 0L) {
        val activeGen = expectedServiceGeneration.get()
        if (serviceGeneration > 0L && serviceGeneration != activeGen) {
            return
        }
        val currentStatus = _serverState.value.status
        if (httpServer != null || currentStatus == ServerStatus.RUNNING || currentStatus == ServerStatus.STARTING) {
            stopServer()
        }
    }

    fun restartServer() {
        stopRequested.set(false)
        if (!restartQueued.compareAndSet(false, true)) return
        scope.launch(lifecycleDispatcher) {
            restartQueued.set(false)
            if (stopRequested.get()) {
                stopInternal(errorReason = null)
                return@launch
            }
            restartServerInternal()
        }
    }

    private suspend fun restartServerInternal() {
        stopInternal(errorReason = null)
        if (!stopRequested.get()) {
            startServerInternal()
        }
    }

    fun clearError() {
        scope.launch(lifecycleDispatcher) {
            val current = _serverState.value
            if (current.status == ServerStatus.ERROR) {
                _serverState.value = current.copy(
                    status = ServerStatus.STOPPED,
                    errorMessage = null,
                )
            }
        }
    }

    private fun resolveActiveTarget(refreshTarget: Boolean): ActiveNetworkTarget {
        val wifiSnapshot = if (refreshTarget) {
            networkManager.updateSnapshot()
        } else {
            networkManager.networkState.value
        }
        return ServerEndpointResolver.resolveTarget(wifiSnapshot = wifiSnapshot)
    }

    private fun startMaintenanceLoop() {
        maintenanceJob?.cancel()
        maintenanceJob = scope.launch {
            while (isActive) {
                delay(10_000L)
                runCatching {
                    sessionManager.purgeExpired()
                    transferManager.failStaleTransfers()
                    fileManager.cleanupOrphanedTempFiles()
                    chatManager.onMaintenanceTick()
                }
            }
        }
    }

    private fun stopInternal(errorReason: String?) {
        maintenanceJob?.cancel()
        maintenanceJob = null
        lastObservedDisplayUrl = null
        expectedServiceGeneration.set(0L)
        stopWebSocketServer()
        val serverToStop = httpServer
        httpServer = null
        runCatching { serverToStop?.stop() }
        sessionManager.invalidateAll()
        fileManager.cleanupOrphanedTempFiles()
        stopForegroundService()

        val currentIp = resolveActiveTarget(refreshTarget = false).ipv4Address
        _serverState.value = ServerState(
            status = if (errorReason != null) ServerStatus.ERROR else ServerStatus.STOPPED,
            port = currentSettings.port,
            wsPort = null,
            ipAddress = currentIp,
            accessUrl = null,
            qrPayload = null,
            sessionToken = null,
            startedAtMs = null,
            portFallbackNotice = null,
            errorMessage = errorReason,
            isLoading = false,
        )
    }

    private fun updateRunningEndpoint(newIp: String?) {
        val current = _serverState.value
        if (newIp.isNullOrBlank()) return
        val token = current.sessionToken ?: sessionManager.currentMasterToken()
        if (currentSettings.requireSessionToken && token.isNullOrBlank()) return

        val resolvedSessionToken = if (currentSettings.requireSessionToken) token else null
        val publicUrl = ServerEndpointResolver.buildPublicAccessUrl(
            ip = newIp,
            port = current.port,
            token = token,
            requireSessionToken = currentSettings.requireSessionToken,
        )
        val displayUrl = ServerEndpointResolver.buildDisplayUrl(newIp, current.port)
        val currentWsPort = wsServer?.listeningPort

        if (current.ipAddress != newIp ||
            current.accessUrl != publicUrl ||
            current.qrPayload != publicUrl ||
            current.sessionToken != resolvedSessionToken ||
            current.wsPort != currentWsPort
        ) {
            _serverState.value = current.copy(
                ipAddress = newIp,
                wsPort = currentWsPort,
                accessUrl = publicUrl,
                qrPayload = publicUrl,
                sessionToken = resolvedSessionToken,
            )
        }

        if (lastObservedDisplayUrl != displayUrl) {
            lastObservedDisplayUrl = displayUrl
            val generation = expectedServiceGeneration.get().takeIf { it > 0L }
                ?: serviceGenerationCounter.incrementAndGet().also { expectedServiceGeneration.set(it) }
            startForegroundService(displayUrl, generation)
        }
    }

    private fun startForegroundService(displayUrl: String, generation: Long) {
        val intent = Intent(context, LocalShareService::class.java).apply {
            action = LocalShareService.ACTION_START
            putExtra(LocalShareService.EXTRA_URL, displayUrl)
            putExtra(LocalShareService.EXTRA_GENERATION, generation)
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (e: SecurityException) {
            _serverState.value = _serverState.value.copy(
                errorMessage = "Background service permission restricted (${e.message ?: "denied"})",
            )
        } catch (_: Exception) {
            // Foreground service may be restricted if called from background; server socket remains active while in foreground
        }
    }

    private fun stopForegroundService() {
        val intent = Intent(context, LocalShareService::class.java).apply {
            action = LocalShareService.ACTION_STOP
        }
        runCatching {
            context.stopService(intent)
        }
    }
}
