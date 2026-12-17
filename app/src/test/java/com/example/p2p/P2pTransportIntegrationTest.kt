package com.example.p2p

import com.example.hotspot.HotspotErrorCode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class P2pTransportIntegrationTest {

    @Test
    fun `host server and guest client pair over loopback TCP, exchange frames, and reject wrong token`() {
        val pairingManager = P2pPairingManager()
        val (pairingToken, _) = pairingManager.rotatePairingSession(timeoutMinutes = 30)

        val receivedOnHost = AtomicReference<String?>(null)
        val receivedOnGuest = AtomicReference<String?>(null)
        val hostGotFrame = CountDownLatch(1)
        val guestGotAck = CountDownLatch(1)

        val hostServer = P2pHostServer(
            pairingManager = pairingManager,
            hostNameProvider = { "TestHost" },
            maxUploadBytesProvider = { 512L * 1024L * 1024L },
            onControlFrame = { _, type, payload, replyWriter ->
                if (type == P2pProtocol.TYPE_CHAT_ENVELOPE) {
                    receivedOnHost.set(payload.optString("msg"))
                    hostGotFrame.countDown()
                    replyWriter(P2pProtocol.TYPE_CHAT_ENVELOPE, JSONObject().put("msg", "pong-back"))
                }
            },
        )

        val guestClient = P2pGuestClient(
            guestId = "guest-device-1",
            guestNameProvider = { "TestGuest" },
            onControlFrame = { type, payload ->
                if (type == P2pProtocol.TYPE_CHAT_ENVELOPE) {
                    receivedOnGuest.set(payload.optString("msg"))
                    guestGotAck.countDown()
                }
            },
        )

        try {
            val port = hostServer.start(desiredPort = 0)
            assertTrue(port > 0)

            // 1. Wrong token must fail with PAIRING_FAILED
            val failed = guestClient.connect(
                hostIp = "127.0.0.1",
                port = port,
                pairingToken = "invalid-token-value",
            )
            assertEquals(P2pGuestConnectionStatus.ERROR, failed.status)
            assertEquals(HotspotErrorCode.PAIRING_FAILED, failed.errorCode)

            // 2. Valid pairing token succeeds and issues session token
            val connected = guestClient.connect(
                hostIp = "127.0.0.1",
                port = port,
                pairingToken = pairingToken,
            )
            assertEquals(P2pGuestConnectionStatus.CONNECTED, connected.status)
            assertEquals("TestHost", connected.hostName)
            assertNotNull(connected.sessionToken)

            // 3. Ping / control frame roundtrip works
            assertTrue(guestClient.sendPing())
            assertTrue(
                guestClient.sendControlFrame(
                    P2pProtocol.TYPE_CHAT_ENVELOPE,
                    JSONObject().put("msg", "hello-native"),
                ),
            )

            assertTrue(hostGotFrame.await(3, TimeUnit.SECONDS))
            assertTrue(guestGotAck.await(3, TimeUnit.SECONDS))
            assertEquals("hello-native", receivedOnHost.get())
            assertEquals("pong-back", receivedOnGuest.get())

            // 4. Reconnect with issued session token works without master pairing token
            val sessionToken = connected.sessionToken
            guestClient.disconnect()
            val reconnected = guestClient.connect(
                hostIp = "127.0.0.1",
                port = port,
                pairingToken = null,
                sessionToken = sessionToken,
            )
            assertEquals(P2pGuestConnectionStatus.CONNECTED, reconnected.status)
        } finally {
            guestClient.disconnect()
            hostServer.stop()
        }
    }
}
