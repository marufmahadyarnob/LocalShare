package com.example.server

import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.WifiConnectionStatus

data class ActiveNetworkTarget(
    val isReady: Boolean,
    val ipv4Address: String?,
    val interfaceName: String?,
    val unavailableMessage: String?,
)

object ServerEndpointResolver {

    fun resolveTarget(wifiSnapshot: NetworkSnapshot): ActiveNetworkTarget {
        val ready = wifiSnapshot.isReadyForLan
        return ActiveNetworkTarget(
            isReady = ready,
            ipv4Address = if (ready) wifiSnapshot.ipv4Address else null,
            interfaceName = if (ready) wifiSnapshot.interfaceName else null,
            unavailableMessage = if (ready) null else wifiUnavailableMessage(wifiSnapshot),
        )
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
}
