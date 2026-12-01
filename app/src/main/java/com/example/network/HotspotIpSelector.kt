package com.example.network

object HotspotIpSelector {

    private val excludedInterfacePrefixes = listOf(
        "lo",
        "tun",
        "tap",
        "ppp",
        "pptp",
        "l2tp",
        "ipsec",
        "wg",
        "utun",
        "xfrm",
        "ip_vti",
        "ip6_vti",
        "sit",
        "gre",
        "ip6tnl",
        "clat",
        "v4-",
        "rmnet",
        "ccmni",
        "pdp",
        "wwan",
        "cdma",
        "seth",
        "qmi",
        "svnet",
        "mhi",
        "epdg",
        "ims",
        "bt-pan",
        "bnep",
        "rndis",
        "usb",
        "ncm",
        "eth",
        "p2p",
        "aware",
        "wifi-aware",
        "dummy",
        "ifb",
        "teql",
        "bond",
    )

    private val dedicatedApPatterns = listOf(
        Regex("^ap\\d+.*$"),
        Regex("^ap[_-].*$"),
        Regex("^swlan\\d*.*$"),
        Regex("^softap\\d*.*$"),
        Regex("^wifi[-_]?ap\\d*.*$"),
        Regex("^wlan[-_]?ap\\d*.*$"),
        Regex("^uap\\d*.*$"),
        Regex("^sap\\d*.*$"),
    )

    private val secondaryWlanPatterns = listOf(
        Regex("^wlan[1-9]\\d*$"),
        Regex("^wl[1-9]\\d*$"),
    )

    private val sharedWlanPatterns = listOf(
        Regex("^wlan0$"),
        Regex("^wl0$"),
    )

    fun selectHotspotHost(
        observedInterfaces: List<ObservedNetworkInterface>,
        environment: SystemNetworkEnvironment,
        nowMs: Long = System.currentTimeMillis(),
    ): HotspotNetworkState {
        if (environment.wifiApStateHint == WifiApStateHint.DISABLING) {
            return HotspotNetworkState(
                status = HotspotDetectionStatus.INACTIVE,
                statusReason = "Hotspot is turning off",
                wifiApStateHint = environment.wifiApStateHint,
                lastUpdatedAtMs = nowMs,
            )
        }
        if (environment.wifiApStateHint == WifiApStateHint.FAILED) {
            return HotspotNetworkState(
                status = HotspotDetectionStatus.ERROR,
                statusReason = "Hotspot failed to initialize on device",
                wifiApStateHint = environment.wifiApStateHint,
                lastUpdatedAtMs = nowMs,
            )
        }

        val excludedInterfaces = (environment.excludedInterfaces + environment.wifiClientInterfaces)
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        val excludedAddresses = (environment.excludedAddresses + environment.wifiClientAddresses)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

        val candidates = mutableListOf<HotspotInterfaceCandidate>()
        var hasUpApInterfaceWithoutValidIp = false

        for (iface in observedInterfaces) {
            if (!iface.isUp || iface.isLoopback || iface.isVirtual || iface.isPointToPoint) {
                continue
            }
            val normalizedName = iface.name.trim().lowercase()
            if (normalizedName.isEmpty() || normalizedName in excludedInterfaces) {
                continue
            }

            val kind = classifyInterface(normalizedName) ?: continue
            val confidence = evaluateConfidence(kind, environment) ?: continue

            val validAddresses = iface.ipv4Addresses
                .asSequence()
                .map { it.copy(address = it.address.trim()) }
                .filter { isValidHotspotIpv4(it.address) }
                .filter { it.address !in excludedAddresses }
                .toList()

            if (validAddresses.isEmpty()) {
                if (kind == HotspotInterfaceKind.DEDICATED_AP ||
                    environment.wifiApStateHint == WifiApStateHint.ENABLED
                ) {
                    hasUpApInterfaceWithoutValidIp = true
                }
                continue
            }

            for (addr in validAddresses) {
                candidates.add(
                    HotspotInterfaceCandidate(
                        interfaceName = iface.name.trim(),
                        ipv4Address = addr.address,
                        prefixLength = addr.prefixLength,
                        kind = kind,
                        confidence = confidence,
                    ),
                )
            }
        }

        val sortedCandidates = candidates.sortedWith(
            compareBy<HotspotInterfaceCandidate>(
                { it.confidence.ordinal },
                { it.kind.ordinal },
                { if (isHostGatewayStyleAddress(it.ipv4Address)) 0 else 1 },
                { if (it.prefixLength == 24.toShort()) 0 else 1 },
                { it.interfaceName.lowercase() },
                { it.ipv4Address },
            ),
        )

        if (sortedCandidates.isNotEmpty()) {
            val selected = sortedCandidates.first()
            return HotspotNetworkState(
                status = HotspotDetectionStatus.DETECTED,
                ipv4Address = selected.ipv4Address,
                interfaceName = selected.interfaceName,
                confidence = selected.confidence,
                statusReason = "Hotspot active on ${selected.interfaceName} (${selected.ipv4Address})",
                candidates = sortedCandidates,
                wifiApStateHint = environment.wifiApStateHint,
                lastUpdatedAtMs = nowMs,
            )
        }

        return when {
            environment.wifiApStateHint == WifiApStateHint.ENABLING -> HotspotNetworkState(
                status = HotspotDetectionStatus.STARTING,
                statusReason = "Hotspot is starting; waiting for local IPv4 address",
                wifiApStateHint = environment.wifiApStateHint,
                lastUpdatedAtMs = nowMs,
            )
            environment.wifiApStateHint == WifiApStateHint.ENABLED || hasUpApInterfaceWithoutValidIp ->
                HotspotNetworkState(
                    status = HotspotDetectionStatus.IP_UNAVAILABLE,
                    statusReason = "Hotspot appears active, but no reliable local IPv4 address is assigned yet",
                    wifiApStateHint = environment.wifiApStateHint,
                    lastUpdatedAtMs = nowMs,
                )
            environment.isAirplaneModeOn -> HotspotNetworkState(
                status = HotspotDetectionStatus.AIRPLANE_MODE,
                statusReason = "Airplane mode is enabled",
                wifiApStateHint = environment.wifiApStateHint,
                lastUpdatedAtMs = nowMs,
            )
            else -> HotspotNetworkState(
                status = HotspotDetectionStatus.INACTIVE,
                statusReason = "Hotspot is not active",
                wifiApStateHint = environment.wifiApStateHint,
                lastUpdatedAtMs = nowMs,
            )
        }
    }

    fun classifyInterface(interfaceName: String): HotspotInterfaceKind? {
        val normalized = interfaceName.trim().lowercase()
        if (normalized.isEmpty() || isExcludedInterfaceName(normalized)) {
            return null
        }
        return when {
            dedicatedApPatterns.any { it.matches(normalized) } -> HotspotInterfaceKind.DEDICATED_AP
            secondaryWlanPatterns.any { it.matches(normalized) } -> HotspotInterfaceKind.SECONDARY_WLAN
            sharedWlanPatterns.any { it.matches(normalized) } -> HotspotInterfaceKind.SHARED_WLAN
            else -> null
        }
    }

    fun isExcludedInterfaceName(interfaceName: String): Boolean {
        val normalized = interfaceName.trim().lowercase()
        if (normalized.isEmpty()) return true
        if (normalized.contains(':')) return true
        if (dedicatedApPatterns.any { it.matches(normalized) }) return false
        return excludedInterfacePrefixes.any { prefix -> normalized.startsWith(prefix) }
    }

    fun isValidHotspotIpv4(rawIp: String?): Boolean {
        val octets = parseIpv4Octets(rawIp) ?: return false
        val o0 = octets[0]
        val o1 = octets[1]
        val o2 = octets[2]

        // Reject unspecified, loopback, link-local, multicast, broadcast, reserved
        if (o0 == 0 || o0 == 127 || o0 >= 224) return false
        if (o0 == 169 && o1 == 254) return false

        // Reject CGNAT (100.64.0.0/10) and 464XLAT / protocol assignment (192.0.0.0/24)
        if (o0 == 100 && o1 in 64..127) return false
        if (o0 == 192 && o1 == 0 && o2 == 0) return false

        // Accept strictly RFC 1918 site-local private IPv4 blocks used by SoftAP / LAN hosts
        return when {
            o0 == 10 -> true
            o0 == 172 && o1 in 16..31 -> true
            o0 == 192 && o1 == 168 -> true
            else -> false
        }
    }

    private fun evaluateConfidence(
        kind: HotspotInterfaceKind,
        environment: SystemNetworkEnvironment,
    ): HotspotDetectionConfidence? {
        return when (kind) {
            HotspotInterfaceKind.DEDICATED_AP -> HotspotDetectionConfidence.HIGH
            HotspotInterfaceKind.SECONDARY_WLAN -> {
                if (environment.wifiApStateHint == WifiApStateHint.ENABLED ||
                    environment.isWifiStaEnabled == false ||
                    environment.wifiClientInterfaces.isNotEmpty()
                ) {
                    HotspotDetectionConfidence.HIGH
                } else {
                    HotspotDetectionConfidence.MEDIUM
                }
            }
            HotspotInterfaceKind.SHARED_WLAN -> {
                // On single-radio devices, SoftAP reuses wlan0 while Wi-Fi STA is disabled or AP is explicitly enabled.
                when {
                    environment.wifiApStateHint == WifiApStateHint.ENABLED -> HotspotDetectionConfidence.HIGH
                    environment.isWifiStaEnabled == false -> HotspotDetectionConfidence.HIGH
                    else -> null
                }
            }
        }
    }

    fun buildSharingUrl(
        hotspotState: HotspotNetworkState,
        port: Int,
        requireSessionToken: Boolean = false,
        sessionToken: String? = null,
    ): String? {
        if (!hotspotState.isReadyForHotspot) return null
        val ip = hotspotState.ipv4Address?.takeIf { isValidHotspotIpv4(it) } ?: return null
        val safePort = port.coerceIn(1024, 65535)
        return if (requireSessionToken && !sessionToken.isNullOrBlank()) {
            "http://$ip:$safePort/?t=$sessionToken"
        } else {
            "http://$ip:$safePort/"
        }
    }

    private fun isHostGatewayStyleAddress(ipv4: String): Boolean {
        val octets = parseIpv4Octets(ipv4) ?: return false
        return octets[3] == 1
    }

    private fun parseIpv4Octets(rawIp: String?): IntArray? {
        val trimmed = rawIp?.trim() ?: return null
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split('.')
        if (parts.size != 4) return null
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val part = parts[i]
            if (part.isEmpty() || part.length > 3 || !part.all { it.isDigit() }) {
                return null
            }
            val value = part.toIntOrNull() ?: return null
            if (value !in 0..255) return null
            octets[i] = value
        }
        return octets
    }
}
