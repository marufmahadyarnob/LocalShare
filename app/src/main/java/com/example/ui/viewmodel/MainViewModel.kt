package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.LocalShareApplication
import com.example.domain.model.AppSettings
import com.example.domain.model.ClientSessionInfo
import com.example.domain.model.FileOrigin
import com.example.domain.model.NetworkMode
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.PendingUploadItem
import com.example.domain.model.ServerState
import com.example.domain.model.SharedFileItem
import com.example.domain.model.SharedTextItem
import com.example.domain.model.TextSender
import com.example.domain.model.TransferRecord
import com.example.network.HotspotIpSelector
import com.example.network.HotspotNetworkState
import com.example.qr.QrManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LocalShareApplication
    private val serverManager = app.serverManager
    private val networkManager = app.networkManager
    private val hotspotNetworkDetector = app.hotspotNetworkDetector
    private val sessionManager = app.sessionManager
    private val fileManager = app.fileManager
    private val textShareRepository = app.textShareRepository
    private val transferManager = app.transferManager
    private val settingsRepository = app.settingsRepository

    val serverState: StateFlow<ServerState> = serverManager.serverState
    val networkState: StateFlow<NetworkSnapshot> = networkManager.networkState
    val hotspotState: StateFlow<HotspotNetworkState> = hotspotNetworkDetector.hotspotState
    val files: StateFlow<List<SharedFileItem>> = fileManager.files
    val pendingUploads: StateFlow<List<PendingUploadItem>> = fileManager.pendingUploads
    val texts: StateFlow<List<SharedTextItem>> = textShareRepository.texts
    val transfers: StateFlow<List<TransferRecord>> = transferManager.transfers
    val sessions: StateFlow<List<ClientSessionInfo>> = sessionManager.activeSessions
    val blockedIps: StateFlow<List<String>> = sessionManager.blockedIpsFlow
    val deviceNames: StateFlow<Map<String, String>> = sessionManager.deviceNamesFlow

    val settings: StateFlow<AppSettings> = settingsRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings(),
    )

    val hotspotSharingUrl: StateFlow<String?> = combine(
        hotspotState,
        settings,
        serverState,
    ) { hs, appSettings, srv ->
        val activePort = if (srv.isActiveOrPrepared) srv.port else appSettings.port
        HotspotIpSelector.buildSharingUrl(
            hotspotState = hs,
            port = activePort,
            requireSessionToken = appSettings.requireSessionToken,
            sessionToken = srv.sessionToken,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null,
    )

    private val _qrBitmap = MutableStateFlow<ImageBitmap?>(null)
    val qrBitmap: StateFlow<ImageBitmap?> = _qrBitmap.asStateFlow()

    private val _hotspotQrBitmap = MutableStateFlow<ImageBitmap?>(null)
    val hotspotQrBitmap: StateFlow<ImageBitmap?> = _hotspotQrBitmap.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    init {
        serverManager.initialize()
        viewModelScope.launch {
            serverState.collectLatest { state ->
                val payload = state.qrPayload
                _qrBitmap.value = if (!payload.isNullOrBlank()) {
                    QrManager.generateQrBitmap(payload, sizePx = 640)
                } else {
                    null
                }
            }
        }
        viewModelScope.launch {
            hotspotSharingUrl.collectLatest { url ->
                _hotspotQrBitmap.value = if (!url.isNullOrBlank()) {
                    QrManager.generateQrBitmap(url, sizePx = 640)
                } else {
                    null
                }
            }
        }
    }

    fun startServer() = serverManager.startServer()

    fun stopServer() = serverManager.stopServer()

    fun restartServer() = serverManager.restartServer()

    fun clearServerError() = serverManager.clearError()

    fun refreshNetwork() {
        networkManager.updateSnapshot()
    }

    fun refreshHotspotDetection() {
        viewModelScope.launch(Dispatchers.IO) {
            hotspotNetworkDetector.refresh()
        }
    }

    fun addHostFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val count = fileManager.addHostSafUris(uris)
            if (count > 0) {
                _toastEvents.tryEmit("Added $count file${if (count == 1) "" else "s"}")
            } else {
                _toastEvents.tryEmit("No new files added")
            }
        }
    }

    fun exportReceivedFile(item: SharedFileItem, destinationUri: Uri) {
        viewModelScope.launch {
            val ok = fileManager.exportFileToUri(item, destinationUri)
            _toastEvents.tryEmit(if (ok) "Saved ${item.displayName}" else "Failed to save file")
        }
    }

    fun openFile(item: SharedFileItem) {
        val opened = fileManager.openFile(item)
        if (!opened) {
            _toastEvents.tryEmit("Unable to open ${item.displayName}")
        }
    }

    fun shareFile(item: SharedFileItem) {
        val shared = fileManager.shareFiles(listOf(item))
        if (!shared) {
            _toastEvents.tryEmit("Unable to share ${item.displayName}")
        }
    }

    fun shareFiles(items: List<SharedFileItem>) {
        if (items.isEmpty()) return
        val shared = fileManager.shareFiles(items)
        if (!shared) {
            _toastEvents.tryEmit("Unable to share selected files")
        }
    }

    fun renameFile(id: String, newName: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { fileManager.renameFile(id, newName) }
            if (updated != null) {
                _toastEvents.tryEmit("Renamed to ${updated.displayName}")
            } else {
                _toastEvents.tryEmit("Unable to rename file")
            }
        }
    }

    fun deleteFile(id: String) {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { fileManager.deleteFile(id) }
            if (removed) {
                _toastEvents.tryEmit("Removed file")
            }
        }
    }

    fun deleteFiles(ids: Set<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) { fileManager.deleteFiles(ids) }
            if (deleted > 0) {
                _toastEvents.tryEmit("Deleted $deleted file${if (deleted == 1) "" else "s"}")
            }
        }
    }

    fun handleIncomingShare(uris: List<Uri>, sharedText: String?) {
        val networkReady = isActiveNetworkReady()
        if (uris.isNotEmpty()) {
            viewModelScope.launch {
                val count = fileManager.addHostSafUris(uris)
                if (count > 0) {
                    _toastEvents.tryEmit("Added $count shared file${if (count == 1) "" else "s"}")
                }
                if (isActiveNetworkReady() && !serverState.value.isActiveOrPrepared) {
                    serverManager.startServer()
                }
            }
        } else if (!sharedText.isNullOrBlank()) {
            sendHostText(sharedText)
            if (networkReady && !serverState.value.isActiveOrPrepared) {
                serverManager.startServer()
            }
        }
    }

    private fun isActiveNetworkReady(): Boolean {
        return if (settings.value.networkMode == NetworkMode.HOTSPOT) {
            hotspotState.value.isReadyForHotspot
        } else {
            networkState.value.isReadyForLan
        }
    }

    fun exportAllFiles(treeUri: Uri, originFilter: FileOrigin? = null) {
        viewModelScope.launch {
            val saved = fileManager.exportAllFilesToTree(treeUri, originFilter)
            _toastEvents.tryEmit(
                if (saved > 0) "Saved $saved file${if (saved == 1) "" else "s"}"
                else "No files saved"
            )
        }
    }

    fun deleteAllFiles(originFilter: FileOrigin? = null) {
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                fileManager.deleteAllUnpinnedUnarchived(originFilter)
            }
            _toastEvents.tryEmit(
                if (deleted > 0) "Deleted $deleted file${if (deleted == 1) "" else "s"} (pinned & archived kept)"
                else "No unpinned files to delete"
            )
        }
    }

    fun renameDevice(ip: String, name: String) {
        sessionManager.renameDevice(ip, name)
        _toastEvents.tryEmit(if (name.trim().isEmpty()) "Device name reset" else "Device renamed")
    }

    fun disconnectDevice(ip: String) {
        val count = sessionManager.disconnectDevice(ip)
        if (count > 0) {
            _toastEvents.tryEmit("Disconnected $ip")
        }
    }

    fun blockDeviceIp(ip: String) {
        sessionManager.blockIp(ip)
        _toastEvents.tryEmit("Blocked $ip")
    }

    fun unblockDeviceIp(ip: String) {
        sessionManager.unblockIp(ip)
        _toastEvents.tryEmit("Unblocked $ip")
    }

    fun togglePinFile(id: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { fileManager.togglePinFile(id) }
            if (updated != null) {
                _toastEvents.tryEmit(if (updated.isPinned) "Pinned ${updated.displayName}" else "Unpinned")
            }
        }
    }

    fun toggleArchiveFile(id: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { fileManager.toggleArchiveFile(id) }
            if (updated != null) {
                _toastEvents.tryEmit(if (updated.isArchived) "Archived ${updated.displayName}" else "Restored from archive")
            }
        }
    }

    fun approvePendingUpload(id: String) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { fileManager.approvePendingUpload(id) }
            _toastEvents.tryEmit(
                if (saved != null) "Approved ${saved.displayName}" else "Pending upload unavailable"
            )
        }
    }

    fun rejectPendingUpload(id: String) {
        viewModelScope.launch {
            val rejected = withContext(Dispatchers.IO) { fileManager.rejectPendingUpload(id) }
            if (rejected) {
                _toastEvents.tryEmit("Declined upload")
            }
        }
    }

    fun cancelTransfer(id: String) {
        transferManager.cancelTransfer(id)
    }

    fun clearFinishedTransfers() {
        transferManager.clearFinished()
    }

    fun sendHostText(content: String) {
        if (content.isBlank()) {
            _toastEvents.tryEmit("Enter text to share")
            return
        }
        if (content.length > com.example.storage.TextShareRepository.MAX_TEXT_LENGTH) {
            _toastEvents.tryEmit("Text exceeds ${com.example.storage.TextShareRepository.MAX_TEXT_LENGTH} character limit")
            return
        }
        val added = textShareRepository.addText(content, TextSender.HOST, settings.value.deviceName)
        if (added != null) {
            _toastEvents.tryEmit("Text shared")
        } else {
            _toastEvents.tryEmit("Unable to share text")
        }
    }

    fun togglePinText(id: String) {
        val updated = textShareRepository.togglePinText(id)
        if (updated != null) {
            _toastEvents.tryEmit(if (updated.isPinned) "Pinned text" else "Unpinned text")
        }
    }

    fun toggleArchiveText(id: String) {
        val updated = textShareRepository.toggleArchiveText(id)
        if (updated != null) {
            _toastEvents.tryEmit(if (updated.isArchived) "Archived text" else "Restored text")
        }
    }

    fun deleteText(id: String) {
        textShareRepository.deleteText(id)
    }

    fun deleteTexts(ids: Set<String>) {
        if (ids.isEmpty()) return
        val deleted = textShareRepository.deleteTexts(ids)
        if (deleted > 0) {
            _toastEvents.tryEmit("Deleted $deleted text${if (deleted == 1) "" else "s"}")
        }
    }

    fun deleteAllTexts() {
        val deleted = textShareRepository.deleteAllUnpinnedUnarchived()
        _toastEvents.tryEmit(
            if (deleted > 0) "Deleted $deleted text${if (deleted == 1) "" else "s"} (pinned & archived kept)"
            else "No unpinned texts to delete"
        )
    }

    fun shareTextExternal(content: String) {
        if (content.isBlank()) return
        val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, content)
        }
        val chooser = android.content.Intent.createChooser(sendIntent, "Share text").apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = runCatching {
            app.startActivity(chooser)
            true
        }.getOrDefault(false)
        if (!ok) {
            _toastEvents.tryEmit("Unable to share text")
        }
    }

    fun exportTextToUri(item: SharedTextItem, destinationUri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openOutputStream(destinationUri)?.use { out ->
                        out.write(item.content.toByteArray(Charsets.UTF_8))
                    } != null
                }.getOrDefault(false)
            }
            _toastEvents.tryEmit(if (ok) "Saved text file" else "Save failed")
        }
    }

    fun updatePort(port: Int) {
        viewModelScope.launch {
            settingsRepository.updatePort(port)
            _toastEvents.tryEmit("Port saved ($port)")
        }
    }

    fun updateDeviceName(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            settingsRepository.updateDeviceName(clean)
            _toastEvents.tryEmit("Device name saved")
        }
    }

    fun updateMaxUploadMb(mb: Int) {
        viewModelScope.launch { settingsRepository.updateMaxUploadMb(mb) }
    }

    fun updateRequireUploadApproval(requireApproval: Boolean) {
        viewModelScope.launch { settingsRepository.updateRequireUploadApproval(requireApproval) }
    }

    fun updateRequireSessionToken(requireToken: Boolean) {
        viewModelScope.launch { settingsRepository.updateRequireSessionToken(requireToken) }
    }

    fun updateCustomSessionToken(token: String) {
        viewModelScope.launch {
            settingsRepository.updateCustomSessionToken(token)
            val clean = token.trim().filter { !it.isWhitespace() }
            _toastEvents.tryEmit(
                if (clean.isEmpty()) "Using random session token" else "Custom session token saved"
            )
        }
    }

    fun updateSessionTimeout(minutes: Int) {
        viewModelScope.launch { settingsRepository.updateSessionTimeoutMinutes(minutes) }
    }

    fun updateKeepScreenAwake(keepAwake: Boolean) {
        viewModelScope.launch { settingsRepository.updateKeepScreenAwake(keepAwake) }
    }

    fun updateNetworkMode(mode: NetworkMode) {
        viewModelScope.launch {
            settingsRepository.updateNetworkMode(mode)
            _toastEvents.tryEmit(
                if (mode == NetworkMode.HOTSPOT) "Switched to Hotspot Mode" else "Switched to Wi-Fi Mode"
            )
        }
    }

    fun clearTemporaryFiles() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) { fileManager.cleanupTempFiles() }
            _toastEvents.tryEmit(
                if (count > 0) "Cleared $count temporary file${if (count == 1) "" else "s"}"
                else "No temporary files to clear"
            )
        }
    }
}
