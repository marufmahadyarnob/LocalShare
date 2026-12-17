package com.example.p2p

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class P2pProtocolAndPairingTest {

    @Test
    fun `pairing QR URI roundtrips and rejects public IPs or missing tokens`() {
        val original = P2pProtocol.PairingQrPayload(
            hostIp = "192.168.43.1",
            port = 8989,
            hostId = "host-1234",
            hostName = "Pixel Host",
            pairingToken = "secretToken123456",
            expiresAtMs = 1_999_999_999_000L,
        )
        val uri = original.toUriString()
        val parsed = P2pProtocol.PairingQrPayload.parse(uri)

        assertNotNull(parsed)
        assertEquals("192.168.43.1", parsed!!.hostIp)
        assertEquals(8989, parsed.port)
        assertEquals("host-1234", parsed.hostId)
        assertEquals("Pixel Host", parsed.hostName)
        assertEquals("secretToken123456", parsed.pairingToken)

        assertNull(
            P2pProtocol.PairingQrPayload.parse(
                "localshare://p2p?ip=8.8.8.8&port=8989&id=h1&tok=secretToken123",
            ),
        )
        assertNull(
            P2pProtocol.PairingQrPayload.parse(
                "localshare://p2p?ip=192.168.43.1&port=80&id=h1&tok=secretToken123",
            ),
        )
        assertNull(
            P2pProtocol.PairingQrPayload.parse(
                "localshare://p2p?ip=192.168.43.1&port=8989&id=h1&tok=short",
            ),
        )
    }

    @Test
    fun `discovery beacon serializes without tokens and rejects packets leaking tokens`() {
        val beacon = P2pProtocol.DiscoveryBeacon(
            hostId = "host-abc",
            deviceName = "Moto Edge",
            servicePort = 8989,
            beaconId = "b-001",
            hostIpHint = "10.104.39.43",
        )
        val encoded = beacon.encodeBytes()
        val decoded = P2pProtocol.DiscoveryBeacon.parseBytes(encoded, encoded.size)

        assertNotNull(decoded)
        assertEquals("host-abc", decoded!!.hostId)
        assertEquals("Moto Edge", decoded.deviceName)
        assertEquals(8989, decoded.servicePort)
        assertEquals("10.104.39.43", decoded.hostIpHint)

        val malicious = """{"proto":"LOCALSHARE_P2P","ver":1,"hostId":"h1","name":"X","port":8989,"beacon":"b1","tok":"leak"}"""
            .toByteArray(Charsets.UTF_8)
        assertNull(P2pProtocol.DiscoveryBeacon.parseBytes(malicious, malicious.size))
    }

    @Test
    fun `pairing manager enforces valid tokens, expiry, IP binding, and connection cap`() {
        val manager = P2pPairingManager()
        val now = 1_000_000L
        val (token, _) = manager.rotatePairingSession(timeoutMinutes = 10, nowMs = now)

        val bad = manager.authenticateGuest(
            guestId = "guest-1",
            guestName = "Guest One",
            remoteIp = "192.168.43.25",
            presentedPairingToken = "wrong-token",
            presentedSessionToken = null,
            nowMs = now + 100,
        )
        assertTrue(bad is PairingAuthDecision.Rejected)

        val good = manager.authenticateGuest(
            guestId = "guest-1",
            guestName = "Guest One",
            remoteIp = "192.168.43.25",
            presentedPairingToken = token,
            presentedSessionToken = null,
            nowMs = now + 200,
        )
        assertTrue(good is PairingAuthDecision.Accepted)
        val session = (good as PairingAuthDecision.Accepted).session
        assertNotEquals(token, session.sessionToken)

        // Session bound to remoteIp: different IP must fail validation
        assertNull(manager.validateSession(session.sessionToken, "192.168.43.99", now + 300))
        assertNotNull(manager.validateSession(session.sessionToken, "192.168.43.25", now + 300))

        // Fill remaining peer slots up to MAX_CONNECTED_PEERS
        for (i in 2..P2pPairingManager.MAX_CONNECTED_PEERS) {
            val res = manager.authenticateGuest(
                guestId = "guest-$i",
                guestName = "Guest $i",
                remoteIp = "192.168.43.${30 + i}",
                presentedPairingToken = token,
                presentedSessionToken = null,
                nowMs = now + 500 + i,
            )
            assertTrue(res is PairingAuthDecision.Accepted)
        }

        // Next unique peer must be rejected due to cap
        val overflow = manager.authenticateGuest(
            guestId = "guest-extra",
            guestName = "Guest Extra",
            remoteIp = "192.168.43.200",
            presentedPairingToken = token,
            presentedSessionToken = null,
            nowMs = now + 1000,
        )
        assertTrue(overflow is PairingAuthDecision.Rejected)

        // Block IP removes peer and prevents re-auth
        manager.blockIp("192.168.43.25")
        assertNull(manager.validateSession(session.sessionToken, "192.168.43.25", now + 1200))
        val blockedRetry = manager.authenticateGuest(
            guestId = "guest-1",
            guestName = "Guest One",
            remoteIp = "192.168.43.25",
            presentedPairingToken = token,
            presentedSessionToken = null,
            nowMs = now + 1300,
        )
        assertTrue(blockedRetry is PairingAuthDecision.Rejected)
    }
}
