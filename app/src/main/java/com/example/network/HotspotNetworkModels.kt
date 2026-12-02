package com.example.network

enum class HotspotDetectionStatus {
    DETECTED,
    STARTING,
    IP_UNAVAILABLE,
    AIRPLANE_MODE,
    INACTIVE,
    ERROR,
}

enum class HotspotInterfaceKind {
    DEDICATED_AP,
    BRIDGE_OR_TETHER,
    SECONDARY_WLAN,
    SHARED_WLAN,
    TETHER_CORROBORATED,
}

enum class HotspotDetectionConfidence {
    HIGH,
    MEDIUM,
}

enum class WifiApStateHint {
    UNKNOWN,
    DISABLING,
    DISABLED,
    ENABLING,
    ENABLED,
    FAILED,
}

enum class InterfaceUpState {
    UP,
    DOWN,
    UNKNOWN,
}

data class ObservedIpv4Address(
    val address: String,
    val prefixLength: Short? = null,
)

data class ObservedIpv6Address(
    val address: String,
    val prefixLength: Short? = null,
)

data class ObservedNetworkInterface(
    val name: String,
    val isUp: Boolean,
    val isLoopback: Boolean = false,
    val isVirtual: Boolean = false,
    val isPointToPoint: Boolean = false,
    val ipv4Addresses: List<ObservedIpv4Address> = emptyList(),
    val isUpKnown: Boolean = true,
    val ipv6Addresses: List<ObservedIpv6Address> = emptyList(),
    val flagError: String? = null,
) {
    val upState: InterfaceUpState
        get() = when {
            !isUpKnown -> InterfaceUpState.UNKNOWN
            isUp -> InterfaceUpState.UP
            else -> InterfaceUpState.DOWN
        }
}

data class LinkPropertiesDiagnostic(
    val interfaceName: String,
    val transports: List<String>,
    val ipv4Addresses: List<String>,
    val ipv6Addresses: List<String>,
    val routes: List<String> = emptyList(),
)

data class ObservedInterfaceDiagnostic(
    val name: String,
    val upState: InterfaceUpState,
    val isLoopback: Boolean,
    val isVirtual: Boolean,
    val isPointToPoint: Boolean,
    val classification: String,
    val ipv4Addresses: List<String>,
    val ipv6Addresses: List<String>,
    val excluded: Boolean,
    val exclusionReason: String? = null,
)

data class CandidateIpDiagnostic(
    val interfaceName: String,
    val ipv4Address: String,
    val prefixLength: Short? = null,
    val classification: String,
    val accepted: Boolean,
    val selected: Boolean = false,
    val reason: String,
)

data class HotspotDiagnosticReport(
    val detectionStatus: HotspotDetectionStatus,
    val statusReason: String,
    val wifiApStateHint: WifiApStateHint,
    val isHotspotEnabled: Boolean,
    val isInterfaceDetected: Boolean,
    val isIpv4Detected: Boolean,
    val isWifiStaEnabled: Boolean? = null,
    val isAirplaneModeOn: Boolean = false,
    val tetherHintInterfaces: Set<String> = emptySet(),
    val interfaces: List<ObservedInterfaceDiagnostic> = emptyList(),
    val linkProperties: List<LinkPropertiesDiagnostic> = emptyList(),
    val candidateDecisions: List<CandidateIpDiagnostic> = emptyList(),
    val selectedIpAddress: String? = null,
    val selectedInterfaceName: String? = null,
    val selectionConfidence: HotspotDetectionConfidence? = null,
    val failureSummary: String? = null,
    val enumerationError: String? = null,
) {
    val excludedInterfaces: List<ObservedInterfaceDiagnostic>
        get() = interfaces.filter { it.excluded }

    fun formatShareableReport(serverBindingText: String): String = buildString {
        appendLine("=== LocalShare Hotspot Network Diagnostics ===")
        appendLine("Detection Status: $detectionStatus")
        appendLine("Status Reason: $statusReason")
        appendLine("Wi-Fi AP State Hint: $wifiApStateHint")
        appendLine(
            "Stages: hotspotEnabled=$isHotspotEnabled, interfaceDetected=$isInterfaceDetected, ipv4Detected=$isIpv4Detected",
        )
        appendLine("Wi-Fi STA Enabled: ${isWifiStaEnabled ?: "unknown"}, Airplane Mode: $isAirplaneModeOn")
        appendLine(
            "Active Tether Hints: ${tetherHintInterfaces.ifEmpty { setOf("none") }.joinToString(", ")}",
        )
        appendLine("Server Binding: $serverBindingText")
        appendLine(
            "Final Selected IP: ${
                if (!selectedIpAddress.isNullOrBlank()) {
                    "$selectedIpAddress on ${selectedInterfaceName ?: "?"} (${selectionConfidence ?: "?"})"
                } else {
                    "None"
                }
            }",
        )
        if (!failureSummary.isNullOrBlank()) {
            appendLine("No-IP Summary: $failureSummary")
        }
        if (!enumerationError.isNullOrBlank()) {
            appendLine("Enumeration Error: $enumerationError")
        }

        appendLine()
        appendLine("--- Detected Network Interfaces (${interfaces.size}) ---")
        if (interfaces.isEmpty()) {
            appendLine("None returned by NetworkInterface/ConnectivityManager.")
        } else {
            interfaces.forEach { iface ->
                val flags = buildList {
                    add("state=${iface.upState}")
                    if (iface.isLoopback) add("loopback")
                    if (iface.isVirtual) add("virtual")
                    if (iface.isPointToPoint) add("p2p")
                }.joinToString(", ")
                appendLine("* ${iface.name} [$flags] | class=${iface.classification}")
                appendLine("  IPv4: ${iface.ipv4Addresses.ifEmpty { listOf("none") }.joinToString(", ")}")
                appendLine("  IPv6: ${iface.ipv6Addresses.ifEmpty { listOf("none") }.joinToString(", ")}")
                if (iface.excluded) {
                    appendLine("  Excluded: ${iface.exclusionReason ?: "excluded"}")
                }
            }
        }

        appendLine()
        appendLine("--- ConnectivityManager LinkProperties (${linkProperties.size}) ---")
        if (linkProperties.isEmpty()) {
            appendLine("None active.")
        } else {
            linkProperties.forEach { lp ->
                appendLine("* ${lp.interfaceName} [${lp.transports.joinToString("+")}]")
                appendLine("  IPv4: ${lp.ipv4Addresses.ifEmpty { listOf("none") }.joinToString(", ")}")
                appendLine("  IPv6: ${lp.ipv6Addresses.ifEmpty { listOf("none") }.joinToString(", ")}")
                if (lp.routes.isNotEmpty()) {
                    appendLine("  Routes: ${lp.routes.joinToString("; ")}")
                }
            }
        }

        appendLine()
        appendLine("--- Candidate IPv4 Evaluation (${candidateDecisions.size}) ---")
        if (candidateDecisions.isEmpty()) {
            appendLine("No IPv4 addresses observed on any interface.")
        } else {
            candidateDecisions.forEach { cand ->
                val prefix = cand.prefixLength?.let { "/$it" }.orEmpty()
                val verdict = when {
                    cand.selected -> "SELECTED"
                    cand.accepted -> "ACCEPTED"
                    else -> "REJECTED"
                }
                appendLine(
                    "* ${cand.ipv4Address}$prefix on ${cand.interfaceName} [${cand.classification}] -> $verdict (${cand.reason})",
                )
            }
        }
    }.trimEnd()
}

data class SystemNetworkEnvironment(
    val wifiClientInterfaces: Set<String> = emptySet(),
    val wifiClientAddresses: Set<String> = emptySet(),
    val excludedInterfaces: Set<String> = emptySet(),
    val excludedAddresses: Set<String> = emptySet(),
    val tetherHintInterfaces: Set<String> = emptySet(),
    val linkPropertyDiagnostics: List<String> = emptyList(),
    val linkProperties: List<LinkPropertiesDiagnostic> = emptyList(),
    val isWifiStaEnabled: Boolean? = null,
    val isAirplaneModeOn: Boolean = false,
    val wifiApStateHint: WifiApStateHint = WifiApStateHint.UNKNOWN,
)

data class HotspotInterfaceCandidate(
    val interfaceName: String,
    val ipv4Address: String,
    val prefixLength: Short? = null,
    val kind: HotspotInterfaceKind,
    val confidence: HotspotDetectionConfidence,
)

data class HotspotNetworkState(
    val status: HotspotDetectionStatus = HotspotDetectionStatus.INACTIVE,
    val ipv4Address: String? = null,
    val interfaceName: String? = null,
    val confidence: HotspotDetectionConfidence? = null,
    val statusReason: String = "Hotspot is not active",
    val candidates: List<HotspotInterfaceCandidate> = emptyList(),
    val wifiApStateHint: WifiApStateHint = WifiApStateHint.UNKNOWN,
    val isHotspotEnabled: Boolean = (
        status == HotspotDetectionStatus.DETECTED ||
            status == HotspotDetectionStatus.IP_UNAVAILABLE
        ),
    val isInterfaceDetected: Boolean = (
        status == HotspotDetectionStatus.DETECTED ||
            !interfaceName.isNullOrBlank()
        ),
    val isIpv4Detected: Boolean = (
        status == HotspotDetectionStatus.DETECTED &&
            !ipv4Address.isNullOrBlank()
        ),
    val diagnosticSummary: String? = null,
    val diagnosticReport: HotspotDiagnosticReport? = null,
    val lastUpdatedAtMs: Long = 0L,
) {
    val isReadyForHotspot: Boolean
        get() = status == HotspotDetectionStatus.DETECTED &&
            isIpv4Detected &&
            !ipv4Address.isNullOrBlank()

    fun sameDetectionMeaning(other: HotspotNetworkState): Boolean {
        return status == other.status &&
            ipv4Address == other.ipv4Address &&
            interfaceName == other.interfaceName &&
            confidence == other.confidence &&
            statusReason == other.statusReason &&
            candidates == other.candidates &&
            wifiApStateHint == other.wifiApStateHint &&
            isHotspotEnabled == other.isHotspotEnabled &&
            isInterfaceDetected == other.isInterfaceDetected &&
            isIpv4Detected == other.isIpv4Detected &&
            diagnosticReport == other.diagnosticReport
    }
}
