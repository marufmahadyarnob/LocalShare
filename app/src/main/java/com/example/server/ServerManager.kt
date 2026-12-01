package com.example.server

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.domain.model.AppSettings
import com.example.domain.model.NetworkMode
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.ServerState
import com.example.domain.model.ServerStatus
import com.example.network.HotspotNetworkDetector
import com.example.network.HotspotNetworkState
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
    private val hotspotNetworkDetector: HotspotNetworkDetector,
    private val sessionManager: SessionManager,
    private val fileManager: FileManager,
    private val textShareRepository: TextShareRepository,
    private val transferManager: TransferManager,
    private val settingsRepository: SettingsRepository,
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

        scope.launch {
            hotspotNetworkDetector.hotspotState.collect { hotspot ->
                scope.launch(lifecycleDispatcher) {
                    handleHotspotNetworkChange(hotspot)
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
        val networkModeChanged = prevSettings.networkMode != newSettings.networkMode

        currentSettings = newSettings
        sessionManager.updateTimeoutMinutes(newSettings.sessionTimeoutMinutes)

        if (firstLoad || networkModeChanged) {
            lastObservedIp = null
            lastObservedInterface = null
            if (newSettings.networkMode == NetworkMode.HOTSPOT) {
                hotspotNetworkDetector.startMonitoring()
            } else {
                hotspotNetworkDetector.stopMonitoring()
            }
        }

        val current = _serverState.value
        val isRunningOrStarting =
            current.status == ServerStatus.RUNNING || current.status == ServerStatus.STARTING

        if (isRunningOrStarting) {
            when {
                networkModeChanged -> {
                    val target = resolveActiveTarget(refreshTarget = true)
                    if (target.isReady) {
                        restartServerInternal()
                    } else {
                        stopRequested.set(true)
                        stopInternal(errorReason = null)
                    }
                }
                portChanged -> restartServerInternal()
                tokenModeChanged && newSettings.requireSessionToken -> restartServerInternal()
                customTokenChanged && newSettings.requireSessionToken -> restartServerInternal()
                tokenModeChanged -> updateRunningEndpoint(current.ipAddress)
            }
        } else {
            val target = resolveActiveTarget(refreshTarget = networkModeChanged)
            if (networkModeChanged) {
                _serverState.value = ServerState(
                    status = ServerStatus.STOPPED,
                    port = newSettings.port,
                    ipAddress = target.ipv4Address,
                    isLoading = false,
                )
            } else if (current.status == ServerStatus.STOPPED) {
                _serverState.value = current.copy(
                    port = newSettings.port,
                    ipAddress = target.ipv4Address,
                    isLoading = false,
                )
            }
        }
    }

    private suspend fun handleWifiNetworkChange(snapshot: NetworkSnapshot) {
        if (currentSettings.networkMode != NetworkMode.WIFI) return
        val target = ServerEndpointResolver.resolveTarget(
            mode = NetworkMode.WIFI,
            wifiSnapshot = snapshot,
            hotspotState = hotspotNetworkDetector.hotspotState.value,
        )
        handleActiveTargetChange(target)
    }

    private suspend fun handleHotspotNetworkChange(hotspot: HotspotNetworkState) {
        if (currentSettings.networkMode != NetworkMode.HOTSPOT) return
        val target = ServerEndpointResolver.resolveTarget(
            mode = NetworkMode.HOTSPOT,
            wifiSnapshot = networkManager.networkState.value,
            hotspotState = hotspot,
        )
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
                // Rebind cleanly on network switch so socket & sessions reflect the active LAN/Hotspot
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
                sessionManager.updateTimeoutMinutes(loaded.sessionTimeoutMinutes)
            }
            settingsObserved = true
        }

        if (currentSettings.networkMode == NetworkMode.HOTSPOT) {
            hotspotNetworkDetector.startMonitoring()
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
                errorMessage = target.unavailableMessage ?: "Local network unavailable.",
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
                updateRunningEndpoint(ip)
                return
            }
            // Clean up any stale or differently-configured server before binding
            httpServer = null
            runCatching { existingServer.stop() }
        }

        _serverState.value = _serverState.value.copy(
            status = ServerStatus.STARTING,
            port = desiredPort,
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
        val wifiSnapshot = if (refreshTarget && currentSettings.networkMode == NetworkMode.WIFI) {
            networkManager.updateSnapshot()
        } else {
            networkManager.networkState.value
        }
        val hotspot = if (refreshTarget && currentSettings.networkMode == NetworkMode.HOTSPOT) {
            hotspotNetworkDetector.refresh()
        } else {
            hotspotNetworkDetector.hotspotState.value
        }
        return ServerEndpointResolver.resolveTarget(
            mode = currentSettings.networkMode,
            wifiSnapshot = wifiSnapshot,
            hotspotState = hotspot,
        )
    }

    private fun startMaintenanceLoop() {
        maintenanceJob?.cancel()
        maintenanceJob = scope.launch {
            while (isActive) {
                delay(30_000L)
                runCatching {
                    sessionManager.purgeExpired()
                    transferManager.failStaleTransfers()
                    fileManager.cleanupOrphanedTempFiles()
                }
            }
        }
    }

    private fun stopInternal(errorReason: String?) {
        maintenanceJob?.cancel()
        maintenanceJob = null
        lastObservedDisplayUrl = null
        expectedServiceGeneration.set(0L)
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

        if (current.ipAddress != newIp ||
            current.accessUrl != publicUrl ||
            current.qrPayload != publicUrl ||
            current.sessionToken != resolvedSessionToken
        ) {
            _serverState.value = current.copy(
                ipAddress = newIp,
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
