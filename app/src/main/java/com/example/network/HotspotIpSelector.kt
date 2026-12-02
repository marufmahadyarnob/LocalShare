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
        Regex("^apbr\\d*.*$"),
        Regex("^swlan\\d*.*$"),
        Regex("^softap\\d*.*$"),
        Regex("^soft[_-]?ap\\d*.*$"),
        Regex("^wifi[-_]?ap\\d*.*$"),
        Regex("^wlan[-_]?ap\\d*.*$"),
        Regex("^wlan\\d*[_-]?ap\\d*$"),
        Regex("^wlap\\d*.*$"),
        Regex("^uap\\d*.*$"),
        Regex("^sap\\d*.*$"),
        Regex("^athap\\d*.*$"),
    )

    private val bridgeTetherPatterns = listOf(
        Regex("^br\\d+.*$"),
        Regex("^bridge\\d*.*$"),
        Regex("^br[-_](ap|softap|wlan|tether).*$"),
        Regex("^tether\\d*.*$"),
        Regex("^tether[_-].*$"),
    )

    private val secondaryWlanPatterns = listOf(
        Regex("^wlan[1-9]\\d*$"),
        Regex("^wl[1-9]\\d*$"),
        Regex("^wl\\d+\\.\\d+$"),
        Regex("^wlan\\d+\\.\\d+$"),
        Regex("^wifi[1-9]\\d*$"),
    )

    private val sharedWlanPatterns = listOf(
        Regex("^wlan0$"),
        Regex("^wl0$"),
        Regex("^wifi0$"),
        Regex("^ath0$"),
        Regex("^ra0$"),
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
                isHotspotEnabled = false,
                isInterfaceDetected = false,
                isIpv4Detected = false,
                diagnosticSummary = "wifiApStateHint=DISABLING",
                lastUpdatedAtMs = nowMs,
            )
        }
        if (environment.wifiApStateHint == WifiApStateHint.FAILED) {
            return HotspotNetworkState(
                status = HotspotDetectionStatus.ERROR,
                statusReason = "Hotspot failed to initialize on device",
                wifiApStateHint = environment.wifiApStateHint,
                isHotspotEnabled = false,
                isInterfaceDetected = false,
                isIpv4Detected = false,
                diagnosticSummary = "wifiApStateHint=FAILED",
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

        val tetherHints = environment.tetherHintInterfaces
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && !isExcludedInterfaceName(it) }
            .toSet()

        val hotspotConfirmedActive = environment.wifiApStateHint == WifiApStateHint.ENABLED ||
            tetherHints.isNotEmpty()

        val candidates = mutableListOf<HotspotInterfaceCandidate>()
        var detectedInterfaceName: String? = null
        var hasDetectedHotspotInterface = false
        val diagnosticLines = mutableListOf<String>()

        for (iface in observedInterfaces) {
            val rawName = iface.name.trim()
            val normalizedName = rawName.lowercase()
            val addrSummary = if (iface.ipv4Addresses.isEmpty()) {
                "none"
            } else {
                iface.ipv4Addresses.joinToString(",") {
                    if (it.prefixLength != null) "${it.address}/${it.prefixLength}" else it.address
                }
            }

            if (normalizedName.isEmpty()) continue
            if (iface.isLoopback) {
                diagnosticLines.add("$rawName: excluded(loopback, ips=$addrSummary)")
                continue
            }
            if (iface.isPointToPoint) {
                diagnosticLines.add("$rawName: excluded(pointToPoint, ips=$addrSummary)")
                continue
            }
            if (iface.isUpKnown && !iface.isUp) {
                diagnosticLines.add("$rawName: excluded(down, ips=$addrSummary)")
                continue
            }
            if (normalizedName in excludedInterfaces) {
                val reason = if (normalizedName in environment.wifiClientInterfaces.map { it.lowercase() }) {
                    "cm_wifi_client"
                } else {
                    "cm_non_hotspot_transport"
                }
                diagnosticLines.add("$rawName: excluded($reason, ips=$addrSummary)")
                continue
            }
            if (isExcludedInterfaceName(normalizedName)) {
                diagnosticLines.add("$rawName: excluded(name_prefix_or_alias, ips=$addrSummary)")
                continue
            }

            val explicitKind = classifyInterface(normalizedName)
            val matchesTetherHint = normalizedName in tetherHints
            val kind = when {
                explicitKind != null -> explicitKind
                matchesTetherHint -> HotspotInterfaceKind.BRIDGE_OR_TETHER
                hotspotConfirmedActive -> HotspotInterfaceKind.AP_FALLBACK
                else -> {
                    diagnosticLines.add("$rawName: excluded(unrecognized_name_hotspot_not_confirmed, ips=$addrSummary)")
                    continue
                }
            }

            if (iface.isVirtual &&
                kind != HotspotInterfaceKind.DEDICATED_AP &&
                kind != HotspotInterfaceKind.BRIDGE_OR_TETHER &&
                kind != HotspotInterfaceKind.SECONDARY_WLAN
            ) {
                diagnosticLines.add("$rawName: excluded(virtual_non_ap, ips=$addrSummary)")
                continue
            }

            val confidence = evaluateConfidence(kind, environment, matchesTetherHint)
            if (confidence == null) {
                diagnosticLines.add("$rawName: excluded(shared_wlan_sta_still_active, ips=$addrSummary)")
                continue
            }

            val isDefinitelyHotspotIface = kind == HotspotInterfaceKind.DEDICATED_AP ||
                kind == HotspotInterfaceKind.BRIDGE_OR_TETHER ||
                matchesTetherHint ||
                (kind == HotspotInterfaceKind.SECONDARY_WLAN && hotspotConfirmedActive) ||
                (kind == HotspotInterfaceKind.SHARED_WLAN && environment.isWifiStaEnabled == false)

            if (isDefinitelyHotspotIface) {
                hasDetectedHotspotInterface = true
                if (detectedInterfaceName == null) {
                    detectedInterfaceName = rawName
                }
            }

            val validAddresses = iface.ipv4Addresses
                .asSequence()
                .map { it.copy(address = it.address.trim()) }
                .filter { isValidHotspotIpv4(it.address) && it.address !in excludedAddresses }
                .distinctBy { it.address }
                .toList()

            if (validAddresses.isEmpty()) {
                val reason = if (iface.ipv4Addresses.isEmpty()) {
                    "no_ipv4_assigned"
                } else {
                    "no_valid_rfc1918_ipv4(ips=$addrSummary)"
                }
                diagnosticLines.add("$rawName($kind): interface_up_without_valid_ip($reason, isUpKnown=${iface.isUpKnown})")
                continue
            }

            hasDetectedHotspotInterface = true
            diagnosticLines.add(
                "$rawName($kind/$confidence): candidate_ips=${validAddresses.joinToString(",") { it.address }} (isUpKnown=${iface.isUpKnown})",
            )

            for (addr in validAddresses) {
                candidates.add(
                    HotspotInterfaceCandidate(
                        interfaceName = rawName,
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

        val diagSummary = buildDiagnosticsString(
            environment = environment,
            tetherHints = tetherHints,
            interfaceLines = diagnosticLines,
            selected = sortedCandidates.firstOrNull(),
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
                isHotspotEnabled = true,
                isInterfaceDetected = true,
                isIpv4Detected = true,
                diagnosticSummary = diagSummary,
                lastUpdatedAtMs = nowMs,
            )
        }

        val hotspotEnabled = hotspotConfirmedActive || hasDetectedHotspotInterface

        return when {
            environment.wifiApStateHint == WifiApStateHint.ENABLING -> HotspotNetworkState(
                status = HotspotDetectionStatus.STARTING,
                interfaceName = detectedInterfaceName,
                statusReason = "Hotspot is starting; waiting for local IPv4 address",
                wifiApStateHint = environment.wifiApStateHint,
                isHotspotEnabled = false,
                isInterfaceDetected = hasDetectedHotspotInterface,
                isIpv4Detected = false,
                diagnosticSummary = diagSummary,
                lastUpdatedAtMs = nowMs,
            )
            hotspotEnabled -> {
                val reason = if (hasDetectedHotspotInterface && detectedInterfaceName != null) {
                    "Hotspot interface ($detectedInterfaceName) active, waiting for IPv4 address"
                } else {
                    "Mobile Hotspot is active, but no local IPv4 address was exposed by Android"
                }
                HotspotNetworkState(
                    status = HotspotDetectionStatus.IP_UNAVAILABLE,
                    interfaceName = detectedInterfaceName,
                    statusReason = reason,
                    wifiApStateHint = environment.wifiApStateHint,
                    isHotspotEnabled = true,
                    isInterfaceDetected = hasDetectedHotspotInterface,
                    isIpv4Detected = false,
                    diagnosticSummary = diagSummary,
                    lastUpdatedAtMs = nowMs,
                )
            }
            environment.isAirplaneModeOn -> HotspotNetworkState(
                status = HotspotDetectionStatus.AIRPLANE_MODE,
                statusReason = "Airplane mode is enabled",
                wifiApStateHint = environment.wifiApStateHint,
                isHotspotEnabled = false,
                isInterfaceDetected = false,
                isIpv4Detected = false,
                diagnosticSummary = diagSummary,
                lastUpdatedAtMs = nowMs,
            )
            else -> HotspotNetworkState(
                status = HotspotDetectionStatus.INACTIVE,
                statusReason = "Hotspot is not active",
                wifiApStateHint = environment.wifiApStateHint,
                isHotspotEnabled = false,
                isInterfaceDetected = false,
                isIpv4Detected = false,
                diagnosticSummary = diagSummary,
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
            bridgeTetherPatterns.any { it.matches(normalized) } -> HotspotInterfaceKind.BRIDGE_OR_TETHER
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
        if (bridgeTetherPatterns.any { it.matches(normalized) }) return false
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
        matchesTetherHint: Boolean,
    ): HotspotDetectionConfidence? {
        return when (kind) {
            HotspotInterfaceKind.DEDICATED_AP -> HotspotDetectionConfidence.HIGH
            HotspotInterfaceKind.BRIDGE_OR_TETHER -> {
                if (environment.wifiApStateHint == WifiApStateHint.ENABLED || matchesTetherHint) {
                    HotspotDetectionConfidence.HIGH
                } else {
                    HotspotDetectionConfidence.MEDIUM
                }
            }
            HotspotInterfaceKind.SECONDARY_WLAN -> {
                if (environment.wifiApStateHint == WifiApStateHint.ENABLED ||
                    environment.isWifiStaEnabled == false ||
                    environment.wifiClientInterfaces.isNotEmpty() ||
                    matchesTetherHint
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
            HotspotInterfaceKind.AP_FALLBACK -> HotspotDetectionConfidence.MEDIUM
        }
    }

    private fun buildDiagnosticsString(
        environment: SystemNetworkEnvironment,
        tetherHints: Set<String>,
        interfaceLines: List<String>,
        selected: HotspotInterfaceCandidate?,
    ): String {
        val header = buildString {
            append("apHint=").append(environment.wifiApStateHint)
            append(", wifiSta=").append(environment.isWifiStaEnabled)
            append(", airplane=").append(environment.isAirplaneModeOn)
            if (tetherHints.isNotEmpty()) {
                append(", tetherHints=").append(tetherHints.joinToString(","))
            }
            if (selected != null) {
                append(", selected=").append(selected.interfaceName).append('/').append(selected.ipv4Address)
            } else {
                append(", selected=none")
            }
        }
        val lpInfo = if (environment.linkPropertyDiagnostics.isNotEmpty()) {
            " | CM=[" + environment.linkPropertyDiagnostics.joinToString("; ") + "]"
        } else {
            ""
        }
        val ifInfo = if (interfaceLines.isNotEmpty()) {
            " | Ifaces=[" + interfaceLines.joinToString("; ") + "]"
        } else {
            " | Ifaces=[]"
        }
        return header + lpInfo + ifInfo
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
