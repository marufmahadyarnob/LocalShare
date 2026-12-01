package com.example.security

import com.example.domain.model.ClientSessionInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

class SessionManager {

    companion object {
        const val MAX_ACTIVE_SESSIONS = 32
    }

    private val secureRandom = SecureRandom()
    private var masterToken: String? = null
    private var masterTokenCreatedAtMs: Long = 0L
    private var sessionTimeoutMs: Long = 60L * 60L * 1000L

    private data class ActiveSession(
        val token: String,
        val clientIp: String,
        val deviceHint: String,
        val connectedAtMs: Long,
        var lastSeenAtMs: Long,
        var expiresAtMs: Long,
        var requestCount: Long,
    )

    private val sessions = ConcurrentHashMap<String, ActiveSession>()
    private val customDeviceNames = ConcurrentHashMap<String, String>()
    private val blockedIps = ConcurrentHashMap.newKeySet<String>()

    private val _activeSessions = MutableStateFlow<List<ClientSessionInfo>>(emptyList())
    val activeSessions: StateFlow<List<ClientSessionInfo>> = _activeSessions.asStateFlow()

    private val _blockedIpsFlow = MutableStateFlow<List<String>>(emptyList())
    val blockedIpsFlow: StateFlow<List<String>> = _blockedIpsFlow.asStateFlow()

    private val _deviceNamesFlow = MutableStateFlow<Map<String, String>>(emptyMap())
    val deviceNamesFlow: StateFlow<Map<String, String>> = _deviceNamesFlow.asStateFlow()

    @Synchronized
    fun rotateMasterToken(timeoutMinutes: Int, customToken: String? = null): String {
        sessions.clear()
        val sanitizedCustom = customToken?.trim()?.filter { !it.isWhitespace() }?.take(64)
        val token = if (!sanitizedCustom.isNullOrEmpty()) {
            sanitizedCustom
        } else {
            val bytes = ByteArray(24)
            secureRandom.nextBytes(bytes)
            Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }
        masterToken = token
        masterTokenCreatedAtMs = System.currentTimeMillis()
        sessionTimeoutMs = timeoutMinutes.coerceIn(5, 720).toLong() * 60L * 1000L
        emitSessions()
        return token
    }

    @Synchronized
    fun updateTimeoutMinutes(timeoutMinutes: Int) {
        sessionTimeoutMs = timeoutMinutes.coerceIn(5, 720).toLong() * 60L * 1000L
    }

    @Synchronized
    fun currentMasterToken(): String? = masterToken

    @Synchronized
    fun invalidateAll() {
        masterToken = null
        sessions.clear()
        emitSessions()
    }

    /**
     * Exchanges the QR/URL bootstrap token for a client-specific session token,
     * or validates an already-issued session token bound to [clientIp].
     */
    @Synchronized
    fun authenticateOrCreateSession(
        presentedToken: String?,
        clientIp: String,
        userAgent: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): String? {
        if (isIpBlocked(clientIp)) return null
        if (presentedToken.isNullOrBlank()) return null
        purgeExpiredLocked(nowMs)

        // Check existing client session token first and verify IP binding
        val existing = sessions[presentedToken]
        if (existing != null && existing.expiresAtMs > nowMs) {
            if (!ipsMatch(existing.clientIp, clientIp)) {
                return null
            }
            existing.lastSeenAtMs = nowMs
            existing.expiresAtMs = nowMs + sessionTimeoutMs
            existing.requestCount += 1
            emitSessions()
            return existing.token
        }

        // Otherwise check against master bootstrap token using constant-time comparison
        val currentMaster = masterToken ?: return null
        if (!constantTimeEquals(presentedToken, currentMaster)) {
            return null
        }

        // Enforce active session cap to prevent unbounded memory growth
        if (sessions.size >= MAX_ACTIVE_SESSIONS) {
            val oldest = sessions.values.minByOrNull { it.lastSeenAtMs }
            if (oldest != null) {
                sessions.remove(oldest.token)
            }
        }

        // Issue a dedicated per-client session token
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        val sessionToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val newSession = ActiveSession(
            token = sessionToken,
            clientIp = normalizeIp(clientIp),
            deviceHint = summarizeUserAgent(userAgent),
            connectedAtMs = nowMs,
            lastSeenAtMs = nowMs,
            expiresAtMs = nowMs + sessionTimeoutMs,
            requestCount = 1L,
        )
        sessions[sessionToken] = newSession
        emitSessions()
        return sessionToken
    }

    /**
     * Validates a token and returns the scoped per-client session token (never returns masterToken).
     */
    @Synchronized
    fun validateAndResolveSessionToken(
        token: String?,
        clientIp: String,
        userAgent: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): String? {
        if (isIpBlocked(clientIp)) return null
        if (token.isNullOrBlank()) return null
        purgeExpiredLocked(nowMs)

        val session = sessions[token]
        if (session != null && session.expiresAtMs > nowMs) {
            if (!ipsMatch(session.clientIp, clientIp)) {
                return null
            }
            session.lastSeenAtMs = nowMs
            session.expiresAtMs = nowMs + sessionTimeoutMs
            session.requestCount += 1
            emitSessions()
            return session.token
        }

        // Exchange master token into a dedicated per-client session token
        val currentMaster = masterToken
        if (currentMaster != null && constantTimeEquals(token, currentMaster)) {
            return authenticateOrCreateSession(token, clientIp, userAgent, nowMs)
        }
        return null
    }

    @Synchronized
    fun validateSessionToken(
        token: String?,
        clientIp: String,
        userAgent: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        return validateAndResolveSessionToken(token, clientIp, userAgent, nowMs) != null
    }

    /**
     * Resolves an existing session for [clientIp] or automatically creates a scoped client session
     * when session token authentication is disabled in Settings.
     */
    @Synchronized
    fun openOrResolveLocalSession(
        existingToken: String?,
        clientIp: String,
        userAgent: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        purgeExpiredLocked(nowMs)
        val normalizedIp = normalizeIp(clientIp)
        val deviceHint = summarizeUserAgent(userAgent)

        if (!existingToken.isNullOrBlank()) {
            val existing = sessions[existingToken]
            if (existing != null && existing.expiresAtMs > nowMs && ipsMatch(existing.clientIp, normalizedIp)) {
                existing.lastSeenAtMs = nowMs
                existing.expiresAtMs = nowMs + sessionTimeoutMs
                existing.requestCount += 1
                emitSessions()
                return existing.token
            }
        }

        val reusable = sessions.values.firstOrNull {
            it.expiresAtMs > nowMs && ipsMatch(it.clientIp, normalizedIp) && it.deviceHint == deviceHint
        }
        if (reusable != null) {
            reusable.lastSeenAtMs = nowMs
            reusable.expiresAtMs = nowMs + sessionTimeoutMs
            reusable.requestCount += 1
            emitSessions()
            return reusable.token
        }

        if (sessions.size >= MAX_ACTIVE_SESSIONS) {
            val oldest = sessions.values.minByOrNull { it.lastSeenAtMs }
            if (oldest != null) {
                sessions.remove(oldest.token)
            }
        }

        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        val sessionToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        sessions[sessionToken] = ActiveSession(
            token = sessionToken,
            clientIp = normalizedIp,
            deviceHint = deviceHint,
            connectedAtMs = nowMs,
            lastSeenAtMs = nowMs,
            expiresAtMs = nowMs + sessionTimeoutMs,
            requestCount = 1L,
        )
        emitSessions()
        return sessionToken
    }

    @Synchronized
    fun getSessionExpiry(token: String?): Long? {
        if (token.isNullOrBlank()) return null
        return sessions[token]?.expiresAtMs
    }

    @Synchronized
    fun purgeExpired(nowMs: Long = System.currentTimeMillis()) {
        if (purgeExpiredLocked(nowMs)) {
            emitSessions()
        }
    }

    private fun purgeExpiredLocked(nowMs: Long): Boolean {
        val before = sessions.size
        val iter = sessions.entries.iterator()
        while (iter.hasNext()) {
            if (iter.next().value.expiresAtMs <= nowMs) {
                iter.remove()
            }
        }
        return sessions.size != before
    }

    @Synchronized
    fun renameDevice(ip: String, name: String) {
        val norm = normalizeIp(ip)
        if (norm.isBlank()) return
        val clean = name.trim().take(32)
        if (clean.isEmpty()) {
            customDeviceNames.remove(norm)
        } else {
            customDeviceNames[norm] = clean
        }
        _deviceNamesFlow.value = customDeviceNames.toMap()
        emitSessions()
    }

    @Synchronized
    fun disconnectDevice(ip: String): Int {
        val norm = normalizeIp(ip)
        val keys = sessions.entries.filter { ipsMatch(it.value.clientIp, norm) }.map { it.key }
        keys.forEach { sessions.remove(it) }
        if (keys.isNotEmpty()) emitSessions()
        return keys.size
    }

    @Synchronized
    fun blockIp(ip: String) {
        val norm = normalizeIp(ip)
        if (norm.isBlank()) return
        blockedIps.add(norm)
        _blockedIpsFlow.value = blockedIps.sorted()
        disconnectDevice(norm)
    }

    @Synchronized
    fun unblockIp(ip: String) {
        val norm = normalizeIp(ip)
        if (blockedIps.remove(norm)) {
            _blockedIpsFlow.value = blockedIps.sorted()
        }
    }

    fun isIpBlocked(ip: String?): Boolean {
        if (ip.isNullOrBlank()) return false
        return normalizeIp(ip) in blockedIps
    }

    private fun emitSessions() {
        _activeSessions.value = sessions.values
            .sortedByDescending { it.lastSeenAtMs }
            .map {
                val custom = customDeviceNames[it.clientIp]
                ClientSessionInfo(
                    sessionIdMasked = "••${it.token.takeLast(6)}",
                    clientIp = it.clientIp,
                    deviceHint = it.deviceHint,
                    displayName = custom ?: it.deviceHint,
                    isCustomNamed = custom != null,
                    connectedAtMs = it.connectedAtMs,
                    lastSeenAtMs = it.lastSeenAtMs,
                    expiresAtMs = it.expiresAtMs,
                    requestCount = it.requestCount,
                )
            }
    }

    private fun normalizeIp(rawIp: String): String {
        val trimmed = rawIp.trim().substringBefore('%')
        return if (trimmed.startsWith("::ffff:", ignoreCase = true)) {
            trimmed.substring(7)
        } else {
            trimmed
        }
    }

    private fun ipsMatch(sessionIp: String, requestIp: String): Boolean =
        normalizeIp(sessionIp) == normalizeIp(requestIp)

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }

    private fun summarizeUserAgent(ua: String?): String {
        if (ua.isNullOrBlank()) return "Browser Client"
        val lower = ua.lowercase()
        val os = when {
            "iphone" in lower || "ipad" in lower -> "iOS"
            "android" in lower -> "Android"
            "macintosh" in lower || "mac os" in lower -> "macOS"
            "windows" in lower -> "Windows"
            "linux" in lower -> "Linux"
            else -> "Device"
        }
        val browser = when {
            "edg/" in lower -> "Edge"
            "firefox/" in lower -> "Firefox"
            "chrome/" in lower && "safari/" in lower -> "Chrome"
            "safari/" in lower -> "Safari"
            else -> "Browser"
        }
        return "$os • $browser"
    }
}
