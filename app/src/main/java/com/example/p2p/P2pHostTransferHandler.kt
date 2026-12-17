package com.example.p2p

import com.example.chat.model.ChatAttachment
import com.example.chat.model.ChatMessage
import com.example.chat.model.ChatMessageType
import com.example.chat.storage.ChatMediaStorage
import com.example.domain.model.AppSettings
import com.example.domain.model.SharedFileItem
import com.example.security.SecurityValidator
import com.example.storage.FileManager
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.Socket
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class P2pHostTransferHandler(
    private val pairingManager: P2pPairingManager,
    private val fileManager: FileManager,
    private val tracker: P2pTransferTracker,
    private val settingsProvider: () -> AppSettings,
    private val sendCancelToPeer: (sessionToken: String, transferId: String) -> Unit = { _, _ -> },
    private val chatMediaStorage: ChatMediaStorage? = null,
    private val chatMediaBridge: ChatMediaBridge? = null,
) {
    interface ChatMediaBridge {
        fun canPeerAccessConversation(conversationId: String, peerId: String): Boolean
        fun isPeerMutedInConversation(conversationId: String, peerId: String): Boolean
        fun getAuthorizedAttachment(attachmentId: String, peerId: String): ChatAttachment?
        fun onChatMediaUploaded(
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
        ): ChatMessage?
    }

    companion object {
        private const val PARTIAL_TTL_MS = 30L * 60L * 1000L
    }

    private data class PartialUploadEntry(
        val key: String,
        val peerId: String,
        val transferId: String,
        val file: File,
        val safeName: String,
        val totalBytes: Long,
        val createdAtMs: Long = System.currentTimeMillis(),
    )

    private val partialUploads = ConcurrentHashMap<String, PartialUploadEntry>()
    private val transferPeerMap = ConcurrentHashMap<String, Pair<String, String>>() // transferId -> (sessionToken, peerId)

    fun handleControlFrame(
        session: P2pPeerSession,
        type: String,
        payload: JSONObject,
        replyWriter: (String, JSONObject) -> Unit,
    ) {
        when (type) {
            P2pProtocol.TYPE_FILE_LIST_REQ -> {
                val files = fileManager.listFiles()
                replyWriter(P2pProtocol.TYPE_FILE_LIST_RESP, P2pStreamCodec.encodeFileListResponse(files))
            }
            P2pProtocol.TYPE_TRANSFER_CANCEL -> {
                val transferId = payload.optString("transferId", "").trim()
                if (transferId.isNotBlank()) {
                    cancelUploadForPeer(session.peerId, transferId)
                }
            }
        }
    }

    fun handleBinaryStream(
        socket: Socket,
        input: DataInputStream,
        output: DataOutputStream,
        remoteIp: String,
    ) {
        val header = try {
            P2pProtocol.readControlFrame(input) ?: return
        } catch (_: Exception) {
            return
        }

        val op = header.optString("op", "")
        val sessionToken = header.optString("sessionToken", "").trim()
        val session = pairingManager.validateSession(sessionToken, remoteIp)
        if (session == null) {
            runCatching {
                P2pProtocol.writeControlFrame(
                    output,
                    P2pStreamCodec.TYPE_STREAM_ACK,
                    JSONObject().put("ok", false).put("error", "Unauthorized session"),
                )
            }
            return
        }

        when (op) {
            P2pStreamCodec.OP_UPLOAD -> handleIncomingUpload(socket, input, output, session, header)
            P2pStreamCodec.OP_DOWNLOAD -> handleOutgoingDownload(socket, output, session, header)
            P2pStreamCodec.OP_CHAT_MEDIA_UPLOAD -> handleIncomingChatMediaUpload(socket, input, output, session, header)
            P2pStreamCodec.OP_CHAT_MEDIA_DOWNLOAD -> handleOutgoingChatMediaDownload(socket, output, session, header)
            else -> runCatching {
                P2pProtocol.writeControlFrame(
                    output,
                    P2pStreamCodec.TYPE_STREAM_ACK,
                    JSONObject().put("ok", false).put("error", "Unsupported stream op: $op"),
                )
            }
        }
    }

    private fun handleIncomingUpload(
        socket: Socket,
        input: DataInputStream,
        output: DataOutputStream,
        session: P2pPeerSession,
        header: JSONObject,
    ) {
        val transferId = header.optString("transferId", "")
            .trim()
            .takeIf { it.isNotBlank() && it.length <= 64 }
            ?: UUID.randomUUID().toString()
        val rawName = header.optString("fileName", "shared_file")
        val safeName = SecurityValidator.sanitizeFilename(rawName)
        val totalBytes = header.optLong("totalBytes", -1L)
        val requestedOffset = header.optLong("offsetBytes", 0L).coerceAtLeast(0L)
        val maxBytes = settingsProvider().maxUploadBytes

        if (totalBytes < 0L || totalBytes > maxBytes) {
            sendAckError(output, "File size exceeds limit (${maxBytes / (1024 * 1024)} MB)")
            return
        }

        val partialKey = "${session.peerId}:$transferId"
        val existingPartial = partialUploads[partialKey]
        val tempFile: File
        val resumeOffset: Long

        if (existingPartial != null &&
            existingPartial.file.exists() &&
            existingPartial.totalBytes == totalBytes &&
            requestedOffset > 0L
        ) {
            tempFile = existingPartial.file
            resumeOffset = minOf(requestedOffset, tempFile.length(), totalBytes)
        } else {
            existingPartial?.file?.let { runCatching { it.delete() } }
            tempFile = fileManager.createTempUploadFile()
            resumeOffset = 0L
        }

        val remainingNeeded = (totalBytes - resumeOffset).coerceAtLeast(0L)
        if (!fileManager.hasStorageHeadroom(remainingNeeded)) {
            if (existingPartial == null) runCatching { tempFile.delete() }
            sendAckError(output, "Insufficient storage space on Host device")
            return
        }

        partialUploads[partialKey] = PartialUploadEntry(
            key = partialKey,
            peerId = session.peerId,
            transferId = transferId,
            file = tempFile,
            safeName = safeName,
            totalBytes = totalBytes,
        )
        transferPeerMap[transferId] = session.sessionToken to session.peerId

        val hostTrackId = "host_rx_$transferId"
        val ctrl = tracker.createOrResetControl(hostTrackId, initialBytes = resumeOffset)
        ctrl.registerCloseable(socket)

        tracker.upsert(
            P2pTransferItem(
                id = hostTrackId,
                fileName = safeName,
                mimeType = SecurityValidator.inferSafeMimeType(safeName),
                direction = P2pTransferDirection.RECEIVE,
                status = P2pTransferStatus.TRANSFERRING,
                bytesTransferred = resumeOffset,
                totalBytes = totalBytes,
                peerIp = session.remoteIp,
                peerName = session.peerName,
                partialTempPath = tempFile.absolutePath,
            ),
        )

        try {
            P2pProtocol.writeControlFrame(
                output,
                P2pStreamCodec.TYPE_STREAM_ACK,
                JSONObject()
                    .put("ok", true)
                    .put("resumeOffset", resumeOffset),
            )

            var receivedTotal = resumeOffset
            RandomAccessFile(tempFile, "rw").use { raf ->
                ctrl.registerCloseable(raf)
                raf.setLength(resumeOffset)
                raf.seek(resumeOffset)

                val buf = ByteArray(P2pStreamCodec.BUFFER_SIZE_BYTES)
                while (receivedTotal < totalBytes) {
                    if (ctrl.cancelled.get()) {
                        throw IOException("Cancelled by Host")
                    }
                    val toRead = minOf(totalBytes - receivedTotal, buf.size.toLong()).toInt()
                    val read = input.read(buf, 0, toRead)
                    if (read < 0) {
                        throw EOFException("Upload paused or interrupted before completion")
                    }
                    if (read > 0) {
                        raf.write(buf, 0, read)
                        receivedTotal += read.toLong()
                        tracker.updateProgress(hostTrackId, receivedTotal, totalBytes)
                    }
                }
                raf.fd.sync()
                ctrl.unregisterCloseable(raf)
            }

            if (ctrl.cancelled.get()) {
                cleanupPartial(partialKey)
                tracker.updateStatus(hostTrackId, P2pTransferStatus.CANCELLED, errorMessage = "Cancelled", clearSpeed = true)
                return
            }

            val commitFrame = P2pProtocol.readControlFrame(input)
                ?: throw IOException("Missing SHA-256 verification trailer")
            val expectedSha = commitFrame.optString("sha256", "").trim().lowercase()
            if (expectedSha.length != 64) {
                throw IOException("Invalid SHA-256 digest trailer")
            }

            tracker.updateStatus(
                id = hostTrackId,
                status = P2pTransferStatus.VERIFYING_HASH,
                bytesTransferred = totalBytes,
                clearSpeed = true,
            )

            val actualSha = P2pStreamCodec.sha256Hex(tempFile)
            if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                cleanupPartial(partialKey)
                tracker.updateStatus(
                    id = hostTrackId,
                    status = P2pTransferStatus.FAILED,
                    integrityVerified = false,
                    errorMessage = "SHA-256 checksum mismatch",
                    clearSpeed = true,
                )
                runCatching {
                    P2pProtocol.writeControlFrame(
                        output,
                        P2pStreamCodec.TYPE_STREAM_FINAL,
                        JSONObject().put("ok", false).put("error", "SHA-256 checksum mismatch"),
                    )
                }
                return
            }

            partialUploads.remove(partialKey)
            val requireApproval = settingsProvider().requireUploadApproval
            val savedPath: String?
            val savedName: String
            if (requireApproval) {
                val pending = fileManager.stagePendingUpload(tempFile, safeName, session.remoteIp)
                savedPath = pending.tempFilePath
                savedName = pending.displayName
            } else {
                val saved = fileManager.commitUploadedFile(tempFile, safeName)
                savedPath = saved.localFilePath
                savedName = saved.displayName
            }

            tracker.updateStatus(
                id = hostTrackId,
                status = P2pTransferStatus.COMPLETED,
                bytesTransferred = totalBytes,
                sha256Hex = actualSha,
                integrityVerified = true,
                savedLocalPath = savedPath,
                clearSpeed = true,
            )

            P2pProtocol.writeControlFrame(
                output,
                P2pStreamCodec.TYPE_STREAM_FINAL,
                JSONObject()
                    .put("ok", true)
                    .put("sha256", actualSha)
                    .put("savedName", savedName)
                    .put("pendingApproval", requireApproval),
            )
        } catch (e: Exception) {
            if (ctrl.cancelled.get()) {
                cleanupPartial(partialKey)
                tracker.updateStatus(
                    id = hostTrackId,
                    status = P2pTransferStatus.CANCELLED,
                    errorMessage = "Cancelled",
                    clearSpeed = true,
                )
            } else {
                val bytesOnDisk = tempFile.takeIf { it.exists() }?.length() ?: resumeOffset
                tracker.updateStatus(
                    id = hostTrackId,
                    status = P2pTransferStatus.PAUSED,
                    bytesTransferred = bytesOnDisk,
                    errorMessage = e.message ?: "Paused (resumable)",
                    clearSpeed = true,
                )
            }
        } finally {
            ctrl.unregisterCloseable(socket)
            tracker.releaseControl(hostTrackId)
        }
    }

    private fun handleOutgoingDownload(
        socket: Socket,
        output: DataOutputStream,
        session: P2pPeerSession,
        header: JSONObject,
    ) {
        val transferId = header.optString("transferId", "").trim().ifBlank { UUID.randomUUID().toString() }
        val fileId = header.optString("fileId", "").trim()
        val requestedOffset = header.optLong("offsetBytes", 0L).coerceAtLeast(0L)

        val fileItem: SharedFileItem? = fileManager.getFileById(fileId)
        if (fileItem == null || fileItem.isArchived) {
            sendAckError(output, "Requested file is no longer shared")
            return
        }

        val inputStream = fileManager.openInputStream(fileItem)
        if (inputStream == null) {
            sendAckError(output, "Unable to read shared file stream")
            return
        }

        val totalBytes = fileManager.resolveActualSize(fileItem).coerceAtLeast(0L)
        val resumeOffset = requestedOffset.coerceIn(0L, totalBytes)
        val hostTrackId = "host_tx_$transferId"
        val ctrl = tracker.createOrResetControl(hostTrackId, initialBytes = resumeOffset)
        ctrl.registerCloseable(socket)
        ctrl.registerCloseable(inputStream)
        transferPeerMap[transferId] = session.sessionToken to session.peerId

        tracker.upsert(
            P2pTransferItem(
                id = hostTrackId,
                fileName = fileItem.displayName,
                mimeType = fileItem.mimeType,
                direction = P2pTransferDirection.SEND,
                status = P2pTransferStatus.TRANSFERRING,
                bytesTransferred = resumeOffset,
                totalBytes = totalBytes,
                peerIp = session.remoteIp,
                peerName = session.peerName,
                remoteFileId = fileItem.id,
            ),
        )

        try {
            P2pProtocol.writeControlFrame(
                output,
                P2pStreamCodec.TYPE_STREAM_ACK,
                JSONObject()
                    .put("ok", true)
                    .put("fileName", fileItem.displayName)
                    .put("mimeType", fileItem.mimeType)
                    .put("totalBytes", totalBytes)
                    .put("resumeOffset", resumeOffset),
            )

            val digest = MessageDigest.getInstance("SHA-256")
            inputStream.use { src ->
                P2pStreamCodec.skipAndDigest(src, resumeOffset, digest)

                var sentTotal = resumeOffset
                val buf = ByteArray(P2pStreamCodec.BUFFER_SIZE_BYTES)
                while (sentTotal < totalBytes) {
                    if (ctrl.cancelled.get()) {
                        throw IOException("Cancelled by Host")
                    }
                    val toRead = minOf(totalBytes - sentTotal, buf.size.toLong()).toInt()
                    val read = src.read(buf, 0, toRead)
                    if (read < 0) {
                        throw EOFException("Unexpected end of source file at $sentTotal/$totalBytes")
                    }
                    if (read > 0) {
                        digest.update(buf, 0, read)
                        output.write(buf, 0, read)
                        sentTotal += read.toLong()
                        tracker.updateProgress(hostTrackId, sentTotal, totalBytes)
                    }
                }
                output.flush()
            }

            val shaHex = P2pStreamCodec.bytesToHex(digest.digest())
            P2pProtocol.writeControlFrame(
                output,
                P2pStreamCodec.TYPE_STREAM_COMMIT,
                JSONObject().put("sha256", shaHex),
            )

            tracker.updateStatus(
                id = hostTrackId,
                status = P2pTransferStatus.COMPLETED,
                bytesTransferred = totalBytes,
                sha256Hex = shaHex,
                integrityVerified = true,
                clearSpeed = true,
            )
        } catch (e: Exception) {
            if (ctrl.cancelled.get()) {
                tracker.updateStatus(hostTrackId, P2pTransferStatus.CANCELLED, errorMessage = "Cancelled", clearSpeed = true)
            } else {
                tracker.updateStatus(
                    id = hostTrackId,
                    status = P2pTransferStatus.PAUSED,
                    errorMessage = e.message ?: "Interrupted",
                    clearSpeed = true,
                )
            }
        } finally {
            ctrl.unregisterCloseable(socket)
            tracker.releaseControl(hostTrackId)
        }
    }

    private fun handleIncomingChatMediaUpload(
        socket: Socket,
        input: DataInputStream,
        output: DataOutputStream,
        session: P2pPeerSession,
        header: JSONObject,
    ) {
        val storage = chatMediaStorage
        val bridge = chatMediaBridge
        if (storage == null || bridge == null) {
            sendAckError(output, "Chat media streaming is not enabled on Host")
            return
        }

        val transferId = header.optString("transferId", "")
            .trim()
            .takeIf { it.isNotBlank() && it.length <= 64 }
            ?: UUID.randomUUID().toString()
        val convId = header.optString("conversationId", "").trim()
        val clientMsgId = header.optString("clientMsgId", "").trim().take(80).ifBlank { UUID.randomUUID().toString() }
        val rawName = header.optString("fileName", "attachment")
        val safeName = SecurityValidator.sanitizeFilename(rawName)
        val totalBytes = header.optLong("totalBytes", -1L)
        val requestedOffset = header.optLong("offsetBytes", 0L).coerceAtLeast(0L)
        val maxBytes = settingsProvider().maxUploadBytes

        if (convId.isBlank() || !bridge.canPeerAccessConversation(convId, session.peerId)) {
            sendAckError(output, "Unauthorized chat conversation")
            return
        }
        if (bridge.isPeerMutedInConversation(convId, session.peerId)) {
            sendAckError(output, "You are muted in this group")
            return
        }
        if (totalBytes <= 0L || totalBytes > maxBytes) {
            sendAckError(output, "Attachment size invalid or exceeds limit (${maxBytes / (1024 * 1024)} MB)")
            return
        }

        val declaredMime = header.optString("mimeType", "").trim().take(96)
        val inferredMime = SecurityValidator.inferSafeMimeType(safeName)
        val effectiveMime = if (inferredMime != "application/octet-stream") inferredMime else declaredMime.ifBlank { inferredMime }
        val msgTypeRaw = header.optString("messageType", "").trim().uppercase()
        val messageType = ChatMessageType.entries.firstOrNull { it.name == msgTypeRaw }
            ?: when {
                effectiveMime.startsWith("image/gif") -> ChatMessageType.GIF
                effectiveMime.startsWith("image/") -> ChatMessageType.IMAGE
                effectiveMime.startsWith("video/") -> ChatMessageType.VIDEO
                effectiveMime.startsWith("audio/") -> ChatMessageType.AUDIO
                else -> ChatMessageType.FILE
            }
        val caption = header.optString("caption", "").replace("\u0000", "").trim().take(1500)
        val durationMs = header.optLong("durationMs", 0L).coerceAtLeast(0L)
        val isViewOnce = header.optBoolean("isViewOnce", false)
        val replyToMessageId = header.optString("replyToMessageId", "").trim().takeIf { it.isNotEmpty() }
        val topicName = header.optString("topicName", "").replace("\u0000", "").trim().take(24).takeIf { it.isNotEmpty() }
        val isSilent = header.optBoolean("isSilent", false)

        val partialKey = "${session.peerId}:chat:$transferId"
        val existingPartial = partialUploads[partialKey]
        val tempFile: File
        val resumeOffset: Long

        if (existingPartial != null &&
            existingPartial.file.exists() &&
            existingPartial.totalBytes == totalBytes &&
            requestedOffset > 0L
        ) {
            tempFile = existingPartial.file
            resumeOffset = minOf(requestedOffset, tempFile.length(), totalBytes)
        } else {
            existingPartial?.file?.let { runCatching { it.delete() } }
            tempFile = storage.createTempFile()
            resumeOffset = 0L
        }

        val remainingNeeded = (totalBytes - resumeOffset).coerceAtLeast(0L)
        if (!storage.hasStorageHeadroom(remainingNeeded)) {
            if (existingPartial == null) runCatching { tempFile.delete() }
            sendAckError(output, "Insufficient storage space on Host device")
            return
        }

        partialUploads[partialKey] = PartialUploadEntry(
            key = partialKey,
            peerId = session.peerId,
            transferId = transferId,
            file = tempFile,
            safeName = safeName,
            totalBytes = totalBytes,
        )
        transferPeerMap[transferId] = session.sessionToken to session.peerId

        val hostTrackId = "host_chat_rx_$transferId"
        val ctrl = tracker.createOrResetControl(hostTrackId, initialBytes = resumeOffset)
        ctrl.registerCloseable(socket)

        tracker.upsert(
            P2pTransferItem(
                id = hostTrackId,
                fileName = safeName,
                mimeType = effectiveMime,
                direction = P2pTransferDirection.RECEIVE,
                status = P2pTransferStatus.TRANSFERRING,
                bytesTransferred = resumeOffset,
                totalBytes = totalBytes,
                peerIp = session.remoteIp,
                peerName = session.peerName,
                partialTempPath = tempFile.absolutePath,
                chatConversationId = convId,
                chatClientMsgId = clientMsgId,
            ),
        )

        try {
            P2pProtocol.writeControlFrame(
                output,
                P2pStreamCodec.TYPE_STREAM_ACK,
                JSONObject()
                    .put("ok", true)
                    .put("resumeOffset", resumeOffset),
            )

            var receivedTotal = resumeOffset
            RandomAccessFile(tempFile, "rw").use { raf ->
                ctrl.registerCloseable(raf)
                raf.setLength(resumeOffset)
                raf.seek(resumeOffset)

                val buf = ByteArray(P2pStreamCodec.BUFFER_SIZE_BYTES)
                while (receivedTotal < totalBytes) {
                    if (ctrl.cancelled.get()) {
                        throw IOException("Cancelled by Host")
                    }
                    val toRead = minOf(totalBytes - receivedTotal, buf.size.toLong()).toInt()
                    val read = input.read(buf, 0, toRead)
                    if (read < 0) {
                        throw EOFException("Chat attachment upload interrupted at $receivedTotal/$totalBytes")
                    }
                    if (read > 0) {
                        raf.write(buf, 0, read)
                        receivedTotal += read.toLong()
                        tracker.updateProgress(hostTrackId, receivedTotal, totalBytes)
                    }
                }
                raf.fd.sync()
                ctrl.unregisterCloseable(raf)
            }

            if (ctrl.cancelled.get()) {
                cleanupPartial(partialKey)
                tracker.updateStatus(hostTrackId, P2pTransferStatus.CANCELLED, errorMessage = "Cancelled", clearSpeed = true)
                return
            }

            val commitFrame = P2pProtocol.readControlFrame(input)
                ?: throw IOException("Missing SHA-256 verification trailer")
            val expectedSha = commitFrame.optString("sha256", "").trim().lowercase()
            if (expectedSha.length != 64) {
                throw IOException("Invalid SHA-256 digest trailer")
            }

            tracker.updateStatus(
                id = hostTrackId,
                status = P2pTransferStatus.VERIFYING_HASH,
                bytesTransferred = totalBytes,
                clearSpeed = true,
            )

            val actualSha = P2pStreamCodec.sha256Hex(tempFile)
            if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                cleanupPartial(partialKey)
                tracker.updateStatus(
                    id = hostTrackId,
                    status = P2pTransferStatus.FAILED,
                    integrityVerified = false,
                    errorMessage = "SHA-256 checksum mismatch",
                    clearSpeed = true,
                )
                runCatching {
                    P2pProtocol.writeControlFrame(
                        output,
                        P2pStreamCodec.TYPE_STREAM_FINAL,
                        JSONObject().put("ok", false).put("error", "SHA-256 checksum mismatch"),
                    )
                }
                return
            }

            partialUploads.remove(partialKey)
            val savedFile = storage.commitTempFile(tempFile, safeName)
            val createdMsg = bridge.onChatMediaUploaded(
                conversationId = convId,
                clientMsgId = clientMsgId,
                senderPeerId = session.peerId,
                senderName = session.peerName,
                messageType = messageType,
                fileName = savedFile.name,
                mimeType = effectiveMime,
                sizeBytes = savedFile.length(),
                localFilePath = savedFile.absolutePath,
                caption = caption,
                durationMs = durationMs,
                isViewOnce = isViewOnce,
                replyToMessageId = replyToMessageId,
                topicName = topicName,
                isSilent = isSilent,
            )

            if (createdMsg == null) {
                storage.deleteOwnedFiles(listOf(savedFile.absolutePath))
                tracker.updateStatus(
                    id = hostTrackId,
                    status = P2pTransferStatus.FAILED,
                    errorMessage = "Unable to commit chat message",
                    clearSpeed = true,
                )
                runCatching {
                    P2pProtocol.writeControlFrame(
                        output,
                        P2pStreamCodec.TYPE_STREAM_FINAL,
                        JSONObject().put("ok", false).put("error", "Unable to commit chat message"),
                    )
                }
                return
            }

            val attId = createdMsg.primaryAttachment?.id.orEmpty()
            tracker.updateStatus(
                id = hostTrackId,
                status = P2pTransferStatus.COMPLETED,
                bytesTransferred = totalBytes,
                sha256Hex = actualSha,
                integrityVerified = true,
                savedLocalPath = savedFile.absolutePath,
                clearSpeed = true,
            )

            P2pProtocol.writeControlFrame(
                output,
                P2pStreamCodec.TYPE_STREAM_FINAL,
                JSONObject()
                    .put("ok", true)
                    .put("sha256", actualSha)
                    .put("messageId", createdMsg.id)
                    .put("attachmentId", attId)
                    .put("createdAtMs", createdMsg.createdAtMs)
                    .put("expiresAtMs", createdMsg.expiresAtMs ?: 0L),
            )
        } catch (e: Exception) {
            if (ctrl.cancelled.get()) {
                cleanupPartial(partialKey)
                tracker.updateStatus(
                    id = hostTrackId,
                    status = P2pTransferStatus.CANCELLED,
                    errorMessage = "Cancelled",
                    clearSpeed = true,
                )
            } else {
                val bytesOnDisk = tempFile.takeIf { it.exists() }?.length() ?: resumeOffset
                tracker.updateStatus(
                    id = hostTrackId,
                    status = P2pTransferStatus.PAUSED,
                    bytesTransferred = bytesOnDisk,
                    errorMessage = e.message ?: "Paused (resumable)",
                    clearSpeed = true,
                )
            }
        } finally {
            ctrl.unregisterCloseable(socket)
            tracker.releaseControl(hostTrackId)
        }
    }

    private fun handleOutgoingChatMediaDownload(
        socket: Socket,
        output: DataOutputStream,
        session: P2pPeerSession,
        header: JSONObject,
    ) {
        val storage = chatMediaStorage
        val bridge = chatMediaBridge
        if (storage == null || bridge == null) {
            sendAckError(output, "Chat media streaming is not enabled on Host")
            return
        }

        val transferId = header.optString("transferId", "").trim().ifBlank { UUID.randomUUID().toString() }
        val attachmentId = header.optString("attachmentId", "").trim()
        val requestedOffset = header.optLong("offsetBytes", 0L).coerceAtLeast(0L)

        if (attachmentId.isBlank()) {
            sendAckError(output, "Missing attachment ID")
            return
        }
        val att = bridge.getAuthorizedAttachment(attachmentId, session.peerId)
        if (att == null) {
            sendAckError(output, "Attachment not found or unauthorized")
            return
        }
        if (att.isViewOnce && att.viewedByPeer) {
            sendAckError(output, "View-once media already viewed")
            return
        }
        if (!storage.isOwnedMediaFile(att.localFilePath)) {
            sendAckError(output, "Attachment file is no longer available")
            return
        }
        val sourceFile = File(att.localFilePath)
        val inputStream = runCatching { FileInputStream(sourceFile) }.getOrNull()
        if (inputStream == null) {
            sendAckError(output, "Unable to read attachment file")
            return
        }

        val totalBytes = sourceFile.length().coerceAtLeast(0L)
        val resumeOffset = requestedOffset.coerceIn(0L, totalBytes)
        val hostTrackId = "host_chat_tx_$transferId"
        val ctrl = tracker.createOrResetControl(hostTrackId, initialBytes = resumeOffset)
        ctrl.registerCloseable(socket)
        ctrl.registerCloseable(inputStream)
        transferPeerMap[transferId] = session.sessionToken to session.peerId

        tracker.upsert(
            P2pTransferItem(
                id = hostTrackId,
                fileName = att.fileName,
                mimeType = att.mimeType,
                direction = P2pTransferDirection.SEND,
                status = P2pTransferStatus.TRANSFERRING,
                bytesTransferred = resumeOffset,
                totalBytes = totalBytes,
                peerIp = session.remoteIp,
                peerName = session.peerName,
                chatConversationId = att.conversationId,
                chatAttachmentId = att.id,
            ),
        )

        try {
            P2pProtocol.writeControlFrame(
                output,
                P2pStreamCodec.TYPE_STREAM_ACK,
                JSONObject()
                    .put("ok", true)
                    .put("fileName", att.fileName)
                    .put("mimeType", att.mimeType)
                    .put("totalBytes", totalBytes)
                    .put("resumeOffset", resumeOffset),
            )

            val digest = MessageDigest.getInstance("SHA-256")
            inputStream.use { src ->
                P2pStreamCodec.skipAndDigest(src, resumeOffset, digest)

                var sentTotal = resumeOffset
                val buf = ByteArray(P2pStreamCodec.BUFFER_SIZE_BYTES)
                while (sentTotal < totalBytes) {
                    if (ctrl.cancelled.get()) {
                        throw IOException("Cancelled by Host")
                    }
                    val toRead = minOf(totalBytes - sentTotal, buf.size.toLong()).toInt()
                    val read = src.read(buf, 0, toRead)
                    if (read < 0) {
                        throw EOFException("Unexpected end of attachment at $sentTotal/$totalBytes")
                    }
                    if (read > 0) {
                        digest.update(buf, 0, read)
                        output.write(buf, 0, read)
                        sentTotal += read.toLong()
                        tracker.updateProgress(hostTrackId, sentTotal, totalBytes)
                    }
                }
                output.flush()
            }

            val shaHex = P2pStreamCodec.bytesToHex(digest.digest())
            P2pProtocol.writeControlFrame(
                output,
                P2pStreamCodec.TYPE_STREAM_COMMIT,
                JSONObject().put("sha256", shaHex),
            )

            tracker.updateStatus(
                id = hostTrackId,
                status = P2pTransferStatus.COMPLETED,
                bytesTransferred = totalBytes,
                sha256Hex = shaHex,
                integrityVerified = true,
                clearSpeed = true,
            )
        } catch (e: Exception) {
            if (ctrl.cancelled.get()) {
                tracker.updateStatus(hostTrackId, P2pTransferStatus.CANCELLED, errorMessage = "Cancelled", clearSpeed = true)
            } else {
                tracker.updateStatus(
                    id = hostTrackId,
                    status = P2pTransferStatus.PAUSED,
                    errorMessage = e.message ?: "Interrupted",
                    clearSpeed = true,
                )
            }
        } finally {
            ctrl.unregisterCloseable(socket)
            tracker.releaseControl(hostTrackId)
        }
    }

    fun cancelTransfer(trackId: String): Boolean {
        val rawTransferId = when {
            trackId.startsWith("host_chat_rx_") -> trackId.removePrefix("host_chat_rx_")
            trackId.startsWith("host_chat_tx_") -> trackId.removePrefix("host_chat_tx_")
            trackId.startsWith("host_rx_") -> trackId.removePrefix("host_rx_")
            trackId.startsWith("host_tx_") -> trackId.removePrefix("host_tx_")
            else -> trackId
        }
        val ctrl = tracker.getControl(trackId)
        ctrl?.cancelled?.set(true)
        ctrl?.closeAllActive()

        transferPeerMap[rawTransferId]?.let { (sessTok, peerId) ->
            cleanupPartial("$peerId:$rawTransferId")
            cleanupPartial("$peerId:chat:$rawTransferId")
            sendCancelToPeer(sessTok, rawTransferId)
        }

        val updated = tracker.updateStatus(
            id = trackId,
            status = P2pTransferStatus.CANCELLED,
            errorMessage = "Cancelled",
            clearSpeed = true,
        )
        return updated != null
    }

    private fun cancelUploadForPeer(peerId: String, transferId: String) {
        for (prefix in listOf("host_rx_", "host_chat_rx_")) {
            val hostTrackId = "$prefix$transferId"
            tracker.getControl(hostTrackId)?.let {
                it.cancelled.set(true)
                it.closeAllActive()
            }
            tracker.updateStatus(
                id = hostTrackId,
                status = P2pTransferStatus.CANCELLED,
                errorMessage = "Cancelled by Guest",
                clearSpeed = true,
            )
        }
        cleanupPartial("$peerId:$transferId")
        cleanupPartial("$peerId:chat:$transferId")
    }

    fun cleanupStalePartials(nowMs: Long = System.currentTimeMillis()) {
        val iter = partialUploads.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next().value
            if (nowMs - entry.createdAtMs > PARTIAL_TTL_MS) {
                iter.remove()
                runCatching { entry.file.delete() }
            }
        }
    }

    fun shutdown() {
        tracker.cancelAllActive()
        partialUploads.values.forEach { entry ->
            runCatching { entry.file.delete() }
        }
        partialUploads.clear()
        transferPeerMap.clear()
    }

    private fun cleanupPartial(key: String) {
        partialUploads.remove(key)?.let { entry ->
            runCatching { entry.file.delete() }
        }
    }

    private fun sendAckError(output: DataOutputStream, message: String) {
        runCatching {
            P2pProtocol.writeControlFrame(
                output,
                P2pStreamCodec.TYPE_STREAM_ACK,
                JSONObject().put("ok", false).put("error", message),
            )
        }
    }
}
