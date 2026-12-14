package com.example.server

import android.content.Context
import com.example.chat.ChatManager
import com.example.chat.model.ChatIds
import com.example.chat.model.ChatMessageType
import com.example.chat.model.ChatStickers
import com.example.chat.model.ParticipantRole
import com.example.chat.model.SenderRole
import com.example.chat.storage.ChatMediaStorage
import com.example.chat.ws.LocalChatWebSocketServer
import com.example.domain.model.AppSettings
import com.example.domain.model.SharedFileItem
import com.example.domain.model.SharedTextItem
import com.example.domain.model.TextSender
import com.example.domain.model.TransferDirection
import com.example.domain.model.TransferStatus
import com.example.security.SecurityValidator
import com.example.security.SessionManager
import com.example.security.SlidingWindowRateLimiter
import com.example.storage.FileManager
import com.example.storage.TextShareRepository
import com.example.transfer.TransferManager
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalShareHttpServer(
    private val context: Context,
    port: Int,
    private val sessionManager: SessionManager,
    private val fileManager: FileManager,
    private val textShareRepository: TextShareRepository,
    private val transferManager: TransferManager,
    private val settingsProvider: () -> AppSettings,
    private val chatManager: ChatManager? = null,
    private val chatMediaStorage: ChatMediaStorage? = null,
    private val wsServerProvider: () -> LocalChatWebSocketServer? = { null },
) : NanoHTTPD(null, port) {

    private val startedAtMs = System.currentTimeMillis()
    private val rateLimiter = SlidingWindowRateLimiter(maxRequestsPerWindow = 180, windowMillis = 10_000L)
    private val authRateLimiter = SlidingWindowRateLimiter(maxRequestsPerWindow = 15, windowMillis = 60_000L)
    private val transferSemaphore = Semaphore(4, true)
    private val executor: ExecutorService = Executors.newFixedThreadPool(16)

    init {
        setAsyncRunner(BoundedAsyncRunner(executor))
        setTempFileManagerFactory { LocalTempFileManager(fileManager.tempDir) }
    }

    override fun stop() {
        transferManager.cancelAllActive()
        rateLimiter.clear()
        authRateLimiter.clear()
        super.stop()
        executor.shutdownNow()
        fileManager.cleanupOrphanedTempFiles()
    }

    override fun serve(session: IHTTPSession): Response {
        val remoteIp = session.remoteIpAddress ?: "unknown"
        if (!SecurityValidator.isLocalNetworkIp(remoteIp)) {
            return jsonError(Response.Status.FORBIDDEN, "Access restricted to local network")
        }
        if (sessionManager.isIpBlocked(remoteIp)) {
            return jsonError(Response.Status.FORBIDDEN, "Device blocked by host")
        }

        if (!rateLimiter.allow(remoteIp)) {
            return jsonError(Response.Status.TOO_MANY_REQUESTS, "Rate limit exceeded")
        }

        val uri = session.uri ?: "/"
        val method = session.method
        if (method != Method.GET && method != Method.POST && method != Method.DELETE) {
            return jsonError(Response.Status.METHOD_NOT_ALLOWED, "Method not allowed")
        }

        if (method == Method.GET && !uri.startsWith("/api/")) {
            return serveWebAsset(uri)
        }

        if (!isAllowedRequestOrigin(session)) {
            return jsonError(Response.Status.FORBIDDEN, "Cross-origin API request rejected")
        }

        return try {
            routeApi(session, uri, method, remoteIp)
        } catch (e: SecurityException) {
            jsonError(Response.Status.FORBIDDEN, e.message ?: "Forbidden")
        } catch (e: IllegalArgumentException) {
            jsonError(Response.Status.BAD_REQUEST, e.message ?: "Bad request")
        } catch (_: Exception) {
            jsonError(Response.Status.INTERNAL_ERROR, "Server error")
        }
    }

    private fun routeApi(
        session: IHTTPSession,
        uri: String,
        method: Method,
        remoteIp: String,
    ): Response {
        if (uri == "/api/health" && method == Method.GET) {
            val payload = JSONObject()
                .put("ok", true)
                .put("app", "LocalShare")
                .put("port", listeningPort)
            return jsonOk(payload)
        }

        val settings = settingsProvider()

        if (uri == "/api/auth/session" && method == Method.POST) {
            if (!authRateLimiter.allow(remoteIp)) {
                return jsonError(Response.Status.TOO_MANY_REQUESTS, "Too many authentication attempts")
            }
            return handleAuthSession(session, remoteIp, settings)
        }

        val token = extractSessionToken(session)
        val userAgent = session.headers["user-agent"]
        val resolvedToken = if (settings.requireSessionToken) {
            sessionManager.validateAndResolveSessionToken(token, remoteIp, userAgent)
                ?: return jsonError(Response.Status.UNAUTHORIZED, "Invalid or expired session")
        } else {
            sessionManager.openOrResolveLocalSession(token, remoteIp, userAgent)
        }

        return when {
            uri == "/api/session" && method == Method.GET -> {
                val payload = JSONObject()
                    .put("authenticated", true)
                    .put("requiresToken", settings.requireSessionToken)
                    .put("sessionToken", resolvedToken)
                    .put("expiresAtMs", sessionManager.getSessionExpiry(resolvedToken) ?: 0L)
                    .put("activeSessions", sessionManager.activeSessions.value.size)
                val resp = jsonOk(payload)
                if (resolvedToken != token) {
                    resp.addHeader("Set-Cookie", "ls_session=$resolvedToken; Path=/; HttpOnly; SameSite=Strict")
                }
                resp
            }

            uri == "/api/status" && method == Method.GET -> {
                val activeTransfers = transferManager.transfers.value.count {
                    it.status == TransferStatus.IN_PROGRESS
                }
                val wsServer = wsServerProvider()
                val payload = JSONObject()
                    .put("running", isAlive)
                    .put("deviceName", settings.deviceName)
                    .put("port", listeningPort)
                    .put("interfaceMode", settings.interfaceMode.name)
                    .put("wsRunning", wsServer?.isAlive == true)
                    .put("wsPort", wsServer?.listeningPort ?: JSONObject.NULL)
                    .put("maxUploadBytes", settings.maxUploadBytes)
                    .put("maxUploadMb", settings.maxUploadMb)
                    .put("requireUploadApproval", settings.requireUploadApproval)
                    .put("pendingApprovals", fileManager.pendingUploads.value.size)
                    .put("activeTransfers", activeTransfers)
                    .put("activeSessions", sessionManager.activeSessions.value.size)
                    .put("uptimeMs", System.currentTimeMillis() - startedAtMs)
                jsonOk(payload)
            }

            uri.startsWith("/api/chat/") -> {
                routeChatApi(session, uri, method, remoteIp, settings)
            }

            uri == "/api/files" && method == Method.GET -> {
                val query = session.parameters["q"]?.firstOrNull()
                val files = fileManager.listFiles(query)
                val arr = JSONArray()
                files.forEach { arr.put(fileToJson(it)) }
                jsonOk(JSONObject().put("files", arr))
            }

            uri == "/api/files/upload" && method == Method.POST -> {
                handleFileUpload(session, remoteIp, settings)
            }

            (uri == "/api/files/delete-all" && method == Method.POST) ||
                (uri == "/api/files" && method == Method.DELETE) -> {
                val deleted = fileManager.deleteAllUnpinnedUnarchived()
                jsonOk(JSONObject().put("deleted", deleted))
            }

            uri == "/api/files/archive" && method == Method.GET -> {
                handleArchiveDownload(session, remoteIp)
            }

            uri.startsWith("/api/files/") && uri.endsWith("/download") && method == Method.GET -> {
                val id = uri.removePrefix("/api/files/").removeSuffix("/download").trim('/')
                handleFileDownloadOrPreview(session, id, remoteIp, inline = false)
            }

            uri.startsWith("/api/files/") && uri.endsWith("/preview") && method == Method.GET -> {
                val id = uri.removePrefix("/api/files/").removeSuffix("/preview").trim('/')
                handleFileDownloadOrPreview(session, id, remoteIp, inline = true)
            }

            uri.startsWith("/api/files/") && method == Method.DELETE -> {
                val id = uri.removePrefix("/api/files/").trim('/')
                val deleted = fileManager.deleteFile(id)
                if (deleted) {
                    jsonOk(JSONObject().put("deleted", true).put("id", id))
                } else {
                    jsonError(Response.Status.NOT_FOUND, "File not found")
                }
            }

            uri == "/api/text" && method == Method.GET -> {
                val arr = JSONArray()
                textShareRepository.texts.value
                    .filter { !it.isArchived }
                    .forEach { arr.put(textToJson(it)) }
                jsonOk(JSONObject().put("items", arr))
            }

            uri == "/api/text" && method == Method.POST -> {
                handlePostText(session, remoteIp)
            }

            uri.startsWith("/api/text/") && uri.endsWith("/download") && method == Method.GET -> {
                val id = uri.removePrefix("/api/text/").removeSuffix("/download").trim('/')
                val item = textShareRepository.getTextById(id)
                    ?: return jsonError(Response.Status.NOT_FOUND, "Text item not found")
                val bytes = item.content.toByteArray(Charsets.UTF_8)
                val response = newFixedLengthResponse(
                    Response.Status.OK,
                    "text/plain; charset=utf-8",
                    bytes.inputStream(),
                    bytes.size.toLong(),
                )
                response.addHeader("Content-Disposition", buildContentDisposition("attachment", "localshare-text.txt"))
                applySecurityHeaders(response)
                response
            }

            uri.startsWith("/api/text/") && method == Method.DELETE -> {
                val id = uri.removePrefix("/api/text/").trim('/')
                val removed = textShareRepository.deleteText(id)
                if (removed) jsonOk(JSONObject().put("deleted", true))
                else jsonError(Response.Status.NOT_FOUND, "Text item not found")
            }

            uri == "/api/transfers" && method == Method.GET -> {
                val arr = JSONArray()
                transferManager.transfers.value.forEach { t ->
                    arr.put(
                        JSONObject()
                            .put("id", t.id)
                            .put("fileName", t.fileName)
                            .put("direction", t.direction.name)
                            .put("status", t.status.name)
                            .put("bytesTransferred", t.bytesTransferred)
                            .put("totalBytes", t.totalBytes)
                            .put("speedBytesPerSec", t.speedBytesPerSec)
                            .put("startedAtMs", t.startedAtMs)
                            .put("errorMessage", t.errorMessage ?: JSONObject.NULL)
                    )
                }
                jsonOk(JSONObject().put("transfers", arr))
            }

            uri.startsWith("/api/transfers/") && uri.endsWith("/cancel") && method == Method.POST -> {
                val id = uri.removePrefix("/api/transfers/").removeSuffix("/cancel").trim('/')
                val cancelled = transferManager.cancelTransfer(id)
                jsonOk(JSONObject().put("cancelled", cancelled).put("id", id))
            }

            else -> jsonError(Response.Status.NOT_FOUND, "Endpoint not found")
        }
    }

    private fun handleAuthSession(
        session: IHTTPSession,
        remoteIp: String,
        settings: AppSettings,
    ): Response {
        val userAgent = session.headers["user-agent"]
        val issued = if (!settings.requireSessionToken) {
            sessionManager.openOrResolveLocalSession(extractSessionToken(session), remoteIp, userAgent)
        } else {
            val bodyStr = readSmallBody(session, maxBytes = 8 * 1024)
                ?: return jsonError(Response.Status.BAD_REQUEST, "Invalid request body")
            val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                ?: return jsonError(Response.Status.BAD_REQUEST, "Malformed JSON")
            val presented = json.optString("token", "").trim()
            sessionManager.authenticateOrCreateSession(presented, remoteIp, userAgent)
                ?: return jsonError(Response.Status.UNAUTHORIZED, "Invalid session token")
        }

        val expiry = sessionManager.getSessionExpiry(issued) ?: 0L
        val payload = JSONObject()
            .put("sessionToken", issued)
            .put("expiresAtMs", expiry)
        val resp = jsonOk(payload)
        resp.addHeader("Set-Cookie", "ls_session=$issued; Path=/; HttpOnly; SameSite=Strict")
        return resp
    }

    private fun handlePostText(session: IHTTPSession, remoteIp: String): Response {
        val contentLength = session.headers["content-length"]?.toIntOrNull()
        if (contentLength != null && contentLength <= 0) {
            return jsonError(Response.Status.BAD_REQUEST, "Text cannot be empty")
        }
        if (contentLength != null && contentLength > 512 * 1024) {
            return jsonError(Response.Status.PAYLOAD_TOO_LARGE, "Text payload exceeds 512 KB limit")
        }

        val bodyStr = readSmallBody(session, maxBytes = 512 * 1024)
            ?: return jsonError(Response.Status.BAD_REQUEST, "Invalid or oversized text request")
        val json = runCatching { JSONObject(bodyStr) }.getOrNull()
            ?: return jsonError(Response.Status.BAD_REQUEST, "Malformed JSON")
        if (!json.has("content") || json.isNull("content")) {
            return jsonError(Response.Status.BAD_REQUEST, "Text content is required")
        }
        val content = json.opt("content") as? String
            ?: return jsonError(Response.Status.BAD_REQUEST, "Text content must be a string")

        if (content.isBlank()) {
            return jsonError(Response.Status.BAD_REQUEST, "Text cannot be empty")
        }
        if (content.length > TextShareRepository.MAX_TEXT_LENGTH) {
            return jsonError(
                Response.Status.PAYLOAD_TOO_LARGE,
                "Text exceeds ${TextShareRepository.MAX_TEXT_LENGTH} character limit",
            )
        }

        val item = textShareRepository.addText(
            rawContent = content,
            sender = TextSender.CLIENT,
            senderLabel = "Web ($remoteIp)",
        ) ?: return jsonError(Response.Status.BAD_REQUEST, "Invalid text payload")

        return jsonOk(JSONObject().put("item", textToJson(item)), Response.Status.CREATED)
    }

    private fun handleFileUpload(
        session: IHTTPSession,
        remoteIp: String,
        settings: AppSettings,
    ): Response {
        val contentType = session.headers["content-type"].orEmpty().lowercase()
        val contentLength = session.headers["content-length"]?.toLongOrNull() ?: -1L
        val maxBytes = settings.maxUploadBytes

        if (contentLength > maxBytes) {
            return jsonError(
                Response.Status.PAYLOAD_TOO_LARGE,
                "File exceeds ${settings.maxUploadMb} MB upload limit",
            )
        }

        if (contentLength > 0L && !fileManager.hasStorageHeadroom(contentLength)) {
            return jsonError(InsufficientStorageStatus, "Device storage limit reached")
        }

        if (!transferSemaphore.tryAcquire(2, TimeUnit.SECONDS)) {
            return jsonError(Response.Status.TOO_MANY_REQUESTS, "Too many concurrent transfers")
        }

        return try {
            if (contentType.startsWith("multipart/form-data")) {
                handleMultipartUpload(session, remoteIp, settings)
            } else {
                handleStreamingUpload(session, remoteIp, contentLength, settings)
            }
        } finally {
            transferSemaphore.release()
        }
    }

    private fun handleStreamingUpload(
        session: IHTTPSession,
        remoteIp: String,
        contentLength: Long,
        settings: AppSettings,
    ): Response {
        val maxBytes = settings.maxUploadBytes
        val encodedName = session.headers["x-file-name"] ?: session.parameters["filename"]?.firstOrNull()
        val rawName = runCatching {
            if (encodedName != null) URLDecoder.decode(encodedName, "UTF-8") else null
        }.getOrElse { encodedName }
        val safeName = SecurityValidator.sanitizeFilename(rawName)
        val requestedTransferId = session.headers["x-transfer-id"]
        val control = transferManager.startTransfer(
            fileName = safeName,
            direction = TransferDirection.UPLOAD,
            totalBytes = if (contentLength > 0L) contentLength else 0L,
            clientIp = remoteIp,
            requestedId = requestedTransferId,
        )

        val tempFile = fileManager.createTempUploadFile()
        var totalRead = 0L

        return try {
            val input = session.inputStream
            control.activeStream = input
            val buffer = ByteArray(64 * 1024)
            tempFile.outputStream().use { output ->
                while (true) {
                    if (control.cancelled.get()) {
                        throw InterruptedUploadException("Transfer cancelled")
                    }
                    val remaining = if (contentLength >= 0L) {
                        (contentLength - totalRead).coerceAtMost(buffer.size.toLong()).toInt()
                    } else {
                        buffer.size
                    }
                    if (remaining <= 0) break

                    val read = input.read(buffer, 0, remaining)
                    if (read <= 0) break

                    totalRead += read
                    if (totalRead > maxBytes) {
                        throw UploadLimitException("File exceeds ${settings.maxUploadMb} MB limit")
                    }
                    output.write(buffer, 0, read)
                    if (totalRead == read.toLong() || totalRead % (512L * 1024L) < read) {
                        if (!fileManager.hasStorageHeadroom(0L)) {
                            throw StorageFullException("Device storage limit reached")
                        }
                    }
                    transferManager.updateProgress(control.id, totalRead, if (contentLength > 0L) contentLength else totalRead)
                }
                output.flush()
            }

            if (control.cancelled.get()) {
                tempFile.delete()
                transferManager.cancelTransfer(control.id)
                return jsonError(Response.Status.BAD_REQUEST, "Upload cancelled")
            }

            if (contentLength > 0L && totalRead < contentLength) {
                tempFile.delete()
                transferManager.failTransfer(control.id, "Upload interrupted")
                return jsonError(Response.Status.BAD_REQUEST, "Upload interrupted before completion")
            }

            if (!fileManager.hasStorageHeadroom(0L)) {
                tempFile.delete()
                transferManager.failTransfer(control.id, "Device storage limit reached")
                return jsonError(InsufficientStorageStatus, "Device storage limit reached")
            }

            if (settings.requireUploadApproval) {
                val pending = fileManager.stagePendingUpload(tempFile, safeName, remoteIp)
                transferManager.completeTransfer(control.id, pending.sizeBytes)
                jsonOk(
                    JSONObject()
                        .put("pendingApproval", true)
                        .put("pendingId", pending.id)
                        .put("name", pending.displayName)
                        .put("transferId", control.id),
                    Response.Status.ACCEPTED,
                )
            } else {
                val saved = fileManager.commitUploadedFile(tempFile, safeName)
                transferManager.completeTransfer(control.id, saved.sizeBytes)
                jsonOk(
                    JSONObject()
                        .put("pendingApproval", false)
                        .put("file", fileToJson(saved))
                        .put("transferId", control.id),
                    Response.Status.CREATED,
                )
            }
        } catch (e: InterruptedUploadException) {
            tempFile.delete()
            transferManager.cancelTransfer(control.id)
            jsonError(Response.Status.BAD_REQUEST, e.message ?: "Cancelled")
        } catch (e: UploadLimitException) {
            tempFile.delete()
            transferManager.failTransfer(control.id, e.message ?: "Size limit exceeded")
            jsonError(Response.Status.PAYLOAD_TOO_LARGE, e.message ?: "Size limit exceeded")
        } catch (e: StorageFullException) {
            tempFile.delete()
            transferManager.failTransfer(control.id, e.message ?: "Storage limit reached")
            jsonError(InsufficientStorageStatus, e.message ?: "Device storage limit reached")
        } catch (e: Exception) {
            tempFile.delete()
            transferManager.failTransfer(control.id, e.message ?: "Upload failed")
            jsonError(Response.Status.INTERNAL_ERROR, "Upload failed")
        }
    }

    private fun handleMultipartUpload(
        session: IHTTPSession,
        remoteIp: String,
        settings: AppSettings,
    ): Response {
        val maxBytes = settings.maxUploadBytes
        val filesMap = HashMap<String, String>()
        return try {
            session.parseBody(filesMap)
            val uploadedKeys = filesMap.keys.filter { it != "postData" }
            if (uploadedKeys.isEmpty()) {
                return jsonError(Response.Status.BAD_REQUEST, "No file part received")
            }
            if (!fileManager.hasStorageHeadroom(0L)) {
                return jsonError(InsufficientStorageStatus, "Device storage limit reached")
            }
            val savedArray = JSONArray()
            for (key in uploadedKeys) {
                val tempPath = filesMap[key] ?: continue
                val tempFile = File(tempPath)
                if (!tempFile.exists()) continue
                if (tempFile.length() > maxBytes) {
                    return jsonError(Response.Status.PAYLOAD_TOO_LARGE, "Uploaded file exceeds limit")
                }
                val originalName = session.parameters[key]?.firstOrNull() ?: tempFile.name
                val control = transferManager.startTransfer(
                    fileName = SecurityValidator.sanitizeFilename(originalName),
                    direction = TransferDirection.UPLOAD,
                    totalBytes = tempFile.length(),
                    clientIp = remoteIp,
                )
                if (settings.requireUploadApproval) {
                    val staged = fileManager.createTempUploadFile()
                    tempFile.copyTo(staged, overwrite = true)
                    tempFile.delete()
                    val pending = fileManager.stagePendingUpload(staged, originalName, remoteIp)
                    transferManager.completeTransfer(control.id, pending.sizeBytes)
                } else {
                    val saved = fileManager.commitUploadedFile(tempFile, originalName)
                    transferManager.completeTransfer(control.id, saved.sizeBytes)
                    savedArray.put(fileToJson(saved))
                }
            }
            jsonOk(
                JSONObject()
                    .put("pendingApproval", settings.requireUploadApproval)
                    .put("files", savedArray),
                if (settings.requireUploadApproval) Response.Status.ACCEPTED else Response.Status.CREATED,
            )
        } finally {
            filesMap.values.forEach { path ->
                runCatching { File(path).takeIf { it.exists() }?.delete() }
            }
        }
    }

    private fun handleArchiveDownload(session: IHTTPSession, remoteIp: String): Response {
        val idsParam = session.parameters["ids"]?.firstOrNull()
        val queryParam = session.parameters["q"]?.firstOrNull()
        val originParam = session.parameters["origin"]?.firstOrNull()

        val selectedFiles: List<SharedFileItem> = if (!idsParam.isNullOrBlank()) {
            idsParam.split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .mapNotNull { fileManager.getFileById(it) }
        } else {
            fileManager.listFiles(queryParam).filter { item ->
                originParam.isNullOrBlank() || item.origin.name.equals(originParam, ignoreCase = true)
            }
        }

        if (selectedFiles.isEmpty()) {
            return jsonError(Response.Status.NOT_FOUND, "No files available to download")
        }

        if (!transferSemaphore.tryAcquire(2, TimeUnit.SECONDS)) {
            return jsonError(Response.Status.TOO_MANY_REQUESTS, "Too many concurrent transfers")
        }

        val totalKnownBytes = selectedFiles.sumOf { fileManager.resolveActualSize(it).coerceAtLeast(0L) }
        val requestedTransferId = session.headers["x-transfer-id"] ?: session.parameters["transferId"]?.firstOrNull()
        val archiveLabel = "LocalShare (${selectedFiles.size} files).zip"
        val control = transferManager.startTransfer(
            fileName = archiveLabel,
            direction = TransferDirection.DOWNLOAD,
            totalBytes = totalKnownBytes,
            clientIp = remoteIp,
            requestedId = requestedTransferId,
        )

        return try {
            val pipedIn = PipedInputStream(64 * 1024)
            val pipedOut = PipedOutputStream(pipedIn)
            control.activeStream = pipedIn

            executor.execute {
                var bytesWrittenFromSources = 0L
                val usedNames = HashSet<String>()
                var failedMessage: String? = null
                try {
                    ZipOutputStream(pipedOut).use { zos ->
                        zos.setLevel(Deflater.BEST_SPEED)
                        val buf = ByteArray(64 * 1024)
                        for (item in selectedFiles) {
                            if (control.cancelled.get()) break
                            val stream = fileManager.openInputStream(item) ?: continue
                            val entryName = resolveUniqueZipEntryName(item.displayName, usedNames)
                            stream.use { input ->
                                zos.putNextEntry(ZipEntry(entryName))
                                while (true) {
                                    if (control.cancelled.get()) {
                                        throw IOException("Transfer cancelled")
                                    }
                                    val read = input.read(buf)
                                    if (read <= 0) break
                                    zos.write(buf, 0, read)
                                    bytesWrittenFromSources += read
                                    transferManager.updateProgress(control.id, bytesWrittenFromSources, totalKnownBytes)
                                }
                                zos.closeEntry()
                            }
                        }
                        zos.flush()
                    }
                } catch (e: Exception) {
                    failedMessage = e.message ?: "Archive interrupted"
                } finally {
                    runCatching { pipedOut.close() }
                    val errMsg = failedMessage
                    when {
                        control.cancelled.get() -> transferManager.cancelTransfer(control.id)
                        errMsg != null -> transferManager.failTransfer(control.id, errMsg)
                        else -> transferManager.completeTransfer(control.id, bytesWrittenFromSources)
                    }
                    transferSemaphore.release()
                }
            }

            val response = newChunkedResponse(Response.Status.OK, "application/zip", pipedIn)
            response.addHeader("Content-Disposition", buildContentDisposition("attachment", "LocalShare-Files.zip"))
            applySecurityHeaders(response)
            response
        } catch (e: Exception) {
            transferSemaphore.release()
            transferManager.failTransfer(control.id, e.message ?: "Archive failed")
            throw e
        }
    }

    private fun resolveUniqueZipEntryName(rawName: String, usedNames: MutableSet<String>): String {
        val safe = SecurityValidator.sanitizeFilename(rawName)
        if (usedNames.add(safe)) return safe
        val dot = safe.lastIndexOf('.')
        val stem = if (dot > 0) safe.substring(0, dot) else safe
        val ext = if (dot > 0) safe.substring(dot) else ""
        var counter = 1
        while (counter < 10_000) {
            val candidate = "$stem ($counter)$ext"
            if (usedNames.add(candidate)) return candidate
            counter++
        }
        return "${System.nanoTime()}_$safe"
    }

    private fun handleFileDownloadOrPreview(
        session: IHTTPSession,
        id: String,
        remoteIp: String,
        inline: Boolean,
    ): Response {
        val item = fileManager.getFileById(id)
            ?: return jsonError(Response.Status.NOT_FOUND, "File not found")

        if (inline && !item.isPreviewable) {
            return jsonError(Response.Status.UNSUPPORTED_MEDIA_TYPE, "Preview not supported for this file")
        }

        if (!transferSemaphore.tryAcquire(2, TimeUnit.SECONDS)) {
            return jsonError(Response.Status.TOO_MANY_REQUESTS, "Too many concurrent transfers")
        }

        val totalSize = fileManager.resolveActualSize(item)
        val rangeHeader = session.headers["range"]
        val stream = fileManager.openInputStream(item)
        if (stream == null) {
            transferSemaphore.release()
            return jsonError(Response.Status.NOT_FOUND, "File unavailable")
        }

        val requestedTransferId = session.headers["x-transfer-id"] ?: session.parameters["transferId"]?.firstOrNull()
        val control = if (!inline) {
            transferManager.startTransfer(
                fileName = item.displayName,
                direction = TransferDirection.DOWNLOAD,
                totalBytes = totalSize,
                clientIp = remoteIp,
                requestedId = requestedTransferId,
            )
        } else null

        return try {
            val rangeSpec = parseByteRange(rangeHeader, totalSize)
            val start = rangeSpec.start
            val end = rangeSpec.end
            val isPartial = rangeSpec.isPartial

            if (start > 0L) {
                skipFully(stream, start)
            }
            val contentLength = when {
                isPartial && totalSize > 0L -> (end - start + 1L).coerceAtLeast(0L)
                totalSize >= 0L -> totalSize
                else -> -1L
            }
            val trackedStream = TrackedDownloadInputStream(
                delegate = stream,
                maxBytesToRead = contentLength,
                onProgress = { transferred ->
                    control?.let { transferManager.updateProgress(it.id, transferred, contentLength) }
                },
                onComplete = { transferred ->
                    control?.let { transferManager.completeTransfer(it.id, transferred) }
                    transferSemaphore.release()
                },
                onAbort = { reason ->
                    control?.let {
                        if (it.cancelled.get()) transferManager.cancelTransfer(it.id)
                        else transferManager.failTransfer(it.id, reason)
                    }
                    transferSemaphore.release()
                },
                control = control,
            )
            control?.activeStream = trackedStream

            val mime = if (inline) item.mimeType else "application/octet-stream"
            val status = if (isPartial) Response.Status.PARTIAL_CONTENT else Response.Status.OK
            val response = if (contentLength >= 0L) {
                newFixedLengthResponse(status, mime, trackedStream, contentLength)
            } else {
                newChunkedResponse(status, mime, trackedStream)
            }

            val disposition = if (inline) "inline" else "attachment"
            response.addHeader("Content-Disposition", buildContentDisposition(disposition, item.displayName))
            response.addHeader("Accept-Ranges", "bytes")
            if (isPartial && totalSize > 0L) {
                response.addHeader("Content-Range", "bytes $start-$end/$totalSize")
            }
            applySecurityHeaders(response, allowSameOriginFrame = inline)
            response
        } catch (e: Exception) {
            runCatching { stream.close() }
            control?.let { transferManager.failTransfer(it.id, e.message ?: "Download failed") }
            transferSemaphore.release()
            throw e
        }
    }

    private fun routeChatApi(
        session: IHTTPSession,
        uri: String,
        method: Method,
        remoteIp: String,
        settings: AppSettings,
    ): Response {
        val manager = chatManager ?: return jsonError(Response.Status.SERVICE_UNAVAILABLE, "Chat service unavailable")
        val wsServer = wsServerProvider()

        if (uri == "/api/chat/health" && method == Method.GET) {
            return jsonOk(
                JSONObject()
                    .put("dbReady", true)
                    .put("httpPort", listeningPort)
                    .put("wsRunning", wsServer?.isAlive == true)
                    .put("wsPort", wsServer?.listeningPort ?: JSONObject.NULL)
                    .put("wsClients", wsServer?.connectedCount ?: 0)
                    .put("interfaceMode", settings.interfaceMode.name),
            )
        }

        if (uri == "/api/chat/stickers" && method == Method.GET) {
            val arr = JSONArray()
            ChatStickers.catalog.forEach { stk ->
                arr.put(
                    JSONObject()
                        .put("id", stk.id)
                        .put("emoji", stk.emoji)
                        .put("label", stk.label)
                        .put("accentHex", String.format("#%06X", stk.accentHex and 0xFFFFFF)),
                )
            }
            return jsonOk(JSONObject().put("stickers", arr))
        }

        if (uri == "/api/chat/bootstrap" && method == Method.GET) {
            val rawGuestId = session.parameters["guestId"]?.firstOrNull()
                ?: session.parameters["peerId"]?.firstOrNull()
            val rawGuestName = session.parameters["guestName"]?.firstOrNull()
            val primaryConv = runBlocking {
                manager.registerOrResolveGuestSession(
                    peerIdRaw = rawGuestId,
                    guestNameRaw = rawGuestName,
                    clientIp = remoteIp,
                )
            }
            val peerId = primaryConv.peerId ?: ChatIds.sanitizePeerId(rawGuestId)
            val list = runBlocking { manager.getConversationsForGuest(peerId) }
            val hostName = manager.effectiveHostName()
            val arr = JSONArray()
            list.forEach {
                arr.put(manager.conversationToJson(it, hostName = hostName, viewerPeerId = peerId))
            }
            return jsonOk(
                JSONObject()
                    .put("peerId", peerId)
                    .put("guestName", primaryConv.title)
                    .put("hostName", hostName)
                    .put("hostAvatarEmoji", manager.preferences.value.hostAvatarEmoji)
                    .put("interfaceMode", settings.interfaceMode.name)
                    .put("wsRunning", wsServer?.isAlive == true)
                    .put("wsPort", wsServer?.listeningPort ?: JSONObject.NULL)
                    .put("maxUploadBytes", settings.maxUploadBytes)
                    .put("maxUploadMb", settings.maxUploadMb)
                    .put("primaryConversationId", primaryConv.id)
                    .put("conversations", arr),
            )
        }

        if (uri == "/api/chat/profile" && method == Method.POST) {
            val bodyStr = readSmallBody(session, maxBytes = 8 * 1024)
                ?: return jsonError(Response.Status.BAD_REQUEST, "Invalid profile request")
            val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                ?: return jsonError(Response.Status.BAD_REQUEST, "Malformed JSON")
            val peerId = ChatIds.sanitizePeerId(json.optString("peerId", json.optString("guestId")))
            if (peerId.isEmpty()) {
                return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
            }
            val guestName = ChatIds.sanitizeGuestName(json.optString("guestName"), fallback = "Guest")
            val updated = runBlocking { manager.updateGuestProfile(peerId, guestName) }
            return jsonOk(
                JSONObject()
                    .put("peerId", peerId)
                    .put("guestName", updated?.title ?: guestName)
                    .put("conversationId", updated?.id ?: ChatIds.directConversationId(peerId)),
            )
        }

        if (uri == "/api/chat/groups/join" && method == Method.POST) {
            val bodyStr = readSmallBody(session, maxBytes = 8 * 1024)
                ?: return jsonError(Response.Status.BAD_REQUEST, "Invalid join request")
            val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                ?: return jsonError(Response.Status.BAD_REQUEST, "Malformed JSON")
            val peerId = ChatIds.sanitizePeerId(json.optString("peerId", json.optString("guestId")))
            val code = json.optString("inviteCode").trim().uppercase()
            if (peerId.isEmpty() || code.isEmpty()) {
                return jsonError(Response.Status.BAD_REQUEST, "peerId and inviteCode are required")
            }
            val fallbackName = sessionManager.activeSessions.value
                .firstOrNull { it.clientIp == remoteIp }
                ?.displayName
                ?: "Guest"
            val guestName = ChatIds.sanitizeGuestName(json.optString("guestName"), fallback = fallbackName)
            val conv = runBlocking { manager.joinGroupByInviteCode(code, peerId, guestName, remoteIp) }
                ?: return jsonError(Response.Status.FORBIDDEN, "Invalid invite code or unable to join group")
            val participants = runBlocking { manager.getParticipants(conv.id) }
            return jsonOk(
                JSONObject()
                    .put(
                        "conversation",
                        manager.conversationToJson(conv, hostName = manager.effectiveHostName(), viewerPeerId = peerId),
                    )
                    .put("participants", manager.participantsToJson(participants)),
                Response.Status.CREATED,
            )
        }

        if (uri == "/api/chat/conversations" && method == Method.GET) {
            val peerId = ChatIds.sanitizePeerId(
                session.parameters["peerId"]?.firstOrNull()
                    ?: session.parameters["guestId"]?.firstOrNull(),
            )
            if (peerId.isEmpty()) {
                return jsonError(Response.Status.BAD_REQUEST, "peerId query parameter required")
            }
            val list = runBlocking { manager.getConversationsForGuest(peerId) }
            val hostName = manager.effectiveHostName()
            val arr = JSONArray()
            list.forEach {
                arr.put(manager.conversationToJson(it, hostName = hostName, viewerPeerId = peerId))
            }
            return jsonOk(JSONObject().put("conversations", arr))
        }

        val attPrefix = "/api/chat/attachments/"
        if (uri.startsWith(attPrefix)) {
            val rest = uri.removePrefix(attPrefix)
            val segments = rest.split('/').filter { it.isNotBlank() }
            if (segments.isEmpty()) return jsonError(Response.Status.NOT_FOUND, "Attachment not found")
            val attachmentId = segments[0].trim()
            val action = segments.getOrNull(1)
            val peerId = ChatIds.sanitizePeerId(
                session.parameters["peerId"]?.firstOrNull()
                    ?: session.headers["x-peer-id"],
            )
            if (peerId.isEmpty()) {
                return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
            }

            if (action == "view-once" && method == Method.POST && segments.size == 2) {
                val updated = runBlocking { manager.markAttachmentViewOnceViewed(attachmentId, peerId) }
                    ?: return jsonError(Response.Status.NOT_FOUND, "Attachment not found")
                return jsonOk(
                    JSONObject()
                        .put("ok", true)
                        .put("attachmentId", updated.id)
                        .put("messageId", updated.messageId)
                        .put("viewedByPeer", updated.viewedByPeer),
                )
            }

            if (action == null && method == Method.GET && segments.size == 1) {
                return handleChatAttachmentDownload(session, manager, attachmentId, peerId)
            }
        }

        val msgPrefix = "/api/chat/messages/"
        if (uri.startsWith(msgPrefix) && method == Method.POST) {
            val rest = uri.removePrefix(msgPrefix)
            val segments = rest.split('/').filter { it.isNotBlank() }
            if (segments.size == 2) {
                val messageId = segments[0].trim()
                val action = segments[1]
                val bodyStr = readSmallBody(session, maxBytes = 64 * 1024).orEmpty()
                val json = runCatching { JSONObject(bodyStr) }.getOrNull() ?: JSONObject()
                val peerId = ChatIds.sanitizePeerId(
                    json.optString("peerId").takeIf { it.isNotBlank() }
                        ?: session.parameters["peerId"]?.firstOrNull(),
                )
                if (peerId.isEmpty()) return jsonError(Response.Status.BAD_REQUEST, "peerId is required")

                return when (action) {
                    "edit" -> {
                        val updated = runBlocking { manager.editMessage(messageId, peerId, json.optString("body")) }
                            ?: return jsonError(Response.Status.FORBIDDEN, "Unable to edit message")
                        jsonOk(JSONObject().put("message", manager.messageToJson(updated)))
                    }
                    "delete" -> {
                        val mode = json.optString("mode", "self").lowercase()
                        val updated = runBlocking {
                            if (mode == "everyone") manager.deleteMessageForEveryone(messageId, peerId)
                            else manager.deleteMessageForSelf(messageId, peerId)
                        } ?: return jsonError(Response.Status.FORBIDDEN, "Unable to delete message")
                        jsonOk(JSONObject().put("ok", true).put("message", manager.messageToJson(updated)))
                    }
                    "react" -> {
                        val allowed = runBlocking { manager.canPeerAccessMessage(messageId, peerId) }
                        if (!allowed) return jsonError(Response.Status.FORBIDDEN, "Unauthorized message")
                        val emoji = json.optString("emoji").trim()
                        val actorName = ChatIds.sanitizeGuestName(json.optString("actorName"), fallback = "Guest")
                        val updated = runBlocking { manager.toggleReaction(messageId, peerId, actorName, emoji) }
                            ?: return jsonError(Response.Status.BAD_REQUEST, "Unable to toggle reaction")
                        jsonOk(JSONObject().put("message", manager.messageToJson(updated)))
                    }
                    "pin" -> {
                        val allowed = runBlocking { manager.canPeerAccessMessage(messageId, peerId) }
                        if (!allowed) return jsonError(Response.Status.FORBIDDEN, "Unauthorized message")
                        val desired = if (json.has("isPinned")) json.optBoolean("isPinned") else null
                        val updated = runBlocking { manager.togglePinMessage(messageId, desired) }
                            ?: return jsonError(Response.Status.NOT_FOUND, "Message not found")
                        jsonOk(JSONObject().put("message", manager.messageToJson(updated)))
                    }
                    else -> jsonError(Response.Status.NOT_FOUND, "Message action not found")
                }
            }
        }

        val convPrefix = "/api/chat/conversations/"
        if (uri.startsWith(convPrefix)) {
            val rest = uri.removePrefix(convPrefix)
            val segments = rest.split('/').filter { it.isNotBlank() }
            if (segments.isEmpty()) {
                return jsonError(Response.Status.NOT_FOUND, "Conversation not found")
            }
            val convId = runCatching { URLDecoder.decode(segments[0], "UTF-8") }.getOrElse { segments[0] }
            if (convId.isBlank() || convId.contains("..")) {
                return jsonError(Response.Status.BAD_REQUEST, "Invalid conversation ID")
            }
            val action = segments.getOrNull(1)

            if (action == "messages" && method == Method.GET && segments.size == 2) {
                val peerId = ChatIds.sanitizePeerId(
                    session.parameters["peerId"]?.firstOrNull()
                        ?: session.parameters["guestId"]?.firstOrNull(),
                )
                if (peerId.isEmpty()) {
                    return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
                }
                val allowed = runBlocking { manager.canPeerAccessConversation(convId, peerId) }
                if (!allowed) {
                    return jsonError(Response.Status.FORBIDDEN, "Conversation access denied")
                }
                val limit = session.parameters["limit"]?.firstOrNull()?.toIntOrNull()?.coerceIn(1, 200) ?: 40
                val before = session.parameters["before"]?.firstOrNull()?.toLongOrNull()
                val messages = runBlocking { manager.getMessagesPage(convId, before, limit, viewerPeerId = peerId) }
                val pinned = runBlocking { manager.getPinnedMessages(convId, viewerPeerId = peerId) }
                val arr = JSONArray()
                messages.forEach { arr.put(manager.messageToJson(it)) }
                val pinnedArr = JSONArray()
                pinned.forEach { pinnedArr.put(manager.messageToJson(it)) }
                return jsonOk(
                    JSONObject()
                        .put("conversationId", convId)
                        .put("hasMore", messages.size >= limit)
                        .put("messages", arr)
                        .put("pinnedMessages", pinnedArr),
                )
            }

            if (action == "search" && method == Method.GET && segments.size == 2) {
                val peerId = ChatIds.sanitizePeerId(session.parameters["peerId"]?.firstOrNull())
                if (peerId.isEmpty()) return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
                val allowed = runBlocking { manager.canPeerAccessConversation(convId, peerId) }
                if (!allowed) return jsonError(Response.Status.FORBIDDEN, "Conversation access denied")
                val q = session.parameters["q"]?.firstOrNull().orEmpty()
                val matches = runBlocking { manager.searchMessages(convId, q, viewerPeerId = peerId) }
                val arr = JSONArray()
                matches.forEach { arr.put(manager.messageToJson(it)) }
                return jsonOk(JSONObject().put("conversationId", convId).put("messages", arr))
            }

            if (action == "pinned" && method == Method.GET && segments.size == 2) {
                val peerId = ChatIds.sanitizePeerId(session.parameters["peerId"]?.firstOrNull())
                if (peerId.isEmpty()) return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
                val allowed = runBlocking { manager.canPeerAccessConversation(convId, peerId) }
                if (!allowed) return jsonError(Response.Status.FORBIDDEN, "Conversation access denied")
                val pinned = runBlocking { manager.getPinnedMessages(convId, viewerPeerId = peerId) }
                val arr = JSONArray()
                pinned.forEach { arr.put(manager.messageToJson(it)) }
                return jsonOk(JSONObject().put("conversationId", convId).put("messages", arr))
            }

            if (action == "upload" && method == Method.POST && segments.size == 2) {
                return handleChatMediaUpload(session, manager, convId, remoteIp, settings)
            }

            if (action == "forward" && method == Method.POST && segments.size == 2) {
                val bodyStr = readSmallBody(session, maxBytes = 16 * 1024).orEmpty()
                val json = runCatching { JSONObject(bodyStr) }.getOrNull() ?: JSONObject()
                val peerId = ChatIds.sanitizePeerId(json.optString("peerId"))
                if (peerId.isEmpty()) return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
                val allowed = runBlocking { manager.canPeerAccessConversation(convId, peerId) }
                if (!allowed) return jsonError(Response.Status.FORBIDDEN, "Conversation access denied")
                if (runBlocking { manager.isPeerMuted(convId, peerId) }) {
                    return jsonError(Response.Status.FORBIDDEN, "You are muted in this group")
                }
                val arr = json.optJSONArray("messageIds") ?: JSONArray()
                val ids = buildList {
                    for (i in 0 until arr.length()) {
                        arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let { add(it) }
                    }
                }
                val senderName = ChatIds.sanitizeGuestName(json.optString("senderName"), fallback = "Guest")
                val forwarded = runBlocking {
                    manager.forwardMessages(ids, convId, peerId, senderName, SenderRole.GUEST)
                }
                val outArr = JSONArray().apply { forwarded.forEach { put(manager.messageToJson(it)) } }
                return jsonOk(JSONObject().put("messages", outArr), Response.Status.CREATED)
            }

            if (action == "auto-delete" && method == Method.POST && segments.size == 2) {
                val bodyStr = readSmallBody(session, maxBytes = 4 * 1024).orEmpty()
                val json = runCatching { JSONObject(bodyStr) }.getOrNull() ?: JSONObject()
                val peerId = ChatIds.sanitizePeerId(
                    json.optString("peerId").takeIf { it.isNotBlank() }
                        ?: session.parameters["peerId"]?.firstOrNull(),
                )
                if (peerId.isEmpty()) return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
                val allowed = runBlocking { manager.canPeerAccessConversation(convId, peerId) }
                if (!allowed) return jsonError(Response.Status.FORBIDDEN, "Conversation access denied")
                val seconds = json.optInt("autoDeleteSeconds", 0).coerceAtLeast(0)
                val updated = runBlocking { manager.setConversationAutoDelete(convId, seconds) }
                    ?: return jsonError(Response.Status.NOT_FOUND, "Conversation not found")
                return jsonOk(
                    JSONObject().put(
                        "conversation",
                        manager.conversationToJson(updated, hostName = settings.deviceName, viewerPeerId = peerId),
                    ),
                )
            }

            if (action == "read" && method == Method.POST && segments.size == 2) {
                val bodyStr = readSmallBody(session, maxBytes = 8 * 1024).orEmpty()
                val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                val peerId = ChatIds.sanitizePeerId(
                    json?.optString("peerId")?.takeIf { it.isNotBlank() }
                        ?: json?.optString("guestId")?.takeIf { it.isNotBlank() }
                        ?: session.parameters["peerId"]?.firstOrNull(),
                )
                if (peerId.isEmpty()) {
                    return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
                }
                val allowed = runBlocking { manager.canPeerAccessConversation(convId, peerId) }
                if (!allowed) {
                    return jsonError(Response.Status.FORBIDDEN, "Conversation access denied")
                }
                val upToMs = json?.optLong("upToCreatedAtMs", System.currentTimeMillis()) ?: System.currentTimeMillis()
                runBlocking { manager.markConversationReadByGuest(convId, peerId, upToMs) }
                return jsonOk(JSONObject().put("ok", true).put("conversationId", convId))
            }

            if (action in setOf("pin", "archive", "mute", "unread") && method == Method.POST && segments.size == 2) {
                val bodyStr = readSmallBody(session, maxBytes = 4 * 1024).orEmpty()
                val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                val peerId = ChatIds.sanitizePeerId(
                    json?.optString("peerId")?.takeIf { it.isNotBlank() }
                        ?: session.parameters["peerId"]?.firstOrNull(),
                )
                if (peerId.isEmpty()) {
                    return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
                }
                val allowed = runBlocking { manager.canPeerAccessConversation(convId, peerId) }
                if (!allowed) {
                    return jsonError(Response.Status.FORBIDDEN, "Conversation access denied")
                }
                val updated = runBlocking {
                    when (action) {
                        "pin" -> manager.togglePinConversation(convId)
                        "archive" -> manager.toggleArchiveConversation(convId)
                        "mute" -> manager.toggleMuteConversation(convId)
                        "unread" -> manager.toggleMarkUnread(convId)
                        else -> null
                    }
                } ?: return jsonError(Response.Status.NOT_FOUND, "Conversation not found")
                return jsonOk(
                    JSONObject().put(
                        "conversation",
                        manager.conversationToJson(updated, hostName = settings.deviceName, viewerPeerId = peerId),
                    ),
                )
            }

            if (action == "participants" && method == Method.GET && segments.size == 2) {
                val peerId = ChatIds.sanitizePeerId(session.parameters["peerId"]?.firstOrNull())
                if (peerId.isEmpty()) return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
                val allowed = runBlocking { manager.canPeerAccessConversation(convId, peerId) }
                if (!allowed) return jsonError(Response.Status.FORBIDDEN, "Conversation access denied")
                val conv = runBlocking { manager.conversations.value.firstOrNull { it.id == convId } }
                    ?: return jsonError(Response.Status.NOT_FOUND, "Conversation not found")
                val participants = runBlocking { manager.getParticipants(convId) }
                val myRole = runBlocking { manager.getParticipantRole(convId, peerId) } ?: ParticipantRole.MEMBER
                val amMuted = runBlocking { manager.isPeerMuted(convId, peerId) }
                return jsonOk(
                    JSONObject()
                        .put(
                            "conversation",
                            manager.conversationToJson(conv, hostName = manager.effectiveHostName(), viewerPeerId = peerId),
                        )
                        .put("participants", manager.participantsToJson(participants))
                        .put("myRole", myRole.name)
                        .put("amMuted", amMuted),
                )
            }

            if (action == "leave" && method == Method.POST && segments.size == 2) {
                val bodyStr = readSmallBody(session, maxBytes = 4 * 1024).orEmpty()
                val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                val peerId = ChatIds.sanitizePeerId(
                    json?.optString("peerId")?.takeIf { it.isNotBlank() }
                        ?: session.parameters["peerId"]?.firstOrNull(),
                )
                if (peerId.isEmpty()) return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
                val guestName = ChatIds.sanitizeGuestName(json?.optString("guestName"), fallback = "Guest")
                runBlocking {
                    manager.removeGroupMember(
                        conversationId = convId,
                        actorId = peerId,
                        actorName = guestName,
                        targetPeerId = peerId,
                        blockRejoin = false,
                        leftVoluntarily = true,
                    )
                } ?: return jsonError(Response.Status.FORBIDDEN, "Unable to leave group")
                return jsonOk(JSONObject().put("ok", true).put("conversationId", convId))
            }

            if (action == "group" && method == Method.POST && segments.size == 2) {
                val bodyStr = readSmallBody(session, maxBytes = 8 * 1024).orEmpty()
                val json = runCatching { JSONObject(bodyStr) }.getOrNull() ?: JSONObject()
                val peerId = ChatIds.sanitizePeerId(json.optString("peerId"))
                if (peerId.isEmpty()) return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
                val actorName = ChatIds.sanitizeGuestName(json.optString("actorName"), fallback = "Admin")
                val title = json.optString("title")
                val description = json.optString("description")
                val avatarEmoji = json.optString("avatarEmoji").takeIf { it.isNotBlank() }
                val updated = runBlocking {
                    manager.updateGroupInfo(convId, peerId, actorName, title, description, avatarEmoji)
                } ?: return jsonError(Response.Status.FORBIDDEN, "Not authorized to edit group")
                return jsonOk(
                    JSONObject().put(
                        "conversation",
                        manager.conversationToJson(updated, hostName = manager.effectiveHostName(), viewerPeerId = peerId),
                    ),
                )
            }

            if (action == "members" && method == Method.POST && segments.size == 4) {
                val targetPeerId = ChatIds.sanitizePeerId(
                    runCatching { URLDecoder.decode(segments[2], "UTF-8") }.getOrElse { segments[2] },
                )
                val memberAction = segments[3]
                val bodyStr = readSmallBody(session, maxBytes = 4 * 1024).orEmpty()
                val json = runCatching { JSONObject(bodyStr) }.getOrNull() ?: JSONObject()
                val actorId = ChatIds.sanitizePeerId(json.optString("peerId"))
                if (actorId.isEmpty() || targetPeerId.isEmpty()) {
                    return jsonError(Response.Status.BAD_REQUEST, "peerId and targetPeerId are required")
                }
                val actorName = ChatIds.sanitizeGuestName(json.optString("actorName"), fallback = "Admin")
                val updated = when (memberAction) {
                    "mute" -> runBlocking {
                        manager.setGroupMemberMuted(
                            conversationId = convId,
                            actorId = actorId,
                            actorName = actorName,
                            targetPeerId = targetPeerId,
                            muted = json.optBoolean("muted", true),
                        )
                    }
                    "remove" -> runBlocking {
                        manager.removeGroupMember(
                            conversationId = convId,
                            actorId = actorId,
                            actorName = actorName,
                            targetPeerId = targetPeerId,
                            blockRejoin = json.optBoolean("blockRejoin", false),
                            leftVoluntarily = false,
                        )
                    }
                    else -> null
                } ?: return jsonError(Response.Status.FORBIDDEN, "Not authorized or member not found")
                return jsonOk(
                    JSONObject().put(
                        "conversation",
                        manager.conversationToJson(updated, hostName = manager.effectiveHostName(), viewerPeerId = actorId),
                    ),
                )
            }

            if (action == null && method == Method.DELETE && segments.size == 1) {
                val peerId = ChatIds.sanitizePeerId(session.parameters["peerId"]?.firstOrNull())
                if (peerId.isEmpty()) {
                    return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
                }
                val allowed = runBlocking { manager.canPeerAccessConversation(convId, peerId) }
                if (!allowed) {
                    return jsonError(Response.Status.FORBIDDEN, "Conversation access denied")
                }
                runBlocking { manager.deleteConversation(convId) }
                return jsonOk(JSONObject().put("deleted", true).put("conversationId", convId))
            }
        }

        return jsonError(Response.Status.NOT_FOUND, "Chat endpoint not found")
    }

    private fun handleChatMediaUpload(
        session: IHTTPSession,
        manager: ChatManager,
        convId: String,
        remoteIp: String,
        settings: AppSettings,
    ): Response {
        val mediaStorage = chatMediaStorage
            ?: return jsonError(Response.Status.SERVICE_UNAVAILABLE, "Chat media storage unavailable")
        val peerId = ChatIds.sanitizePeerId(
            session.headers["x-peer-id"] ?: session.parameters["peerId"]?.firstOrNull(),
        )
        if (peerId.isEmpty()) return jsonError(Response.Status.BAD_REQUEST, "peerId is required")
        val allowed = runBlocking { manager.canPeerAccessConversation(convId, peerId) }
        if (!allowed) return jsonError(Response.Status.FORBIDDEN, "Conversation access denied")
        if (runBlocking { manager.isPeerMuted(convId, peerId) }) {
            return jsonError(Response.Status.FORBIDDEN, "You are muted in this group")
        }

        val contentLength = session.headers["content-length"]?.toLongOrNull() ?: -1L
        val maxBytes = settings.maxUploadBytes
        if (contentLength > maxBytes) {
            return jsonError(Response.Status.PAYLOAD_TOO_LARGE, "Media exceeds ${settings.maxUploadMb} MB limit")
        }
        if (contentLength > 0L && !mediaStorage.hasStorageHeadroom(contentLength)) {
            return jsonError(InsufficientStorageStatus, "Device storage limit reached")
        }
        if (!transferSemaphore.tryAcquire(2, TimeUnit.SECONDS)) {
            return jsonError(Response.Status.TOO_MANY_REQUESTS, "Too many concurrent transfers")
        }

        val encodedName = session.headers["x-file-name"] ?: session.parameters["filename"]?.firstOrNull()
        val rawName = runCatching {
            if (encodedName != null) URLDecoder.decode(encodedName, "UTF-8") else null
        }.getOrElse { encodedName }
        val safeName = SecurityValidator.sanitizeFilename(rawName)
        val encodedCaption = session.headers["x-caption"] ?: session.parameters["caption"]?.firstOrNull()
        val caption = runCatching {
            if (encodedCaption != null) URLDecoder.decode(encodedCaption, "UTF-8") else ""
        }.getOrDefault("")
        val encodedTopic = session.headers["x-topic-name"] ?: session.parameters["topicName"]?.firstOrNull()
        val topicName = runCatching {
            if (encodedTopic != null) URLDecoder.decode(encodedTopic, "UTF-8").trim().takeIf { it.isNotEmpty() } else null
        }.getOrNull()
        val senderNameHeader = session.headers["x-sender-name"] ?: session.parameters["senderName"]?.firstOrNull()
        val senderName = ChatIds.sanitizeGuestName(
            runCatching {
                if (senderNameHeader != null) URLDecoder.decode(senderNameHeader, "UTF-8") else null
            }.getOrNull(),
            fallback = sessionManager.activeSessions.value.firstOrNull { it.clientIp == remoteIp }?.displayName ?: "Guest",
        )
        val clientMsgId = session.headers["x-client-msg-id"]?.trim().orEmpty().take(80)
        val replyToId = session.headers["x-reply-to-id"]?.trim()?.takeIf { it.isNotEmpty() }
        val durationMs = session.headers["x-duration-ms"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val isViewOnce = session.headers["x-view-once"]?.equals("true", ignoreCase = true) == true
        val isSilent = session.headers["x-silent"]?.equals("true", ignoreCase = true) == true
        val declaredMsgType = session.headers["x-message-type"]?.uppercase()
        val declaredMime = session.headers["x-mime-type"]?.lowercase().orEmpty()

        val tempFile = mediaStorage.createTempFile()
        var totalRead = 0L
        return try {
            val input = session.inputStream
            val buffer = ByteArray(64 * 1024)
            tempFile.outputStream().use { output ->
                while (true) {
                    val remaining = if (contentLength >= 0L) {
                        (contentLength - totalRead).coerceAtMost(buffer.size.toLong()).toInt()
                    } else {
                        buffer.size
                    }
                    if (remaining <= 0) break
                    val read = input.read(buffer, 0, remaining)
                    if (read <= 0) break
                    totalRead += read
                    if (totalRead > maxBytes) {
                        throw UploadLimitException("Media exceeds ${settings.maxUploadMb} MB limit")
                    }
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
            if (totalRead <= 0L) {
                tempFile.delete()
                return jsonError(Response.Status.BAD_REQUEST, "Empty file")
            }
            if (contentLength > 0L && totalRead < contentLength) {
                tempFile.delete()
                return jsonError(Response.Status.BAD_REQUEST, "Upload interrupted")
            }

            val committed = mediaStorage.commitTempFile(tempFile, safeName)
            val extMime = SecurityValidator.inferSafeMimeType(committed.name)
            val effectiveMime = if (extMime != "application/octet-stream") extMime
            else if (declaredMime.startsWith("image/") || declaredMime.startsWith("video/") || declaredMime.startsWith("audio/")) declaredMime
            else extMime
            val msgType = resolveChatMediaType(declaredMsgType, committed.name, effectiveMime)

            val saved = runBlocking {
                manager.createUploadedMediaMessage(
                    conversationId = convId,
                    clientMsgId = clientMsgId,
                    senderPeerId = peerId,
                    senderName = senderName,
                    messageType = msgType,
                    fileName = committed.name,
                    mimeType = effectiveMime,
                    sizeBytes = committed.length(),
                    localFilePath = committed.absolutePath,
                    caption = caption,
                    durationMs = durationMs,
                    isViewOnce = isViewOnce,
                    replyToMessageId = replyToId,
                    topicName = topicName,
                    isSilent = isSilent,
                )
            } ?: run {
                committed.delete()
                return jsonError(Response.Status.BAD_REQUEST, "Unable to attach media")
            }

            jsonOk(JSONObject().put("message", manager.messageToJson(saved)), Response.Status.CREATED)
        } catch (e: UploadLimitException) {
            tempFile.delete()
            jsonError(Response.Status.PAYLOAD_TOO_LARGE, e.message ?: "File too large")
        } catch (_: Exception) {
            tempFile.delete()
            jsonError(Response.Status.INTERNAL_ERROR, "Upload failed")
        } finally {
            transferSemaphore.release()
        }
    }

    private fun handleChatAttachmentDownload(
        session: IHTTPSession,
        manager: ChatManager,
        attachmentId: String,
        peerId: String,
    ): Response {
        val mediaStorage = chatMediaStorage
            ?: return jsonError(Response.Status.SERVICE_UNAVAILABLE, "Chat media storage unavailable")
        val att = runBlocking { manager.getAttachmentIfAuthorized(attachmentId, peerId) }
            ?: return jsonError(Response.Status.NOT_FOUND, "Attachment not found")
        if (att.isViewOnce && att.viewedByPeer) {
            return jsonError(Response.Status.GONE, "View-once media has expired")
        }
        if (!mediaStorage.isOwnedMediaFile(att.localFilePath)) {
            return jsonError(Response.Status.NOT_FOUND, "Media file unavailable")
        }
        val file = File(att.localFilePath)
        if (!file.exists() || !file.isFile) {
            return jsonError(Response.Status.NOT_FOUND, "Media file missing")
        }
        if (!transferSemaphore.tryAcquire(2, TimeUnit.SECONDS)) {
            return jsonError(Response.Status.TOO_MANY_REQUESTS, "Too many concurrent transfers")
        }
        return try {
            val totalSize = file.length()
            val rangeSpec = parseByteRange(session.headers["range"], totalSize)
            val stream = file.inputStream()
            if (rangeSpec.start > 0L) skipFully(stream, rangeSpec.start)
            val contentLength = if (rangeSpec.isPartial && totalSize > 0L) {
                (rangeSpec.end - rangeSpec.start + 1L).coerceAtLeast(0L)
            } else {
                totalSize
            }
            val trackedStream = TrackedDownloadInputStream(
                delegate = stream,
                maxBytesToRead = contentLength,
                onProgress = {},
                onComplete = { transferSemaphore.release() },
                onAbort = { transferSemaphore.release() },
                control = null,
            )
            val forceDownload = session.parameters["download"]?.firstOrNull() == "1"
            val mime = if (forceDownload) "application/octet-stream" else att.mimeType
            val status = if (rangeSpec.isPartial) Response.Status.PARTIAL_CONTENT else Response.Status.OK
            val resp = newFixedLengthResponse(status, mime, trackedStream, contentLength)
            val disposition = if (forceDownload) "attachment" else "inline"
            resp.addHeader("Content-Disposition", buildContentDisposition(disposition, att.fileName))
            resp.addHeader("Accept-Ranges", "bytes")
            if (rangeSpec.isPartial && totalSize > 0L) {
                resp.addHeader("Content-Range", "bytes ${rangeSpec.start}-${rangeSpec.end}/$totalSize")
            }
            applySecurityHeaders(resp, allowSameOriginFrame = !forceDownload)
            resp
        } catch (e: Exception) {
            transferSemaphore.release()
            throw e
        }
    }

    private fun resolveChatMediaType(declared: String?, fileName: String, mime: String): ChatMessageType {
        if (declared == ChatMessageType.VOICE.name) return ChatMessageType.VOICE
        if (declared == ChatMessageType.GIF.name || fileName.endsWith(".gif", ignoreCase = true) || mime == "image/gif") {
            return ChatMessageType.GIF
        }
        if (mime.startsWith("image/")) return ChatMessageType.IMAGE
        if (mime.startsWith("video/")) return ChatMessageType.VIDEO
        if (mime.startsWith("audio/")) return if (declared == ChatMessageType.VOICE.name) ChatMessageType.VOICE else ChatMessageType.AUDIO
        return ChatMessageType.FILE
    }

    private fun serveWebAsset(uri: String): Response {
        val cleanPath = when {
            uri == "/" || uri.isBlank() -> "web/index.html"
            uri == "/styles.css" -> "web/styles.css"
            uri == "/app.js" -> "web/app.js"
            uri == "/chat.js" -> "web/chat.js"
            uri == "/favicon.svg" -> "web/favicon.svg"
            else -> return jsonError(Response.Status.NOT_FOUND, "Not found")
        }

        val mime = when {
            cleanPath.endsWith(".html") -> "text/html; charset=utf-8"
            cleanPath.endsWith(".css") -> "text/css; charset=utf-8"
            cleanPath.endsWith(".js") -> "application/javascript; charset=utf-8"
            cleanPath.endsWith(".svg") -> "image/svg+xml"
            else -> "application/octet-stream"
        }

        return try {
            val bytes = context.assets.open(cleanPath).use { it.readBytes() }
            val resp = newFixedLengthResponse(Response.Status.OK, mime, bytes.inputStream(), bytes.size.toLong())
            applySecurityHeaders(resp, isHtml = cleanPath.endsWith(".html"))
            resp
        } catch (_: IOException) {
            jsonError(Response.Status.NOT_FOUND, "Asset missing")
        }
    }

    private fun extractSessionToken(session: IHTTPSession): String? {
        session.headers["x-session-token"]?.takeIf { it.isNotBlank() }?.let { return it.trim() }
        val auth = session.headers["authorization"]
        if (!auth.isNullOrBlank() && auth.startsWith("Bearer ", ignoreCase = true)) {
            return auth.substring(7).trim()
        }
        session.parameters["token"]?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { return it.trim() }
        val cookieHeader = session.headers["cookie"] ?: return null
        return cookieHeader.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("ls_session=") }
            ?.substringAfter("ls_session=")
            ?.trim()
    }

    private fun readSmallBody(session: IHTTPSession, maxBytes: Int): String? {
        val len = session.headers["content-length"]?.toIntOrNull() ?: return null
        if (len <= 0 || len > maxBytes) return null
        val buffer = ByteArray(len)
        var offset = 0
        val input = session.inputStream
        while (offset < len) {
            val read = input.read(buffer, offset, len - offset)
            if (read <= 0) break
            offset += read
        }
        return String(buffer, 0, offset, Charsets.UTF_8)
    }

    private fun skipFully(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val skipBuf = ByteArray(8192)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = input.read(skipBuf, 0, minOf(skipBuf.size.toLong(), remaining).toInt())
                if (read <= 0) break
                remaining -= read
            }
        }
    }

    private fun fileToJson(item: SharedFileItem): JSONObject {
        return JSONObject()
            .put("id", item.id)
            .put("name", item.displayName)
            .put("sizeBytes", item.sizeBytes)
            .put("mimeType", item.mimeType)
            .put("origin", item.origin.name)
            .put("addedAtMs", item.addedAtMs)
            .put("previewable", item.isPreviewable)
    }

    private fun textToJson(item: SharedTextItem): JSONObject {
        return JSONObject()
            .put("id", item.id)
            .put("content", item.content)
            .put("sender", item.sender.name)
            .put("senderLabel", item.senderLabel)
            .put("createdAtMs", item.createdAtMs)
    }

    private fun isAllowedRequestOrigin(session: IHTTPSession): Boolean {
        return isAllowedOriginHeaders(
            secFetchSite = session.headers["sec-fetch-site"],
            originHeader = session.headers["origin"],
            hostHeader = session.headers["host"],
            listeningPort = listeningPort,
        )
    }

    data class ByteRangeSpec(
        val start: Long,
        val end: Long,
        val isPartial: Boolean,
    )

    companion object {
        fun parseByteRange(rangeHeader: String?, totalSize: Long): ByteRangeSpec {
            var start = 0L
            var end = (totalSize - 1L).coerceAtLeast(0L)
            var isPartial = false

            if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=") && totalSize > 0L) {
                val spec = rangeHeader.removePrefix("bytes=").substringBefore(',')
                val parts = spec.split('-')
                val reqStart = parts.getOrNull(0)?.toLongOrNull()
                val reqEnd = parts.getOrNull(1)?.toLongOrNull()
                if (reqStart != null) {
                    start = reqStart.coerceIn(0L, end)
                    if (reqEnd != null && reqEnd >= start) {
                        end = reqEnd.coerceAtMost(totalSize - 1L)
                    }
                    isPartial = true
                }
            }
            return ByteRangeSpec(start = start, end = end, isPartial = isPartial)
        }

        fun isAllowedOriginHeaders(
            secFetchSite: String?,
            originHeader: String?,
            hostHeader: String?,
            listeningPort: Int,
        ): Boolean {
            val normalizedFetchSite = secFetchSite?.trim()?.lowercase()
            if (normalizedFetchSite == "cross-site") {
                return false
            }
            val normalizedOrigin = originHeader?.trim()
            if (!normalizedOrigin.isNullOrEmpty()) {
                if (normalizedOrigin.equals("null", ignoreCase = true)) {
                    return false
                }
                val originUri = runCatching { URI(normalizedOrigin) }.getOrNull() ?: return false
                val originHost = originUri.host?.trim('[', ']')?.lowercase() ?: return false
                val originPort = if (originUri.port > 0) originUri.port else if (originUri.scheme == "https") 443 else 80

                val normalizedHost = hostHeader?.trim()
                if (!normalizedHost.isNullOrEmpty()) {
                    val parsedHost = runCatching { URI("http://$normalizedHost") }.getOrNull() ?: return false
                    val expectedHost = parsedHost.host?.trim('[', ']')?.lowercase() ?: return false
                    val expectedPort = if (parsedHost.port > 0) parsedHost.port else listeningPort
                    if (originHost != expectedHost || originPort != expectedPort) {
                        return false
                    }
                } else if (originPort != listeningPort) {
                    return false
                }
            }
            return true
        }
    }

    private fun jsonOk(
        json: JSONObject,
        status: Response.Status = Response.Status.OK,
    ): Response {
        val resp = newFixedLengthResponse(status, "application/json; charset=utf-8", json.toString())
        applySecurityHeaders(resp)
        return resp
    }

    private fun jsonError(status: Response.IStatus, message: String): Response {
        val json = JSONObject().put("error", message)
        val resp = newFixedLengthResponse(status, "application/json; charset=utf-8", json.toString())
        applySecurityHeaders(resp)
        return resp
    }

    private object InsufficientStorageStatus : Response.IStatus {
        override fun getDescription(): String = "507 Insufficient Storage"
        override fun getRequestStatus(): Int = 507
    }

    private fun applySecurityHeaders(
        response: Response,
        isHtml: Boolean = false,
        allowSameOriginFrame: Boolean = false,
    ) {
        response.addHeader("X-Content-Type-Options", "nosniff")
        response.addHeader("X-Frame-Options", if (allowSameOriginFrame) "SAMEORIGIN" else "DENY")
        response.addHeader("Referrer-Policy", "no-referrer")
        response.addHeader("Cache-Control", if (isHtml) "no-cache" else "no-store")
        if (isHtml) {
            response.addHeader(
                "Content-Security-Policy",
                "default-src 'self'; img-src 'self' blob: data:; media-src 'self' blob:; style-src 'self' 'unsafe-inline'; script-src 'self'; connect-src 'self' ws: wss:; frame-ancestors 'none';",
            )
        } else if (allowSameOriginFrame) {
            response.addHeader("Content-Security-Policy", "frame-ancestors 'self';")
        }
    }

    private class InterruptedUploadException(message: String) : IOException(message)
    private class UploadLimitException(message: String) : IOException(message)
    private class StorageFullException(message: String) : IOException(message)

    private class LocalTempFileManager(
        private val tempDir: File,
    ) : TempFileManager {
        private val createdFiles = Collections.synchronizedList(mutableListOf<LocalTempFile>())

        override fun clear() {
            synchronized(createdFiles) {
                createdFiles.forEach { runCatching { it.delete() } }
                createdFiles.clear()
            }
        }

        override fun createTempFile(filenameHint: String?): TempFile {
            tempDir.mkdirs()
            val file = LocalTempFile(tempDir)
            createdFiles.add(file)
            return file
        }
    }

    private class LocalTempFile(tempDir: File) : TempFile {
        private val file: File = File.createTempFile("ls_mp_", ".tmp", tempDir)
        private var out: OutputStream? = null

        override fun delete() {
            runCatching { out?.close() }
            out = null
            if (file.exists() && !file.delete()) {
                throw IOException("Could not delete temp file: ${file.name}")
            }
        }

        override fun getName(): String = file.absolutePath

        override fun open(): OutputStream {
            val stream = FileOutputStream(file)
            out = stream
            return stream
        }
    }

    private class BoundedAsyncRunner(
        private val executor: ExecutorService,
    ) : AsyncRunner {
        private val running = Collections.synchronizedList(mutableListOf<ClientHandler>())

        override fun closeAll() {
            synchronized(running) {
                running.toList().forEach { runCatching { it.close() } }
                running.clear()
            }
        }

        override fun closed(clientHandler: ClientHandler) {
            running.remove(clientHandler)
        }

        override fun exec(code: ClientHandler) {
            running.add(code)
            try {
                executor.execute(code)
            } catch (_: Exception) {
                running.remove(code)
                runCatching { code.close() }
            }
        }
    }

    private fun buildContentDisposition(disposition: String, rawName: String): String {
        val sanitized = SecurityValidator.sanitizeFilename(rawName)
        val asciiFallback = sanitized
            .map { ch -> if (ch.code in 32..126 && ch != '"' && ch != '\\' && ch != ';') ch else '_' }
            .joinToString("")
            .ifBlank { "shared_file" }
        val utf8Encoded = URLEncoder.encode(sanitized, "UTF-8").replace("+", "%20")
        return "$disposition; filename=\"$asciiFallback\"; filename*=UTF-8''$utf8Encoded"
    }

    private class TrackedDownloadInputStream(
        delegate: InputStream,
        private val maxBytesToRead: Long,
        private val onProgress: (Long) -> Unit,
        private val onComplete: (Long) -> Unit,
        private val onAbort: (String) -> Unit,
        private val control: TransferManager.TransferControl?,
    ) : FilterInputStream(delegate) {

        private var bytesRead = 0L
        private var finished = false
        private var eofReached = false

        override fun read(): Int {
            if (control?.cancelled?.get() == true) throw IOException("Transfer cancelled")
            if (maxBytesToRead >= 0L && bytesRead >= maxBytesToRead) {
                eofReached = true
                return -1
            }
            val b = super.read()
            if (b != -1) {
                bytesRead++
                onProgress(bytesRead)
            } else {
                eofReached = true
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (control?.cancelled?.get() == true) throw IOException("Transfer cancelled")
            if (maxBytesToRead >= 0L && bytesRead >= maxBytesToRead) {
                eofReached = true
                return -1
            }
            val toRead = if (maxBytesToRead >= 0L) {
                minOf(len.toLong(), maxBytesToRead - bytesRead).toInt()
            } else len
            val count = super.read(b, off, toRead)
            if (count > 0) {
                bytesRead += count
                onProgress(bytesRead)
            } else if (count == -1) {
                eofReached = true
            }
            return count
        }

        override fun close() {
            try {
                super.close()
            } finally {
                if (!finished) {
                    finished = true
                    if (control?.cancelled?.get() == true) {
                        onAbort("Cancelled")
                    } else if ((maxBytesToRead >= 0L && bytesRead >= maxBytesToRead) || (maxBytesToRead < 0L && eofReached)) {
                        onComplete(bytesRead)
                    } else {
                        onAbort("Interrupted")
                    }
                }
            }
        }
    }
}
