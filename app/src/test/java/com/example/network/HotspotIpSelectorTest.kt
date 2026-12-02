package com.example.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HotspotIpSelectorTest {

    @Test
    fun `isValidHotspotIpv4 accepts RFC1918 ranges and rejects loopback, link-local, CGNAT, and public IPs`() {
        assertTrue(HotspotIpSelector.isValidHotspotIpv4("192.168.43.1"))
        assertTrue(HotspotIpSelector.isValidHotspotIpv4("192.168.84.229"))
        assertTrue(HotspotIpSelector.isValidHotspotIpv4("192.168.137.1"))
        assertTrue(HotspotIpSelector.isValidHotspotIpv4("10.42.0.1"))
        assertTrue(HotspotIpSelector.isValidHotspotIpv4("172.16.0.1"))
        assertTrue(HotspotIpSelector.isValidHotspotIpv4("172.31.255.10"))

        assertFalse(HotspotIpSelector.isValidHotspotIpv4("127.0.0.1"))
        assertFalse(HotspotIpSelector.isValidHotspotIpv4("169.254.10.20"))
        assertFalse(HotspotIpSelector.isValidHotspotIpv4("0.0.0.0"))
        assertFalse(HotspotIpSelector.isValidHotspotIpv4("100.64.0.1"))
        assertFalse(HotspotIpSelector.isValidHotspotIpv4("100.127.255.254"))
        assertFalse(HotspotIpSelector.isValidHotspotIpv4("192.0.0.4"))
        assertFalse(HotspotIpSelector.isValidHotspotIpv4("224.0.0.251"))
        assertFalse(HotspotIpSelector.isValidHotspotIpv4("255.255.255.255"))
        assertFalse(HotspotIpSelector.isValidHotspotIpv4("8.8.8.8"))
        assertFalse(HotspotIpSelector.isValidHotspotIpv4("172.32.0.1"))
        assertFalse(HotspotIpSelector.isValidHotspotIpv4("192.169.1.1"))
        assertFalse(HotspotIpSelector.isValidHotspotIpv4("fe80::1"))
        assertFalse(HotspotIpSelector.isValidHotspotIpv4(""))
        assertFalse(HotspotIpSelector.isValidHotspotIpv4(null))
    }

    @Test
    fun `classifyInterface identifies dedicated AP, secondary wlan, shared wlan, and excludes unrelated`() {
        assertEquals(HotspotInterfaceKind.DEDICATED_AP, HotspotIpSelector.classifyInterface("ap0"))
        assertEquals(HotspotInterfaceKind.DEDICATED_AP, HotspotIpSelector.classifyInterface("ap_br0"))
        assertEquals(HotspotInterfaceKind.DEDICATED_AP, HotspotIpSelector.classifyInterface("swlan0"))
        assertEquals(HotspotInterfaceKind.DEDICATED_AP, HotspotIpSelector.classifyInterface("softap0"))
        assertEquals(HotspotInterfaceKind.DEDICATED_AP, HotspotIpSelector.classifyInterface("wifi-ap0"))
        assertEquals(HotspotInterfaceKind.DEDICATED_AP, HotspotIpSelector.classifyInterface("wlan_ap0"))
        assertEquals(HotspotInterfaceKind.DEDICATED_AP, HotspotIpSelector.classifyInterface("uap0"))
        assertEquals(HotspotInterfaceKind.DEDICATED_AP, HotspotIpSelector.classifyInterface("sap0"))

        assertEquals(HotspotInterfaceKind.SECONDARY_WLAN, HotspotIpSelector.classifyInterface("wlan1"))
        assertEquals(HotspotInterfaceKind.SECONDARY_WLAN, HotspotIpSelector.classifyInterface("wlan2"))
        assertEquals(HotspotInterfaceKind.SECONDARY_WLAN, HotspotIpSelector.classifyInterface("wl1"))

        assertEquals(HotspotInterfaceKind.SHARED_WLAN, HotspotIpSelector.classifyInterface("wlan0"))
        assertEquals(HotspotInterfaceKind.SHARED_WLAN, HotspotIpSelector.classifyInterface("wl0"))

        assertNull(HotspotIpSelector.classifyInterface("lo"))
        assertNull(HotspotIpSelector.classifyInterface("tun0"))
        assertNull(HotspotIpSelector.classifyInterface("wg0"))
        assertNull(HotspotIpSelector.classifyInterface("rmnet_data0"))
        assertNull(HotspotIpSelector.classifyInterface("v4-rmnet_data0"))
        assertNull(HotspotIpSelector.classifyInterface("ccmni0"))
        assertNull(HotspotIpSelector.classifyInterface("rndis0"))
        assertNull(HotspotIpSelector.classifyInterface("usb0"))
        assertNull(HotspotIpSelector.classifyInterface("eth0"))
        assertNull(HotspotIpSelector.classifyInterface("bt-pan"))
        assertNull(HotspotIpSelector.classifyInterface("bnep0"))
        assertNull(HotspotIpSelector.classifyInterface("p2p-wlan0-0"))
        assertNull(HotspotIpSelector.classifyInterface("dummy0"))
        assertNull(HotspotIpSelector.classifyInterface("wlan0:1"))
    }

    @Test
    fun `detects randomized IP on dedicated AP interface during STA plus AP concurrency`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "lo",
                isUp = true,
                isLoopback = true,
                ipv4Addresses = listOf(ObservedIpv4Address("127.0.0.1", 8)),
            ),
            ObservedNetworkInterface(
                name = "rmnet_data0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("10.145.22.9", 30)),
            ),
            ObservedNetworkInterface(
                name = "tun0",
                isUp = true,
                isPointToPoint = true,
                ipv4Addresses = listOf(ObservedIpv4Address("10.8.0.2", 24)),
            ),
            ObservedNetworkInterface(
                name = "wlan0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.1.45", 24)),
            ),
            ObservedNetworkInterface(
                name = "ap_br0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.84.229", 24)),
            ),
        )
        val env = SystemNetworkEnvironment(
            wifiClientInterfaces = setOf("wlan0"),
            wifiClientAddresses = setOf("192.168.1.45"),
            excludedInterfaces = setOf("rmnet_data0", "tun0"),
            excludedAddresses = setOf("10.145.22.9", "10.8.0.2"),
            isWifiStaEnabled = true,
            wifiApStateHint = WifiApStateHint.UNKNOWN,
        )

        val state = HotspotIpSelector.selectHotspotHost(interfaces, env, nowMs = 1000L)

        assertEquals(HotspotDetectionStatus.DETECTED, state.status)
        assertTrue(state.isReadyForHotspot)
        assertEquals("192.168.84.229", state.ipv4Address)
        assertEquals("ap_br0", state.interfaceName)
        assertEquals(HotspotDetectionConfidence.HIGH, state.confidence)
        assertEquals(1, state.candidates.size)
    }

    @Test
    fun `detects Samsung swlan0 hotspot IP without relying on broadcasts`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "rmnet0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("100.64.8.12", 24)),
            ),
            ObservedNetworkInterface(
                name = "swlan0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.191.50", 24)),
            ),
        )
        val env = SystemNetworkEnvironment(
            excludedInterfaces = setOf("rmnet0"),
            excludedAddresses = setOf("100.64.8.12"),
            isWifiStaEnabled = false,
            wifiApStateHint = WifiApStateHint.UNKNOWN,
        )

        val state = HotspotIpSelector.selectHotspotHost(interfaces, env, nowMs = 2000L)

        assertEquals(HotspotDetectionStatus.DETECTED, state.status)
        assertEquals("192.168.191.50", state.ipv4Address)
        assertEquals("swlan0", state.interfaceName)
    }

    @Test
    fun `detects single-radio wlan0 Hotspot when Wi-Fi STA is disabled`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "wlan0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("172.20.10.1", 28)),
            ),
        )
        val env = SystemNetworkEnvironment(
            isWifiStaEnabled = false,
            wifiApStateHint = WifiApStateHint.UNKNOWN,
        )

        val state = HotspotIpSelector.selectHotspotHost(interfaces, env)

        assertEquals(HotspotDetectionStatus.DETECTED, state.status)
        assertEquals("172.20.10.1", state.ipv4Address)
        assertEquals("wlan0", state.interfaceName)
        assertEquals(HotspotDetectionConfidence.HIGH, state.confidence)
    }

    @Test
    fun `does NOT return Wi-Fi client IP when connected to router and Hotspot is off`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "wlan0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.0.105", 24)),
            ),
            ObservedNetworkInterface(
                name = "tun0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("10.10.0.2", 24)),
            ),
        )
        val env = SystemNetworkEnvironment(
            wifiClientInterfaces = setOf("wlan0"),
            wifiClientAddresses = setOf("192.168.0.105"),
            excludedInterfaces = setOf("tun0"),
            excludedAddresses = setOf("10.10.0.2"),
            isWifiStaEnabled = true,
            wifiApStateHint = WifiApStateHint.DISABLED,
        )

        val state = HotspotIpSelector.selectHotspotHost(interfaces, env)

        assertEquals(HotspotDetectionStatus.INACTIVE, state.status)
        assertFalse(state.isReadyForHotspot)
        assertNull(state.ipv4Address)
        assertNull(state.interfaceName)
    }

    @Test
    fun `excludes custom-named VPN and USB tether interfaces tracked via ConnectivityManager`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "wlan1", // even if named like secondary wlan, if CM marks it VPN/USB, exclude it
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("10.66.66.1", 24)),
            ),
            ObservedNetworkInterface(
                name = "rndis0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.42.129", 24)),
            ),
        )
        val env = SystemNetworkEnvironment(
            excludedInterfaces = setOf("wlan1"),
            excludedAddresses = setOf("10.66.66.1"),
            isWifiStaEnabled = false,
        )

        val state = HotspotIpSelector.selectHotspotHost(interfaces, env)

        assertEquals(HotspotDetectionStatus.INACTIVE, state.status)
        assertNull(state.ipv4Address)
    }

    @Test
    fun `returns STARTING when Hotspot is enabling without assigned IP`() {
        val env = SystemNetworkEnvironment(
            isWifiStaEnabled = false,
            wifiApStateHint = WifiApStateHint.ENABLING,
        )

        val state = HotspotIpSelector.selectHotspotHost(emptyList(), env)

        assertEquals(HotspotDetectionStatus.STARTING, state.status)
        assertNull(state.ipv4Address)
        assertFalse(state.isReadyForHotspot)
    }

    @Test
    fun `returns IP_UNAVAILABLE instead of fake IP when AP interface only has link-local or no IPv4`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "ap0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("169.254.21.9", 16)),
            ),
        )
        val env = SystemNetworkEnvironment(
            isWifiStaEnabled = true,
            wifiApStateHint = WifiApStateHint.ENABLED,
        )

        val state = HotspotIpSelector.selectHotspotHost(interfaces, env)

        assertEquals(HotspotDetectionStatus.IP_UNAVAILABLE, state.status)
        assertNull(state.ipv4Address)
        assertFalse(state.isReadyForHotspot)
    }

    @Test
    fun `prefers dedicated AP over secondary wlan and handles dynamic IP updates`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "wlan1",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.99.5", 24)),
            ),
            ObservedNetworkInterface(
                name = "ap0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.120.14", 24)),
            ),
        )
        val env = SystemNetworkEnvironment(isWifiStaEnabled = true)

        val first = HotspotIpSelector.selectHotspotHost(interfaces, env, nowMs = 100L)
        assertEquals("ap0", first.interfaceName)
        assertEquals("192.168.120.14", first.ipv4Address)

        val rotatedInterfaces = listOf(
            ObservedNetworkInterface(
                name = "ap0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("10.178.44.1", 24)),
            ),
        )
        val second = HotspotIpSelector.selectHotspotHost(rotatedInterfaces, env, nowMs = 500L)
        assertEquals("ap0", second.interfaceName)
        assertEquals("10.178.44.1", second.ipv4Address)
        assertFalse(first.sameDetectionMeaning(second))
    }

    @Test
    fun `sameDetectionMeaning ignores timestamps when state and IP are unchanged`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "ap0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.55.1", 24)),
            ),
        )
        val env = SystemNetworkEnvironment(isWifiStaEnabled = false)

        val s1 = HotspotIpSelector.selectHotspotHost(interfaces, env, nowMs = 100L)
        val s2 = HotspotIpSelector.selectHotspotHost(interfaces, env, nowMs = 9999L)
        assertTrue(s1.sameDetectionMeaning(s2))
    }

    @Test
    fun `buildSharingUrl formats detected Hotspot URL and returns null when inactive`() {
        val detected = HotspotNetworkState(
            status = HotspotDetectionStatus.DETECTED,
            ipv4Address = "192.168.137.1",
            interfaceName = "ap0",
        )
        assertEquals(
            "http://192.168.137.1:8080/",
            HotspotIpSelector.buildSharingUrl(detected, port = 8080),
        )
        assertEquals(
            "http://192.168.137.1:9090/?t=myToken123",
            HotspotIpSelector.buildSharingUrl(
                hotspotState = detected,
                port = 9090,
                requireSessionToken = true,
                sessionToken = "myToken123",
            ),
        )

        val inactive = HotspotNetworkState(
            status = HotspotDetectionStatus.INACTIVE,
            ipv4Address = null,
        )
        assertNull(HotspotIpSelector.buildSharingUrl(inactive, port = 8080))

        val unavailable = HotspotNetworkState(
            status = HotspotDetectionStatus.IP_UNAVAILABLE,
            ipv4Address = "192.168.137.1",
        )
        assertNull(HotspotIpSelector.buildSharingUrl(unavailable, port = 8080))
    }

    @Test
    fun `detects bridged SoftAP IP on br0 when ap0 is up without an IPv4 address`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "ap0",
                isUp = true,
                ipv4Addresses = emptyList(),
            ),
            ObservedNetworkInterface(
                name = "br0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.144.1", 24)),
            ),
            ObservedNetworkInterface(
                name = "wlan0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.1.50", 24)),
            ),
        )
        val env = SystemNetworkEnvironment(
            wifiClientInterfaces = setOf("wlan0"),
            wifiClientAddresses = setOf("192.168.1.50"),
            isWifiStaEnabled = true,
            wifiApStateHint = WifiApStateHint.ENABLED,
        )

        val state = HotspotIpSelector.selectHotspotHost(interfaces, env)

        assertEquals(HotspotDetectionStatus.DETECTED, state.status)
        assertTrue(state.isHotspotEnabled)
        assertTrue(state.isInterfaceDetected)
        assertTrue(state.isIpv4Detected)
        assertEquals("br0", state.interfaceName)
        assertEquals("192.168.144.1", state.ipv4Address)
        assertEquals(HotspotDetectionConfidence.HIGH, state.confidence)
    }

    @Test
    fun `detects Broadcom wl0_1 and OEM AP variants even when marked virtual`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "wl0.1",
                isUp = true,
                isVirtual = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.49.1", 24)),
            ),
        )
        val env = SystemNetworkEnvironment(
            isWifiStaEnabled = true,
            wifiApStateHint = WifiApStateHint.ENABLED,
        )

        val state = HotspotIpSelector.selectHotspotHost(interfaces, env)

        assertEquals(HotspotDetectionStatus.DETECTED, state.status)
        assertEquals("wl0.1", state.interfaceName)
        assertEquals("192.168.49.1", state.ipv4Address)
        assertEquals(HotspotInterfaceKind.SECONDARY_WLAN, HotspotIpSelector.classifyInterface("wl0.1"))
        assertEquals(HotspotInterfaceKind.DEDICATED_AP, HotspotIpSelector.classifyInterface("wlan0_ap"))
        assertEquals(HotspotInterfaceKind.DEDICATED_AP, HotspotIpSelector.classifyInterface("apbr0"))
        assertEquals(HotspotInterfaceKind.BRIDGE_OR_TETHER, HotspotIpSelector.classifyInterface("tether_ap0"))
    }

    @Test
    fun `retains Hotspot interface when SIOCGIFFLAGS isUp cannot be queried due to SELinux`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "softap0",
                isUp = true,
                isUpKnown = false,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.210.1", 24)),
            ),
        )
        val env = SystemNetworkEnvironment(
            wifiApStateHint = WifiApStateHint.ENABLED,
        )

        val state = HotspotIpSelector.selectHotspotHost(interfaces, env)

        assertEquals(HotspotDetectionStatus.DETECTED, state.status)
        assertEquals("softap0", state.interfaceName)
        assertEquals("192.168.210.1", state.ipv4Address)
    }

    @Test
    fun `rejects arbitrary unrecognized private interface without tether corroboration and accepts when tether-corroborated`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "rmnet_data0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("10.22.14.9", 30)),
            ),
            ObservedNetworkInterface(
                name = "oem_hotspot0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.155.1", 24)),
                ipv6Addresses = listOf(ObservedIpv6Address("fe80::1", 64)),
            ),
        )

        val uncorroboratedEnv = SystemNetworkEnvironment(
            excludedInterfaces = setOf("rmnet_data0"),
            excludedAddresses = setOf("10.22.14.9"),
            wifiApStateHint = WifiApStateHint.ENABLED,
        )
        val uncorroboratedState = HotspotIpSelector.selectHotspotHost(interfaces, uncorroboratedEnv)
        assertEquals(HotspotDetectionStatus.IP_UNAVAILABLE, uncorroboratedState.status)
        assertNull(uncorroboratedState.ipv4Address)

        val corroboratedEnv = uncorroboratedEnv.copy(
            tetherHintInterfaces = setOf("oem_hotspot0"),
        )
        val corroboratedState = HotspotIpSelector.selectHotspotHost(interfaces, corroboratedEnv)
        assertEquals(HotspotDetectionStatus.DETECTED, corroboratedState.status)
        assertEquals("oem_hotspot0", corroboratedState.interfaceName)
        assertEquals("192.168.155.1", corroboratedState.ipv4Address)
        assertEquals(HotspotDetectionConfidence.HIGH, corroboratedState.confidence)
    }

    @Test
    fun `rejects host-only slash-32 tunnel address on bridge without tether corroboration`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "br0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.144.1", 32)),
            ),
        )
        val env = SystemNetworkEnvironment(
            wifiApStateHint = WifiApStateHint.ENABLED,
        )

        val state = HotspotIpSelector.selectHotspotHost(interfaces, env)

        assertEquals(HotspotDetectionStatus.IP_UNAVAILABLE, state.status)
        assertNull(state.ipv4Address)
        val decision = state.diagnosticReport?.candidateDecisions?.singleOrNull()
        assertFalse(decision?.accepted ?: true)
        assertTrue(decision?.reason?.contains("/32") == true)
    }

    @Test
    fun `separates Hotspot enabled, interface detected, and IPv4 detected states`() {
        val apIfaceWithoutIp = listOf(
            ObservedNetworkInterface(
                name = "ap0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("169.254.1.2", 16)),
                ipv6Addresses = listOf(ObservedIpv6Address("fe80::abcd", 64)),
            ),
        )
        val envEnabled = SystemNetworkEnvironment(wifiApStateHint = WifiApStateHint.ENABLED)

        val withIface = HotspotIpSelector.selectHotspotHost(apIfaceWithoutIp, envEnabled)
        assertEquals(HotspotDetectionStatus.IP_UNAVAILABLE, withIface.status)
        assertTrue(withIface.isHotspotEnabled)
        assertTrue(withIface.isInterfaceDetected)
        assertFalse(withIface.isIpv4Detected)
        assertEquals("ap0", withIface.interfaceName)
        assertTrue(withIface.diagnosticSummary!!.contains("169.254.1.2"))

        val withoutIface = HotspotIpSelector.selectHotspotHost(emptyList(), envEnabled)
        assertEquals(HotspotDetectionStatus.IP_UNAVAILABLE, withoutIface.status)
        assertTrue(withoutIface.isHotspotEnabled)
        assertFalse(withoutIface.isInterfaceDetected)
        assertFalse(withoutIface.isIpv4Detected)
        assertNull(withoutIface.interfaceName)
    }

    @Test
    fun `diagnostic report records IPv4, IPv6, unknown up state, exclusions, LinkProperties, and formatted output`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "wlan0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("192.168.1.45", 24)),
                ipv6Addresses = listOf(ObservedIpv6Address("fe80::10", 64)),
            ),
            ObservedNetworkInterface(
                name = "ap0",
                isUp = true,
                isUpKnown = false,
                ipv4Addresses = emptyList(),
                ipv6Addresses = listOf(ObservedIpv6Address("fe80::20", 64)),
            ),
        )
        val env = SystemNetworkEnvironment(
            wifiClientInterfaces = setOf("wlan0"),
            wifiClientAddresses = setOf("192.168.1.45"),
            linkProperties = listOf(
                LinkPropertiesDiagnostic(
                    interfaceName = "wlan0",
                    transports = listOf("WIFI"),
                    ipv4Addresses = listOf("192.168.1.45/24"),
                    ipv6Addresses = listOf("fe80::10/64"),
                    routes = listOf("0.0.0.0/0->192.168.1.1"),
                ),
            ),
            isWifiStaEnabled = true,
            wifiApStateHint = WifiApStateHint.ENABLED,
        )

        val state = HotspotIpSelector.selectHotspotHost(interfaces, env)
        val report = state.diagnosticReport!!

        assertEquals(HotspotDetectionStatus.IP_UNAVAILABLE, report.detectionStatus)
        assertEquals(2, report.interfaces.size)
        assertEquals(InterfaceUpState.UNKNOWN, report.interfaces[1].upState)
        assertEquals(1, report.excludedInterfaces.size)
        assertEquals("wlan0", report.excludedInterfaces.first().name)
        assertEquals(1, report.linkProperties.size)
        assertEquals(1, report.candidateDecisions.size)
        assertFalse(report.candidateDecisions.first().accepted)

        val formatted = report.formatShareableReport("Not bound (STOPPED, Configured port: 8080)")
        assertTrue(formatted.contains("Detection Status: IP_UNAVAILABLE"))
        assertTrue(formatted.contains("fe80::20/64"))
        assertTrue(formatted.contains("state=UNKNOWN"))
        assertTrue(formatted.contains("Server Binding: Not bound (STOPPED, Configured port: 8080)"))
        assertTrue(formatted.contains("REJECTED"))
    }

    @Test
    fun `selects tether-hinted wlan0 reported as TRANSPORT_WIFI when Hotspot AP is enabled and Wi-Fi STA is disabled`() {
        val interfaces = listOf(
            ObservedNetworkInterface(
                name = "lo",
                isUp = true,
                isLoopback = true,
                ipv4Addresses = listOf(ObservedIpv4Address("127.0.0.1", 8)),
            ),
            ObservedNetworkInterface(
                name = "rmnet_data0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("10.220.4.18", 30)),
            ),
            ObservedNetworkInterface(
                name = "tun0",
                isUp = true,
                isPointToPoint = true,
                ipv4Addresses = listOf(ObservedIpv4Address("10.8.0.2", 24)),
            ),
            ObservedNetworkInterface(
                name = "wlan0",
                isUp = true,
                ipv4Addresses = listOf(ObservedIpv4Address("10.104.39.43", 24)),
                ipv6Addresses = listOf(ObservedIpv6Address("fe80::1234", 64)),
            ),
        )
        val env = SystemNetworkEnvironment(
            wifiClientInterfaces = setOf("wlan0"),
            wifiClientAddresses = setOf("10.104.39.43"),
            excludedInterfaces = setOf("rmnet_data0", "tun0"),
            excludedAddresses = setOf("10.220.4.18", "10.8.0.2"),
            tetherHintInterfaces = setOf("wlan0"),
            linkProperties = listOf(
                LinkPropertiesDiagnostic(
                    interfaceName = "wlan0",
                    transports = listOf("WIFI"),
                    ipv4Addresses = listOf("10.104.39.43/24"),
                    ipv6Addresses = listOf("fe80::1234/64"),
                    routes = listOf("fe80::/64", "10.104.39.0/24"),
                ),
            ),
            isWifiStaEnabled = false,
            wifiApStateHint = WifiApStateHint.ENABLED,
        )

        val state = HotspotIpSelector.selectHotspotHost(interfaces, env)

        assertEquals(HotspotDetectionStatus.DETECTED, state.status)
        assertTrue(state.isHotspotEnabled)
        assertTrue(state.isInterfaceDetected)
        assertTrue(state.isIpv4Detected)
        assertTrue(state.isReadyForHotspot)
        assertEquals("wlan0", state.interfaceName)
        assertEquals("10.104.39.43", state.ipv4Address)
        assertEquals(HotspotDetectionConfidence.HIGH, state.confidence)
        assertEquals(
            "http://10.104.39.43:8080/",
            HotspotIpSelector.buildSharingUrl(state, port = 8080),
        )
    }

    @Test
    fun `selects tether-hinted wlan0 with unknown up state and preserves exclusion when Wi-Fi STA is enabled or non-hotspot transport applies`() {
        val wlanUnknownUp = ObservedNetworkInterface(
            name = "wlan0",
            isUp = true,
            isUpKnown = false,
            ipv4Addresses = listOf(ObservedIpv4Address("10.104.39.43", 24)),
        )
        val enabledStaOffEnv = SystemNetworkEnvironment(
            wifiClientInterfaces = setOf("wlan0"),
            wifiClientAddresses = setOf("10.104.39.43"),
            tetherHintInterfaces = setOf("wlan0"),
            isWifiStaEnabled = false,
            wifiApStateHint = WifiApStateHint.ENABLED,
        )
        val detected = HotspotIpSelector.selectHotspotHost(listOf(wlanUnknownUp), enabledStaOffEnv)
        assertEquals(HotspotDetectionStatus.DETECTED, detected.status)
        assertEquals("10.104.39.43", detected.ipv4Address)

        // If Wi-Fi STA is still enabled, TRANSPORT_WIFI wlan0 must remain excluded
        val staActiveState = HotspotIpSelector.selectHotspotHost(
            listOf(wlanUnknownUp),
            enabledStaOffEnv.copy(isWifiStaEnabled = true),
        )
        assertEquals(HotspotDetectionStatus.IP_UNAVAILABLE, staActiveState.status)
        assertNull(staActiveState.ipv4Address)

        // If ConnectivityManager marks the interface as non-Hotspot (VPN/Cellular/USB), exclusion remains enforced
        val nonHotspotTransportState = HotspotIpSelector.selectHotspotHost(
            listOf(wlanUnknownUp),
            enabledStaOffEnv.copy(excludedInterfaces = setOf("wlan0")),
        )
        assertEquals(HotspotDetectionStatus.IP_UNAVAILABLE, nonHotspotTransportState.status)
        assertNull(nonHotspotTransportState.ipv4Address)
    }
}
