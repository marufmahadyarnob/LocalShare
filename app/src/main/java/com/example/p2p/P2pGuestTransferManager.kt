package com.example.p2p

import android.content.Context
import android.net.Uri
import com.example.chat.storage.ChatMediaStorage
import com.example.security.SecurityValidator
import com.example.storage.FileManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class P2pGuestTransferManager(
    private val context: Context,
    private val guestClient: P2pGuestClient,
    private val fileManager: FileManager,
    private val tracker: P2pTransferTracker,
) {
    interface ChatMediaTransferCallbacks {
        fun onChatMediaUploadSucceeded(
            clientMsgId: String,
            conversationId: String,
            messageId: String,
            attachmentId: String,
            createdAtMs: Long,
            expiresAtMs: Long?,
            sha256: String,
        )

        fun onChatMediaDownloadSucceeded(
            attachmentId: String,
            localFilePath: String,
            sha256: String,
        )

        fun onChatMediaTransferFailed(
            item: P2pTransferItem,
            cancelled: Boolean,
            errorMessage: String?,
        )
    }

    companion object {
        const val MAX_CONCURRENT_TRANSFERS = 2
    }

    private val _remoteHostFiles = MutableStateFlow<List<P2pRemoteFileItem>>(emptyList())
    val remoteHostFiles: StateFlow<List<P2pRemoteFileItem>> = _remoteHostFiles.asStateFlow()

    @Volatile
    private var chatMediaStorage: ChatMediaStorage? = null

    @Volatile
    private var chatMediaCallbacks: ChatMediaTransferCallbacks? = null

    @Volatile
    private var workerPool: ExecutorService? = null

    fun configureChatMedia(
        storage: ChatMediaStorage,
        callbacks: ChatMediaTransferCallbacks?,
    ) {
        chatMediaStorage = storage
        chatMediaCallbacks = callbacks
    }

    @Synchronized
    private fun getOrCreateExecutor(): ExecutorService {
        val current = workerPool
        if (current != null && !current.isShutdown && !current.isTerminated) {
            return current
        }
        return Executors.newFixedThreadPool(MAX_CONCURRENT_TRANSFERS) { runnable ->
            Thread(runnable, "LocalShare-P2pGuestTx").apply { isDaemon = true }
        }.also { workerPool = it }
    }

    fun requestHostFileList(): Boolean {
        return guestClient.sendControlFrame(P2pProtocol.TYPE_FILE_LIST_REQ, JSONObject())
    }

    fun handleControlFrame(type: String, payload: JSONObject) {
        when (type) {
            P2pProtocol.TYPE_FILE_LIST_RESP -> {
                _remoteHostFiles.value = P2pStreamCodec.decodeFileListResponse(payload)
            }
            P2pProtocol.TYPE_FILE_OFFER -> {
                val offered = P2pStreamCodec.decodeFileOffer(payload)
                if (offered.isNotEmpty()) {
                    val merged = LinkedHashMap<String, P2pRemoteFileItem>()
                    offered.forEach { merged[it.fileId] = it }
                    _remoteHostFiles.value.forEach { merged.putIfAbsent(it.fileId, it) }
                    _remoteHostFiles.value = merged.values.toList()
                }
            }
            P2pProtocol.TYPE_TRANSFER_CANCEL -> {
                val transferId = payload.optString("transferId", "").trim()
                if (transferId.isNotBlank()) {
                    tracker.getControl(transferId)?.let {
                        it.cancelled.set(true)
                        it.closeAllActive()
                    }
                    tracker.updateStatus(
                        id = transferId,
                        status = P2pTransferStatus.CANCELLED,
                        errorMessage = "Cancelled by Host",
                        clearSpeed = true,
                    )
                }
            }
        }
    }

    fun enqueueSendUris(uris: List<Uri>): List<P2pTransferItem> {
        val sources = uris.mapNotNull { P2pStreamCodec.resolveSourceFromUri(context, it) }
        return enqueueSendSources(sources)
    }

    fun enqueueSendSources(sources: List<P2pTransferSource>): List<P2pTransferItem> {
        if (sources.isEmpty()) return emptyList()
        val conn = guestClient.connectionInfo.value
        val peerIp = conn.hostIp ?: "unknown"
        val peerName = conn.hostName ?: "Host"
        val created = ArrayList<P2pTransferItem>(sources.size)

        for (src in sources) {
            val id = UUID.randomUUID().toString()
            val item = P2pTransferItem(
                id = id,
                fileName = SecurityValidator.sanitizeFilename(src.displayName),
                mimeType = src.mimeType,
                direction = P2pTransferDirection.SEND,
                status = P2pTransferStatus.QUEUED,
                bytesTransferred = 0L,
                totalBytes = src.sizeBytes.coerceAtLeast(0L),
                peerIp = peerIp,
                peerName = peerName,
                sourceUri = src.uri,
                sourceLocalFile = src.localFile,
            )
            tracker.upsert(item)
            created.add(item)
            submitTransferJob(id)
        }
        return created
    }

    fun enqueueDownloads(files: List<P2pRemoteFileItem>): List<P2pTransferItem> {
        if (files.isEmpty()) return emptyList()
        val conn = guestClient.connectionInfo.value
        val peerIp = conn.hostIp ?: "unknown"
        val peerName = conn.hostName ?: "Host"
        val created = ArrayList<P2pTransferItem>(files.size)

        for (remote in files) {
            val id = UUID.randomUUID().toString()
            val safeName = SecurityValidator.sanitizeFilename(remote.displayName)
            val item = P2pTransferItem(
                id = id,
                fileName = safeName,
                mimeType = remote.mimeType,
                direction = P2pTransferDirection.RECEIVE,
                status = P2pTransferStatus.QUEUED,
                bytesTransferred = 0L,
                totalBytes = remote.sizeBytes.coerceAtLeast(0L),
                peerIp = conn.hostIp ?: "unknown",
                peerName = conn.hostName ?: "Host",
                remoteFileId = remote.fileId,
            )
            tracker.upsert(item)
            created.add(item)
            submitTransferJob(id)
        }
        return created
    }

    fun enqueueChatMediaUpload(
        conversationId: String,
        clientMsgId: String,
        localAttachmentId: String,
        messageTypeName: String,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        sourceLocalFile: File,
        caption: String = "",
        durationMs: Long = 0L,
        isViewOnce: Boolean = false,
        replyToMessageId: String? = null,
        topicName: String? = null,
        isSilent: Boolean = false,
    ): P2pTransferItem {
        val active = tracker.transfers.value.firstOrNull {
            it.chatClientMsgId == clientMsgId &&
                it.direction == P2pTransferDirection.SEND &&
                (it.status == P2pTransferStatus.QUEUED || it.status == P2pTransferStatus.TRANSFERRING || it.status == P2pTransferStatus.VERIFYING_HASH)
        }
        if (active != null) return active

        val conn = guestClient.connectionInfo.value
        val id = "chat_up_${UUID.randomUUID()}"
        val item = P2pTransferItem(
            id = id,
            fileName = SecurityValidator.sanitizeFilename(fileName),
            mimeType = mimeType,
            direction = P2pTransferDirection.SEND,
            status = P2pTransferStatus.QUEUED,
            bytesTransferred = 0L,
            totalBytes = sizeBytes.coerceAtLeast(sourceLocalFile.length()),
            peerIp = conn.hostIp ?: "unknown",
            peerName = conn.hostName ?: "Host",
            sourceLocalFile = sourceLocalFile,
            chatConversationId = conversationId,
            chatClientMsgId = clientMsgId,
            chatAttachmentId = localAttachmentId,
            chatMessageTypeName = messageTypeName,
            chatCaption = caption,
            chatDurationMs = durationMs,
            chatIsViewOnce = isViewOnce,
            chatReplyToMessageId = replyToMessageId,
            chatTopicName = topicName,
            chatIsSilent = isSilent,
        )
        tracker.upsert(item)
        submitTransferJob(id)
        return item
    }

    fun enqueueChatMediaDownload(
        conversationId: String,
        attachmentId: String,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
    ): P2pTransferItem {
        val existing = tracker.transfers.value.firstOrNull {
            it.chatAttachmentId == attachmentId &&
                it.direction == P2pTransferDirection.RECEIVE &&
                (it.status == P2pTransferStatus.QUEUED || it.status == P2pTransferStatus.TRANSFERRING || it.status == P2pTransferStatus.VERIFYING_HASH)
        }
        if (existing != null) return existing

        val conn = guestClient.connectionInfo.value
        val id = "chat_dl_${UUID.randomUUID()}"
        val item = P2pTransferItem(
            id = id,
            fileName = SecurityValidator.sanitizeFilename(fileName),
            mimeType = mimeType,
            direction = P2pTransferDirection.RECEIVE,
            status = P2pTransferStatus.QUEUED,
            bytesTransferred = 0L,
            totalBytes = sizeBytes.coerceAtLeast(0L),
            peerIp = conn.hostIp ?: "unknown",
            peerName = conn.hostName ?: "Host",
            chatConversationId = conversationId,
            chatAttachmentId = attachmentId,
        )
        tracker.upsert(item)
        submitTransferJob(id)
        return item
    }

    fun pauseTransfer(id: String): Boolean = tracker.requestPause(id)

    fun resumeTransfer(id: String): Boolean {
        if (!tracker.requestResume(id)) return false
        submitTransferJob(id)
        return true
    }

    fun retryTransfer(id: String): Boolean {
        if (!tracker.requestRetry(id)) return false
        submitTransferJob(id)
        return true
    }

    fun cancelTransfer(id: String): Boolean {
        val cancelled = tracker.requestCancel(id) ?: return false
        if (cancelled.direction == P2pTransferDirection.SEND) {
            guestClient.sendControlFrame(
                P2pProtocol.TYPE_TRANSFER_CANCEL,
                JSONObject().put("transferId", id),
            )
        } else {
            cancelled.partialTempPath?.let { path ->
                runCatching { File(path).delete() }
            }
        }
        return true
    }

    @Synchronized
    fun shutdown() {
        val cancelledIds = tracker.cancelAllActive()
        cancelledIds.forEach { id ->
            tracker.get(id)?.partialTempPath?.let { path ->
                runCatching { File(path).delete() }
            }
        }
        _remoteHostFiles.value = emptyList()
        workerPool?.shutdownNow()
        workerPool = null
    }

    private fun submitTransferJob(id: String) {
        getOrCreateExecutor().execute {
            synchronized(tracker.executionLockFor(id)) {
                val ctrl = tracker.tryStartQueuedJob(id) ?: return@execute
                val item = tracker.get(id) ?: run {
                    tracker.releaseControl(id, ctrl)
                    return@execute
                }
                when (item.direction) {
                    P2pTransferDirection.SEND -> executeSendJob(id, ctrl)
                    P2pTransferDirection.RECEIVE -> executeReceiveJob(id, ctrl)
                }
            }
        }
    }

    private fun executeSendJob(id: String, ctrl: P2pTransferTracker.TransferJobControl) {
        val initial = tracker.get(id) ?: run {
            tracker.releaseControl(id, ctrl)
            return
        }
        val conn = guestClient.connectionInfo.value
        val sessionToken = conn.sessionToken
        if (conn.status != P2pGuestConnectionStatus.CONNECTED || sessionToken.isNullOrBlank()) {
            tracker.updateStatusForControl(
                id = id,
                expected = ctrl,
                status = P2pTransferStatus.FAILED,
                errorMessage = "Not connected to Host",
                clearSpeed = true,
            )
            tracker.releaseControl(id, ctrl)
            return
        }

        val maxUpload = conn.maxUploadBytes
        if (maxUpload > 0L && initial.totalBytes > maxUpload) {
            tracker.updateStatusForControl(
                id = id,
                expected = ctrl,
                status = P2pTransferStatus.FAILED,
                errorMessage = "File exceeds Host upload limit (${maxUpload / (1024 * 1024)} MB)",
                clearSpeed = true,
            )
            tracker.releaseControl(id, ctrl)
            return
        }

        val source = P2pTransferSource(
            displayName = initial.fileName,
            sizeBytes = initial.totalBytes,
            mimeType = initial.mimeType,
            uri = initial.sourceUri,
            localFile = initial.sourceLocalFile,
        )
        val sourceStream = P2pStreamCodec.openSourceStream(context, source)
        if (sourceStream == null) {
            tracker.updateStatusForControl(
                id = id,
                expected = ctrl,
                status = P2pTransferStatus.FAILED,
                errorMessage = "Source file is no longer readable",
                clearSpeed = true,
            )
            tracker.releaseControl(id, ctrl)
            return
        }

        val isChatMedia = initial.chatConversationId != null && !initial.chatClientMsgId.isNullOrBlank()
        val requestedOffset = initial.bytesTransferred.takeIf {
            it > 0L && it < initial.totalBytes
        } ?: 0L

        ctrl.lastSpeedSampleBytes = requestedOffset
        ctrl.registerCloseable(sourceStream)

        try {
            val (socket, input, output) = guestClient.openBinaryStreamSocket()
            ctrl.registerCloseable(socket)

            val header = if (isChatMedia) {
                JSONObject()
                    .put("op", P2pStreamCodec.OP_CHAT_MEDIA_UPLOAD)
                    .put("sessionToken", sessionToken)
                    .put("transferId", id)
                    .put("conversationId", initial.chatConversationId)
                    .put("clientMsgId", initial.chatClientMsgId)
                    .put("messageType", initial.chatMessageTypeName ?: "FILE")
                    .put("fileName", initial.fileName)
                    .put("mimeType", initial.mimeType)
                    .put("totalBytes", initial.totalBytes)
                    .put("offsetBytes", requestedOffset)
                    .put("caption", initial.chatCaption.orEmpty())
                    .put("durationMs", initial.chatDurationMs)
                    .put("isViewOnce", initial.chatIsViewOnce)
                    .put("replyToMessageId", initial.chatReplyToMessageId.orEmpty())
                    .put("topicName", initial.chatTopicName.orEmpty())
                    .put("isSilent", initial.chatIsSilent)
            } else {
                JSONObject()
                    .put("op", P2pStreamCodec.OP_UPLOAD)
                    .put("sessionToken", sessionToken)
                    .put("transferId", id)
                    .put("fileName", initial.fileName)
                    .put("totalBytes", initial.totalBytes)
                    .put("offsetBytes", requestedOffset)
            }

            P2pProtocol.writeControlFrame(output, P2pStreamCodec.TYPE_STREAM_HEADER, header)

            val ack = P2pProtocol.readControlFrame(input)
                ?: throw IOException("Host closed stream before acknowledging upload")
            if (!ack.optBoolean("ok", false)) {
                throw IOException(ack.optString("error", "Upload rejected by Host"))
            }

            val acceptedOffset = ack.optLong("resumeOffset", 0L).coerceIn(0L, initial.totalBytes)
            ctrl.lastSpeedSampleBytes = acceptedOffset
            tracker.updateProgress(id, acceptedOffset, initial.totalBytes)

            val digest = MessageDigest.getInstance("SHA-256")
            sourceStream.use { src ->
                P2pStreamCodec.skipAndDigest(src, acceptedOffset, digest)

                var sentTotal = acceptedOffset
                val buf = ByteArray(P2pStreamCodec.BUFFER_SIZE_BYTES)
                while (sentTotal < initial.totalBytes) {
                    if (ctrl.cancelled.get() || ctrl.paused.get()) break
                    val toRead = minOf(initial.totalBytes - sentTotal, buf.size.toLong()).toInt()
                    val read = src.read(buf, 0, toRead)
                    if (read < 0) {
                        throw EOFException("Source stream ended early at $sentTotal/${initial.totalBytes}")
                    }
                    if (read > 0) {
                        digest.update(buf, 0, read)
                        output.write(buf, 0, read)
                        sentTotal += read.toLong()
                        tracker.updateProgress(id, sentTotal, initial.totalBytes)
                    }
                }
                if (ctrl.paused.get()) {
                    runCatching { output.flush() }
                    tracker.updateStatusForControl(
                        id = id,
                        expected = ctrl,
                        status = P2pTransferStatus.PAUSED,
                        bytesTransferred = sentTotal,
                        errorMessage = "Paused",
                        clearSpeed = true,
                    )
                    return
                }
                if (ctrl.cancelled.get()) {
                    tracker.updateStatusForControl(
                        id = id,
                        expected = ctrl,
                        status = P2pTransferStatus.CANCELLED,
                        errorMessage = "Cancelled",
                        clearSpeed = true,
                    )
                    if (isChatMedia) {
                        chatMediaCallbacks?.onChatMediaTransferFailed(initial, cancelled = true, errorMessage = "Cancelled")
                    }
                    return
                }
                output.flush()
            }

            val shaHex = P2pStreamCodec.bytesToHex(digest.digest())
            tracker.updateStatusForControl(
                id = id,
                expected = ctrl,
                status = P2pTransferStatus.VERIFYING_HASH,
                bytesTransferred = initial.totalBytes,
                sha256Hex = shaHex,
                clearSpeed = true,
            )

            P2pProtocol.writeControlFrame(
                output,
                P2pStreamCodec.TYPE_STREAM_COMMIT,
                JSONObject().put("sha256", shaHex),
            )

            val finalResp = P2pProtocol.readControlFrame(input)
                ?: throw IOException("Host closed connection during final verification")
            if (!finalResp.optBoolean("ok", false)) {
                throw IOException(finalResp.optString("error", "Host integrity verification failed"))
            }

            tracker.updateStatusForControl(
                id = id,
                expected = ctrl,
                status = P2pTransferStatus.COMPLETED,
                bytesTransferred = initial.totalBytes,
                sha256Hex = shaHex,
                integrityVerified = true,
                clearSpeed = true,
            )
            if (isChatMedia) {
                val msgId = finalResp.optString("messageId", "").trim()
                val attId = finalResp.optString("attachmentId", "").trim()
                val createdAtMs = finalResp.optLong("createdAtMs", System.currentTimeMillis())
                val expiresAtMs = finalResp.optLong("expiresAtMs", 0L).takeIf { it > 0L }
                chatMediaCallbacks?.onChatMediaUploadSucceeded(
                    clientMsgId = initial.chatClientMsgId.orEmpty(),
                    conversationId = initial.chatConversationId.orEmpty(),
                    messageId = msgId,
                    attachmentId = attId,
                    createdAtMs = createdAtMs,
                    expiresAtMs = expiresAtMs,
                    sha256 = shaHex,
                )
            }
        } catch (e: Exception) {
            when {
                ctrl.cancelled.get() -> {
                    tracker.updateStatusForControl(
                        id = id,
                        expected = ctrl,
                        status = P2pTransferStatus.CANCELLED,
                        errorMessage = "Cancelled",
                        clearSpeed = true,
                    )
                    if (isChatMedia) {
                        chatMediaCallbacks?.onChatMediaTransferFailed(initial, cancelled = true, errorMessage = "Cancelled")
                    }
                }
                ctrl.paused.get() -> tracker.updateStatusForControl(
                    id = id,
                    expected = ctrl,
                    status = P2pTransferStatus.PAUSED,
                    errorMessage = "Paused",
                    clearSpeed = true,
                )
                else -> {
                    tracker.updateStatusForControl(
                        id = id,
                        expected = ctrl,
                        status = P2pTransferStatus.FAILED,
                        errorMessage = e.message ?: "Upload failed",
                        clearSpeed = true,
                    )
                    if (isChatMedia) {
                        chatMediaCallbacks?.onChatMediaTransferFailed(initial, cancelled = false, errorMessage = e.message)
                    }
                }
            }
        } finally {
            runCatching { sourceStream.close() }
            tracker.releaseControl(id, ctrl)
        }
    }

    private fun executeReceiveJob(id: String, ctrl: P2pTransferTracker.TransferJobControl) {
        val initial = tracker.get(id) ?: run {
            tracker.releaseControl(id, ctrl)
            return
        }
        val conn = guestClient.connectionInfo.value
        val sessionToken = conn.sessionToken
        val remoteFileId = initial.remoteFileId
        val chatAttachmentId = initial.chatAttachmentId
        val isChatMedia = !chatAttachmentId.isNullOrBlank() && remoteFileId.isNullOrBlank()
        if (conn.status != P2pGuestConnectionStatus.CONNECTED ||
            sessionToken.isNullOrBlank() ||
            (!isChatMedia && remoteFileId.isNullOrBlank())
        ) {
            tracker.updateStatusForControl(
                id = id,
                expected = ctrl,
                status = P2pTransferStatus.FAILED,
                errorMessage = "Not connected to Host",
                clearSpeed = true,
            )
            if (isChatMedia) {
                chatMediaCallbacks?.onChatMediaTransferFailed(initial, cancelled = false, errorMessage = "Not connected to Host")
            }
            tracker.releaseControl(id, ctrl)
            return
        }

        val partialFile = initial.partialTempPath
            ?.let { File(it) }
            ?: if (isChatMedia) {
                chatMediaStorage?.createTempFile() ?: fileManager.createTempUploadFile()
            } else {
                fileManager.createTempUploadFile()
            }

        val existingBytes = if (partialFile.exists()) {
            partialFile.length().coerceIn(0L, initial.totalBytes.coerceAtLeast(0L))
        } else {
            0L
        }

        ctrl.lastSpeedSampleBytes = existingBytes
        tracker.updateStatusForControl(
            id = id,
            expected = ctrl,
            status = P2pTransferStatus.TRANSFERRING,
            partialTempPath = partialFile.absolutePath,
            clearSpeed = false,
        )

        var currentBytes = existingBytes
        try {
            val (socket, input, output) = guestClient.openBinaryStreamSocket()
            ctrl.registerCloseable(socket)

            val header = if (isChatMedia) {
                JSONObject()
                    .put("op", P2pStreamCodec.OP_CHAT_MEDIA_DOWNLOAD)
                    .put("sessionToken", sessionToken)
                    .put("transferId", id)
                    .put("attachmentId", chatAttachmentId)
                    .put("offsetBytes", existingBytes)
            } else {
                JSONObject()
                    .put("op", P2pStreamCodec.OP_DOWNLOAD)
                    .put("sessionToken", sessionToken)
                    .put("transferId", id)
                    .put("fileId", remoteFileId)
                    .put("offsetBytes", existingBytes)
            }

            P2pProtocol.writeControlFrame(output, P2pStreamCodec.TYPE_STREAM_HEADER, header)

            val ack = P2pProtocol.readControlFrame(input)
                ?: throw IOException("Host closed stream before download ack")
            if (!ack.optBoolean("ok", false)) {
                throw IOException(ack.optString("error", "Download refused by Host"))
            }

            val totalBytes = ack.optLong("totalBytes", initial.totalBytes).coerceAtLeast(0L)
            val safeName = SecurityValidator.sanitizeFilename(ack.optString("fileName", initial.fileName))
            val acceptedOffset = ack.optLong("resumeOffset", 0L).coerceIn(0L, totalBytes)

            val hasHeadroom = if (isChatMedia && chatMediaStorage != null) {
                chatMediaStorage!!.hasStorageHeadroom((totalBytes - acceptedOffset).coerceAtLeast(0L))
            } else {
                fileManager.hasStorageHeadroom((totalBytes - acceptedOffset).coerceAtLeast(0L))
            }
            if (!hasHeadroom) {
                throw IOException("Insufficient storage space on device")
            }

            currentBytes = acceptedOffset
            ctrl.lastSpeedSampleBytes = acceptedOffset
            tracker.updateProgress(id, acceptedOffset, totalBytes)

            RandomAccessFile(partialFile, "rw").use { raf ->
                ctrl.registerCloseable(raf)
                raf.setLength(acceptedOffset)
                raf.seek(acceptedOffset)

                val buf = ByteArray(P2pStreamCodec.BUFFER_SIZE_BYTES)
                while (currentBytes < totalBytes) {
                    if (ctrl.cancelled.get() || ctrl.paused.get()) break
                    val toRead = minOf(totalBytes - currentBytes, buf.size.toLong()).toInt()
                    val read = input.read(buf, 0, toRead)
                    if (read < 0) {
                        throw EOFException("Download interrupted at $currentBytes/$totalBytes")
                    }
                    if (read > 0) {
                        raf.write(buf, 0, read)
                        currentBytes += read.toLong()
                        tracker.updateProgress(id, currentBytes, totalBytes)
                    }
                }
                raf.fd.sync()
                ctrl.unregisterCloseable(raf)
            }

            if (ctrl.paused.get()) {
                tracker.updateStatusForControl(
                    id = id,
                    expected = ctrl,
                    status = P2pTransferStatus.PAUSED,
                    bytesTransferred = currentBytes,
                    partialTempPath = partialFile.absolutePath,
                    errorMessage = "Paused",
                    clearSpeed = true,
                )
                return
            }
            if (ctrl.cancelled.get()) {
                runCatching { partialFile.delete() }
                tracker.updateStatusForControl(
                    id = id,
                    expected = ctrl,
                    status = P2pTransferStatus.CANCELLED,
                    errorMessage = "Cancelled",
                    clearSpeed = true,
                )
                if (isChatMedia) {
                    chatMediaCallbacks?.onChatMediaTransferFailed(initial, cancelled = true, errorMessage = "Cancelled")
                }
                return
            }

            val commitFrame = P2pProtocol.readControlFrame(input)
                ?: throw IOException("Missing SHA-256 verification frame from Host")
            val expectedSha = commitFrame.optString("sha256", "").trim().lowercase()
            if (expectedSha.length != 64) {
                throw IOException("Invalid SHA-256 checksum trailer")
            }

            tracker.updateStatusForControl(
                id = id,
                expected = ctrl,
                status = P2pTransferStatus.VERIFYING_HASH,
                bytesTransferred = totalBytes,
                clearSpeed = true,
            )

            val actualSha = P2pStreamCodec.sha256Hex(partialFile)
            if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                runCatching { partialFile.delete() }
                tracker.updateStatusForControl(
                    id = id,
                    expected = ctrl,
                    status = P2pTransferStatus.FAILED,
                    integrityVerified = false,
                    errorMessage = "SHA-256 integrity verification failed",
                    clearSpeed = true,
                )
                if (isChatMedia) {
                    chatMediaCallbacks?.onChatMediaTransferFailed(
                        initial,
                        cancelled = false,
                        errorMessage = "SHA-256 integrity verification failed",
                    )
                }
                return
            }

            val savedPath = if (isChatMedia && chatMediaStorage != null) {
                chatMediaStorage!!.commitTempFile(partialFile, safeName).absolutePath
            } else {
                fileManager.commitUploadedFile(partialFile, safeName).localFilePath
            }
            tracker.updateStatusForControl(
                id = id,
                expected = ctrl,
                status = P2pTransferStatus.COMPLETED,
                bytesTransferred = totalBytes,
                sha256Hex = actualSha,
                integrityVerified = true,
                savedLocalPath = savedPath,
                clearSpeed = true,
            )
            if (isChatMedia && !chatAttachmentId.isNullOrBlank() && savedPath != null) {
                chatMediaCallbacks?.onChatMediaDownloadSucceeded(
                    attachmentId = chatAttachmentId,
                    localFilePath = savedPath,
                    sha256 = actualSha,
                )
            }
        } catch (e: Exception) {
            when {
                ctrl.cancelled.get() -> {
                    runCatching { partialFile.delete() }
                    tracker.updateStatusForControl(
                        id = id,
                        expected = ctrl,
                        status = P2pTransferStatus.CANCELLED,
                        errorMessage = "Cancelled",
                        clearSpeed = true,
                    )
                    if (isChatMedia) {
                        chatMediaCallbacks?.onChatMediaTransferFailed(initial, cancelled = true, errorMessage = "Cancelled")
                    }
                }
                ctrl.paused.get() -> {
                    tracker.updateStatusForControl(
                        id = id,
                        expected = ctrl,
                        status = P2pTransferStatus.PAUSED,
                        bytesTransferred = currentBytes,
                        partialTempPath = partialFile.absolutePath,
                        errorMessage = "Paused",
                        clearSpeed = true,
                    )
                }
                else -> {
                    tracker.updateStatusForControl(
                        id = id,
                        expected = ctrl,
                        status = P2pTransferStatus.FAILED,
                        bytesTransferred = currentBytes,
                        partialTempPath = partialFile.absolutePath.takeIf { partialFile.exists() },
                        errorMessage = e.message ?: "Download failed",
                        clearSpeed = true,
                    )
                    if (isChatMedia) {
                        chatMediaCallbacks?.onChatMediaTransferFailed(initial, cancelled = false, errorMessage = e.message)
                    }
                }
            }
        } finally {
            tracker.releaseControl(id, ctrl)
        }
    }
}
