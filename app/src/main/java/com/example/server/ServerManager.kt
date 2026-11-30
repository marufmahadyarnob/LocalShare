package com.example.server

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.domain.model.AppSettings
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.ServerState
import com.example.domain.model.ServerStatus
import com.example.domain.model.WifiConnectionStatus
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.BindException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class ServerManager(
    private val context: Context,
    private val networkManager: NetworkManager,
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
    private var initialized = false

    @Synchronized
    fun initialize() {
        if (initialized) return
        initialized = true
        networkManager.startMonitoring()

        scope.launch {
            settingsRepository.settings.collect { newSettings ->
                val portChanged = currentSettings.port != newSettings.port
                val tokenModeChanged = currentSettings.requireSessionToken != newSettings.requireSessionToken
                val customTokenChanged = currentSettings.customSessionToken != newSettings.customSessionToken
                currentSettings = newSettings
                sessionManager.updateTimeoutMinutes(newSettings.sessionTimeoutMinutes)

                if (_serverState.value.status == ServerStatus.RUNNING) {
                    when {
                        portChanged -> restartServer()
                        tokenModeChanged && newSettings.requireSessionToken -> restartServer()
                        customTokenChanged && newSettings.requireSessionToken -> restartServer()
                        tokenModeChanged -> updateRunningEndpoint(_serverState.value.ipAddress)
                    }
                } else if (_serverState.value.status == ServerStatus.STOPPED) {
                    _serverState.value = _serverState.value.copy(
                        port = newSettings.port,
                        isLoading = false,
                    )
                }
            }
        }

        scope.launch {
            networkManager.networkState.collect { snapshot ->
                handleNetworkChange(snapshot)
            }
        }
    }

    private fun handleNetworkChange(snapshot: NetworkSnapshot) {
        val current = _serverState.value
        if (!snapshot.isReadyForLan) {
            lastObservedIp = null
            lastObservedInterface = null
            if (current.status == ServerStatus.RUNNING || current.status == ServerStatus.STARTING) {
                stopRequested.set(true)
                scope.launch(lifecycleDispatcher) {
                    stopInternal(errorReason = networkUnavailableMessage(snapshot))
                }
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

        val newIp = snapshot.ipv4Address
        val newIface = snapshot.interfaceName
        val switchedNetwork = (lastObservedIp != null && lastObservedIp != newIp) ||
            (lastObservedInterface != null && lastObservedInterface != newIface)
        lastObservedIp = newIp
        lastObservedInterface = newIface

        if (current.status == ServerStatus.RUNNING && httpServer?.isAlive == true) {
            if (switchedNetwork) {
                // Rebind cleanly on network switch so socket & sessions reflect the new LAN
                restartServer()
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

    private fun startServerInternal() {
        if (stopRequested.get()) {
            stopInternal(errorReason = null)
            return
        }
        val snapshot = networkManager.updateSnapshot()
        if (!snapshot.isReadyForLan) {
            _serverState.value = ServerState(
                status = ServerStatus.ERROR,
                port = currentSettings.port,
                ipAddress = null,
                accessUrl = null,
                qrPayload = null,
                errorMessage = networkUnavailableMessage(snapshot),
                isLoading = false,
            )
            return
        }

        if (httpServer?.isAlive == true) {
            updateRunningEndpoint(snapshot.ipv4Address)
            return
        }

        val desiredPort = if (SecurityValidator.isValidPort(currentSettings.port)) currentSettings.port else 8080
        _serverState.value = _serverState.value.copy(
            status = ServerStatus.STARTING,
            port = desiredPort,
            ipAddress = snapshot.ipv4Address,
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
                server.start(15_000, false)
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
                    ipAddress = snapshot.ipv4Address,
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
                ipAddress = snapshot.ipv4Address,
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
        val ip = snapshot.ipv4Address!!
        val displayUrl = buildDisplayUrl(ip, boundPort)
        val publicUrl = buildPublicAccessUrl(ip, boundPort, token, currentSettings.requireSessionToken)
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
        startForegroundService(displayUrl)
    }

    fun stopServer() {
        stopRequested.set(true)
        scope.launch(lifecycleDispatcher) {
            stopInternal(errorReason = null)
        }
    }

    fun onServiceDestroyed() {
        val currentStatus = _serverState.value.status
        if (httpServer != null || currentStatus == ServerStatus.RUNNING || currentStatus == ServerStatus.STARTING) {
            stopServer()
        }
    }

    fun restartServer() {
        stopRequested.set(false)
        scope.launch(lifecycleDispatcher) {
            stopInternal(errorReason = null)
            stopRequested.set(false)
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
        val serverToStop = httpServer
        httpServer = null
        runCatching { serverToStop?.stop() }
        sessionManager.invalidateAll()
        fileManager.cleanupOrphanedTempFiles()
        stopForegroundService()

        val currentIp = networkManager.networkState.value.ipv4Address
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
        val publicUrl = buildPublicAccessUrl(newIp, current.port, token.orEmpty(), currentSettings.requireSessionToken)
        _serverState.value = current.copy(
            ipAddress = newIp,
            accessUrl = publicUrl,
            qrPayload = publicUrl,
            sessionToken = if (currentSettings.requireSessionToken) token else null,
        )
        startForegroundService(buildDisplayUrl(newIp, current.port))
    }

    private fun buildDisplayUrl(ip: String, port: Int): String = "http://$ip:$port/"

    private fun buildPublicAccessUrl(
        ip: String,
        port: Int,
        token: String,
        requireSessionToken: Boolean,
    ): String = if (requireSessionToken && token.isNotBlank()) {
        "http://$ip:$port/?t=$token"
    } else {
        "http://$ip:$port/"
    }

    private fun networkUnavailableMessage(snapshot: NetworkSnapshot): String {
        return when (snapshot.status) {
            WifiConnectionStatus.AIRPLANE_MODE -> "Airplane mode enabled. Connect to Wi-Fi."
            WifiConnectionStatus.DISCONNECTED -> "Wi-Fi disconnected. Connect to a local network."
            WifiConnectionStatus.UNAVAILABLE -> "Local network unavailable."
            WifiConnectionStatus.CONNECTED_WIFI -> "Waiting for local IPv4 address."
        }
    }

    private fun startForegroundService(displayUrl: String) {
        val intent = Intent(context, LocalShareService::class.java).apply {
            action = LocalShareService.ACTION_START
            putExtra(LocalShareService.EXTRA_URL, displayUrl)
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
