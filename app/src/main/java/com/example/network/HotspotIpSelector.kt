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
        enumerationError: String? = null,
    ): HotspotNetworkState {
        val nonHotspotExcludedInterfaces = environment.excludedInterfaces
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        val wifiClientIfacesLower = environment.wifiClientInterfaces
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        val allExcludedInterfacesForApScan = nonHotspotExcludedInterfaces + wifiClientIfacesLower

        val nonHotspotExcludedAddresses = environment.excludedAddresses
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

        val wifiClientAddrsSet = environment.wifiClientAddresses
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

        val tetherHints = environment.tetherHintInterfaces
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && !isExcludedInterfaceName(it) }
            .toSet()

        val hasExplicitApInterfaceObserved = observedInterfaces.any { iface ->
            val n = iface.name.trim().lowercase()
            n.isNotEmpty() &&
                n !in allExcludedInterfacesForApScan &&
                (!iface.isUpKnown || iface.isUp) &&
                !iface.isLoopback &&
                !iface.isPointToPoint &&
                classifyInterface(n) == HotspotInterfaceKind.DEDICATED_AP
        }

        val hotspotConfirmedActive = environment.wifiApStateHint == WifiApStateHint.ENABLED ||
            tetherHints.isNotEmpty()

        val candidates = mutableListOf<HotspotInterfaceCandidate>()
        val interfaceDiagnostics = mutableListOf<ObservedInterfaceDiagnostic>()
        val candidateDecisions = mutableListOf<CandidateIpDiagnostic>()
        val diagnosticLines = mutableListOf<String>()

        var detectedInterfaceName: String? = null
        var hasDetectedHotspotInterface = false

        for (iface in observedInterfaces) {
            val rawName = iface.name.trim()
            if (rawName.isEmpty()) continue
            val normalizedName = rawName.lowercase()

            val ipv4Formatted = iface.ipv4Addresses.map { addr ->
                if (addr.prefixLength != null) "${addr.address}/${addr.prefixLength}" else addr.address
            }
            val ipv6Formatted = iface.ipv6Addresses.map { addr ->
                if (addr.prefixLength != null) "${addr.address}/${addr.prefixLength}" else addr.address
            }

            val explicitKind = classifyInterface(normalizedName)
            val matchesTetherHint = normalizedName in tetherHints
            val isWifiTransportSupersededByActiveHotspot =
                environment.wifiApStateHint == WifiApStateHint.ENABLED &&
                    environment.isWifiStaEnabled == false &&
                    matchesTetherHint &&
                    (!iface.isUpKnown || iface.isUp)

            val kind = when {
                explicitKind != null -> explicitKind
                matchesTetherHint -> HotspotInterfaceKind.TETHER_CORROBORATED
                else -> null
            }
            val classificationLabel = when {
                kind != null && matchesTetherHint -> "${kind.name} (tether-hint)"
                kind != null -> kind.name
                isExcludedInterfaceName(normalizedName) -> "EXCLUDED_BY_PREFIX_OR_ALIAS"
                else -> "UNCLASSIFIED"
            }

            val interfaceExclusionReason = when {
                iface.isLoopback -> "Loopback interface"
                iface.isPointToPoint -> "Point-to-point tunnel interface"
                iface.isUpKnown && !iface.isUp -> "Interface is DOWN"
                normalizedName in nonHotspotExcludedInterfaces ->
                    "Non-Hotspot transport interface (ConnectivityManager VPN/Cellular/USB/BT/Ethernet)"
                normalizedName in wifiClientIfacesLower && !isWifiTransportSupersededByActiveHotspot ->
                    "Active Wi-Fi STA client interface (ConnectivityManager TRANSPORT_WIFI)"
                isExcludedInterfaceName(normalizedName) ->
                    "Excluded system/tunnel/cellular/virtual prefix or alias"
                kind == null ->
                    "Unrecognized interface name without active Android tether corroboration"
                iface.isVirtual &&
                    kind != HotspotInterfaceKind.DEDICATED_AP &&
                    kind != HotspotInterfaceKind.BRIDGE_OR_TETHER &&
                    kind != HotspotInterfaceKind.SECONDARY_WLAN &&
                    kind != HotspotInterfaceKind.TETHER_CORROBORATED ->
                    "Virtual non-AP subinterface"
                else -> null
            }

            if (interfaceExclusionReason != null) {
                interfaceDiagnostics.add(
                    ObservedInterfaceDiagnostic(
                        name = rawName,
                        upState = iface.upState,
                        isLoopback = iface.isLoopback,
                        isVirtual = iface.isVirtual,
                        isPointToPoint = iface.isPointToPoint,
                        classification = classificationLabel,
                        ipv4Addresses = ipv4Formatted,
                        ipv6Addresses = ipv6Formatted,
                        excluded = true,
                        exclusionReason = interfaceExclusionReason,
                    ),
                )
                diagnosticLines.add(
                    "$rawName(${iface.upState}): excluded($interfaceExclusionReason, ips=${ipv4Formatted.ifEmpty { listOf("none") }.joinToString(",")})",
                )
                for (addr in iface.ipv4Addresses.distinctBy { it.address.trim() }) {
                    candidateDecisions.add(
                        CandidateIpDiagnostic(
                            interfaceName = rawName,
                            ipv4Address = addr.address.trim(),
                            prefixLength = addr.prefixLength,
                            classification = classificationLabel,
                            accepted = false,
                            reason = "Parent interface excluded: $interfaceExclusionReason",
                        ),
                    )
                }
                continue
            }

            val nonNullKind = kind!!
            val confidence = evaluateConfidence(
                kind = nonNullKind,
                environment = environment,
                matchesTetherHint = matchesTetherHint,
                hasExplicitApInterfaceObserved = hasExplicitApInterfaceObserved,
            )

            if (confidence == null) {
                val noConfidenceReason = when (nonNullKind) {
                    HotspotInterfaceKind.SHARED_WLAN ->
                        "Shared WLAN interface ignored while Wi-Fi STA is active or AP is not confirmed enabled"
                    HotspotInterfaceKind.BRIDGE_OR_TETHER ->
                        "Bridge/tether interface lacks Hotspot-enabled or active-tether corroboration"
                    else -> "Insufficient Android Hotspot evidence"
                }
                interfaceDiagnostics.add(
                    ObservedInterfaceDiagnostic(
                        name = rawName,
                        upState = iface.upState,
                        isLoopback = iface.isLoopback,
                        isVirtual = iface.isVirtual,
                        isPointToPoint = iface.isPointToPoint,
                        classification = classificationLabel,
                        ipv4Addresses = ipv4Formatted,
                        ipv6Addresses = ipv6Formatted,
                        excluded = true,
                        exclusionReason = noConfidenceReason,
                    ),
                )
                diagnosticLines.add("$rawName(${iface.upState}): excluded($noConfidenceReason)")
                for (addr in iface.ipv4Addresses.distinctBy { it.address.trim() }) {
                    candidateDecisions.add(
                        CandidateIpDiagnostic(
                            interfaceName = rawName,
                            ipv4Address = addr.address.trim(),
                            prefixLength = addr.prefixLength,
                            classification = classificationLabel,
                            accepted = false,
                            reason = noConfidenceReason,
                        ),
                    )
                }
                continue
            }

            val isDefinitelyHotspotIface = nonNullKind == HotspotInterfaceKind.DEDICATED_AP ||
                nonNullKind == HotspotInterfaceKind.TETHER_CORROBORATED ||
                (nonNullKind == HotspotInterfaceKind.BRIDGE_OR_TETHER &&
                    (hotspotConfirmedActive || hasExplicitApInterfaceObserved)) ||
                (nonNullKind == HotspotInterfaceKind.SECONDARY_WLAN && hotspotConfirmedActive) ||
                (nonNullKind == HotspotInterfaceKind.SHARED_WLAN && environment.isWifiStaEnabled == false)

            if (isDefinitelyHotspotIface) {
                hasDetectedHotspotInterface = true
                if (detectedInterfaceName == null) {
                    detectedInterfaceName = rawName
                }
            }

            interfaceDiagnostics.add(
                ObservedInterfaceDiagnostic(
                    name = rawName,
                    upState = iface.upState,
                    isLoopback = iface.isLoopback,
                    isVirtual = iface.isVirtual,
                    isPointToPoint = iface.isPointToPoint,
                    classification = classificationLabel,
                    ipv4Addresses = ipv4Formatted,
                    ipv6Addresses = ipv6Formatted,
                    excluded = false,
                    exclusionReason = null,
                ),
            )

            val distinctAddrs = iface.ipv4Addresses
                .map { it.copy(address = it.address.trim()) }
                .filter { it.address.isNotEmpty() }
                .distinctBy { it.address }

            if (distinctAddrs.isEmpty()) {
                diagnosticLines.add("$rawName($nonNullKind/${iface.upState}): no_ipv4_assigned")
                continue
            }

            var acceptedOnIface = 0
            for (addr in distinctAddrs) {
                val rejectionReason = evaluateAddressRejection(
                    addr = addr,
                    kind = nonNullKind,
                    matchesTetherHint = matchesTetherHint,
                    ignoreWifiClientAddressExclusion = isWifiTransportSupersededByActiveHotspot,
                    wifiClientAddresses = wifiClientAddrsSet,
                    nonHotspotExcludedAddresses = nonHotspotExcludedAddresses,
                )
                if (rejectionReason != null) {
                    candidateDecisions.add(
                        CandidateIpDiagnostic(
                            interfaceName = rawName,
                            ipv4Address = addr.address,
                            prefixLength = addr.prefixLength,
                            classification = classificationLabel,
                            accepted = false,
                            reason = rejectionReason,
                        ),
                    )
                } else {
                    acceptedOnIface++
                    candidates.add(
                        HotspotInterfaceCandidate(
                            interfaceName = rawName,
                            ipv4Address = addr.address,
                            prefixLength = addr.prefixLength,
                            kind = nonNullKind,
                            confidence = confidence,
                        ),
                    )
                    candidateDecisions.add(
                        CandidateIpDiagnostic(
                            interfaceName = rawName,
                            ipv4Address = addr.address,
                            prefixLength = addr.prefixLength,
                            classification = classificationLabel,
                            accepted = true,
                            reason = "Valid RFC1918 host subnet ($confidence confidence)",
                        ),
                    )
                }
            }

            if (acceptedOnIface > 0) {
                hasDetectedHotspotInterface = true
                diagnosticLines.add(
                    "$rawName($nonNullKind/$confidence/${iface.upState}): accepted=$acceptedOnIface",
                )
            } else {
                diagnosticLines.add(
                    "$rawName($nonNullKind/${iface.upState}): no_valid_candidate_ipv4(ips=${distinctAddrs.joinToString(",") { it.address }})",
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

        val selected = sortedCandidates.firstOrNull()
        val finalCandidateDecisions = candidateDecisions.map { decision ->
            if (selected != null &&
                decision.accepted &&
                decision.interfaceName == selected.interfaceName &&
                decision.ipv4Address == selected.ipv4Address
            ) {
                decision.copy(
                    selected = true,
                    reason = "Selected primary Hotspot host (${selected.confidence} confidence)",
                )
            } else {
                decision
            }
        }

        // Preserve DISABLING and FAILED precedence after collecting full diagnostics
        if (environment.wifiApStateHint == WifiApStateHint.DISABLING) {
            val reason = "Hotspot is turning off"
            val report = buildDiagnosticReport(
                status = HotspotDetectionStatus.INACTIVE,
                statusReason = reason,
                environment = environment,
                isHotspotEnabled = false,
                isInterfaceDetected = hasDetectedHotspotInterface,
                isIpv4Detected = false,
                tetherHints = tetherHints,
                interfaces = interfaceDiagnostics,
                candidateDecisions = finalCandidateDecisions,
                selected = null,
                failureSummary = reason,
                enumerationError = enumerationError,
            )
            return HotspotNetworkState(
                status = HotspotDetectionStatus.INACTIVE,
                statusReason = reason,
                wifiApStateHint = environment.wifiApStateHint,
                isHotspotEnabled = false,
                isInterfaceDetected = hasDetectedHotspotInterface,
                isIpv4Detected = false,
                diagnosticSummary = "wifiApStateHint=DISABLING",
                diagnosticReport = report,
                lastUpdatedAtMs = nowMs,
            )
        }
        if (environment.wifiApStateHint == WifiApStateHint.FAILED) {
            val reason = "Hotspot failed to initialize on device"
            val report = buildDiagnosticReport(
                status = HotspotDetectionStatus.ERROR,
                statusReason = reason,
                environment = environment,
                isHotspotEnabled = false,
                isInterfaceDetected = hasDetectedHotspotInterface,
                isIpv4Detected = false,
                tetherHints = tetherHints,
                interfaces = interfaceDiagnostics,
                candidateDecisions = finalCandidateDecisions,
                selected = null,
                failureSummary = reason,
                enumerationError = enumerationError,
            )
            return HotspotNetworkState(
                status = HotspotDetectionStatus.ERROR,
                statusReason = reason,
                wifiApStateHint = environment.wifiApStateHint,
                isHotspotEnabled = false,
                isInterfaceDetected = hasDetectedHotspotInterface,
                isIpv4Detected = false,
                diagnosticSummary = "wifiApStateHint=FAILED",
                diagnosticReport = report,
                lastUpdatedAtMs = nowMs,
            )
        }

        val diagSummary = buildDiagnosticsString(
            environment = environment,
            tetherHints = tetherHints,
            interfaceLines = diagnosticLines,
            selected = selected,
        )

        if (selected != null) {
            val statusReason = "Hotspot active on ${selected.interfaceName} (${selected.ipv4Address})"
            val report = buildDiagnosticReport(
                status = HotspotDetectionStatus.DETECTED,
                statusReason = statusReason,
                environment = environment,
                isHotspotEnabled = true,
                isInterfaceDetected = true,
                isIpv4Detected = true,
                tetherHints = tetherHints,
                interfaces = interfaceDiagnostics,
                candidateDecisions = finalCandidateDecisions,
                selected = selected,
                failureSummary = null,
                enumerationError = enumerationError,
            )
            return HotspotNetworkState(
                status = HotspotDetectionStatus.DETECTED,
                ipv4Address = selected.ipv4Address,
                interfaceName = selected.interfaceName,
                confidence = selected.confidence,
                statusReason = statusReason,
                candidates = sortedCandidates,
                wifiApStateHint = environment.wifiApStateHint,
                isHotspotEnabled = true,
                isInterfaceDetected = true,
                isIpv4Detected = true,
                diagnosticSummary = diagSummary,
                diagnosticReport = report,
                lastUpdatedAtMs = nowMs,
            )
        }

        val hotspotEnabled = hotspotConfirmedActive || hasDetectedHotspotInterface
        val failureReason = explainNoSelection(
            observedInterfaces = observedInterfaces,
            interfaceDiagnostics = interfaceDiagnostics,
            candidateDecisions = finalCandidateDecisions,
            environment = environment,
            hasDetectedHotspotInterface = hasDetectedHotspotInterface,
            enumerationError = enumerationError,
        )

        return when {
            environment.wifiApStateHint == WifiApStateHint.ENABLING -> {
                val reason = "Hotspot is starting; waiting for local IPv4 address"
                HotspotNetworkState(
                    status = HotspotDetectionStatus.STARTING,
                    interfaceName = detectedInterfaceName,
                    statusReason = reason,
                    wifiApStateHint = environment.wifiApStateHint,
                    isHotspotEnabled = false,
                    isInterfaceDetected = hasDetectedHotspotInterface,
                    isIpv4Detected = false,
                    diagnosticSummary = diagSummary,
                    diagnosticReport = buildDiagnosticReport(
                        status = HotspotDetectionStatus.STARTING,
                        statusReason = reason,
                        environment = environment,
                        isHotspotEnabled = false,
                        isInterfaceDetected = hasDetectedHotspotInterface,
                        isIpv4Detected = false,
                        tetherHints = tetherHints,
                        interfaces = interfaceDiagnostics,
                        candidateDecisions = finalCandidateDecisions,
                        selected = null,
                        failureSummary = failureReason,
                        enumerationError = enumerationError,
                    ),
                    lastUpdatedAtMs = nowMs,
                )
            }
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
                    diagnosticReport = buildDiagnosticReport(
                        status = HotspotDetectionStatus.IP_UNAVAILABLE,
                        statusReason = reason,
                        environment = environment,
                        isHotspotEnabled = true,
                        isInterfaceDetected = hasDetectedHotspotInterface,
                        isIpv4Detected = false,
                        tetherHints = tetherHints,
                        interfaces = interfaceDiagnostics,
                        candidateDecisions = finalCandidateDecisions,
                        selected = null,
                        failureSummary = failureReason,
                        enumerationError = enumerationError,
                    ),
                    lastUpdatedAtMs = nowMs,
                )
            }
            environment.isAirplaneModeOn -> {
                val reason = "Airplane mode is enabled"
                HotspotNetworkState(
                    status = HotspotDetectionStatus.AIRPLANE_MODE,
                    statusReason = reason,
                    wifiApStateHint = environment.wifiApStateHint,
                    isHotspotEnabled = false,
                    isInterfaceDetected = false,
                    isIpv4Detected = false,
                    diagnosticSummary = diagSummary,
                    diagnosticReport = buildDiagnosticReport(
                        status = HotspotDetectionStatus.AIRPLANE_MODE,
                        statusReason = reason,
                        environment = environment,
                        isHotspotEnabled = false,
                        isInterfaceDetected = false,
                        isIpv4Detected = false,
                        tetherHints = tetherHints,
                        interfaces = interfaceDiagnostics,
                        candidateDecisions = finalCandidateDecisions,
                        selected = null,
                        failureSummary = reason,
                        enumerationError = enumerationError,
                    ),
                    lastUpdatedAtMs = nowMs,
                )
            }
            else -> {
                val reason = "Hotspot is not active"
                HotspotNetworkState(
                    status = HotspotDetectionStatus.INACTIVE,
                    statusReason = reason,
                    wifiApStateHint = environment.wifiApStateHint,
                    isHotspotEnabled = false,
                    isInterfaceDetected = false,
                    isIpv4Detected = false,
                    diagnosticSummary = diagSummary,
                    diagnosticReport = buildDiagnosticReport(
                        status = HotspotDetectionStatus.INACTIVE,
                        statusReason = reason,
                        environment = environment,
                        isHotspotEnabled = false,
                        isInterfaceDetected = false,
                        isIpv4Detected = false,
                        tetherHints = tetherHints,
                        interfaces = interfaceDiagnostics,
                        candidateDecisions = finalCandidateDecisions,
                        selected = null,
                        failureSummary = failureReason,
                        enumerationError = enumerationError,
                    ),
                    lastUpdatedAtMs = nowMs,
                )
            }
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
        return describeIpv4Invalidity(rawIp) == null
    }

    private fun evaluateAddressRejection(
        addr: ObservedIpv4Address,
        kind: HotspotInterfaceKind,
        matchesTetherHint: Boolean,
        ignoreWifiClientAddressExclusion: Boolean,
        wifiClientAddresses: Set<String>,
        nonHotspotExcludedAddresses: Set<String>,
    ): String? {
        val invalidReason = describeIpv4Invalidity(addr.address)
        if (invalidReason != null) return invalidReason
        if (addr.address in nonHotspotExcludedAddresses) {
            return "Matches non-Hotspot transport IP (VPN/Cellular/USB/BT/Ethernet)"
        }
        if (!ignoreWifiClientAddressExclusion && addr.address in wifiClientAddresses) {
            return "Matches active Wi-Fi STA client IP"
        }
        if (addr.prefixLength == 32.toShort() && !matchesTetherHint &&
            kind != HotspotInterfaceKind.DEDICATED_AP
        ) {
            return "Host-only /32 point-to-point mask without tether corroboration"
        }
        return null
    }

    private fun describeIpv4Invalidity(rawIp: String?): String? {
        val octets = parseIpv4Octets(rawIp) ?: return "Not a valid IPv4 address"
        val o0 = octets[0]
        val o1 = octets[1]
        val o2 = octets[2]

        return when {
            o0 == 0 -> "Unspecified 0.x.x.x address"
            o0 == 127 -> "Loopback 127.x.x.x address"
            o0 >= 224 -> "Multicast or reserved >= 224.x.x.x address"
            o0 == 169 && o1 == 254 -> "Link-local 169.254.x.x address"
            o0 == 100 && o1 in 64..127 -> "Carrier-grade NAT (100.64.0.0/10) address"
            o0 == 192 && o1 == 0 && o2 == 0 -> "Protocol assignment / 464XLAT (192.0.0.0/24)"
            o0 == 10 || (o0 == 172 && o1 in 16..31) || (o0 == 192 && o1 == 168) -> null
            else -> "Public/non-RFC1918 IPv4 address"
        }
    }

    private fun evaluateConfidence(
        kind: HotspotInterfaceKind,
        environment: SystemNetworkEnvironment,
        matchesTetherHint: Boolean,
        hasExplicitApInterfaceObserved: Boolean,
    ): HotspotDetectionConfidence? {
        return when (kind) {
            HotspotInterfaceKind.DEDICATED_AP -> HotspotDetectionConfidence.HIGH
            HotspotInterfaceKind.TETHER_CORROBORATED -> HotspotDetectionConfidence.HIGH
            HotspotInterfaceKind.BRIDGE_OR_TETHER -> {
                when {
                    matchesTetherHint -> HotspotDetectionConfidence.HIGH
                    environment.wifiApStateHint == WifiApStateHint.ENABLED &&
                        hasExplicitApInterfaceObserved -> HotspotDetectionConfidence.HIGH
                    environment.wifiApStateHint == WifiApStateHint.ENABLED -> HotspotDetectionConfidence.MEDIUM
                    else -> null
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
        }
    }

    private fun explainNoSelection(
        observedInterfaces: List<ObservedNetworkInterface>,
        interfaceDiagnostics: List<ObservedInterfaceDiagnostic>,
        candidateDecisions: List<CandidateIpDiagnostic>,
        environment: SystemNetworkEnvironment,
        hasDetectedHotspotInterface: Boolean,
        enumerationError: String?,
    ): String {
        if (!enumerationError.isNullOrBlank()) {
            return "Network interface enumeration failed: $enumerationError"
        }
        if (observedInterfaces.isEmpty()) {
            return "No network interfaces were visible to the app"
        }
        val nonExcluded = interfaceDiagnostics.filter { !it.excluded }
        return when {
            environment.wifiApStateHint == WifiApStateHint.ENABLED && nonExcluded.isEmpty() ->
                "Hotspot is enabled, but Android did not expose any non-excluded AP/tether interface in NetworkInterface or LinkProperties"
            hasDetectedHotspotInterface && candidateDecisions.none { it.accepted } ->
                "Hotspot interface is visible, but has no valid RFC1918 IPv4 address (check IPv4/IPv6 list below)"
            nonExcluded.isNotEmpty() && candidateDecisions.isEmpty() ->
                "Detected candidate interface(s) (${nonExcluded.joinToString { it.name }}), but Android reported zero IPv4 addresses on them"
            else ->
                "No active Hotspot interface or tether corroboration detected"
        }
    }

    private fun buildDiagnosticReport(
        status: HotspotDetectionStatus,
        statusReason: String,
        environment: SystemNetworkEnvironment,
        isHotspotEnabled: Boolean,
        isInterfaceDetected: Boolean,
        isIpv4Detected: Boolean,
        tetherHints: Set<String>,
        interfaces: List<ObservedInterfaceDiagnostic>,
        candidateDecisions: List<CandidateIpDiagnostic>,
        selected: HotspotInterfaceCandidate?,
        failureSummary: String?,
        enumerationError: String?,
    ): HotspotDiagnosticReport {
        return HotspotDiagnosticReport(
            detectionStatus = status,
            statusReason = statusReason,
            wifiApStateHint = environment.wifiApStateHint,
            isHotspotEnabled = isHotspotEnabled,
            isInterfaceDetected = isInterfaceDetected,
            isIpv4Detected = isIpv4Detected,
            isWifiStaEnabled = environment.isWifiStaEnabled,
            isAirplaneModeOn = environment.isAirplaneModeOn,
            tetherHintInterfaces = tetherHints,
            interfaces = interfaces,
            linkProperties = environment.linkProperties,
            candidateDecisions = candidateDecisions,
            selectedIpAddress = selected?.ipv4Address,
            selectedInterfaceName = selected?.interfaceName,
            selectionConfidence = selected?.confidence,
            failureSummary = failureSummary,
            enumerationError = enumerationError,
        )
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
