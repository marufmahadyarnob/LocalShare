package com.example.chat.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.example.security.SecurityValidator
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

class ChatMediaStorage(context: Context) {

    val mediaDir: File = File(context.filesDir, "chat_media").apply { mkdirs() }
    val tempDir: File = File(context.cacheDir, "chat_tmp").apply { mkdirs() }

    init {
        cleanupTempFiles()
    }

    fun resolveSafeMediaFile(rawName: String?): File {
        mediaDir.mkdirs()
        return SecurityValidator.resolveUniqueFile(mediaDir, rawName)
    }

    fun createTempFile(): File {
        tempDir.mkdirs()
        return File(tempDir, "chat_${UUID.randomUUID()}.tmp")
    }

    fun hasStorageHeadroom(incomingBytes: Long): Boolean {
        return runCatching {
            val stat = StatFs(mediaDir.absolutePath)
            val reserve = 32L * 1024L * 1024L
            stat.availableBytes > incomingBytes + reserve
        }.getOrDefault(true)
    }

    fun commitTempFile(tempFile: File, rawFileName: String?): File {
        val safeName = SecurityValidator.sanitizeFilename(rawFileName)
        val target = resolveSafeMediaFile(safeName)
        if (!tempFile.renameTo(target)) {
            tempFile.inputStream().use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            tempFile.delete()
        }
        return target
    }

    fun copyOwnedFile(sourcePath: String, rawFileName: String?): File? {
        val mediaBase = mediaDir.canonicalFile.toPath()
        return runCatching {
            val src = File(sourcePath).canonicalFile
            if (!src.exists() || !src.toPath().startsWith(mediaBase)) return@runCatching null
            val dst = resolveSafeMediaFile(rawFileName ?: src.name)
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            dst
        }.getOrNull()
    }

    data class ImportedUriFile(
        val file: File,
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long,
    )

    fun importFromUri(
        contentResolver: ContentResolver,
        uri: Uri,
        maxBytes: Long,
        fallbackName: String = "attachment",
    ): ImportedUriFile? {
        var displayName = fallbackName
        var declaredSize = -1L
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            declaredSize = cursor.getLong(sizeIdx)
                        }
                    }
                }
        }
        if (declaredSize > maxBytes || (declaredSize > 0L && !hasStorageHeadroom(declaredSize))) {
            return null
        }

        val safeName = SecurityValidator.sanitizeFilename(displayName)
        val temp = createTempFile()
        var copied = 0L
        val success = runCatching {
            val stream = contentResolver.openInputStream(uri) ?: return@runCatching false
            stream.use { input ->
                temp.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        copied += read
                        if (copied > maxBytes) return@runCatching false
                        output.write(buf, 0, read)
                    }
                    output.flush()
                }
            }
            true
        }.getOrDefault(false)

        if (!success || copied <= 0L) {
            temp.delete()
            return null
        }

        val committed = commitTempFile(temp, safeName)
        val mimeFromExt = SecurityValidator.inferSafeMimeType(committed.name)
        val resolverMime = contentResolver.getType(uri)?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
        val mime = if (mimeFromExt != "application/octet-stream") mimeFromExt else (resolverMime ?: mimeFromExt)

        return ImportedUriFile(
            file = committed,
            displayName = committed.name,
            mimeType = mime,
            sizeBytes = committed.length(),
        )
    }

    fun isOwnedMediaFile(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return runCatching {
            val mediaBase = mediaDir.canonicalFile.toPath()
            val file = File(path).canonicalFile
            file.exists() && file.toPath().startsWith(mediaBase)
        }.getOrDefault(false)
    }

    fun deleteOwnedFiles(paths: List<String>): Int {
        val mediaBase = mediaDir.canonicalFile.toPath()
        val tempBase = tempDir.canonicalFile.toPath()
        var deleted = 0
        for (raw in paths) {
            runCatching {
                val file = File(raw).canonicalFile
                val path = file.toPath()
                if ((path.startsWith(mediaBase) || path.startsWith(tempBase)) && file.exists() && file.delete()) {
                    deleted++
                }
            }
        }
        return deleted
    }

    fun cleanupTempFiles(): Int {
        var count = 0
        tempDir.listFiles()?.forEach { file ->
            if (runCatching { file.delete() }.getOrDefault(false)) {
                count++
            }
        }
        return count
    }
}
