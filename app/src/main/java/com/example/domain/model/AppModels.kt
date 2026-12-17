package com.example.domain.model

import android.os.Build

enum class ServerStatus {
    STOPPED,
    STARTING,
    READY,
    RUNNING,
    ERROR,
}

enum class WifiConnectionStatus {
    CONNECTED_WIFI,
    DISCONNECTED,
    AIRPLANE_MODE,
    UNAVAILABLE,
}

data class NetworkSnapshot(
    val status: WifiConnectionStatus = WifiConnectionStatus.UNAVAILABLE,
    val ipv4Address: String? = null,
    val interfaceName: String? = null,
) {
    val isReadyForLan: Boolean
        get() = status == WifiConnectionStatus.CONNECTED_WIFI && !ipv4Address.isNullOrBlank()
}

data class ServerState(
    val status: ServerStatus = ServerStatus.STOPPED,
    val port: Int = 8080,
    val wsPort: Int? = null,
    val ipAddress: String? = null,
    val accessUrl: String? = null,
    val qrPayload: String? = null,
    val sessionToken: String? = null,
    val startedAtMs: Long? = null,
    val portFallbackNotice: String? = null,
    val errorMessage: String? = null,
    val isLoading: Boolean = false,
) {
    val isActiveOrPrepared: Boolean
        get() = status == ServerStatus.READY || status == ServerStatus.RUNNING
}

enum class FileOrigin {
    HOST_SHARED,
    CLIENT_UPLOADED,
}

data class SharedFileItem(
    val id: String,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val origin: FileOrigin,
    val addedAtMs: Long,
    val uriString: String? = null,
    val localFilePath: String? = null,
    val isPreviewable: Boolean = false,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
)

data class PendingUploadItem(
    val id: String,
    val displayName: String,
    val sizeBytes: Long,
    val clientIp: String,
    val tempFilePath: String,
    val receivedAtMs: Long,
)

enum class TextSender {
    HOST,
    CLIENT,
}

data class SharedTextItem(
    val id: String,
    val content: String,
    val sender: TextSender,
    val senderLabel: String,
    val createdAtMs: Long,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
)

enum class TransferDirection {
    UPLOAD,
    DOWNLOAD,
}

enum class TransferStatus {
    IN_PROGRESS,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class TransferRecord(
    val id: String,
    val fileName: String,
    val direction: TransferDirection,
    val status: TransferStatus,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val clientIp: String,
    val startedAtMs: Long,
    val errorMessage: String? = null,
) {
    val progressFraction: Float
        get() = when {
            status == TransferStatus.COMPLETED -> 1f
            totalBytes <= 0L -> 0f
            else -> (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        }
}

data class ClientSessionInfo(
    val sessionIdMasked: String,
    val clientIp: String,
    val deviceHint: String,
    val displayName: String = deviceHint,
    val isCustomNamed: Boolean = false,
    val connectedAtMs: Long,
    val lastSeenAtMs: Long,
    val expiresAtMs: Long,
    val requestCount: Long,
)

enum class InterfaceMode {
    FILE_SHARING,
    CHAT,
}

enum class ConnectionMode {
    WIFI_BROWSER,
    HOTSPOT_P2P,
}

enum class HotspotRole {
    HOST,
    GUEST,
}

data class AppSettings(
    val port: Int = 8080,
    val deviceName: String = defaultDeviceName(),
    val maxUploadMb: Int = 512,
    val requireUploadApproval: Boolean = false,
    val requireSessionToken: Boolean = false,
    val customSessionToken: String = "",
    val sessionTimeoutMinutes: Int = 60,
    val keepScreenAwake: Boolean = false,
    val interfaceMode: InterfaceMode = InterfaceMode.FILE_SHARING,
    val connectionMode: ConnectionMode = ConnectionMode.WIFI_BROWSER,
    val hotspotRole: HotspotRole = HotspotRole.HOST,
) {
    val maxUploadBytes: Long
        get() = maxUploadMb.toLong().coerceIn(10L, 4096L) * 1024L * 1024L

    companion object {
        fun defaultDeviceName(): String {
            val model = Build.MODEL?.trim().orEmpty()
            return if (model.isNotEmpty()) model.take(32) else "Android Device"
        }
    }
}
