package com.example.hotspot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HotspotIpSelectorTest {

    @Test
    fun `motorola shared wlan0 with tether hint and TRANSPORT_WIFI selects private IP when Wi-Fi STA disabled`() {
        val result = HotspotIpSelector.selectBestHostIp(
            apStateHint = ApStateHint.ENABLED,
            wifiStaEnabled = false,
            activeTetherHints = listOf("wlan0"),
            observedInterfaces = listOf(
                ObservedNetworkInterface(
                    name = "wlan0",
                    upState = InterfaceUpState.UP,
                    ipv4Addresses = listOf(InterfaceIpv4Entry("10.104.39.43", 24)),
                    ipv6Addresses = listOf("fe80::1234/64"),
                ),
                ObservedNetworkInterface(
                    name = "rmnet_data0",
                    upState = InterfaceUpState.UP,
                    ipv4Addresses = listOf(InterfaceIpv4Entry("100.88.12.9", 30)),
                ),
                ObservedNetworkInterface(
                    name = "lo",
                    upState = InterfaceUpState.UP,
                    isLoopback = true,
                    ipv4Addresses = listOf(InterfaceIpv4Entry("127.0.0.1", 8)),
                ),
            ),
            linkSnapshots = listOf(
                LinkPropertiesSnapshot(
                    interfaceName = "wlan0",
                    transports = setOf("WIFI"),
                    ipv4Addresses = listOf(InterfaceIpv4Entry("10.104.39.43", 24)),
                    routesSummary = "fe80::/64; 10.104.39.0/24",
                ),
            ),
        )

        assertEquals("10.104.39.43", result.selectedIpv4)
        assertEquals("wlan0", result.selectedInterfaceName)
        assertTrue(result.hotspotInterfaceDetected)
        assertEquals(HotspotErrorCode.NONE, result.errorCode)

        val wlanEval = result.interfaceEvaluations.first { it.name == "wlan0" }
        assertEquals(HotspotInterfaceClass.SHARED_WLAN, wlanEval.classification)
        assertFalse(wlanEval.excluded)
        assertTrue(result.interfaceEvaluations.first { it.name == "rmnet_data0" }.excluded)
        assertTrue(result.interfaceEvaluations.first { it.name == "lo" }.excluded)
    }

    @Test
    fun `dedicated AP interface ap0 outranks fallback interfaces and excludes VPN and cellular`() {
        val result = HotspotIpSelector.selectBestHostIp(
            apStateHint = ApStateHint.ENABLED,
            wifiStaEnabled = true,
            activeTetherHints = listOf("ap0"),
            observedInterfaces = listOf(
                ObservedNetworkInterface(
                    name = "wlan0",
                    upState = InterfaceUpState.UP,
                    ipv4Addresses = listOf(InterfaceIpv4Entry("192.168.1.55", 24)),
                ),
                ObservedNetworkInterface(
                    name = "ap0",
                    upState = InterfaceUpState.UP,
                    ipv4Addresses = listOf(InterfaceIpv4Entry("192.168.43.1", 24)),
                ),
                ObservedNetworkInterface(
                    name = "tun0",
                    upState = InterfaceUpState.UP,
                    isPointToPoint = true,
                    ipv4Addresses = listOf(InterfaceIpv4Entry("10.8.0.2", 24)),
                ),
            ),
            linkSnapshots = listOf(
                LinkPropertiesSnapshot(
                    interfaceName = "wlan0",
                    transports = setOf("WIFI"),
                    ipv4Addresses = listOf(InterfaceIpv4Entry("192.168.1.55", 24)),
                ),
                LinkPropertiesSnapshot(
                    interfaceName = "tun0",
                    transports = setOf("VPN"),
                    ipv4Addresses = listOf(InterfaceIpv4Entry("10.8.0.2", 24)),
                ),
            ),
        )

        assertEquals("192.168.43.1", result.selectedIpv4)
        assertEquals("ap0", result.selectedInterfaceName)
        assertTrue(result.interfaceEvaluations.first { it.name == "wlan0" }.excluded)
        assertTrue(result.interfaceEvaluations.first { it.name == "tun0" }.excluded)
    }

    @Test
    fun `rejects public and link local IPs on tether interface and handles unknown interface up state`() {
        val result = HotspotIpSelector.selectBestHostIp(
            apStateHint = ApStateHint.ENABLED,
            wifiStaEnabled = false,
            activeTetherHints = listOf("swlan0"),
            observedInterfaces = listOf(
                ObservedNetworkInterface(
                    name = "swlan0",
                    upState = InterfaceUpState.UNKNOWN,
                    ipv4Addresses = listOf(
                        InterfaceIpv4Entry("169.254.10.1", 16),
                        InterfaceIpv4Entry("8.8.8.8", 24),
                        InterfaceIpv4Entry("192.168.137.1", 24),
                    ),
                ),
            ),
            linkSnapshots = emptyList(),
        )

        assertEquals("192.168.137.1", result.selectedIpv4)
        assertEquals(HotspotErrorCode.NONE, result.errorCode)
        val rejected = result.candidateEvaluations.filter { !it.accepted }
        assertTrue(rejected.any { it.ipAddress == "169.254.10.1" })
        assertTrue(rejected.any { it.ipAddress == "8.8.8.8" })
    }

    @Test
    fun `reports HOTSPOT_NOT_ENABLED when AP disabled and no tether hints exist`() {
        val result = HotspotIpSelector.selectBestHostIp(
            apStateHint = ApStateHint.DISABLED,
            wifiStaEnabled = true,
            activeTetherHints = emptyList(),
            observedInterfaces = listOf(
                ObservedNetworkInterface(
                    name = "wlan0",
                    upState = InterfaceUpState.UP,
                    ipv4Addresses = listOf(InterfaceIpv4Entry("192.168.1.40", 24)),
                ),
            ),
            linkSnapshots = listOf(
                LinkPropertiesSnapshot(
                    interfaceName = "wlan0",
                    transports = setOf("WIFI"),
                    ipv4Addresses = listOf(InterfaceIpv4Entry("192.168.1.40", 24)),
                ),
            ),
        )

        assertNull(result.selectedIpv4)
        assertEquals(HotspotErrorCode.HOTSPOT_NOT_ENABLED, result.errorCode)
    }

    @Test
    fun `accepts bridge tether interface rndis0 or br0 when AP is enabled`() {
        val result = HotspotIpSelector.selectBestHostIp(
            apStateHint = ApStateHint.ENABLED,
            wifiStaEnabled = false,
            activeTetherHints = emptyList(),
            observedInterfaces = listOf(
                ObservedNetworkInterface(
                    name = "br0",
                    upState = InterfaceUpState.UP,
                    ipv4Addresses = listOf(InterfaceIpv4Entry("172.20.10.1", 28)),
                ),
            ),
            linkSnapshots = emptyList(),
        )

        assertEquals("172.20.10.1", result.selectedIpv4)
        assertEquals("br0", result.selectedInterfaceName)
    }
}
