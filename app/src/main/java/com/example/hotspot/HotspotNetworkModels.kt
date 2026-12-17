package com.example.hotspot

enum class HotspotErrorCode(val label: String) {
    NONE("NONE"),
    HOTSPOT_NOT_ENABLED("HOTSPOT_NOT_ENABLED"),
    NETWORK_INTERFACE_NOT_FOUND("NETWORK_INTERFACE_NOT_FOUND"),
    HOST_IP_UNAVAILABLE("HOST_IP_UNAVAILABLE"),
    SERVER_BIND_FAILED("SERVER_BIND_FAILED"),
    DISCOVERY_FAILED("DISCOVERY_FAILED"),
    CONNECTION_TIMEOUT("CONNECTION_TIMEOUT"),
    PAIRING_FAILED("PAIRING_FAILED"),
    TRANSFER_FAILED("TRANSFER_FAILED"),
    WIFI_DISCONNECTED("WIFI_DISCONNECTED"),
}

enum class ApStateHint {
    DISABLED,
    ENABLING,
    ENABLED,
    DISABLING,
    UNKNOWN,
}

enum class InterfaceUpState {
    UP,
    DOWN,
    UNKNOWN,
}

enum class HotspotInterfaceClass(val label: String) {
    HOTSPOT_AP("HOTSPOT_AP"),
    SHARED_WLAN("SHARED_WLAN"),
    BRIDGE_TETHER("BRIDGE_TETHER"),
    WIFI_STA("WIFI_STA"),
    CELLULAR("CELLULAR"),
    VPN("VPN"),
    LOOPBACK("LOOPBACK"),
    VIRTUAL_OR_TUNNEL("VIRTUAL_OR_TUNNEL"),
    OTHER("OTHER"),
}

data class InterfaceIpv4Entry(
    val address: String,
    val prefixLength: Int = 24,
)

data class ObservedNetworkInterface(
    val name: String,
    val upState: InterfaceUpState,
    val isLoopback: Boolean = false,
    val isPointToPoint: Boolean = false,
    val isVirtual: Boolean = false,
    val ipv4Addresses: List<InterfaceIpv4Entry> = emptyList(),
    val ipv6Addresses: List<String> = emptyList(),
)

data class LinkPropertiesSnapshot(
    val interfaceName: String?,
    val transports: Set<String> = emptySet(),
    val ipv4Addresses: List<InterfaceIpv4Entry> = emptyList(),
    val ipv6Addresses: List<String> = emptyList(),
    val gatewayIpv4: String? = null,
    val routesSummary: String = "",
)

data class InterfaceEvaluation(
    val name: String,
    val upState: InterfaceUpState,
    val classification: HotspotInterfaceClass,
    val isTetherHinted: Boolean,
    val ipv4Addresses: List<InterfaceIpv4Entry>,
    val ipv6Addresses: List<String>,
    val excluded: Boolean,
    val exclusionReason: String? = null,
)

data class CandidateIpEvaluation(
    val interfaceName: String,
    val ipAddress: String,
    val prefixLength: Int,
    val classification: HotspotInterfaceClass,
    val score: Int,
    val accepted: Boolean,
    val reason: String,
)

data class HotspotSelectionResult(
    val selectedIpv4: String?,
    val selectedInterfaceName: String?,
    val hotspotInterfaceDetected: Boolean,
    val interfaceEvaluations: List<InterfaceEvaluation>,
    val candidateEvaluations: List<CandidateIpEvaluation>,
    val errorCode: HotspotErrorCode,
    val statusDetail: String,
)

data class HotspotNetworkSnapshot(
    val apStateHint: ApStateHint = ApStateHint.UNKNOWN,
    val wifiStaEnabled: Boolean = false,
    val wifiStaConnected: Boolean = false,
    val wifiStaIpv4: String? = null,
    val wifiStaGatewayIpv4: String? = null,
    val wifiStaInterfaceName: String? = null,
    val activeTetherHints: List<String> = emptyList(),
    val observedInterfaces: List<ObservedNetworkInterface> = emptyList(),
    val linkSnapshots: List<LinkPropertiesSnapshot> = emptyList(),
    val selection: HotspotSelectionResult = HotspotSelectionResult(
        selectedIpv4 = null,
        selectedInterfaceName = null,
        hotspotInterfaceDetected = false,
        interfaceEvaluations = emptyList(),
        candidateEvaluations = emptyList(),
        errorCode = HotspotErrorCode.HOTSPOT_NOT_ENABLED,
        statusDetail = "Hotspot not scanned yet",
    ),
    val capturedAtMs: Long = System.currentTimeMillis(),
) {
    val isHotspotEnabled: Boolean
        get() = apStateHint == ApStateHint.ENABLED || activeTetherHints.isNotEmpty()

    val hotspotInterfaceDetected: Boolean
        get() = selection.hotspotInterfaceDetected

    val selectedHostIp: String?
        get() = selection.selectedIpv4

    val selectedInterfaceName: String?
        get() = selection.selectedInterfaceName
}

data class HotspotDiagnosticsSnapshot(
    val network: HotspotNetworkSnapshot = HotspotNetworkSnapshot(),
    val serverBindingStatus: String = "Stopped",
    val boundAddress: String? = null,
    val servicePort: Int? = null,
    val discoveryStatus: String = "Idle",
    val guestConnectionStatus: String = "Not connected",
    val pairingStatus: String = "Unpaired",
    val lastErrorCode: HotspotErrorCode = HotspotErrorCode.NONE,
    val lastErrorMessage: String? = null,
) {
    fun formatShareableReport(): String = buildString {
        appendLine("=== LocalShare Hotspot Diagnostics ===")
        appendLine("Hotspot AP State: ${network.apStateHint}")
        appendLine("Hotspot Enabled: ${network.isHotspotEnabled}")
        appendLine("Active Tether Hints: ${network.activeTetherHints.ifEmpty { listOf("none") }.joinToString(", ")}")
        appendLine("Wi-Fi STA Enabled: ${network.wifiStaEnabled} (connected=${network.wifiStaConnected})")
        appendLine("Wi-Fi STA IP: ${network.wifiStaIpv4 ?: "none"} | Gateway: ${network.wifiStaGatewayIpv4 ?: "none"}")
        appendLine("Server Binding: $serverBindingStatus (${boundAddress ?: "unbound"}:${servicePort ?: "-"})")
        appendLine("Discovery Status: $discoveryStatus")
        appendLine("Guest Connection: $guestConnectionStatus")
        appendLine("Pairing Status: $pairingStatus")
        appendLine("Last Error: ${lastErrorCode.label}${lastErrorMessage?.let { " - $it" } ?: ""}")
        appendLine()
        appendLine("-- Detected Network Interfaces --")
        if (network.selection.interfaceEvaluations.isEmpty()) {
            appendLine("(none)")
        } else {
            network.selection.interfaceEvaluations.forEach { eval ->
                val hintTag = if (eval.isTetherHinted) " (tether-hint)" else ""
                appendLine("${eval.name} [state=${eval.upState}] | class=${eval.classification.label}$hintTag")
                val v4 = eval.ipv4Addresses.joinToString(", ") { "${it.address}/${it.prefixLength}" }
                val v6 = eval.ipv6Addresses.joinToString(", ")
                if (v4.isNotEmpty()) appendLine("  IPv4: $v4")
                if (v6.isNotEmpty()) appendLine("  IPv6: $v6")
                if (eval.excluded) {
                    appendLine("  EXCLUDED: ${eval.exclusionReason ?: "Excluded"}")
                }
            }
        }
        appendLine()
        appendLine("-- ConnectivityManager LinkProperties --")
        if (network.linkSnapshots.isEmpty()) {
            appendLine("(none)")
        } else {
            network.linkSnapshots.forEach { link ->
                appendLine("${link.interfaceName ?: "unknown"} [${link.transports.joinToString(",")}]")
                if (link.ipv4Addresses.isNotEmpty()) {
                    appendLine("  IPv4: ${link.ipv4Addresses.joinToString(", ") { "${it.address}/${it.prefixLength}" }}")
                }
                if (!link.gatewayIpv4.isNullOrBlank()) {
                    appendLine("  Gateway IPv4: ${link.gatewayIpv4}")
                }
                if (link.routesSummary.isNotBlank()) {
                    appendLine("  Routes: ${link.routesSummary}")
                }
            }
        }
        appendLine()
        appendLine("-- Candidate IPv4 Evaluations --")
        if (network.selection.candidateEvaluations.isEmpty()) {
            appendLine("(no IPv4 candidates)")
        } else {
            network.selection.candidateEvaluations.forEach { cand ->
                val verdict = if (cand.accepted) "ACCEPTED" else "REJECTED"
                appendLine("${cand.ipAddress}/${cand.prefixLength} (${cand.interfaceName}, ${cand.classification.label}, score=${cand.score}) -> $verdict: ${cand.reason}")
            }
        }
        appendLine()
        appendLine("Selected Host IP: ${network.selectedHostIp ?: "none"} (${network.selectedInterfaceName ?: "-"})")
        appendLine("Selection Error: ${network.selection.errorCode.label} - ${network.selection.statusDetail}")
    }
}
