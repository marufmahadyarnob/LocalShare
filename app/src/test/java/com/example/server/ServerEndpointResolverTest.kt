package com.example.server

import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.WifiConnectionStatus
import fi.iki.elonen.NanoHTTPD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

class ServerEndpointResolverTest {

    @Test
    fun `resolveTarget uses Wi-Fi snapshot when connected`() {
        val wifi = NetworkSnapshot(
            status = WifiConnectionStatus.CONNECTED_WIFI,
            ipv4Address = "192.168.1.24",
            interfaceName = "wlan0",
        )

        val target = ServerEndpointResolver.resolveTarget(wifi)

        assertTrue(target.isReady)
        assertEquals("192.168.1.24", target.ipv4Address)
        assertEquals("wlan0", target.interfaceName)
        assertNull(target.unavailableMessage)
    }

    @Test
    fun `resolveTarget reports clear message when Wi-Fi is unavailable`() {
        val disconnected = NetworkSnapshot(status = WifiConnectionStatus.DISCONNECTED)
        val airplane = NetworkSnapshot(status = WifiConnectionStatus.AIRPLANE_MODE)

        val res1 = ServerEndpointResolver.resolveTarget(disconnected)
        assertFalse(res1.isReady)
        assertTrue(res1.unavailableMessage!!.contains("Wi-Fi"))

        val res2 = ServerEndpointResolver.resolveTarget(airplane)
        assertFalse(res2.isReady)
        assertTrue(res2.unavailableMessage!!.contains("Airplane"))
    }

    @Test
    fun `hasNetworkIdentityChanged detects IP rotation and interface switches`() {
        assertFalse(
            ServerEndpointResolver.hasNetworkIdentityChanged(
                previousIp = null,
                previousInterface = null,
                nextIp = "192.168.1.24",
                nextInterface = "wlan0",
            ),
        )
        assertFalse(
            ServerEndpointResolver.hasNetworkIdentityChanged(
                previousIp = "192.168.1.24",
                previousInterface = "wlan0",
                nextIp = "192.168.1.24",
                nextInterface = "wlan0",
            ),
        )
        assertTrue(
            ServerEndpointResolver.hasNetworkIdentityChanged(
                previousIp = "192.168.1.24",
                previousInterface = "wlan0",
                nextIp = "192.168.1.99",
                nextInterface = "wlan0",
            ),
        )
    }

    @Test
    fun `buildPublicAccessUrl formats dynamic Wi-Fi URL with optional token`() {
        assertEquals(
            "http://192.168.1.24:8081/",
            ServerEndpointResolver.buildPublicAccessUrl("192.168.1.24", 8081, "abc123", requireSessionToken = false),
        )
        assertEquals(
            "http://192.168.1.24:8081/?t=abc123",
            ServerEndpointResolver.buildPublicAccessUrl("192.168.1.24", 8081, "abc123", requireSessionToken = true),
        )
    }

    @Test
    fun `NanoHTTPD with null hostname binds wildcard address rather than localhost`() {
        val probe = object : NanoHTTPD(null, 0) {
            fun boundSocketAddress(): InetSocketAddress? {
                val field = NanoHTTPD::class.java.getDeclaredField("myServerSocket")
                field.isAccessible = true
                val socket = field.get(this) as? java.net.ServerSocket ?: return null
                return socket.localSocketAddress as? InetSocketAddress
            }
        }
        try {
            probe.start(5_000, false)
            assertTrue(probe.isAlive)
            val addr = probe.boundSocketAddress()
            assertTrue(addr != null)
            assertTrue(addr!!.address.isAnyLocalAddress)
            assertFalse(addr.address.isLoopbackAddress)
            assertTrue(probe.listeningPort > 0)
        } finally {
            probe.stop()
        }
    }
}
