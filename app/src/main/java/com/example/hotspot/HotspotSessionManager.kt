package com.example.hotspot

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.chat.ChatManager
import com.example.chat.ChatNotificationHelper
import com.example.chat.ChatRepository
import com.example.chat.P2pGuestChatManager
import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ChatPreferences
import com.example.chat.storage.ChatMediaStorage
import com.example.domain.model.AppSettings
import com.example.domain.model.ConnectionMode
import com.example.domain.model.HotspotRole
import com.example.domain.model.SharedFileItem
import com.example.p2p.P2pChatHostBridge
import com.example.p2p.P2pDiscoveryManager
import com.example.p2p.P2pGuestClient
import com.example.p2p.P2pGuestConnectionInfo
import com.example.p2p.P2pGuestConnectionStatus
import com.example.p2p.P2pGuestTransferManager
import com.example.p2p.P2pHostServer
import com.example.p2p.P2pHostTransferHandler
import com.example.p2p.P2pPairingManager
import com.example.p2p.P2pPeerSession
import com.example.p2p.P2pProtocol
import com.example.p2p.P2pRemoteFileItem
import com.example.p2p.P2pStreamCodec
import com.example.p2p.P2pTransferItem
import com.example.p2p.P2pTransferSource
import com.example.p2p.P2pTransferTracker
import com.example.service.LocalShareService
import com.example.storage.FileManager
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
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

data class HotspotHostState(
    val isSharingActive: Boolean = false,
    val isHotspotEnabled: Boolean = false,
    val hotspotInterfaceDetected: Boolean = false,
    val selectedHostIp: String? = null,
    val selectedInterfaceName: String? = null,
    val boundPort: Int? = null,
    val qrPayloadUri: String? = null,
    val pairingToken: String? = null,
    val tokenExpiresAtMs: Long? = null,
    val connectedPeers: List<P2pPeerSession> = emptyList(),
    val errorCode: HotspotErrorCode = HotspotErrorCode.NONE,
    val statusMessage: String = "Enable Mobile Hotspot and tap Start Sharing",
)

data class HotspotGuestState(
    val connectionInfo: P2pGuestConnectionInfo = P2pGuestConnectionInfo(),
    val discoveredHosts: List<P2pProtocol.DiscoveredHost> = emptyList(),
    val discoveryStatus: String = "Idle",
    val isScanning: Boolean = false,
    val isWifiStaConnected: Boolean = false,
    val wifiStaIp: String? = null,
    val suggestedHostGatewayIp: String? = null,
    val errorCode: HotspotErrorCode = HotspotErrorCode.NONE,
    val statusMessage: String = "Connect to the Host's hotspot Wi-Fi, then scan or tap QR",
)

class HotspotSessionManager(
    private val context: Context,
    private val fileManager: FileManager,
    private val chatManager: ChatManager? = null,
    private val chatRepository: ChatRepository? = null,
    private val chatMediaStorage: ChatMediaStorage? = null,
    private val chatNotificationHelper: ChatNotificationHelper? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val networkDetector = HotspotNetworkDetector(context)
    val pairingManager = P2pPairingManager()
    val discoveryManager = P2pDiscoveryManager(context)
    val transferTracker = P2pTransferTracker()

    @Volatile
    private var latestSettings: AppSettings = AppSettings()

    @Volatile
    private var lastStartedIp: String? = null

    @Volatile
    private var isActiveModeHotspot = false

    @Volatile
    private var currentRole = HotspotRole.HOST

    @Volatile
    private var maintenanceJob: Job? = null

    val localGuestPeerId: String = HotspotIdentityStore(context).getOrCreateGuestPeerId()

    // Extensible callbacks reserved for tests/hooks
    @Volatile
    var onHostControlFrameReceived: ((P2pPeerSession, String, JSONObject, (String, JSONObject) -> Unit) -> Unit)? = null

    @Volatile
    var onGuestControlFrameReceived: ((String, JSONObject) -> Unit)? = null

    private val hostChatMediaBridge: P2pHostTransferHandler.ChatMediaBridge? = chatManager?.let { mgr ->
        object : P2pHostTransferHandler.ChatMediaBridge {
            override fun canPeerAccessConversation(conversationId: String, peerId: String): Boolean {
                return runBlocking { mgr.canPeerAccessConversation(conversationId, peerId) }
            }

            override fun isPeerMutedInConversation(conversationId: String, peerId: String): Boolean {
                return runBlocking { mgr.isPeerMuted(conversationId, peerId) }
            }

            override fun getAuthorizedAttachment(attachmentId: String, peerId: String): ChatAttachment? {
                return runBlocking { mgr.getAttachmentIfAuthorized(attachmentId, peerId) }
            }

            override fun onChatMediaUploaded(
                conversationId: String,
                clientMsgId: String,
                senderPeerId: String,
                senderName: String,
                messageType: ChatMessageType,
                fileName: String,
                mimeType: String,
                sizeBytes: Long,
                localFilePath: String,
                caption: String,
                durationMs: Long,
                isViewOnce: Boolean,
                replyToMessageId: String?,
                topicName: String?,
                isSilent: Boolean,
            ): ChatMessage? {
                return runBlocking {
                    mgr.createUploadedMediaMessage(
                        conversationId = conversationId,
                        clientMsgId = clientMsgId,
                        senderPeerId = senderPeerId,
                        senderName = senderName,
                        messageType = messageType,
                        fileName = fileName,
                        mimeType = mimeType,
                        sizeBytes = sizeBytes,
                        localFilePath = localFilePath,
                        caption = caption,
                        durationMs = durationMs,
                        isViewOnce = isViewOnce,
                        replyToMessageId = replyToMessageId,
                        topicName = topicName,
                        isSilent = isSilent,
                    )
                }
            }
        }
    }

    val hostTransferHandler = P2pHostTransferHandler(
        pairingManager = pairingManager,
        fileManager = fileManager,
        tracker = transferTracker,
        settingsProvider = { latestSettings },
        sendCancelToPeer = { sessionToken, transferId ->
            hostServer.sendToPeer(
                sessionToken,
                P2pProtocol.TYPE_TRANSFER_CANCEL,
                JSONObject().put("transferId", transferId),
            )
        },
        chatMediaStorage = chatMediaStorage,
        chatMediaBridge = hostChatMediaBridge,
    )

    @Volatile
    private var p2pChatHostBridge: P2pChatHostBridge? = null

    val hostServer: P2pHostServer = P2pHostServer(
        pairingManager = pairingManager,
        hostNameProvider = { latestSettings.deviceName.ifBlank { AppSettings.defaultDeviceName() } },
        maxUploadBytesProvider = { latestSettings.maxUploadBytes },
        onControlFrame = { session, type, payload, replyWriter ->
            hostTransferHandler.handleControlFrame(session, type, payload, replyWriter)
            p2pChatHostBridge?.onControlFrame(session, type, payload)
            onHostControlFrameReceived?.invoke(session, type, payload, replyWriter)
        },
        onBinaryStreamAccepted = { socket, input, output, remoteIp ->
            hostTransferHandler.handleBinaryStream(socket, input, output, remoteIp)
        },
        onPeerConnected = { session ->
            val files = fileManager.listFiles()
            if (files.isNotEmpty()) {
                hostServer.sendToPeer(
                    session.sessionToken,
                    P2pProtocol.TYPE_FILE_LIST_RESP,
                    P2pStreamCodec.encodeFileListResponse(files),
                )
            }
            p2pChatHostBridge?.onPeerConnected(session)
            refreshHostAndDiagnosticsState()
        },
        onPeerDisconnected = { session ->
            p2pChatHostBridge?.onPeerDisconnected(session)
            refreshHostAndDiagnosticsState()
        },
    )

    val guestClient: P2pGuestClient = P2pGuestClient(
        guestId = localGuestPeerId,
        guestNameProvider = { latestSettings.deviceName.ifBlank { AppSettings.defaultDeviceName() } },
        onControlFrame = { type, payload ->
            guestTransferManager.handleControlFrame(type, payload)
            guestChatManager?.handleControlFrame(type, payload)
            onGuestControlFrameReceived?.invoke(type, payload)
        },
        onDisconnected = { code, reason ->
            if (isActiveModeHotspot && currentRole == HotspotRole.GUEST) {
                updateGuestStateWithSnapshot(
                    networkDetector.snapshot.value,
                    overrideError = code,
                    overrideMessage = reason ?: "Disconnected from Host",
                )
            }
        },
    )

    val guestTransferManager = P2pGuestTransferManager(
        context = context,
        guestClient = guestClient,
        fileManager = fileManager,
        tracker = transferTracker,
    )

    val guestChatManager: P2pGuestChatManager? = if (chatRepository != null && chatMediaStorage != null) {
        P2pGuestChatManager(
            localGuestPeerId = localGuestPeerId,
            repository = chatRepository,
            mediaStorage = chatMediaStorage,
            guestClient = guestClient,
            guestTransferManager = guestTransferManager,
            transferTracker = transferTracker,
            settingsProvider = { latestSettings },
            preferencesProvider = { chatManager?.preferences?.value ?: ChatPreferences() },
            notificationHelper = chatNotificationHelper,
        )
    } else {
        null
    }

    val p2pTransfers: StateFlow<List<P2pTransferItem>> = transferTracker.transfers
    val remoteHostFiles: StateFlow<List<P2pRemoteFileItem>> = guestTransferManager.remoteHostFiles

    private val _hostState = MutableStateFlow(HotspotHostState())
    val hostState: StateFlow<HotspotHostState> = _hostState.asStateFlow()

    private val _guestState = MutableStateFlow(HotspotGuestState())
    val guestState: StateFlow<HotspotGuestState> = _guestState.asStateFlow()

    private val _diagnostics = MutableStateFlow(HotspotDiagnosticsSnapshot())
    val diagnostics: StateFlow<HotspotDiagnosticsSnapshot> = _diagnostics.asStateFlow()

    init {
        p2pChatHostBridge = chatManager?.let { P2pChatHostBridge(hostServer, it) }
        scope.launch {
            networkDetector.snapshot.collect { snap ->
                handleNetworkSnapshotUpdate(snap)
            }
        }
        scope.launch {
            pairingManager.peers.collect {
                refreshHostAndDiagnosticsState()
            }
        }
        scope.launch {
            discoveryManager.discoveredHosts.collect { hosts ->
                _guestState.value = _guestState.value.copy(discoveredHosts = hosts)
            }
        }
        scope.launch {
            discoveryManager.discoveryStatus.collect { status ->
                _guestState.value = _guestState.value.copy(discoveryStatus = status)
                refreshHostAndDiagnosticsState()
            }
        }
        scope.launch {
            guestClient.connectionInfo.collect { info ->
                updateGuestStateWithSnapshot(networkDetector.snapshot.value, infoOverride = info)
                refreshHostAndDiagnosticsState()
            }
        }
        scope.launch {
            fileManager.files.collect {
                if (hostServer.isRunning) {
                    broadcastHostSharedFiles()
                }
            }
        }
    }

    fun updateSettings(settings: AppSettings) {
        val modeChanged = isActiveModeHotspot != (settings.connectionMode == ConnectionMode.HOTSPOT_P2P)
        val roleChanged = currentRole != settings.hotspotRole
        val nameChanged = latestSettings.deviceName != settings.deviceName
        latestSettings = settings
        currentRole = settings.hotspotRole

        if (settings.connectionMode == ConnectionMode.HOTSPOT_P2P &&
            settings.hotspotRole == HotspotRole.GUEST &&
            nameChanged &&
            guestClient.connectionInfo.value.status == P2pGuestConnectionStatus.CONNECTED
        ) {
            guestChatManager?.updateOwnProfile(settings.deviceName)
        }

        if (settings.connectionMode != ConnectionMode.HOTSPOT_P2P) {
            if (isActiveModeHotspot) {
                isActiveModeHotspot = false
                shutdownAll()
            }
            return
        }

        if (!isActiveModeHotspot || modeChanged) {
            isActiveModeHotspot = true
            networkDetector.startMonitoring()
        }

        if (roleChanged) {
            if (settings.hotspotRole == HotspotRole.GUEST) {
                if (hostServer.isRunning) {
                    stopHostSharing()
                }
            } else {
                stopGuestScanning()
                if (guestClient.connectionInfo.value.status != P2pGuestConnectionStatus.DISCONNECTED) {
                    guestClient.disconnect()
                }
            }
        }

        refreshNetworkDiagnostics()
    }

    fun refreshNetworkDiagnostics(): HotspotNetworkSnapshot {
        val snap = networkDetector.refreshNow()
        handleNetworkSnapshotUpdate(snap)
        return snap
    }

    fun startHostSharing(): HotspotHostState {
        if (latestSettings.connectionMode != ConnectionMode.HOTSPOT_P2P) {
            updateSettings(latestSettings.copy(connectionMode = ConnectionMode.HOTSPOT_P2P, hotspotRole = HotspotRole.HOST))
        }
        if (guestClient.connectionInfo.value.status != P2pGuestConnectionStatus.DISCONNECTED) {
            guestClient.disconnect()
        }
        stopGuestScanning()

        val snap = networkDetector.refreshNow()
        val selectedIp = snap.selectedHostIp
        if (selectedIp.isNullOrBlank()) {
            val code = if (!snap.isHotspotEnabled) {
                HotspotErrorCode.HOTSPOT_NOT_ENABLED
            } else {
                snap.selection.errorCode
            }
            val msg = when (code) {
                HotspotErrorCode.HOTSPOT_NOT_ENABLED ->
                    "Mobile Hotspot is off. Open Hotspot Settings and enable it, then try again."
                HotspotErrorCode.NETWORK_INTERFACE_NOT_FOUND ->
                    "Hotspot interface not found yet. Ensure Mobile Hotspot is active."
                else -> snap.selection.statusDetail
            }
            val errState = HotspotHostState(
                isSharingActive = false,
                isHotspotEnabled = snap.isHotspotEnabled,
                hotspotInterfaceDetected = snap.hotspotInterfaceDetected,
                selectedHostIp = null,
                selectedInterfaceName = snap.selectedInterfaceName,
                boundPort = null,
                qrPayloadUri = null,
                pairingToken = null,
                tokenExpiresAtMs = null,
                connectedPeers = emptyList(),
                errorCode = code,
                statusMessage = msg,
            )
            _hostState.value = errState
            refreshHostAndDiagnosticsState(lastError = code to msg)
            return errState
        }

        val (token, expiresAt) = pairingManager.rotatePairingSession(
            timeoutMinutes = latestSettings.sessionTimeoutMinutes,
            customToken = latestSettings.customSessionToken,
        )

        val boundPort = try {
            hostServer.start(desiredPort = P2pProtocol.DEFAULT_TCP_PORT)
        } catch (e: Exception) {
            pairingManager.invalidateAll()
            val errMsg = "Failed to bind P2P TCP server: ${e.message ?: "socket error"}"
            val errState = _hostState.value.copy(
                isSharingActive = false,
                isHotspotEnabled = snap.isHotspotEnabled,
                hotspotInterfaceDetected = snap.hotspotInterfaceDetected,
                selectedHostIp = selectedIp,
                selectedInterfaceName = snap.selectedInterfaceName,
                boundPort = null,
                qrPayloadUri = null,
                pairingToken = null,
                errorCode = HotspotErrorCode.SERVER_BIND_FAILED,
                statusMessage = errMsg,
            )
            _hostState.value = errState
            refreshHostAndDiagnosticsState(lastError = HotspotErrorCode.SERVER_BIND_FAILED to errMsg)
            return errState
        }

        lastStartedIp = selectedIp
        val deviceName = latestSettings.deviceName.ifBlank { AppSettings.defaultDeviceName() }
        discoveryManager.startHostAdvertising(
            hostId = pairingManager.hostId,
            deviceName = deviceName,
            tcpPort = boundPort,
            hostIpv4 = selectedIp,
        )

        val qrUri = P2pProtocol.PairingQrPayload(
            hostIp = selectedIp,
            port = boundPort,
            hostId = pairingManager.hostId,
            hostName = deviceName,
            pairingToken = token,
            expiresAtMs = expiresAt,
        ).toUriString()

        startHostMaintenanceLoop()
        startHotspotForegroundService("$selectedIp:$boundPort")

        val activeState = HotspotHostState(
            isSharingActive = true,
            isHotspotEnabled = true,
            hotspotInterfaceDetected = true,
            selectedHostIp = selectedIp,
            selectedInterfaceName = snap.selectedInterfaceName,
            boundPort = boundPort,
            qrPayloadUri = qrUri,
            pairingToken = token,
            tokenExpiresAtMs = expiresAt,
            connectedPeers = pairingManager.peers.value,
            errorCode = HotspotErrorCode.NONE,
            statusMessage = "Sharing natively on $selectedIp:$boundPort",
        )
        _hostState.value = activeState
        refreshHostAndDiagnosticsState(lastError = HotspotErrorCode.NONE to null)
        return activeState
    }

    fun stopHostSharing() {
        maintenanceJob?.cancel()
        maintenanceJob = null
        lastStartedIp = null
        hostTransferHandler.shutdown()
        hostServer.stop()
        p2pChatHostBridge?.onHostStopped()
        discoveryManager.stopAll()
        pairingManager.invalidateAll()
        stopHotspotForegroundService()

        val snap = networkDetector.snapshot.value
        _hostState.value = HotspotHostState(
            isSharingActive = false,
            isHotspotEnabled = snap.isHotspotEnabled,
            hotspotInterfaceDetected = snap.hotspotInterfaceDetected,
            selectedHostIp = snap.selectedHostIp,
            selectedInterfaceName = snap.selectedInterfaceName,
            boundPort = null,
            qrPayloadUri = null,
            pairingToken = null,
            tokenExpiresAtMs = null,
            connectedPeers = emptyList(),
            errorCode = HotspotErrorCode.NONE,
            statusMessage = if (snap.selectedHostIp != null) {
                "Hotspot ready (${snap.selectedHostIp}). Tap Start Sharing."
            } else {
                "Enable Mobile Hotspot and tap Start Sharing"
            },
        )
        refreshHostAndDiagnosticsState()
    }

    fun disconnectPeerByIp(remoteIp: String) {
        hostServer.disconnectPeerByIp(remoteIp)
        pairingManager.disconnectPeerByIp(remoteIp)
        refreshHostAndDiagnosticsState()
    }

    fun blockPeerIp(remoteIp: String) {
        hostServer.disconnectPeerByIp(remoteIp)
        pairingManager.blockIp(remoteIp)
        refreshHostAndDiagnosticsState()
    }

    fun startGuestScanning() {
        if (hostServer.isRunning) {
            stopHostSharing()
        }
        networkDetector.startMonitoring()
        val snap = networkDetector.refreshNow()
        if (!snap.wifiStaEnabled && !snap.wifiStaConnected) {
            _guestState.value = _guestState.value.copy(
                isScanning = false,
                errorCode = HotspotErrorCode.WIFI_DISCONNECTED,
                statusMessage = "Turn on Wi-Fi and connect to the Host's hotspot first",
            )
            refreshHostAndDiagnosticsState(
                lastError = HotspotErrorCode.WIFI_DISCONNECTED to "Wi-Fi disabled on Guest device",
            )
            return
        }
        _guestState.value = _guestState.value.copy(
            isScanning = true,
            errorCode = HotspotErrorCode.NONE,
            statusMessage = "Scanning hotspot network for Host...",
        )
        discoveryManager.startGuestListening(selfHostId = pairingManager.hostId)
        refreshHostAndDiagnosticsState()
    }

    fun stopGuestScanning() {
        discoveryManager.stopAll()
        _guestState.value = _guestState.value.copy(isScanning = false)
        refreshHostAndDiagnosticsState()
    }

    fun connectGuestWithQr(rawQr: String): P2pGuestConnectionInfo {
        val parsed = P2pProtocol.PairingQrPayload.parse(rawQr)
        if (parsed == null) {
            val failed = P2pGuestConnectionInfo(
                status = P2pGuestConnectionStatus.ERROR,
                errorCode = HotspotErrorCode.PAIRING_FAILED,
                errorMessage = "Invalid LocalShare Hotspot QR payload",
            )
            updateGuestStateWithSnapshot(
                networkDetector.snapshot.value,
                infoOverride = failed,
                overrideError = HotspotErrorCode.PAIRING_FAILED,
                overrideMessage = failed.errorMessage,
            )
            refreshHostAndDiagnosticsState(
                lastError = HotspotErrorCode.PAIRING_FAILED to failed.errorMessage,
            )
            return failed
        }
        return connectGuestManual(
            hostIp = parsed.hostIp,
            port = parsed.port,
            pairingToken = parsed.pairingToken,
        )
    }

    fun connectGuestManual(
        hostIp: String,
        port: Int = P2pProtocol.DEFAULT_TCP_PORT,
        pairingToken: String? = null,
    ): P2pGuestConnectionInfo {
        val info = guestClient.connect(
            hostIp = hostIp.trim(),
            port = port,
            pairingToken = pairingToken?.trim()?.takeIf { it.isNotEmpty() },
        )
        updateGuestStateWithSnapshot(
            networkDetector.snapshot.value,
            infoOverride = info,
            overrideError = info.errorCode,
            overrideMessage = info.errorMessage,
        )
        if (info.status == P2pGuestConnectionStatus.CONNECTED) {
            stopGuestScanning()
            guestTransferManager.requestHostFileList()
        }
        refreshHostAndDiagnosticsState(lastError = info.errorCode to info.errorMessage)
        return info
    }

    fun disconnectGuest() {
        guestTransferManager.shutdown()
        guestClient.disconnect()
        updateGuestStateWithSnapshot(networkDetector.snapshot.value)
        refreshHostAndDiagnosticsState()
    }

    fun broadcastHostSharedFiles(): Int {
        if (!hostServer.isRunning) return 0
        val files = fileManager.listFiles()
        return hostServer.broadcastToPeers(
            P2pProtocol.TYPE_FILE_LIST_RESP,
            P2pStreamCodec.encodeFileListResponse(files),
        )
    }

    fun offerHostFilesToPeers(items: List<SharedFileItem>): Int {
        if (!hostServer.isRunning || items.isEmpty()) return 0
        return hostServer.broadcastToPeers(
            P2pProtocol.TYPE_FILE_OFFER,
            P2pStreamCodec.encodeFileOffer(items),
        )
    }

    fun refreshRemoteHostFiles(): Boolean = guestTransferManager.requestHostFileList()

    fun sendGuestUris(uris: List<Uri>): List<P2pTransferItem> =
        guestTransferManager.enqueueSendUris(uris)

    fun sendGuestSources(sources: List<P2pTransferSource>): List<P2pTransferItem> =
        guestTransferManager.enqueueSendSources(sources)

    fun downloadRemoteFiles(files: List<P2pRemoteFileItem>): List<P2pTransferItem> =
        guestTransferManager.enqueueDownloads(files)

    fun pauseTransfer(id: String): Boolean = guestTransferManager.pauseTransfer(id)

    fun resumeTransfer(id: String): Boolean = guestTransferManager.resumeTransfer(id)

    fun retryTransfer(id: String): Boolean = guestTransferManager.retryTransfer(id)

    fun cancelTransfer(id: String): Boolean {
        return if (id.startsWith("host_")) {
            hostTransferHandler.cancelTransfer(id)
        } else {
            guestTransferManager.cancelTransfer(id)
        }
    }

    fun clearFinishedTransfers(): Int = transferTracker.clearFinished()

    fun shutdownAll() {
        maintenanceJob?.cancel()
        maintenanceJob = null
        stopHostSharing()
        stopGuestScanning()
        guestTransferManager.shutdown()
        guestClient.disconnect()
        networkDetector.stopMonitoring()
        refreshHostAndDiagnosticsState()
    }

    fun buildOpenHotspotSettingsIntents(): List<Intent> {
        return listOf(
            Intent("android.settings.WIFI_AP_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            Intent().apply {
                setClassName("com.android.settings", "com.android.settings.TetherSettings")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun buildOpenWifiSettingsIntent(): Intent {
        return Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun handleNetworkSnapshotUpdate(snap: HotspotNetworkSnapshot) {
        if (hostServer.isRunning) {
            val newIp = snap.selectedHostIp
            if (newIp == null) {
                if (snap.apStateHint == ApStateHint.DISABLED && snap.activeTetherHints.isEmpty()) {
                    stopHostSharing()
                    _hostState.value = _hostState.value.copy(
                        errorCode = HotspotErrorCode.HOTSPOT_NOT_ENABLED,
                        statusMessage = "Mobile Hotspot turned off",
                    )
                    refreshHostAndDiagnosticsState(
                        lastError = HotspotErrorCode.HOTSPOT_NOT_ENABLED to "Mobile Hotspot turned off",
                    )
                    return
                }
            } else if (newIp != lastStartedIp) {
                lastStartedIp = newIp
                val tokenPair = pairingManager.currentPairingToken()
                val port = hostServer.boundPort ?: P2pProtocol.DEFAULT_TCP_PORT
                val deviceName = latestSettings.deviceName.ifBlank { AppSettings.defaultDeviceName() }
                if (tokenPair != null) {
                    val qrUri = P2pProtocol.PairingQrPayload(
                        hostIp = newIp,
                        port = port,
                        hostId = pairingManager.hostId,
                        hostName = deviceName,
                        pairingToken = tokenPair.first,
                        expiresAtMs = tokenPair.second,
                    ).toUriString()
                    _hostState.value = _hostState.value.copy(
                        selectedHostIp = newIp,
                        selectedInterfaceName = snap.selectedInterfaceName,
                        qrPayloadUri = qrUri,
                        statusMessage = "Sharing natively on $newIp:$port",
                    )
                }
                discoveryManager.startHostAdvertising(
                    hostId = pairingManager.hostId,
                    deviceName = deviceName,
                    tcpPort = port,
                    hostIpv4 = newIp,
                )
            }
        } else {
            val prevErr = _hostState.value.errorCode
            _hostState.value = _hostState.value.copy(
                isHotspotEnabled = snap.isHotspotEnabled,
                hotspotInterfaceDetected = snap.hotspotInterfaceDetected,
                selectedHostIp = snap.selectedHostIp,
                selectedInterfaceName = snap.selectedInterfaceName,
                errorCode = if (snap.selectedHostIp != null) HotspotErrorCode.NONE else prevErr,
                statusMessage = when {
                    snap.selectedHostIp != null -> "Hotspot IP ready: ${snap.selectedHostIp} (${snap.selectedInterfaceName})"
                    snap.isHotspotEnabled -> snap.selection.statusDetail
                    else -> "Enable Mobile Hotspot and tap Start Sharing"
                },
            )
        }

        updateGuestStateWithSnapshot(snap)
        refreshHostAndDiagnosticsState()
    }

    private fun updateGuestStateWithSnapshot(
        snap: HotspotNetworkSnapshot,
        infoOverride: P2pGuestConnectionInfo? = null,
        overrideError: HotspotErrorCode? = null,
        overrideMessage: String? = null,
    ) {
        val info = infoOverride ?: guestClient.connectionInfo.value
        val errCode = overrideError ?: info.errorCode
        val msg = overrideMessage ?: info.errorMessage ?: when (info.status) {
            P2pGuestConnectionStatus.CONNECTED -> "Connected to ${info.hostName ?: info.hostIp}"
            P2pGuestConnectionStatus.CONNECTING -> "Pairing with ${info.hostIp}:${info.hostPort}..."
            P2pGuestConnectionStatus.ERROR -> info.errorMessage ?: "Connection error"
            P2pGuestConnectionStatus.DISCONNECTED -> when {
                snap.wifiStaConnected -> "Connected to Wi-Fi (${snap.wifiStaIpv4}); scan QR or enter Host IP"
                else -> "Connect to the Host's hotspot Wi-Fi, then scan or enter Host IP"
            }
        }
        _guestState.value = _guestState.value.copy(
            connectionInfo = info,
            isWifiStaConnected = snap.wifiStaConnected,
            wifiStaIp = snap.wifiStaIpv4,
            suggestedHostGatewayIp = snap.wifiStaGatewayIpv4,
            errorCode = errCode,
            statusMessage = msg,
        )
    }

    private fun refreshHostAndDiagnosticsState(lastError: Pair<HotspotErrorCode, String?>? = null) {
        val snap = networkDetector.snapshot.value
        val hostRunning = hostServer.isRunning
        if (hostRunning) {
            _hostState.value = _hostState.value.copy(
                isSharingActive = true,
                isHotspotEnabled = snap.isHotspotEnabled || snap.selectedHostIp != null,
                hotspotInterfaceDetected = snap.hotspotInterfaceDetected || snap.selectedHostIp != null,
                boundPort = hostServer.boundPort,
                connectedPeers = pairingManager.peers.value,
            )
        }
        val guestInfo = guestClient.connectionInfo.value
        val existingErr = lastError ?: (_diagnostics.value.lastErrorCode to _diagnostics.value.lastErrorMessage)
        _diagnostics.value = HotspotDiagnosticsSnapshot(
            network = snap,
            serverBindingStatus = if (hostRunning) "Listening (0.0.0.0:${hostServer.boundPort})" else "Stopped",
            boundAddress = if (hostRunning) "0.0.0.0" else null,
            servicePort = hostServer.boundPort,
            discoveryStatus = discoveryManager.discoveryStatus.value,
            guestConnectionStatus = "${guestInfo.status} (${guestInfo.hostIp ?: "-"})",
            pairingStatus = when {
                hostRunning -> "${pairingManager.peers.value.count { it.isOnline }} guest(s) paired"
                guestInfo.status == P2pGuestConnectionStatus.CONNECTED -> "Paired with ${guestInfo.hostName ?: guestInfo.hostIp}"
                else -> "Unpaired"
            },
            lastErrorCode = existingErr.first,
            lastErrorMessage = existingErr.second,
        )
    }

    private fun startHostMaintenanceLoop() {
        maintenanceJob?.cancel()
        maintenanceJob = scope.launch {
            while (isActive && hostServer.isRunning) {
                delay(15_000L)
                runCatching {
                    pairingManager.purgeExpired()
                    hostTransferHandler.cleanupStalePartials()
                }
            }
        }
    }

    private fun startHotspotForegroundService(endpointLabel: String) {
        val intent = Intent(context, LocalShareService::class.java).apply {
            action = LocalShareService.ACTION_START
            putExtra(LocalShareService.EXTRA_URL, "Hotspot P2P: $endpointLabel")
            putExtra(LocalShareService.EXTRA_HOTSPOT_MODE, true)
        }
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    private fun stopHotspotForegroundService() {
        val intent = Intent(context, LocalShareService::class.java).apply {
            action = LocalShareService.ACTION_STOP
            putExtra(LocalShareService.EXTRA_HOTSPOT_MODE, true)
        }
        runCatching { context.stopService(intent) }
    }
}
