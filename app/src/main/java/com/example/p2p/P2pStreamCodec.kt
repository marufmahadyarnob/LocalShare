package com.example.p2p

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.model.SharedFileItem
import com.example.security.SecurityValidator
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

object P2pStreamCodec {

    const val BUFFER_SIZE_BYTES = 64 * 1024
    const val OP_UPLOAD = "UPLOAD"
    const val OP_DOWNLOAD = "DOWNLOAD"
    const val OP_CHAT_MEDIA_UPLOAD = "CHAT_MEDIA_UPLOAD"
    const val OP_CHAT_MEDIA_DOWNLOAD = "CHAT_MEDIA_DOWNLOAD"
    const val TYPE_STREAM_HEADER = "STREAM_HEADER"
    const val TYPE_STREAM_ACK = "STREAM_ACK"
    const val TYPE_STREAM_COMMIT = "STREAM_COMMIT"
    const val TYPE_STREAM_FINAL = "STREAM_FINAL"

    @Throws(IOException::class)
    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUFFER_SIZE_BYTES)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return bytesToHex(digest.digest())
    }

    @Throws(IOException::class)
    fun skipAndDigest(input: InputStream, bytesToSkip: Long, digest: MessageDigest?) {
        if (bytesToSkip <= 0L) return
        val buf = ByteArray(BUFFER_SIZE_BYTES)
        var remaining = bytesToSkip
        while (remaining > 0L) {
            val chunk = minOf(remaining, buf.size.toLong()).toInt()
            val read = input.read(buf, 0, chunk)
            if (read < 0) {
                throw IOException("Unexpected EOF while advancing source stream to offset $bytesToSkip")
            }
            if (read > 0) {
                digest?.update(buf, 0, read)
                remaining -= read.toLong()
            }
        }
    }

    fun bytesToHex(bytes: ByteArray): String {
        val hexChars = CharArray(bytes.size * 2)
        val digits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hexChars[i * 2] = digits[v ushr 4]
            hexChars[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hexChars)
    }

    fun openSourceStream(context: Context, source: P2pTransferSource): InputStream? {
        source.localFile?.let { file ->
            if (file.exists() && file.isFile) {
                return runCatching { FileInputStream(file) }.getOrNull()
            }
        }
        source.uri?.let { uri ->
            return runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
        }
        return null
    }

    fun resolveSourceFromUri(context: Context, uri: Uri): P2pTransferSource? {
        return try {
            var rawName: String? = null
            var size = -1L
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) rawName = cursor.getString(nameIdx)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
            if (size < 0L) {
                size = runCatching {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
                }.getOrDefault(0L).coerceAtLeast(0L)
            }
            val safeName = SecurityValidator.sanitizeFilename(rawName)
            val mime = context.contentResolver.getType(uri)
                ?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                ?: SecurityValidator.inferSafeMimeType(safeName)
            P2pTransferSource(
                displayName = safeName,
                sizeBytes = size,
                mimeType = mime,
                uri = uri,
            )
        } catch (_: Exception) {
            null
        }
    }

    fun encodeFileListResponse(files: List<SharedFileItem>): JSONObject {
        val arr = JSONArray()
        for (item in files) {
            if (item.isArchived) continue
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("name", item.displayName)
                    .put("size", item.sizeBytes)
                    .put("mime", item.mimeType)
                    .put("addedAt", item.addedAtMs),
            )
        }
        return JSONObject().put("files", arr)
    }

    fun decodeFileListResponse(payload: JSONObject): List<P2pRemoteFileItem> {
        val arr = payload.optJSONArray("files") ?: return emptyList()
        val result = ArrayList<P2pRemoteFileItem>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            val name = SecurityValidator.sanitizeFilename(obj.optString("name", ""))
            val size = obj.optLong("size", 0L).coerceAtLeast(0L)
            val mime = obj.optString("mime", SecurityValidator.inferSafeMimeType(name))
            val addedAt = obj.optLong("addedAt", 0L)
            if (id.isNotBlank()) {
                result.add(
                    P2pRemoteFileItem(
                        fileId = id,
                        displayName = name,
                        sizeBytes = size,
                        mimeType = mime,
                        addedAtMs = addedAt,
                    ),
                )
            }
        }
        return result
    }

    fun encodeFileOffer(items: List<SharedFileItem>): JSONObject {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("name", item.displayName)
                    .put("size", item.sizeBytes)
                    .put("mime", item.mimeType)
                    .put("addedAt", item.addedAtMs),
            )
        }
        return JSONObject().put("offers", arr)
    }

    fun decodeFileOffer(payload: JSONObject): List<P2pRemoteFileItem> {
        val arr = payload.optJSONArray("offers") ?: return emptyList()
        val result = ArrayList<P2pRemoteFileItem>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            val name = SecurityValidator.sanitizeFilename(obj.optString("name", ""))
            val size = obj.optLong("size", 0L).coerceAtLeast(0L)
            val mime = obj.optString("mime", SecurityValidator.inferSafeMimeType(name))
            val addedAt = obj.optLong("addedAt", 0L)
            if (id.isNotBlank()) {
                result.add(
                    P2pRemoteFileItem(
                        fileId = id,
                        displayName = name,
                        sizeBytes = size,
                        mimeType = mime,
                        addedAtMs = addedAt,
                    ),
                )
            }
        }
        return result
    }
}
