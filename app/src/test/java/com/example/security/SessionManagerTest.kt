package com.example.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionManagerTest {

    @Test
    fun `session token lifecycle validates, expires, and invalidates cleanly`() {
        val manager = SessionManager()
        val master = manager.rotateMasterToken(timeoutMinutes = 10)
        assertTrue(master.length >= 24)

        val now = 1_000_000L
        val clientToken = manager.authenticateOrCreateSession(
            presentedToken = master,
            clientIp = "192.168.1.20",
            userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X) Chrome/124.0 Safari/537.36",
            nowMs = now,
        )
        assertNotNull(clientToken)
        assertNotEquals(master, clientToken)

        assertTrue(manager.validateSessionToken(clientToken, "192.168.1.20", nowMs = now + 5_000L))
        assertNull(manager.authenticateOrCreateSession("wrong-token", "192.168.1.20", null, now))

        // Expired after 10 minutes
        assertFalse(manager.validateSessionToken(clientToken, "192.168.1.20", nowMs = now + 11 * 60_000L))

        // Invalidate all revokes master and client sessions
        val token2 = manager.authenticateOrCreateSession(master, "192.168.1.21", null, now)
        assertNotNull(token2)
        manager.invalidateAll()
        assertFalse(manager.validateSessionToken(token2, "192.168.1.21", nowMs = now + 1000L))
        assertNull(manager.currentMasterToken())
    }

    @Test
    fun `session tokens are bound to client IP and resolve without exposing master token`() {
        val manager = SessionManager()
        val master = manager.rotateMasterToken(timeoutMinutes = 30)
        val now = 2_000_000L

        val resolvedFromMaster = manager.validateAndResolveSessionToken(
            token = master,
            clientIp = "::ffff:192.168.1.40",
            userAgent = "Android Chrome/124.0 Safari/537.36",
            nowMs = now,
        )
        assertNotNull(resolvedFromMaster)
        assertNotEquals(master, resolvedFromMaster)

        // Normalized IPv4-mapped IPv6 matches plain IPv4 for same device
        assertTrue(manager.validateSessionToken(resolvedFromMaster, "192.168.1.40", nowMs = now + 1000L))

        // Different IP cannot replay the issued session token
        assertFalse(manager.validateSessionToken(resolvedFromMaster, "192.168.1.99", nowMs = now + 1000L))
        assertNull(manager.authenticateOrCreateSession(resolvedFromMaster, "192.168.1.99", null, nowMs = now + 1000L))
    }

    @Test
    fun `active session map caps at MAX_ACTIVE_SESSIONS and evicts oldest`() {
        val manager = SessionManager()
        val master = manager.rotateMasterToken(timeoutMinutes = 60)
        val baseTime = 5_000_000L

        val firstToken = manager.authenticateOrCreateSession(master, "192.168.1.1", null, nowMs = baseTime)!!
        for (i in 2..SessionManager.MAX_ACTIVE_SESSIONS) {
            assertNotNull(
                manager.authenticateOrCreateSession(master, "192.168.1.$i", null, nowMs = baseTime + i)
            )
        }
        assertEquals(SessionManager.MAX_ACTIVE_SESSIONS, manager.activeSessions.value.size)

        // Adding one more evicts the oldest session (firstToken)
        val overflowToken = manager.authenticateOrCreateSession(
            master,
            "192.168.1.200",
            null,
            nowMs = baseTime + 100,
        )
        assertNotNull(overflowToken)
        assertEquals(SessionManager.MAX_ACTIVE_SESSIONS, manager.activeSessions.value.size)
        assertFalse(manager.validateSessionToken(firstToken, "192.168.1.1", nowMs = baseTime + 101))
        assertTrue(manager.validateSessionToken(overflowToken, "192.168.1.200", nowMs = baseTime + 101))
    }

    @Test
    fun `openOrResolveLocalSession creates and reuses per-device LAN session without master token`() {
        val manager = SessionManager()
        val now = 10_000_000L

        val tokenA = manager.openOrResolveLocalSession(
            existingToken = null,
            clientIp = "192.168.0.105",
            userAgent = "Android Chrome/124.0 Safari/537.36",
            nowMs = now,
        )
        assertTrue(tokenA.isNotBlank())

        // Same client without cookie still resolves same session for same IP + UA
        val reused = manager.openOrResolveLocalSession(
            existingToken = null,
            clientIp = "::ffff:192.168.0.105",
            userAgent = "Android Chrome/124.0 Safari/537.36",
            nowMs = now + 1000L,
        )
        assertEquals(tokenA, reused)

        // Different IP gets a separate isolated token
        val tokenB = manager.openOrResolveLocalSession(
            existingToken = tokenA,
            clientIp = "192.168.0.109",
            userAgent = "Android Chrome/124.0 Safari/537.36",
            nowMs = now + 2000L,
        )
        assertNotEquals(tokenA, tokenB)
        assertEquals(2, manager.activeSessions.value.size)
    }

    @Test
    fun `custom session token, device rename, disconnect, and IP block work cleanly`() {
        val manager = SessionManager()
        val master = manager.rotateMasterToken(timeoutMinutes = 30, customToken = "  my custom pass 123 ")
        assertEquals("mycustompass123", master)

        val clientToken = manager.authenticateOrCreateSession(
            presentedToken = "mycustompass123",
            clientIp = "192.168.1.55",
            userAgent = "Mozilla/5.0 (Windows NT 10.0) Chrome/124.0 Safari/537.36",
            nowMs = 1_000_000L,
        )
        assertNotNull(clientToken)

        manager.renameDevice("192.168.1.55", "Maruf Laptop")
        val renamed = manager.activeSessions.value.first { it.clientIp == "192.168.1.55" }
        assertEquals("Maruf Laptop", renamed.displayName)
        assertTrue(renamed.isCustomNamed)

        manager.blockIp("192.168.1.55")
        assertTrue(manager.isIpBlocked("192.168.1.55"))
        assertTrue(manager.activeSessions.value.isEmpty())
        assertNull(
            manager.authenticateOrCreateSession(
                presentedToken = "mycustompass123",
                clientIp = "192.168.1.55",
                userAgent = null,
                nowMs = 1_005_000L,
            )
        )

        manager.unblockIp("192.168.1.55")
        assertFalse(manager.isIpBlocked("192.168.1.55"))
        val reconnected = manager.authenticateOrCreateSession(
            presentedToken = "mycustompass123",
            clientIp = "192.168.1.55",
            userAgent = null,
            nowMs = 1_006_000L,
        )
        assertNotNull(reconnected)
        assertEquals(1, manager.disconnectDevice("192.168.1.55"))
        assertTrue(manager.activeSessions.value.isEmpty())
    }
}
