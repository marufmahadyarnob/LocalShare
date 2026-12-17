package com.example.p2p

import com.example.security.SecurityValidator
import com.example.security.SlidingWindowRateLimiter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class P2pPeerSession(
    val sessionToken: String,
    val peerId: String,
    val peerName: String,
    val remoteIp: String,
    val connectedAtMs: Long,
    val lastSeenAtMs: Long,
    val expiresAtMs: Long,
    val isOnline: Boolean = true,
) {
    val maskedToken: String
        get() = "••${sessionToken.takeLast(6)}"
}

sealed interface PairingAuthDecision {
    data class Accepted(val session: P2pPeerSession) : PairingAuthDecision
    data class Rejected(val reason: String) : PairingAuthDecision
}

class P2pPairingManager {

    companion object {
        const val MAX_CONNECTED_PEERS = 8
        const val DEFAULT_PAIRING_TTL_MS = 60L * 60L * 1000L
    }

    private val secureRandom = SecureRandom()
    private val authAttemptLimiter = SlidingWindowRateLimiter(maxRequestsPerWindow = 10, windowMillis = 60_000L)

    @Volatile
    var hostId: String = UUID.randomUUID().toString().replace("-", "").take(16)
        private set

    private var activePairingToken: String? = null
    private var pairingExpiresAtMs: Long = 0L
    private var sessionTimeoutMs: Long = DEFAULT_PAIRING_TTL_MS

    private val sessionsByToken = ConcurrentHashMap<String, P2pPeerSession>()
    private val blockedIps = ConcurrentHashMap.newKeySet<String>()

    private val _peers = MutableStateFlow<List<P2pPeerSession>>(emptyList())
    val peers: StateFlow<List<P2pPeerSession>> = _peers.asStateFlow()

    @Synchronized
    fun rotatePairingSession(
        timeoutMinutes: Int = 60,
        customToken: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): Pair<String, Long> {
        sessionsByToken.clear()
        authAttemptLimiter.clear()
        sessionTimeoutMs = timeoutMinutes.coerceIn(5, 720).toLong() * 60L * 1000L
        val sanitizedCustom = customToken?.trim()?.filter { !it.isWhitespace() }?.take(64)
        val token = if (!sanitizedCustom.isNullOrEmpty() && sanitizedCustom.length >= 6) {
            sanitizedCustom
        } else {
            generateRandomToken(24)
        }
        activePairingToken = token
        pairingExpiresAtMs = nowMs + sessionTimeoutMs
        emitPeers()
        return token to pairingExpiresAtMs
    }

    @Synchronized
    fun currentPairingToken(nowMs: Long = System.currentTimeMillis()): Pair<String, Long>? {
        val tok = activePairingToken ?: return null
        if (nowMs > pairingExpiresAtMs) return null
        return tok to pairingExpiresAtMs
    }

    @Synchronized
    fun invalidateAll() {
        activePairingToken = null
        pairingExpiresAtMs = 0L
        sessionsByToken.clear()
        authAttemptLimiter.clear()
        emitPeers()
    }

    @Synchronized
    fun authenticateGuest(
        guestId: String,
        guestName: String,
        remoteIp: String,
        presentedPairingToken: String?,
        presentedSessionToken: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): PairingAuthDecision {
        val normIp = normalizeIp(remoteIp)
        if (!SecurityValidator.isLocalNetworkIp(normIp)) {
            return PairingAuthDecision.Rejected("Non-local network address rejected")
        }
        if (normIp in blockedIps) {
            return PairingAuthDecision.Rejected("Device blocked by Host")
        }
        if (!authAttemptLimiter.allow(normIp, nowMs)) {
            return PairingAuthDecision.Rejected("Too many pairing attempts")
        }

        purgeExpiredLocked(nowMs)

        val cleanGuestId = guestId.trim().take(64)
        val cleanGuestName = guestName.trim().ifBlank { "Android Guest" }.take(36)
        if (cleanGuestId.isBlank()) {
            return PairingAuthDecision.Rejected("Missing guest identifier")
        }

        // 1. Check valid existing per-peer session token (allows reconnects cleanly)
        if (!presentedSessionToken.isNullOrBlank()) {
            val existing = sessionsByToken[presentedSessionToken]
            if (existing != null &&
                existing.expiresAtMs > nowMs &&
                existing.peerId == cleanGuestId &&
                existing.remoteIp == normIp
            ) {
                val refreshed = existing.copy(
                    peerName = cleanGuestName,
                    lastSeenAtMs = nowMs,
                    expiresAtMs = nowMs + sessionTimeoutMs,
                    isOnline = true,
                )
                sessionsByToken[existing.sessionToken] = refreshed
                emitPeers()
                return PairingAuthDecision.Accepted(refreshed)
            }
        }

        // 2. Verify active QR/Bootstrap pairing token via constant-time compare
        val master = activePairingToken
        if (master.isNullOrBlank() || nowMs > pairingExpiresAtMs) {
            return PairingAuthDecision.Rejected("Pairing token expired or Host sharing stopped")
        }
        if (presentedPairingToken.isNullOrBlank() || !constantTimeEquals(presentedPairingToken, master)) {
            return PairingAuthDecision.Rejected("Invalid pairing token")
        }

        // 3. Enforce max connection cap
        val existingOnlineForSameGuest = sessionsByToken.values.firstOrNull {
            it.peerId == cleanGuestId && it.remoteIp == normIp
        }
        if (existingOnlineForSameGuest != null) {
            sessionsByToken.remove(existingOnlineForSameGuest.sessionToken)
        } else if (sessionsByToken.size >= MAX_CONNECTED_PEERS) {
            return PairingAuthDecision.Rejected("Maximum peer limit ($MAX_CONNECTED_PEERS) reached")
        }

        val sessionToken = generateRandomToken(24)
        val session = P2pPeerSession(
            sessionToken = sessionToken,
            peerId = cleanGuestId,
            peerName = cleanGuestName,
            remoteIp = normIp,
            connectedAtMs = nowMs,
            lastSeenAtMs = nowMs,
            expiresAtMs = nowMs + sessionTimeoutMs,
            isOnline = true,
        )
        sessionsByToken[sessionToken] = session
        emitPeers()
        return PairingAuthDecision.Accepted(session)
    }

    @Synchronized
    fun validateSession(
        sessionToken: String?,
        remoteIp: String,
        nowMs: Long = System.currentTimeMillis(),
    ): P2pPeerSession? {
        if (sessionToken.isNullOrBlank()) return null
        val normIp = normalizeIp(remoteIp)
        if (normIp in blockedIps || !SecurityValidator.isLocalNetworkIp(normIp)) return null
        purgeExpiredLocked(nowMs)
        val session = sessionsByToken[sessionToken] ?: return null
        if (session.expiresAtMs <= nowMs || session.remoteIp != normIp) {
            return null
        }
        val updated = session.copy(
            lastSeenAtMs = nowMs,
            expiresAtMs = nowMs + sessionTimeoutMs,
            isOnline = true,
        )
        sessionsByToken[sessionToken] = updated
        return updated
    }

    @Synchronized
    fun markPeerOffline(sessionToken: String) {
        val current = sessionsByToken[sessionToken] ?: return
        sessionsByToken[sessionToken] = current.copy(isOnline = false, lastSeenAtMs = System.currentTimeMillis())
        emitPeers()
    }

    @Synchronized
    fun touchPeer(sessionToken: String) {
        val now = System.currentTimeMillis()
        val current = sessionsByToken[sessionToken] ?: return
        sessionsByToken[sessionToken] = current.copy(
            lastSeenAtMs = now,
            expiresAtMs = now + sessionTimeoutMs,
            isOnline = true,
        )
    }

    @Synchronized
    fun disconnectPeerByIp(remoteIp: String) {
        val normIp = normalizeIp(remoteIp)
        val keys = sessionsByToken.entries.filter { it.value.remoteIp == normIp }.map { it.key }
        keys.forEach { sessionsByToken.remove(it) }
        if (keys.isNotEmpty()) emitPeers()
    }

    @Synchronized
    fun blockIp(remoteIp: String) {
        val normIp = normalizeIp(remoteIp)
        if (normIp.isBlank()) return
        blockedIps.add(normIp)
        disconnectPeerByIp(normIp)
    }

    @Synchronized
    fun unblockIp(remoteIp: String) {
        blockedIps.remove(normalizeIp(remoteIp))
    }

    @Synchronized
    fun purgeExpired(nowMs: Long = System.currentTimeMillis()) {
        if (purgeExpiredLocked(nowMs)) {
            emitPeers()
        }
    }

    private fun purgeExpiredLocked(nowMs: Long): Boolean {
        val before = sessionsByToken.size
        val iter = sessionsByToken.entries.iterator()
        while (iter.hasNext()) {
            if (iter.next().value.expiresAtMs <= nowMs) {
                iter.remove()
            }
        }
        return sessionsByToken.size != before
    }

    private fun emitPeers() {
        _peers.value = sessionsByToken.values.sortedByDescending { it.lastSeenAtMs }
    }

    private fun generateRandomToken(numBytes: Int): String {
        val bytes = ByteArray(numBytes)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun normalizeIp(rawIp: String): String {
        val trimmed = rawIp.trim().substringBefore('%')
        return if (trimmed.startsWith("::ffff:", ignoreCase = true)) {
            trimmed.substring(7)
        } else {
            trimmed
        }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }
}
