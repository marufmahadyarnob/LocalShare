package com.example.storage

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.domain.model.FileOrigin
import com.example.domain.model.PendingUploadItem
import com.example.domain.model.SharedFileItem
import com.example.security.SecurityValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class FileManager(private val context: Context) {

    companion object {
        const val MAX_TOTAL_STORAGE_BYTES = 4L * 1024L * 1024L * 1024L // 4 GB cap for app-managed uploads
        const val MIN_FREE_SPACE_RESERVE_BYTES = 100L * 1024L * 1024L // Keep at least 100 MB device free
    }

    val uploadsDir: File = File(context.filesDir, "shared_uploads").apply { mkdirs() }
    val tempDir: File = File(context.cacheDir, "upload_tmp").apply { mkdirs() }

    private val prefs = context.getSharedPreferences("localshare_file_flags", Context.MODE_PRIVATE)
    private val pinnedKeys = prefs.getStringSet("pinned", emptySet())?.toMutableSet() ?: mutableSetOf()
    private val archivedKeys = prefs.getStringSet("archived", emptySet())?.toMutableSet() ?: mutableSetOf()

    private val itemsMap = ConcurrentHashMap<String, SharedFileItem>()
    private val _files = MutableStateFlow<List<SharedFileItem>>(emptyList())
    val files: StateFlow<List<SharedFileItem>> = _files.asStateFlow()

    private val pendingMap = ConcurrentHashMap<String, PendingUploadItem>()
    private val _pendingUploads = MutableStateFlow<List<PendingUploadItem>>(emptyList())
    val pendingUploads: StateFlow<List<PendingUploadItem>> = _pendingUploads.asStateFlow()

    init {
        cleanupTempFiles()
        scanExistingUploads()
    }

    private fun scanExistingUploads() {
        val existing = uploadsDir.listFiles()?.filter { it.isFile } ?: emptyList()
        for (file in existing) {
            val id = stableFileId(file.name)
            val mime = SecurityValidator.inferSafeMimeType(file.name)
            val flagKey = flagKeyFor(FileOrigin.CLIENT_UPLOADED, file.name, null)
            itemsMap[id] = SharedFileItem(
                id = id,
                displayName = file.name,
                sizeBytes = file.length(),
                mimeType = mime,
                origin = FileOrigin.CLIENT_UPLOADED,
                addedAtMs = file.lastModified(),
                localFilePath = file.absolutePath,
                isPreviewable = SecurityValidator.isPreviewableExtension(file.name),
                isPinned = flagKey in pinnedKeys,
                isArchived = flagKey in archivedKeys,
            )
        }
        emitSorted()
    }

    fun stagePendingUpload(tempFile: File, rawFilename: String?, clientIp: String): PendingUploadItem {
        val safeName = SecurityValidator.sanitizeFilename(rawFilename)
        val item = PendingUploadItem(
            id = UUID.randomUUID().toString(),
            displayName = safeName,
            sizeBytes = tempFile.length(),
            clientIp = clientIp,
            tempFilePath = tempFile.absolutePath,
            receivedAtMs = System.currentTimeMillis(),
        )
        pendingMap[item.id] = item
        emitPending()
        return item
    }

    fun approvePendingUpload(id: String): SharedFileItem? {
        val pending = pendingMap.remove(id) ?: return null
        emitPending()
        val tempFile = File(pending.tempFilePath)
        if (!tempFile.exists()) return null
        return commitUploadedFile(tempFile, pending.displayName)
    }

    fun rejectPendingUpload(id: String): Boolean {
        val pending = pendingMap.remove(id) ?: return false
        emitPending()
        runCatching {
            val file = File(pending.tempFilePath).canonicalFile
            if (file.toPath().startsWith(tempDir.canonicalFile.toPath())) {
                file.delete()
            }
        }
        return true
    }

    private fun emitPending() {
        _pendingUploads.value = pendingMap.values.sortedByDescending { it.receivedAtMs }
    }

    fun cleanupTempFiles(): Int {
        pendingMap.clear()
        emitPending()
        var count = 0
        tempDir.listFiles()?.forEach { file ->
            if (runCatching { file.delete() }.getOrDefault(false)) {
                count++
            }
        }
        return count
    }

    fun cleanupOrphanedTempFiles(): Int {
        val activePendingPaths = pendingMap.values.map { it.tempFilePath }.toSet()
        var count = 0
        tempDir.listFiles()?.forEach { file ->
            if (file.absolutePath !in activePendingPaths && runCatching { file.delete() }.getOrDefault(false)) {
                count++
            }
        }
        return count
    }

    fun currentManagedStorageBytes(): Long {
        val uploadsSize = uploadsDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        val tempSize = tempDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        return uploadsSize + tempSize
    }

    fun hasStorageHeadroom(incomingBytes: Long): Boolean {
        val safeIncoming = incomingBytes.coerceAtLeast(0L)
        if (currentManagedStorageBytes() + safeIncoming > MAX_TOTAL_STORAGE_BYTES) {
            return false
        }
        val usable = runCatching { uploadsDir.usableSpace }.getOrDefault(Long.MAX_VALUE)
        return usable - safeIncoming >= MIN_FREE_SPACE_RESERVE_BYTES
    }

    fun createTempUploadFile(): File {
        tempDir.mkdirs()
        return File(tempDir, "part_${UUID.randomUUID()}.tmp")
    }

    fun commitUploadedFile(tempFile: File, rawFilename: String?): SharedFileItem {
        uploadsDir.mkdirs()
        val destFile = SecurityValidator.resolveUniqueFile(uploadsDir, rawFilename)
        if (!tempFile.renameTo(destFile)) {
            tempFile.inputStream().use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            tempFile.delete()
        }
        val item = SharedFileItem(
            id = stableFileId(destFile.name + "_" + System.nanoTime()),
            displayName = destFile.name,
            sizeBytes = destFile.length(),
            mimeType = SecurityValidator.inferSafeMimeType(destFile.name),
            origin = FileOrigin.CLIENT_UPLOADED,
            addedAtMs = System.currentTimeMillis(),
            localFilePath = destFile.absolutePath,
            isPreviewable = SecurityValidator.isPreviewableExtension(destFile.name),
        )
        itemsMap[item.id] = item
        emitSorted()
        return item
    }

    suspend fun addHostSafUris(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        var addedCount = 0
        for (uri in uris) {
            try {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                } catch (_: SecurityException) {
                    // Photo Picker or transient SAF URIs are still readable while process is alive
                }

                val (rawName, sizeBytes) = queryUriMetadata(uri)
                val safeName = SecurityValidator.sanitizeFilename(rawName)
                val duplicate = itemsMap.values.any { it.uriString == uri.toString() }
                if (duplicate) continue

                val id = UUID.randomUUID().toString()
                val item = SharedFileItem(
                    id = id,
                    displayName = safeName,
                    sizeBytes = sizeBytes,
                    mimeType = SecurityValidator.inferSafeMimeType(safeName),
                    origin = FileOrigin.HOST_SHARED,
                    addedAtMs = System.currentTimeMillis(),
                    uriString = uri.toString(),
                    isPreviewable = SecurityValidator.isPreviewableExtension(safeName),
                )
                itemsMap[id] = item
                addedCount++
            } catch (_: Exception) {
                // Skip unreadable URI safely
            }
        }
        if (addedCount > 0) emitSorted()
        addedCount
    }

    private fun queryUriMetadata(uri: Uri): Pair<String?, Long> {
        var displayName: String? = null
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        if (size < 0L) {
            size = runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
            }.getOrDefault(0L).coerceAtLeast(0L)
        }
        return displayName to size
    }

    fun getFileById(id: String): SharedFileItem? = itemsMap[id]

    fun listFiles(query: String? = null): List<SharedFileItem> {
        val active = _files.value.filter { !it.isArchived }
        if (query.isNullOrBlank()) return active
        val needle = query.trim().lowercase()
        return active.filter { it.displayName.lowercase().contains(needle) }
    }

    @Synchronized
    fun togglePinFile(id: String): SharedFileItem? {
        val current = itemsMap[id] ?: return null
        val updated = current.copy(isPinned = !current.isPinned)
        itemsMap[id] = updated
        val key = flagKeyFor(updated.origin, updated.displayName, updated.uriString)
        if (updated.isPinned) pinnedKeys.add(key) else pinnedKeys.remove(key)
        persistFlags()
        emitSorted()
        return updated
    }

    @Synchronized
    fun toggleArchiveFile(id: String): SharedFileItem? {
        val current = itemsMap[id] ?: return null
        val nowArchived = !current.isArchived
        val updated = current.copy(
            isArchived = nowArchived,
            isPinned = if (nowArchived) false else current.isPinned,
        )
        itemsMap[id] = updated
        val key = flagKeyFor(updated.origin, updated.displayName, updated.uriString)
        if (updated.isArchived) archivedKeys.add(key) else archivedKeys.remove(key)
        if (!updated.isPinned) pinnedKeys.remove(key)
        persistFlags()
        emitSorted()
        return updated
    }

    fun openInputStream(item: SharedFileItem): InputStream? {
        return when (item.origin) {
            FileOrigin.CLIENT_UPLOADED -> {
                val path = item.localFilePath ?: return null
                val file = File(path).canonicalFile
                val base = uploadsDir.canonicalFile
                if (!file.toPath().startsWith(base.toPath()) || !file.exists() || !file.isFile) {
                    null
                } else {
                    FileInputStream(file)
                }
            }
            FileOrigin.HOST_SHARED -> {
                val uriStr = item.uriString ?: return null
                runCatching {
                    context.contentResolver.openInputStream(Uri.parse(uriStr))
                }.getOrNull()
            }
        }
    }

    fun resolveActualSize(item: SharedFileItem): Long {
        return when (item.origin) {
            FileOrigin.CLIENT_UPLOADED -> {
                val path = item.localFilePath ?: return item.sizeBytes
                File(path).takeIf { it.exists() }?.length() ?: item.sizeBytes
            }
            FileOrigin.HOST_SHARED -> item.sizeBytes
        }
    }

    suspend fun exportFileToUri(item: SharedFileItem, destinationUri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val input = openInputStream(item) ?: return@withContext false
                val output = context.contentResolver.openOutputStream(destinationUri)
                    ?: run {
                        input.close()
                        return@withContext false
                    }
                input.use { src ->
                    output.use { dst ->
                        src.copyTo(dst, bufferSize = 64 * 1024)
                    }
                }
                true
            } catch (_: Exception) {
                false
            }
        }

    fun openFile(item: SharedFileItem): Boolean {
        val uri: Uri = when (item.origin) {
            FileOrigin.CLIENT_UPLOADED -> {
                val path = item.localFilePath ?: return false
                val file = File(path).canonicalFile
                val base = uploadsDir.canonicalFile
                if (!file.toPath().startsWith(base.toPath()) || !file.exists() || !file.isFile) {
                    return false
                }
                runCatching {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }.getOrNull() ?: return false
            }
            FileOrigin.HOST_SHARED -> {
                item.uriString?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return false
            }
        }

        val mime = item.mimeType
            .takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
            ?: "*/*"

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(viewIntent)
            true
        } catch (_: ActivityNotFoundException) {
            val fallbackIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(
                    Intent.createChooser(fallbackIntent, item.displayName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            } catch (_: Exception) {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun shareFiles(items: List<SharedFileItem>): Boolean {
        if (items.isEmpty()) return false
        val uris = ArrayList<Uri>(items.size)
        val mimeTypes = mutableListOf<String>()

        for (item in items) {
            val uri: Uri? = when (item.origin) {
                FileOrigin.CLIENT_UPLOADED -> {
                    val path = item.localFilePath ?: continue
                    val file = File(path).canonicalFile
                    val base = uploadsDir.canonicalFile
                    if (!file.toPath().startsWith(base.toPath()) || !file.exists() || !file.isFile) {
                        null
                    } else {
                        runCatching {
                            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        }.getOrNull()
                    }
                }
                FileOrigin.HOST_SHARED -> {
                    item.uriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
                }
            }
            if (uri != null) {
                uris.add(uri)
                mimeTypes.add(
                    item.mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                        ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
                        ?: "*/*"
                )
            }
        }

        if (uris.isEmpty()) return false

        val commonMime = when {
            mimeTypes.size == 1 -> mimeTypes.first()
            mimeTypes.all { it.startsWith("image/") } -> "image/*"
            mimeTypes.all { it.startsWith("video/") } -> "video/*"
            mimeTypes.all { it.startsWith("audio/") } -> "audio/*"
            else -> "*/*"
        }

        val shareIntent = if (uris.size == 1) {
            val singleUri = uris.first()
            Intent(Intent.ACTION_SEND).apply {
                type = commonMime
                putExtra(Intent.EXTRA_STREAM, singleUri)
                clipData = ClipData.newUri(context.contentResolver, items.first().displayName, singleUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val clip = ClipData.newUri(context.contentResolver, items.first().displayName, uris.first())
            for (i in 1 until uris.size) {
                clip.addItem(ClipData.Item(uris[i]))
            }
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = commonMime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        val chooserTitle = if (items.size == 1) items.first().displayName else "Share ${items.size} files"
        return try {
            context.startActivity(
                Intent.createChooser(shareIntent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun renameFile(id: String, rawNewName: String): SharedFileItem? {
        val current = itemsMap[id] ?: return null
        val sanitized = SecurityValidator.sanitizeFilename(rawNewName)
        if (sanitized.isBlank() || sanitized == current.displayName) return current

        val updated = when (current.origin) {
            FileOrigin.CLIENT_UPLOADED -> {
                val oldPath = current.localFilePath ?: return null
                val oldFile = File(oldPath).canonicalFile
                val base = uploadsDir.canonicalFile
                if (!oldFile.toPath().startsWith(base.toPath()) || !oldFile.exists() || !oldFile.isFile) {
                    return null
                }
                val destFile = SecurityValidator.resolveUniqueFile(uploadsDir, sanitized)
                if (oldFile.canonicalFile != destFile.canonicalFile) {
                    val moved = oldFile.renameTo(destFile)
                    if (!moved) {
                        val copied = runCatching {
                            oldFile.inputStream().use { input ->
                                destFile.outputStream().use { output ->
                                    input.copyTo(output, bufferSize = 64 * 1024)
                                }
                            }
                            oldFile.delete()
                            true
                        }.getOrDefault(false)
                        if (!copied) return null
                    }
                }
                val oldKey = flagKeyFor(current.origin, current.displayName, current.uriString)
                val newKey = flagKeyFor(current.origin, destFile.name, current.uriString)
                var flagsChanged = false
                if (pinnedKeys.remove(oldKey)) {
                    pinnedKeys.add(newKey)
                    flagsChanged = true
                }
                if (archivedKeys.remove(oldKey)) {
                    archivedKeys.add(newKey)
                    flagsChanged = true
                }
                if (flagsChanged) persistFlags()

                current.copy(
                    displayName = destFile.name,
                    localFilePath = destFile.absolutePath,
                    mimeType = SecurityValidator.inferSafeMimeType(destFile.name),
                    isPreviewable = SecurityValidator.isPreviewableExtension(destFile.name),
                )
            }
            FileOrigin.HOST_SHARED -> {
                val inferredMime = SecurityValidator.inferSafeMimeType(sanitized)
                val finalMime = if (inferredMime == "application/octet-stream" && !sanitized.contains('.')) {
                    current.mimeType
                } else {
                    inferredMime
                }
                current.copy(
                    displayName = sanitized,
                    mimeType = finalMime,
                    isPreviewable = SecurityValidator.isPreviewableExtension(sanitized),
                )
            }
        }

        itemsMap[id] = updated
        emitSorted()
        return updated
    }

    fun deleteFile(id: String): Boolean {
        val item = itemsMap.remove(id) ?: return false
        val key = flagKeyFor(item.origin, item.displayName, item.uriString)
        if (pinnedKeys.remove(key) or archivedKeys.remove(key)) {
            persistFlags()
        }
        if (item.origin == FileOrigin.CLIENT_UPLOADED) {
            item.localFilePath?.let { path ->
                runCatching {
                    val file = File(path).canonicalFile
                    if (file.toPath().startsWith(uploadsDir.canonicalFile.toPath())) {
                        file.delete()
                    }
                }
            }
        }
        emitSorted()
        return true
    }

    fun deleteAllUnpinnedUnarchived(originFilter: FileOrigin? = null): Int {
        val targets = itemsMap.values.filter { item ->
            !item.isPinned &&
                !item.isArchived &&
                (originFilter == null || item.origin == originFilter)
        }
        var count = 0
        for (item in targets) {
            if (deleteFile(item.id)) count++
        }
        return count
    }

    fun deleteFiles(ids: Set<String>): Int {
        var count = 0
        for (id in ids) {
            if (deleteFile(id)) count++
        }
        return count
    }

    suspend fun exportAllFilesToTree(treeUri: Uri, originFilter: FileOrigin? = null): Int =
        withContext(Dispatchers.IO) {
            val targets = _files.value.filter { item ->
                !item.isArchived && (originFilter == null || item.origin == originFilter)
            }
            if (targets.isEmpty()) return@withContext 0

            val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                ?: return@withContext 0
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

            var exported = 0
            for (item in targets) {
                try {
                    val mime = item.mimeType.ifBlank { "application/octet-stream" }
                    val destUri = DocumentsContract.createDocument(
                        context.contentResolver,
                        parentDocUri,
                        mime,
                        item.displayName,
                    ) ?: continue

                    val ok = exportFileToUri(item, destUri)
                    if (ok) exported++
                } catch (_: Exception) {
                    // Continue exporting remaining files
                }
            }
            exported
        }

    fun clearAllReceivedUploads(): Int {
        val toRemove = itemsMap.values.filter { it.origin == FileOrigin.CLIENT_UPLOADED }
        var count = 0
        for (item in toRemove) {
            if (deleteFile(item.id)) count++
        }
        cleanupTempFiles()
        return count
    }

    private fun flagKeyFor(origin: FileOrigin, displayName: String, uriString: String?): String {
        return if (origin == FileOrigin.CLIENT_UPLOADED) "file:$displayName" else "uri:${uriString ?: displayName}"
    }

    private fun persistFlags() {
        prefs.edit()
            .putStringSet("pinned", pinnedKeys.toSet())
            .putStringSet("archived", archivedKeys.toSet())
            .apply()
    }

    private fun emitSorted() {
        _files.value = itemsMap.values.sortedWith(
            compareByDescending<SharedFileItem> { it.isPinned && !it.isArchived }
                .thenByDescending { it.addedAtMs }
        )
    }

    private fun stableFileId(seed: String): String {
        return UUID.nameUUIDFromBytes(seed.toByteArray(Charsets.UTF_8)).toString()
    }
}
