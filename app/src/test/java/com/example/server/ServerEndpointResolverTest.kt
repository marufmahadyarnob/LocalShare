package com.example.server

import com.example.domain.model.NetworkMode
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.WifiConnectionStatus
import com.example.network.HotspotDetectionConfidence
import com.example.network.HotspotDetectionStatus
import com.example.network.HotspotNetworkState
import fi.iki.elonen.NanoHTTPD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

class ServerEndpointResolverTest {

    @Test
    fun `resolveTarget in WIFI mode uses Wi-Fi snapshot and ignores Hotspot state`() {
        val wifi = NetworkSnapshot(
            status = WifiConnectionStatus.CONNECTED_WIFI,
            ipv4Address = "192.168.1.24",
            interfaceName = "wlan0",
        )
        val hotspot = HotspotNetworkState(
            status = HotspotDetectionStatus.DETECTED,
            ipv4Address = "192.168.43.1",
            interfaceName = "ap0",
        )

        val target = ServerEndpointResolver.resolveTarget(NetworkMode.WIFI, wifi, hotspot)

        assertTrue(target.isReady)
        assertEquals(NetworkMode.WIFI, target.mode)
        assertEquals("192.168.1.24", target.ipv4Address)
        assertEquals("wlan0", target.interfaceName)
        assertNull(target.unavailableMessage)
    }

    @Test
    fun `resolveTarget in HOTSPOT mode succeeds when Wi-Fi STA is disconnected`() {
        val wifi = NetworkSnapshot(
            status = WifiConnectionStatus.DISCONNECTED,
            ipv4Address = null,
            interfaceName = null,
        )
        val hotspot = HotspotNetworkState(
            status = HotspotDetectionStatus.DETECTED,
            ipv4Address = "192.168.173.1",
            interfaceName = "swlan0",
            confidence = HotspotDetectionConfidence.HIGH,
        )

        val target = ServerEndpointResolver.resolveTarget(NetworkMode.HOTSPOT, wifi, hotspot)

        assertTrue(target.isReady)
        assertEquals(NetworkMode.HOTSPOT, target.mode)
        assertEquals("192.168.173.1", target.ipv4Address)
        assertEquals("swlan0", target.interfaceName)
        assertNull(target.unavailableMessage)
    }

    @Test
    fun `resolveTarget in HOTSPOT mode rejects non-private IPv4 addresses`() {
        val wifi = NetworkSnapshot(status = WifiConnectionStatus.DISCONNECTED)
        val hotspot = HotspotNetworkState(
            status = HotspotDetectionStatus.DETECTED,
            ipv4Address = "8.8.8.8",
            interfaceName = "ap0",
        )

        val target = ServerEndpointResolver.resolveTarget(NetworkMode.HOTSPOT, wifi, hotspot)

        assertFalse(target.isReady)
        assertNull(target.ipv4Address)
    }

    @Test
    fun `resolveTarget in HOTSPOT mode returns clear messages when Hotspot is unavailable`() {
        val wifi = NetworkSnapshot(status = WifiConnectionStatus.CONNECTED_WIFI, ipv4Address = "192.168.1.10")

        val inactive = ServerEndpointResolver.resolveTarget(
            NetworkMode.HOTSPOT,
            wifi,
            HotspotNetworkState(status = HotspotDetectionStatus.INACTIVE),
        )
        assertFalse(inactive.isReady)
        assertTrue(inactive.unavailableMessage!!.contains("Mobile Hotspot is off"))

        val starting = ServerEndpointResolver.resolveTarget(
            NetworkMode.HOTSPOT,
            wifi,
            HotspotNetworkState(status = HotspotDetectionStatus.STARTING),
        )
        assertFalse(starting.isReady)
        assertTrue(starting.unavailableMessage!!.contains("starting"))

        val noIp = ServerEndpointResolver.resolveTarget(
            NetworkMode.HOTSPOT,
            wifi,
            HotspotNetworkState(status = HotspotDetectionStatus.IP_UNAVAILABLE),
        )
        assertFalse(noIp.isReady)
        assertTrue(noIp.unavailableMessage!!.contains("IPv4"))

        val ifaceOnly = ServerEndpointResolver.resolveTarget(
            NetworkMode.HOTSPOT,
            wifi,
            HotspotNetworkState(
                status = HotspotDetectionStatus.IP_UNAVAILABLE,
                interfaceName = "ap0",
                isHotspotEnabled = true,
                isInterfaceDetected = true,
                isIpv4Detected = false,
            ),
        )
        assertFalse(ifaceOnly.isReady)
        val ifaceMessage = ifaceOnly.unavailableMessage.orEmpty()
        assertTrue(ifaceMessage.contains("ap0"))
        assertTrue(ifaceMessage.contains("IPv4"))
    }

    @Test
    fun `hasNetworkIdentityChanged detects IP rotation and interface switches without false positives`() {
        assertFalse(
            ServerEndpointResolver.hasNetworkIdentityChanged(
                previousIp = null,
                previousInterface = null,
                nextIp = "192.168.43.1",
                nextInterface = "ap0",
            ),
        )
        assertFalse(
            ServerEndpointResolver.hasNetworkIdentityChanged(
                previousIp = "192.168.43.1",
                previousInterface = "ap0",
                nextIp = "192.168.43.1",
                nextInterface = "ap0",
            ),
        )
        assertTrue(
            ServerEndpointResolver.hasNetworkIdentityChanged(
                previousIp = "192.168.43.1",
                previousInterface = "ap0",
                nextIp = "192.168.122.1",
                nextInterface = "ap0",
            ),
        )
        assertTrue(
            ServerEndpointResolver.hasNetworkIdentityChanged(
                previousIp = "192.168.43.1",
                previousInterface = "ap0",
                nextIp = "192.168.43.1",
                nextInterface = "wlan1",
            ),
        )
    }

    @Test
    fun `buildPublicAccessUrl formats dynamic Hotspot URL with optional token`() {
        assertEquals(
            "http://192.168.99.1:8081/",
            ServerEndpointResolver.buildPublicAccessUrl("192.168.99.1", 8081, "abc123", requireSessionToken = false),
        )
        assertEquals(
            "http://192.168.99.1:8081/?t=abc123",
            ServerEndpointResolver.buildPublicAccessUrl("192.168.99.1", 8081, "abc123", requireSessionToken = true),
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
