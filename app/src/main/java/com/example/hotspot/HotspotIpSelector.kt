package com.example.hotspot

import java.net.Inet4Address
import java.net.InetAddress
import java.util.Locale

object HotspotIpSelector {

    private val DEDICATED_AP_PREFIXES = listOf("ap", "swlan", "softap", "wifi-ap", "uap")
    private val BRIDGE_TETHER_PREFIXES = listOf("rndis", "tether", "usb", "bridge", "br", "bt-pan", "pan", "eth")
    private val CELLULAR_PREFIXES = listOf("rmnet", "ccmni", "pdp", "wwan", "v4-rmnet", "clat")
    private val VPN_TUNNEL_PREFIXES = listOf("tun", "tap", "ppp", "wg", "ipsec", "xfrm", "sit", "dummy")

    fun selectBestHostIp(
        apStateHint: ApStateHint,
        wifiStaEnabled: Boolean,
        activeTetherHints: List<String>,
        observedInterfaces: List<ObservedNetworkInterface>,
        linkSnapshots: List<LinkPropertiesSnapshot>,
    ): HotspotSelectionResult {
        val tetherHintSet = activeTetherHints.map { it.lowercase(Locale.ROOT) }.toSet()
        val linkByIface = linkSnapshots
            .filter { !it.interfaceName.isNullOrBlank() }
            .associateBy { it.interfaceName!!.lowercase(Locale.ROOT) }

        val mergedInterfaces = buildMergedInterfaceList(observedInterfaces, linkSnapshots)
        val evaluations = mutableListOf<InterfaceEvaluation>()
        val candidates = mutableListOf<CandidateIpEvaluation>()
        val hotspotConfirmedActive = apStateHint == ApStateHint.ENABLED || tetherHintSet.isNotEmpty()

        for (iface in mergedInterfaces) {
            val lowerName = iface.name.lowercase(Locale.ROOT)
            val link = linkByIface[lowerName]
            val transports = link?.transports ?: emptySet()
            val isTetherHinted = lowerName in tetherHintSet

            val classification = classifyInterface(
                nameLower = lowerName,
                isLoopback = iface.isLoopback,
                isPointToPoint = iface.isPointToPoint,
                isVirtual = iface.isVirtual,
                transports = transports,
                isTetherHinted = isTetherHinted,
                hotspotConfirmedActive = hotspotConfirmedActive,
                wifiStaEnabled = wifiStaEnabled,
            )

            val exclusionReason = determineInterfaceExclusionReason(
                iface = iface,
                classification = classification,
                transports = transports,
                isTetherHinted = isTetherHinted,
                hotspotConfirmedActive = hotspotConfirmedActive,
                wifiStaEnabled = wifiStaEnabled,
            )

            evaluations.add(
                InterfaceEvaluation(
                    name = iface.name,
                    upState = iface.upState,
                    classification = classification,
                    isTetherHinted = isTetherHinted,
                    ipv4Addresses = iface.ipv4Addresses,
                    ipv6Addresses = iface.ipv6Addresses,
                    excluded = exclusionReason != null,
                    exclusionReason = exclusionReason,
                ),
            )

            for (v4 in iface.ipv4Addresses) {
                if (exclusionReason != null) {
                    candidates.add(
                        CandidateIpEvaluation(
                            interfaceName = iface.name,
                            ipAddress = v4.address,
                            prefixLength = v4.prefixLength,
                            classification = classification,
                            score = -1,
                            accepted = false,
                            reason = "Parent interface excluded: $exclusionReason",
                        ),
                    )
                    continue
                }

                val ipv4Verdict = evaluateIpv4Candidate(
                    ifaceName = iface.name,
                    ipEntry = v4,
                    classification = classification,
                    isTetherHinted = isTetherHinted,
                    upState = iface.upState,
                    apStateHint = apStateHint,
                    wifiStaEnabled = wifiStaEnabled,
                )
                candidates.add(ipv4Verdict)
            }
        }

        val acceptedCandidates = candidates
            .filter { it.accepted }
            .sortedByDescending { it.score }

        val best = acceptedCandidates.firstOrNull()
        val hotspotInterfaceDetected = evaluations.any {
            !it.excluded && (
                it.classification == HotspotInterfaceClass.HOTSPOT_AP ||
                    it.classification == HotspotInterfaceClass.SHARED_WLAN ||
                    it.classification == HotspotInterfaceClass.BRIDGE_TETHER ||
                    it.isTetherHinted
                )
        }

        if (best != null) {
            return HotspotSelectionResult(
                selectedIpv4 = best.ipAddress,
                selectedInterfaceName = best.interfaceName,
                hotspotInterfaceDetected = true,
                interfaceEvaluations = evaluations,
                candidateEvaluations = candidates.sortedByDescending { it.score },
                errorCode = HotspotErrorCode.NONE,
                statusDetail = "Hotspot ready on ${best.interfaceName} (${best.ipAddress})",
            )
        }

        val (errorCode, detail) = when {
            apStateHint == ApStateHint.DISABLED && tetherHintSet.isEmpty() ->
                HotspotErrorCode.HOTSPOT_NOT_ENABLED to "Mobile Hotspot is turned off"
            !hotspotInterfaceDetected && mergedInterfaces.none {
                it.upState != InterfaceUpState.DOWN && !it.isLoopback
            } -> HotspotErrorCode.NETWORK_INTERFACE_NOT_FOUND to "No active hotspot network interface found"
            else ->
                HotspotErrorCode.HOST_IP_UNAVAILABLE to "Hotspot is active, waiting for a local IPv4 address"
        }

        return HotspotSelectionResult(
            selectedIpv4 = null,
            selectedInterfaceName = evaluations.firstOrNull { !it.excluded }?.name,
            hotspotInterfaceDetected = hotspotInterfaceDetected,
            interfaceEvaluations = evaluations,
            candidateEvaluations = candidates.sortedByDescending { it.score },
            errorCode = errorCode,
            statusDetail = detail,
        )
    }

    private fun buildMergedInterfaceList(
        observed: List<ObservedNetworkInterface>,
        links: List<LinkPropertiesSnapshot>,
    ): List<ObservedNetworkInterface> {
        val byName = LinkedHashMap<String, ObservedNetworkInterface>()
        for (item in observed) {
            byName[item.name.lowercase(Locale.ROOT)] = item
        }
        for (link in links) {
            val name = link.interfaceName?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val key = name.lowercase(Locale.ROOT)
            val existing = byName[key]
            if (existing == null) {
                byName[key] = ObservedNetworkInterface(
                    name = name,
                    upState = InterfaceUpState.UNKNOWN,
                    ipv4Addresses = link.ipv4Addresses,
                    ipv6Addresses = link.ipv6Addresses,
                )
            } else {
                val mergedV4 = (existing.ipv4Addresses + link.ipv4Addresses)
                    .distinctBy { it.address }
                val mergedV6 = (existing.ipv6Addresses + link.ipv6Addresses)
                    .distinct()
                byName[key] = existing.copy(
                    ipv4Addresses = mergedV4,
                    ipv6Addresses = mergedV6,
                )
            }
        }
        return byName.values.toList()
    }

    private fun classifyInterface(
        nameLower: String,
        isLoopback: Boolean,
        isPointToPoint: Boolean,
        isVirtual: Boolean,
        transports: Set<String>,
        isTetherHinted: Boolean,
        hotspotConfirmedActive: Boolean,
        wifiStaEnabled: Boolean,
    ): HotspotInterfaceClass {
        if (isLoopback || nameLower == "lo") return HotspotInterfaceClass.LOOPBACK
        if ("VPN" in transports || VPN_TUNNEL_PREFIXES.any { nameLower.startsWith(it) } || isPointToPoint) {
            return HotspotInterfaceClass.VPN
        }
        if ("CELLULAR" in transports || CELLULAR_PREFIXES.any { nameLower.startsWith(it) }) {
            return HotspotInterfaceClass.CELLULAR
        }
        if (DEDICATED_AP_PREFIXES.any { nameLower.startsWith(it) }) {
            return HotspotInterfaceClass.HOTSPOT_AP
        }
        if (BRIDGE_TETHER_PREFIXES.any { nameLower.startsWith(it) }) {
            return HotspotInterfaceClass.BRIDGE_TETHER
        }
        if (nameLower.startsWith("wlan") || "WIFI" in transports) {
            if (isTetherHinted) {
                return HotspotInterfaceClass.SHARED_WLAN
            }
            if (hotspotConfirmedActive && !wifiStaEnabled) {
                return HotspotInterfaceClass.SHARED_WLAN
            }
            if (nameLower != "wlan0" && hotspotConfirmedActive) {
                return HotspotInterfaceClass.HOTSPOT_AP
            }
            return HotspotInterfaceClass.WIFI_STA
        }
        if (isVirtual) {
            return HotspotInterfaceClass.VIRTUAL_OR_TUNNEL
        }
        return HotspotInterfaceClass.OTHER
    }

    private fun determineInterfaceExclusionReason(
        iface: ObservedNetworkInterface,
        classification: HotspotInterfaceClass,
        transports: Set<String>,
        isTetherHinted: Boolean,
        hotspotConfirmedActive: Boolean,
        wifiStaEnabled: Boolean,
    ): String? {
        if (iface.upState == InterfaceUpState.DOWN) {
            return "Interface is DOWN"
        }
        return when (classification) {
            HotspotInterfaceClass.LOOPBACK -> "Loopback interface"
            HotspotInterfaceClass.VPN -> "VPN / point-to-point tunnel interface"
            HotspotInterfaceClass.CELLULAR -> "Cellular mobile data interface"
            HotspotInterfaceClass.VIRTUAL_OR_TUNNEL -> "Virtual interface"
            HotspotInterfaceClass.WIFI_STA -> {
                val tetherConfirmedWithDisabledSta =
                    isTetherHinted && hotspotConfirmedActive && !wifiStaEnabled
                if (tetherConfirmedWithDisabledSta) {
                    null
                } else if ("WIFI" in transports && wifiStaEnabled) {
                    "Active Wi-Fi STA client interface (ConnectivityManager TRANSPORT_WIFI)"
                } else if (!hotspotConfirmedActive) {
                    "Hotspot AP not confirmed active for ${iface.name}"
                } else {
                    "Unconfirmed STA interface (${iface.name}) while Wi-Fi client is enabled"
                }
            }
            HotspotInterfaceClass.HOTSPOT_AP,
            HotspotInterfaceClass.SHARED_WLAN,
            HotspotInterfaceClass.BRIDGE_TETHER,
            HotspotInterfaceClass.OTHER,
            -> null
        }
    }

    private fun evaluateIpv4Candidate(
        ifaceName: String,
        ipEntry: InterfaceIpv4Entry,
        classification: HotspotInterfaceClass,
        isTetherHinted: Boolean,
        upState: InterfaceUpState,
        apStateHint: ApStateHint,
        wifiStaEnabled: Boolean,
    ): CandidateIpEvaluation {
        val addr = runCatching { InetAddress.getByName(ipEntry.address) as? Inet4Address }.getOrNull()
            ?: return CandidateIpEvaluation(
                interfaceName = ifaceName,
                ipAddress = ipEntry.address,
                prefixLength = ipEntry.prefixLength,
                classification = classification,
                score = -1,
                accepted = false,
                reason = "Invalid IPv4 syntax",
            )

        if (addr.isLoopbackAddress) {
            return rejected(ifaceName, ipEntry, classification, "Loopback IPv4")
        }
        if (addr.isLinkLocalAddress) {
            return rejected(ifaceName, ipEntry, classification, "Link-local 169.254.x.x IPv4")
        }
        if (addr.isMulticastAddress || addr.isAnyLocalAddress) {
            return rejected(ifaceName, ipEntry, classification, "Non-unicast IPv4")
        }

        val bytes = addr.address
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF

        val isRfc1918 = (b0 == 10) ||
            (b0 == 172 && b1 in 16..31) ||
            (b0 == 192 && b1 == 168)
        val isCgnat = (b0 == 100 && b1 in 64..127)

        if (!isRfc1918 && !isCgnat) {
            return rejected(ifaceName, ipEntry, classification, "Public/non-private IPv4 address")
        }

        // Reject unconfirmed OTHER interfaces unless hotspot AP is clearly enabled and private IP looks local
        if (classification == HotspotInterfaceClass.OTHER && apStateHint != ApStateHint.ENABLED && !isTetherHinted) {
            return rejected(
                ifaceName,
                ipEntry,
                classification,
                "Other interface without active Hotspot AP or tether hint",
            )
        }

        var score = 0
        val reasons = mutableListOf<String>()

        when (classification) {
            HotspotInterfaceClass.HOTSPOT_AP -> {
                score += 120
                reasons += "dedicated AP interface"
            }
            HotspotInterfaceClass.SHARED_WLAN -> {
                score += if (isTetherHinted && apStateHint == ApStateHint.ENABLED && !wifiStaEnabled) 130 else 105
                reasons += "shared WLAN hotspot interface"
            }
            HotspotInterfaceClass.BRIDGE_TETHER -> {
                score += 95
                reasons += "tether/bridge interface"
            }
            HotspotInterfaceClass.OTHER -> {
                score += 40
                reasons += "fallback local interface"
            }
            else -> Unit
        }

        if (isTetherHinted) {
            score += 40
            reasons += "active tether hint"
        }
        if (apStateHint == ApStateHint.ENABLED) {
            score += 20
            reasons += "AP enabled"
        }
        if (upState == InterfaceUpState.UP) {
            score += 15
            reasons += "interface UP"
        } else if (upState == InterfaceUpState.UNKNOWN) {
            score += 5
            reasons += "interface state unknown"
        }
        if (isRfc1918) {
            score += 20
            reasons += "RFC1918 private"
        } else {
            score += 5
            reasons += "CGNAT local"
        }
        if (b0 == 192 && b1 == 168) {
            score += 10
        }
        if (b3 == 1) {
            score += 12
            reasons += "gateway host .1"
        }

        return CandidateIpEvaluation(
            interfaceName = ifaceName,
            ipAddress = ipEntry.address,
            prefixLength = ipEntry.prefixLength,
            classification = classification,
            score = score,
            accepted = true,
            reason = "Accepted (${reasons.joinToString(", ")})",
        )
    }

    private fun rejected(
        ifaceName: String,
        ipEntry: InterfaceIpv4Entry,
        classification: HotspotInterfaceClass,
        reason: String,
    ) = CandidateIpEvaluation(
        interfaceName = ifaceName,
        ipAddress = ipEntry.address,
        prefixLength = ipEntry.prefixLength,
        classification = classification,
        score = -1,
        accepted = false,
        reason = reason,
    )
}
