package com.example.network

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.domain.model.NetworkSnapshot
import com.example.domain.model.WifiConnectionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface

class NetworkManager(private val context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _networkState = MutableStateFlow(refreshSnapshot())
    val networkState: StateFlow<NetworkSnapshot> = _networkState.asStateFlow()

    private var callbackRegistered = false
    private var receiverRegistered = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            updateSnapshot()
        }

        override fun onLost(network: Network) {
            updateSnapshot()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            updateSnapshot()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            updateSnapshot()
        }
    }

    private val systemStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == Intent.ACTION_AIRPLANE_MODE_CHANGED ||
                action == "android.net.wifi.WIFI_AP_STATE_CHANGED"
            ) {
                updateSnapshot()
            }
        }
    }

    @Synchronized
    fun startMonitoring() {
        if (!callbackRegistered) {
            runCatching {
                val request = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .build()
                connectivityManager.registerNetworkCallback(request, networkCallback)
                callbackRegistered = true
            }
        }
        if (!receiverRegistered) {
            runCatching {
                val filter = IntentFilter().apply {
                    addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
                    addAction("android.net.wifi.WIFI_AP_STATE_CHANGED")
                }
                ContextCompat.registerReceiver(
                    context,
                    systemStateReceiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED,
                )
                receiverRegistered = true
            }
        }
        updateSnapshot()
    }

    @Synchronized
    fun stopMonitoring() {
        if (callbackRegistered) {
            runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
            callbackRegistered = false
        }
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(systemStateReceiver) }
            receiverRegistered = false
        }
    }

    fun updateSnapshot(): NetworkSnapshot {
        val snapshot = refreshSnapshot()
        _networkState.value = snapshot
        return snapshot
    }

    private fun refreshSnapshot(): NetworkSnapshot {
        val airplaneMode = isAirplaneModeOn()
        val wifiInterfaceInfo = findWifiLinkIp()
        if (wifiInterfaceInfo != null) {
            return NetworkSnapshot(
                status = WifiConnectionStatus.CONNECTED_WIFI,
                ipv4Address = wifiInterfaceInfo.first,
                interfaceName = wifiInterfaceInfo.second,
                isHotspotOrPrivate = false,
            )
        }

        // Check local hotspot / Wi-Fi Direct / active wlan interface via NetworkInterface
        val fallbackLocalIp = findFallbackWifiOrApIpv4()
        if (fallbackLocalIp != null) {
            return NetworkSnapshot(
                status = WifiConnectionStatus.CONNECTED_WIFI,
                ipv4Address = fallbackLocalIp.first,
                interfaceName = fallbackLocalIp.second,
                isHotspotOrPrivate = fallbackLocalIp.second.contains("ap", ignoreCase = true),
            )
        }

        return NetworkSnapshot(
            status = if (airplaneMode) WifiConnectionStatus.AIRPLANE_MODE else WifiConnectionStatus.DISCONNECTED,
            ipv4Address = null,
            interfaceName = null,
        )
    }

    private fun isAirplaneModeOn(): Boolean {
        return try {
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.AIRPLANE_MODE_ON,
                0,
            ) != 0
        } catch (_: Exception) {
            false
        }
    }

    private fun findWifiLinkIp(): Pair<String, String>? {
        val networks = connectivityManager.allNetworks
        for (network in networks) {
            val caps = connectivityManager.getNetworkCapabilities(network) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
            val linkProps = connectivityManager.getLinkProperties(network) ?: continue
            val iface = linkProps.interfaceName ?: "wlan0"
            for (linkAddr in linkProps.linkAddresses) {
                val addr = linkAddr.address
                if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                    val host = addr.hostAddress
                    if (!host.isNullOrBlank()) {
                        return host to iface
                    }
                }
            }
        }
        return null
    }

    private fun findFallbackWifiOrApIpv4(): Pair<String, String>? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            val candidates = mutableListOf<Pair<String, String>>()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val name = iface.name.lowercase()
                val isWifiLike = name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan")
                if (!isWifiLike) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val host = addr.hostAddress
                        if (!host.isNullOrBlank()) {
                            candidates.add(host to iface.name)
                        }
                    }
                }
            }
            candidates.firstOrNull { it.second.startsWith("wlan") } ?: candidates.firstOrNull()
        } catch (_: Exception) {
            null
        }
    }
}
