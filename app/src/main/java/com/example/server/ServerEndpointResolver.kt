package com.example.server

import com.example.domain.model.NetworkMode
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.WifiConnectionStatus
import com.example.network.HotspotDetectionStatus
import com.example.network.HotspotIpSelector
import com.example.network.HotspotNetworkState

data class ActiveNetworkTarget(
    val mode: NetworkMode,
    val isReady: Boolean,
    val ipv4Address: String?,
    val interfaceName: String?,
    val unavailableMessage: String?,
)

object ServerEndpointResolver {

    fun resolveTarget(
        mode: NetworkMode,
        wifiSnapshot: NetworkSnapshot,
        hotspotState: HotspotNetworkState,
    ): ActiveNetworkTarget {
        return when (mode) {
            NetworkMode.WIFI -> {
                val ready = wifiSnapshot.isReadyForLan
                ActiveNetworkTarget(
                    mode = NetworkMode.WIFI,
                    isReady = ready,
                    ipv4Address = if (ready) wifiSnapshot.ipv4Address else null,
                    interfaceName = if (ready) wifiSnapshot.interfaceName else null,
                    unavailableMessage = if (ready) null else wifiUnavailableMessage(wifiSnapshot),
                )
            }
            NetworkMode.HOTSPOT -> {
                val validIp = hotspotState.ipv4Address
                    ?.trim()
                    ?.takeIf { HotspotIpSelector.isValidHotspotIpv4(it) }
                val ready = hotspotState.isReadyForHotspot && validIp != null
                ActiveNetworkTarget(
                    mode = NetworkMode.HOTSPOT,
                    isReady = ready,
                    ipv4Address = if (ready) validIp else null,
                    interfaceName = if (ready) hotspotState.interfaceName else null,
                    unavailableMessage = if (ready) null else hotspotUnavailableMessage(hotspotState),
                )
            }
        }
    }

    fun buildDisplayUrl(ip: String, port: Int): String = "http://$ip:$port/"

    fun buildPublicAccessUrl(
        ip: String,
        port: Int,
        token: String?,
        requireSessionToken: Boolean,
    ): String = if (requireSessionToken && !token.isNullOrBlank()) {
        "http://$ip:$port/?t=$token"
    } else {
        "http://$ip:$port/"
    }

    fun hasNetworkIdentityChanged(
        previousIp: String?,
        previousInterface: String?,
        nextIp: String?,
        nextInterface: String?,
    ): Boolean {
        val ipChanged = previousIp != null && previousIp != nextIp
        val ifaceChanged = previousInterface != null && previousInterface != nextInterface
        return ipChanged || ifaceChanged
    }

    fun wifiUnavailableMessage(snapshot: NetworkSnapshot): String {
        return when (snapshot.status) {
            WifiConnectionStatus.AIRPLANE_MODE -> "Airplane mode enabled. Connect to Wi-Fi."
            WifiConnectionStatus.DISCONNECTED -> "Wi-Fi disconnected. Connect to a local network."
            WifiConnectionStatus.UNAVAILABLE -> "Local network unavailable."
            WifiConnectionStatus.CONNECTED_WIFI -> "Waiting for local IPv4 address."
        }
    }

    fun hotspotUnavailableMessage(state: HotspotNetworkState): String {
        return when (state.status) {
            HotspotDetectionStatus.AIRPLANE_MODE ->
                "Airplane mode enabled. Turn off airplane mode and enable Mobile Hotspot."
            HotspotDetectionStatus.STARTING ->
                "Mobile Hotspot is starting. Wait for local IPv4 assignment and retry."
            HotspotDetectionStatus.IP_UNAVAILABLE ->
                if (state.isInterfaceDetected && !state.interfaceName.isNullOrBlank()) {
                    "Mobile Hotspot interface (${state.interfaceName}) is active, but no local IPv4 address was detected yet."
                } else {
                    "Mobile Hotspot is active, but no local IPv4 address was detected yet."
                }
            HotspotDetectionStatus.ERROR ->
                state.statusReason.ifBlank { "Unable to detect Mobile Hotspot network." }
            HotspotDetectionStatus.INACTIVE ->
                "Mobile Hotspot is off. Enable Mobile Hotspot in system settings."
            HotspotDetectionStatus.DETECTED ->
                "Waiting for Hotspot IPv4 address."
        }
    }
}
