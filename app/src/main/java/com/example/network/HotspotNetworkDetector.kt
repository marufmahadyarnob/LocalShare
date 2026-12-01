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
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface

class HotspotNetworkDetector(
    private val context: Context,
) {
    companion object {
        private const val ACTION_WIFI_AP_STATE_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED"
        private const val ACTION_TETHER_STATE_CHANGED = "android.net.conn.TETHER_STATE_CHANGED"
        private const val EXTRA_WIFI_AP_STATE = "wifi_state"
        private const val POLL_INTERVAL_MS = 2_500L

        // Standard AOSP WifiManager.WIFI_AP_STATE_* values (avoiding hidden @SystemApi dependency)
        private const val WIFI_AP_STATE_DISABLING = 10
        private const val WIFI_AP_STATE_DISABLED = 11
        private const val WIFI_AP_STATE_ENABLING = 12
        private const val WIFI_AP_STATE_ENABLED = 13
        private const val WIFI_AP_STATE_FAILED = 14
    }

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastWifiApStateHint: WifiApStateHint = readStickyWifiApStateHint()

    private val _hotspotState = MutableStateFlow(detectCurrentState())
    val hotspotState: StateFlow<HotspotNetworkState> = _hotspotState.asStateFlow()

    private var callbackRegistered = false
    private var receiverRegistered = false
    private var pollingJob: Job? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refresh()
        }

        override fun onLost(network: Network) {
            refresh()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            refresh()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            refresh()
        }
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == ACTION_WIFI_AP_STATE_CHANGED) {
                lastWifiApStateHint = mapWifiApState(intent.getIntExtra(EXTRA_WIFI_AP_STATE, -1))
            }
            refresh()
        }
    }

    @Synchronized
    fun startMonitoring() {
        val cm = connectivityManager
        if (!callbackRegistered && cm != null) {
            val registered = runCatching {
                val request = NetworkRequest.Builder()
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build()
                cm.registerNetworkCallback(request, networkCallback)
                true
            }.getOrElse {
                runCatching {
                    cm.registerDefaultNetworkCallback(networkCallback)
                    true
                }.getOrDefault(false)
            }
            callbackRegistered = registered
        }

        if (!receiverRegistered) {
            runCatching {
                val filter = IntentFilter().apply {
                    addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
                    addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                    addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
                    addAction(ACTION_WIFI_AP_STATE_CHANGED)
                    addAction(ACTION_TETHER_STATE_CHANGED)
                }
                val sticky = ContextCompat.registerReceiver(
                    context.applicationContext,
                    stateReceiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED,
                )
                if (sticky?.action == ACTION_WIFI_AP_STATE_CHANGED) {
                    lastWifiApStateHint = mapWifiApState(sticky.getIntExtra(EXTRA_WIFI_AP_STATE, -1))
                }
                receiverRegistered = true
            }
        }

        if (pollingJob?.isActive != true) {
            pollingJob = scope.launch {
                while (isActive) {
                    delay(POLL_INTERVAL_MS)
                    refresh()
                }
            }
        }

        refresh()
    }

    @Synchronized
    fun stopMonitoring() {
        pollingJob?.cancel()
        pollingJob = null

        val cm = connectivityManager
        if (callbackRegistered && cm != null) {
            runCatching { cm.unregisterNetworkCallback(networkCallback) }
            callbackRegistered = false
        }
        if (receiverRegistered) {
            runCatching { context.applicationContext.unregisterReceiver(stateReceiver) }
            receiverRegistered = false
        }
    }

    fun refresh(): HotspotNetworkState {
        val next = detectCurrentState()
        val current = _hotspotState.value
        if (!current.sameDetectionMeaning(next)) {
            _hotspotState.value = next
        }
        return _hotspotState.value
    }

    private fun detectCurrentState(): HotspotNetworkState {
        return try {
            val environment = buildSystemEnvironment()
            val observedInterfaces = collectObservedInterfaces()
            HotspotIpSelector.selectHotspotHost(
                observedInterfaces = observedInterfaces,
                environment = environment,
            )
        } catch (e: SecurityException) {
            HotspotNetworkState(
                status = HotspotDetectionStatus.ERROR,
                statusReason = "Network state access denied (${e.message ?: "SecurityException"})",
                wifiApStateHint = lastWifiApStateHint,
                lastUpdatedAtMs = System.currentTimeMillis(),
            )
        } catch (e: Exception) {
            HotspotNetworkState(
                status = HotspotDetectionStatus.ERROR,
                statusReason = "Unable to inspect Hotspot interfaces (${e.message ?: "error"})",
                wifiApStateHint = lastWifiApStateHint,
                lastUpdatedAtMs = System.currentTimeMillis(),
            )
        }
    }

    private fun buildSystemEnvironment(): SystemNetworkEnvironment {
        val wifiClientInterfaces = LinkedHashSet<String>()
        val wifiClientAddresses = LinkedHashSet<String>()
        val excludedInterfaces = LinkedHashSet<String>()
        val excludedAddresses = LinkedHashSet<String>()

        val networks = runCatching { connectivityManager?.allNetworks.orEmpty() }.getOrDefault(emptyArray())
        for (network in networks) {
            val caps = runCatching { connectivityManager?.getNetworkCapabilities(network) }.getOrNull() ?: continue
            val linkProps = runCatching { connectivityManager?.getLinkProperties(network) }.getOrNull() ?: continue

            val ifaceName = linkProps.interfaceName?.trim().orEmpty()
            val ipv4List = linkProps.linkAddresses.mapNotNull { linkAddr ->
                val addr = linkAddr.address
                if (addr is Inet4Address) addr.hostAddress?.trim() else null
            }.filter { it.isNotEmpty() }

            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                if (ifaceName.isNotEmpty()) wifiClientInterfaces.add(ifaceName)
                wifiClientAddresses.addAll(ipv4List)
            }

            val isNonHotspotTransport =
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_USB))

            if (isNonHotspotTransport) {
                if (ifaceName.isNotEmpty()) excludedInterfaces.add(ifaceName)
                excludedAddresses.addAll(ipv4List)
            }
        }

        val wifiStaEnabled = runCatching { wifiManager?.isWifiEnabled }.getOrNull()

        return SystemNetworkEnvironment(
            wifiClientInterfaces = wifiClientInterfaces,
            wifiClientAddresses = wifiClientAddresses,
            excludedInterfaces = excludedInterfaces,
            excludedAddresses = excludedAddresses,
            isWifiStaEnabled = wifiStaEnabled,
            isAirplaneModeOn = isAirplaneModeOn(),
            wifiApStateHint = lastWifiApStateHint,
        )
    }

    private fun collectObservedInterfaces(): List<ObservedNetworkInterface> {
        val result = mutableListOf<ObservedNetworkInterface>()
        val enumeration = NetworkInterface.getNetworkInterfaces() ?: return result

        while (enumeration.hasMoreElements()) {
            val iface = enumeration.nextElement()
            val name = iface.name ?: continue
            val isUp = runCatching { iface.isUp }.getOrDefault(false)
            val isLoopback = runCatching { iface.isLoopback }.getOrDefault(false)
            val isVirtual = runCatching { iface.isVirtual }.getOrDefault(false)
            val isPointToPoint = runCatching { iface.isPointToPoint }.getOrDefault(false)

            val ipv4List = mutableListOf<ObservedIpv4Address>()
            val ifaceAddrs = runCatching { iface.interfaceAddresses }.getOrDefault(emptyList())
            if (ifaceAddrs.isNotEmpty()) {
                for (interfaceAddr in ifaceAddrs) {
                    val addr = interfaceAddr.address
                    if (addr is Inet4Address &&
                        !addr.isLoopbackAddress &&
                        !addr.isLinkLocalAddress &&
                        !addr.isAnyLocalAddress &&
                        !addr.isMulticastAddress
                    ) {
                        val host = addr.hostAddress?.trim()
                        if (!host.isNullOrEmpty()) {
                            ipv4List.add(
                                ObservedIpv4Address(
                                    address = host,
                                    prefixLength = interfaceAddr.networkPrefixLength.takeIf { it in 1..32 },
                                ),
                            )
                        }
                    }
                }
            } else {
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address &&
                        !addr.isLoopbackAddress &&
                        !addr.isLinkLocalAddress &&
                        !addr.isAnyLocalAddress &&
                        !addr.isMulticastAddress
                    ) {
                        val host = addr.hostAddress?.trim()
                        if (!host.isNullOrEmpty()) {
                            ipv4List.add(ObservedIpv4Address(address = host))
                        }
                    }
                }
            }

            result.add(
                ObservedNetworkInterface(
                    name = name,
                    isUp = isUp,
                    isLoopback = isLoopback,
                    isVirtual = isVirtual,
                    isPointToPoint = isPointToPoint,
                    ipv4Addresses = ipv4List,
                ),
            )
        }
        return result
    }

    private fun readStickyWifiApStateHint(): WifiApStateHint {
        return runCatching {
            val sticky = ContextCompat.registerReceiver(
                context.applicationContext,
                null,
                IntentFilter(ACTION_WIFI_AP_STATE_CHANGED),
                ContextCompat.RECEIVER_EXPORTED,
            )
            if (sticky != null) {
                mapWifiApState(sticky.getIntExtra(EXTRA_WIFI_AP_STATE, -1))
            } else {
                WifiApStateHint.UNKNOWN
            }
        }.getOrDefault(WifiApStateHint.UNKNOWN)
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

    private fun mapWifiApState(rawState: Int): WifiApStateHint {
        return when (rawState) {
            WIFI_AP_STATE_DISABLING -> WifiApStateHint.DISABLING
            WIFI_AP_STATE_DISABLED -> WifiApStateHint.DISABLED
            WIFI_AP_STATE_ENABLING -> WifiApStateHint.ENABLING
            WIFI_AP_STATE_ENABLED -> WifiApStateHint.ENABLED
            WIFI_AP_STATE_FAILED -> WifiApStateHint.FAILED
            else -> WifiApStateHint.UNKNOWN
        }
    }
}
