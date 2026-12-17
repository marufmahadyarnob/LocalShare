package com.example.p2p

import android.net.Uri
import java.io.File

enum class P2pTransferDirection {
    SEND,
    RECEIVE,
}

enum class P2pTransferStatus {
    QUEUED,
    TRANSFERRING,
    PAUSED,
    VERIFYING_HASH,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class P2pRemoteFileItem(
    val fileId: String,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val addedAtMs: Long,
)

data class P2pTransferItem(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val direction: P2pTransferDirection,
    val status: P2pTransferStatus,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long? = null,
    val peerIp: String,
    val peerName: String,
    val sha256Hex: String? = null,
    val integrityVerified: Boolean = false,
    val errorMessage: String? = null,
    val remoteFileId: String? = null,
    val sourceUri: Uri? = null,
    val sourceLocalFile: File? = null,
    val partialTempPath: String? = null,
    val savedLocalPath: String? = null,
    val chatConversationId: String? = null,
    val chatClientMsgId: String? = null,
    val chatAttachmentId: String? = null,
    val chatMessageTypeName: String? = null,
    val chatCaption: String? = null,
    val chatDurationMs: Long = 0L,
    val chatIsViewOnce: Boolean = false,
    val chatReplyToMessageId: String? = null,
    val chatTopicName: String? = null,
    val chatIsSilent: Boolean = false,
    val startedAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
) {
    val progressFraction: Float
        get() = when {
            status == P2pTransferStatus.COMPLETED -> 1f
            totalBytes <= 0L -> if (status == P2pTransferStatus.VERIFYING_HASH) 1f else 0f
            else -> (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        }

    val canPause: Boolean
        get() = status == P2pTransferStatus.TRANSFERRING || status == P2pTransferStatus.QUEUED

    val canResume: Boolean
        get() = status == P2pTransferStatus.PAUSED

    val canRetry: Boolean
        get() = status == P2pTransferStatus.FAILED || status == P2pTransferStatus.CANCELLED

    val canCancel: Boolean
        get() = status == P2pTransferStatus.QUEUED ||
            status == P2pTransferStatus.TRANSFERRING ||
            status == P2pTransferStatus.PAUSED
}

data class P2pTransferSource(
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val uri: Uri? = null,
    val localFile: File? = null,
)
