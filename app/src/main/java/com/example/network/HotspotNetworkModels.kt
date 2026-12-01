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
    SECONDARY_WLAN,
    SHARED_WLAN,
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

data class ObservedIpv4Address(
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
)

data class SystemNetworkEnvironment(
    val wifiClientInterfaces: Set<String> = emptySet(),
    val wifiClientAddresses: Set<String> = emptySet(),
    val excludedInterfaces: Set<String> = emptySet(),
    val excludedAddresses: Set<String> = emptySet(),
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
    val lastUpdatedAtMs: Long = 0L,
) {
    val isReadyForHotspot: Boolean
        get() = status == HotspotDetectionStatus.DETECTED && !ipv4Address.isNullOrBlank()

    fun sameDetectionMeaning(other: HotspotNetworkState): Boolean {
        return status == other.status &&
            ipv4Address == other.ipv4Address &&
            interfaceName == other.interfaceName &&
            confidence == other.confidence &&
            statusReason == other.statusReason &&
            candidates == other.candidates &&
            wifiApStateHint == other.wifiApStateHint
    }
}
