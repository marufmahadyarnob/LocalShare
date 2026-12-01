package com.example.security

import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object SecurityValidator {

    private const val MAX_FILENAME_LENGTH = 180
    private val UNSAFE_CHAR_REGEX = Regex("[\\p{Cntrl}\\\\<>:\"|?*]")

    private val SAFE_EXTENSION_MIME = mapOf(
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "heic" to "image/heic",
        "txt" to "text/plain; charset=utf-8",
        "md" to "text/plain; charset=utf-8",
        "csv" to "text/csv; charset=utf-8",
        "json" to "application/json; charset=utf-8",
        "log" to "text/plain; charset=utf-8",
        "yaml" to "text/plain; charset=utf-8",
        "yml" to "text/plain; charset=utf-8",
        "pdf" to "application/pdf",
        "mp4" to "video/mp4",
        "webm" to "video/webm",
        "mov" to "video/quicktime",
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "m4a" to "audio/mp4",
        "zip" to "application/zip",
        "7z" to "application/x-7z-compressed",
        "tar" to "application/x-tar",
        "gz" to "application/gzip",
        "rar" to "application/vnd.rar",
        "apk" to "application/vnd.android.package-archive",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    )

    private val PREVIEWABLE_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "gif",
        "txt", "md", "csv", "json", "log",
        "pdf",
        "mp4", "webm",
        "mp3", "wav", "ogg", "m4a",
    )

    /**
     * Allows only private LAN, link-local, and loopback IPv4/IPv6 addresses.
     * Blocks public/internet addresses from reaching the embedded server.
     */
    fun isLocalNetworkIp(rawIp: String?): Boolean {
        if (rawIp.isNullOrBlank()) return false
        val trimmed = rawIp.trim().substringBefore('%')
        val cleaned = if (trimmed.startsWith("::ffff:", ignoreCase = true)) {
            trimmed.substring(7)
        } else {
            trimmed
        }
        if (cleaned == "127.0.0.1" || cleaned == "::1" || cleaned == "0:0:0:0:0:0:0:1") {
            return true
        }
        return try {
            val addr = InetAddress.getByName(cleaned)
            if (addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress) {
                return true
            }
            if (addr is Inet4Address) {
                val b = addr.address
                val b0 = b[0].toInt() and 0xFF
                val b1 = b[1].toInt() and 0xFF
                // 10.0.0.0/8
                if (b0 == 10) return true
                // 172.16.0.0/12
                if (b0 == 172 && b1 in 16..31) return true
                // 192.168.0.0/16
                if (b0 == 192 && b1 == 168) return true
                // 169.254.0.0/16 link-local
                if (b0 == 169 && b1 == 254) return true
                // Carrier-grade NAT / local hotspot ranges 100.64.0.0/10 sometimes used by tethering
                if (b0 == 100 && b1 in 64..127) return true
            } else {
                // RFC 4193 Unique Local IPv6 Unicast (fc00::/7) used on local Wi-Fi/Hotspot SLAAC
                val b = addr.address
                if (b.size == 16 && (b[0].toInt() and 0xFE) == 0xFC) {
                    return true
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Normalizes and sanitizes untrusted client-supplied filenames to prevent path traversal,
     * hidden dotfile tricks, control characters, and overly long names.
     */
    fun sanitizeFilename(rawName: String?): String {
        val fallback = "shared_file_${System.currentTimeMillis()}"
        if (rawName.isNullOrBlank()) return fallback

        val normalized = Normalizer.normalize(rawName, Normalizer.Form.NFC)
        val baseOnly = normalized
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace("\u0000", "")
            .replace(UNSAFE_CHAR_REGEX, "_")
            .trim()
            .trimStart('.')

        if (baseOnly.isBlank() || baseOnly == "." || baseOnly == "..") {
            return fallback
        }

        return if (baseOnly.length <= MAX_FILENAME_LENGTH) {
            baseOnly
        } else {
            val ext = baseOnly.substringAfterLast('.', "")
            if (ext.isNotEmpty() && ext.length <= 12) {
                val stemMax = (MAX_FILENAME_LENGTH - ext.length - 1).coerceAtLeast(16)
                "${baseOnly.take(stemMax)}.$ext"
            } else {
                baseOnly.take(MAX_FILENAME_LENGTH)
            }
        }
    }

    /**
     * Resolves a sanitized filename inside [baseDir] and verifies canonical confinement.
     */
    fun resolveSafeChild(baseDir: File, fileName: String): File {
        val safeName = sanitizeFilename(fileName)
        val canonicalBase = baseDir.canonicalFile
        val candidate = File(canonicalBase, safeName).canonicalFile
        val basePath = canonicalBase.toPath().normalize()
        val childPath = candidate.toPath().normalize()
        require(childPath.startsWith(basePath) && childPath != basePath) {
            "Path traversal attempt blocked"
        }
        return candidate
    }

    /**
     * Resolves a collision-free file inside [baseDir].
     */
    fun resolveUniqueFile(baseDir: File, rawName: String?): File {
        val safeName = sanitizeFilename(rawName)
        var target = resolveSafeChild(baseDir, safeName)
        if (!target.exists()) return target

        val dotIndex = safeName.lastIndexOf('.')
        val stem = if (dotIndex > 0) safeName.substring(0, dotIndex) else safeName
        val ext = if (dotIndex > 0) safeName.substring(dotIndex) else ""

        var counter = 1
        while (target.exists() && counter < 10_000) {
            val numbered = "$stem ($counter)$ext"
            target = resolveSafeChild(baseDir, numbered)
            counter++
        }
        return target
    }

    /**
     * Infers a safe MIME type strictly from filename extension rather than trusting client headers.
     * Never serves HTML/SVG/scripts inline as active content.
     */
    fun inferSafeMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return SAFE_EXTENSION_MIME[ext] ?: "application/octet-stream"
    }

    fun isPreviewableExtension(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in PREVIEWABLE_EXTENSIONS
    }

    fun isValidPort(port: Int): Boolean = port in 1024..65535
}

class SlidingWindowRateLimiter(
    private val maxRequestsPerWindow: Int = 120,
    private val windowMillis: Long = 10_000L,
) {
    private val buckets = ConcurrentHashMap<String, ArrayDeque<Long>>()

    fun allow(clientKey: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val deque = buckets.computeIfAbsent(clientKey) { ArrayDeque() }
        synchronized(deque) {
            val cutoff = nowMs - windowMillis
            while (deque.isNotEmpty() && deque.first() < cutoff) {
                deque.removeFirst()
            }
            if (deque.size >= maxRequestsPerWindow) {
                return false
            }
            deque.addLast(nowMs)
            return true
        }
    }

    fun clear() {
        buckets.clear()
    }
}
