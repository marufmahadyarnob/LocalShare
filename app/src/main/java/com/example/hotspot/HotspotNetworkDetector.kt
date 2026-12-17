package com.example.hotspot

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
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface
import java.util.concurrent.CopyOnWriteArraySet

class HotspotNetworkDetector(private val context: Context) {

    companion object {
        private const val ACTION_WIFI_AP_STATE_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED"
        private const val ACTION_TETHER_STATE_CHANGED = "android.net.conn.TETHER_STATE_CHANGED"
        private const val EXTRA_ACTIVE_TETHER = "tetherArray"
        private const val EXTRA_AVAILABLE_TETHER = "availableArray"
        private const val EXTRA_WIFI_AP_STATE = "wifi_state"
    }

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val cachedTetherHints = CopyOnWriteArraySet<String>()
    private val _snapshot = MutableStateFlow(HotspotNetworkSnapshot())
    val snapshot: StateFlow<HotspotNetworkSnapshot> = _snapshot.asStateFlow()

    private var monitoring = false
    private var receiverRegistered = false
    private var callbackRegistered = false
    private var lastStickyApState: ApStateHint? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refreshNow()
        }

        override fun onLost(network: Network) {
            refreshNow()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            refreshNow()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            refreshNow()
        }
    }

    private val hotspotStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                ACTION_WIFI_AP_STATE_CHANGED -> {
                    val stateCode = intent.getIntExtra(EXTRA_WIFI_AP_STATE, -1)
                    lastStickyApState = mapWifiApStateCode(stateCode)
                    refreshNow()
                }
                ACTION_TETHER_STATE_CHANGED -> {
                    val active = intent.getStringArrayListExtra(EXTRA_ACTIVE_TETHER).orEmpty()
                    cachedTetherHints.clear()
                    cachedTetherHints.addAll(active.filter { it.isNotBlank() })
                    refreshNow()
                }
            }
        }
    }

    @Synchronized
    fun startMonitoring() {
        if (monitoring) {
            refreshNow()
            return
        }
        monitoring = true

        if (!callbackRegistered) {
            runCatching {
                val request = NetworkRequest.Builder()
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                connectivityManager.registerNetworkCallback(request, networkCallback)
                callbackRegistered = true
            }.onFailure {
                runCatching {
                    connectivityManager.registerDefaultNetworkCallback(networkCallback)
                    callbackRegistered = true
                }
            }
        }

        if (!receiverRegistered) {
            runCatching {
                val filter = IntentFilter().apply {
                    addAction(ACTION_WIFI_AP_STATE_CHANGED)
                    addAction(ACTION_TETHER_STATE_CHANGED)
                }
                val sticky = ContextCompat.registerReceiver(
                    context,
                    hotspotStateReceiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED,
                )
                sticky?.getStringArrayListExtra(EXTRA_ACTIVE_TETHER)?.let { active ->
                    cachedTetherHints.clear()
                    cachedTetherHints.addAll(active.filter { it.isNotBlank() })
                }
                val stickyCode = sticky?.getIntExtra(EXTRA_WIFI_AP_STATE, -1) ?: -1
                if (stickyCode != -1) {
                    lastStickyApState = mapWifiApStateCode(stickyCode)
                }
                receiverRegistered = true
            }
        }

        refreshNow()
    }

    @Synchronized
    fun stopMonitoring() {
        monitoring = false
        if (callbackRegistered) {
            runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
            callbackRegistered = false
        }
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(hotspotStateReceiver) }
            receiverRegistered = false
        }
    }

    fun refreshNow(): HotspotNetworkSnapshot {
        val apState = detectApStateHint()
        val wifiStaEnabled = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)
        val linkSnapshots = collectLinkPropertiesSnapshots()
        val observedInterfaces = collectObservedInterfaces()
        val tetherHints = collectActiveTetherHints(observedInterfaces, apState)

        val selection = HotspotIpSelector.selectBestHostIp(
            apStateHint = apState,
            wifiStaEnabled = wifiStaEnabled,
            activeTetherHints = tetherHints,
            observedInterfaces = observedInterfaces,
            linkSnapshots = linkSnapshots,
        )

        val wifiLink = linkSnapshots.firstOrNull { "WIFI" in it.transports }
        val wifiStaIpv4 = wifiLink?.ipv4Addresses?.firstOrNull()?.address
        val wifiStaConnected = wifiStaEnabled && wifiLink != null && !wifiStaIpv4.isNullOrBlank()

        val result = HotspotNetworkSnapshot(
            apStateHint = apState,
            wifiStaEnabled = wifiStaEnabled,
            wifiStaConnected = wifiStaConnected,
            wifiStaIpv4 = wifiStaIpv4,
            wifiStaGatewayIpv4 = wifiLink?.gatewayIpv4,
            wifiStaInterfaceName = wifiLink?.interfaceName,
            activeTetherHints = tetherHints,
            observedInterfaces = observedInterfaces,
            linkSnapshots = linkSnapshots,
            selection = selection,
            capturedAtMs = System.currentTimeMillis(),
        )
        _snapshot.value = result
        return result
    }

    private fun detectApStateHint(): ApStateHint {
        val wm = wifiManager
        if (wm != null) {
            val stateCode = runCatching {
                val method = wm.javaClass.getMethod("getWifiApState")
                (method.invoke(wm) as? Int) ?: -1
            }.getOrDefault(-1)
            val mapped = mapWifiApStateCode(stateCode)
            if (mapped != ApStateHint.UNKNOWN) {
                return mapped
            }
            val enabledBool = runCatching {
                val method = wm.javaClass.getMethod("isWifiApEnabled")
                method.invoke(wm) as? Boolean
            }.getOrNull()
            if (enabledBool == true) return ApStateHint.ENABLED
            if (enabledBool == false && cachedTetherHints.isEmpty()) return ApStateHint.DISABLED
        }
        return lastStickyApState ?: if (cachedTetherHints.isNotEmpty()) ApStateHint.ENABLED else ApStateHint.UNKNOWN
    }

    private fun mapWifiApStateCode(code: Int): ApStateHint {
        // Android WifiManager hidden constants:
        // 10 = WIFI_AP_STATE_DISABLING, 11 = DISABLED, 12 = ENABLING, 13 = ENABLED, 14 = FAILED
        return when (code) {
            10 -> ApStateHint.DISABLING
            11 -> ApStateHint.DISABLED
            12 -> ApStateHint.ENABLING
            13 -> ApStateHint.ENABLED
            else -> ApStateHint.UNKNOWN
        }
    }

    private fun collectActiveTetherHints(
        observedInterfaces: List<ObservedNetworkInterface>,
        apStateHint: ApStateHint,
    ): List<String> {
        val hints = LinkedHashSet<String>()
        hints.addAll(cachedTetherHints)

        // Safe reflection on ConnectivityManager.getTetheredIfaces() on older APIs or manufacturer ROMs
        runCatching {
            val method = connectivityManager.javaClass.getMethod("getTetheredIfaces")
            @Suppress("UNCHECKED_CAST")
            val ifaces = method.invoke(connectivityManager) as? Array<String>
            if (ifaces != null) {
                hints.addAll(ifaces.filter { it.isNotBlank() })
            }
        }

        // Also infer tether hints from dedicated AP interface names when up and bearing private IPv4
        if (apStateHint == ApStateHint.ENABLED) {
            observedInterfaces.forEach { iface ->
                val lower = iface.name.lowercase()
                if (iface.upState != InterfaceUpState.DOWN &&
                    (lower.startsWith("ap") || lower.startsWith("swlan") || lower.startsWith("softap"))
                ) {
                    hints.add(iface.name)
                }
            }
        }
        return hints.toList()
    }

    private fun collectLinkPropertiesSnapshots(): List<LinkPropertiesSnapshot> {
        val results = mutableListOf<LinkPropertiesSnapshot>()
        val networks = runCatching { connectivityManager.allNetworks }.getOrNull() ?: return results
        for (network in networks) {
            val lp = runCatching { connectivityManager.getLinkProperties(network) }.getOrNull() ?: continue
            val caps = runCatching { connectivityManager.getNetworkCapabilities(network) }.getOrNull()
            val transports = buildSet {
                if (caps != null) {
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("WIFI")
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("CELLULAR")
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("ETHERNET")
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) add("BLUETOOTH")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 &&
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_LOWPAN)
                    ) add("LOWPAN")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_USB)
                    ) add("USB")
                }
            }

            val v4 = mutableListOf<InterfaceIpv4Entry>()
            val v6 = mutableListOf<String>()
            for (linkAddr in lp.linkAddresses) {
                val addr = linkAddr.address
                val host = addr.hostAddress ?: continue
                when (addr) {
                    is Inet4Address -> v4.add(InterfaceIpv4Entry(host, linkAddr.prefixLength))
                    is Inet6Address -> v6.add("${host.substringBefore('%')}/${linkAddr.prefixLength}")
                }
            }

            val gatewayV4 = lp.routes.firstOrNull { route ->
                route.isDefaultRoute && route.gateway is Inet4Address && !route.gateway!!.isAnyLocalAddress
            }?.gateway?.hostAddress

            val routesSummary = lp.routes
                .mapNotNull { it.destination?.toString() }
                .distinct()
                .joinToString("; ")

            results.add(
                LinkPropertiesSnapshot(
                    interfaceName = lp.interfaceName,
                    transports = transports,
                    ipv4Addresses = v4,
                    ipv6Addresses = v6,
                    gatewayIpv4 = gatewayV4,
                    routesSummary = routesSummary,
                ),
            )
        }
        return results
    }

    private fun collectObservedInterfaces(): List<ObservedNetworkInterface> {
        val results = mutableListOf<ObservedNetworkInterface>()
        val enumIfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return results
        while (enumIfaces.hasMoreElements()) {
            val iface = enumIfaces.nextElement()
            val upState = runCatching {
                if (iface.isUp) InterfaceUpState.UP else InterfaceUpState.DOWN
            }.getOrDefault(InterfaceUpState.UNKNOWN)
            val isLoopback = runCatching { iface.isLoopback }.getOrDefault(false)
            val isP2p = runCatching { iface.isPointToPoint }.getOrDefault(false)
            val isVirtual = runCatching { iface.isVirtual }.getOrDefault(false)

            val v4List = mutableListOf<InterfaceIpv4Entry>()
            val v6List = mutableListOf<String>()
            runCatching {
                for (ifAddr in iface.interfaceAddresses) {
                    val addr = ifAddr.address ?: continue
                    val host = addr.hostAddress ?: continue
                    val prefix = ifAddr.networkPrefixLength.toInt().coerceIn(0, 128)
                    when (addr) {
                        is Inet4Address -> v4List.add(InterfaceIpv4Entry(host, prefix.coerceIn(0, 32)))
                        is Inet6Address -> v6List.add("${host.substringBefore('%')}/$prefix")
                    }
                }
            }
            if (v4List.isEmpty() && v6List.isEmpty()) {
                runCatching {
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        val host = addr.hostAddress ?: continue
                        when (addr) {
                            is Inet4Address -> v4List.add(InterfaceIpv4Entry(host, 24))
                            is Inet6Address -> v6List.add(host.substringBefore('%'))
                        }
                    }
                }
            }

            results.add(
                ObservedNetworkInterface(
                    name = iface.name,
                    upState = upState,
                    isLoopback = isLoopback,
                    isPointToPoint = isP2p,
                    isVirtual = isVirtual,
                    ipv4Addresses = v4List.distinctBy { it.address },
                    ipv6Addresses = v6List.distinct(),
                ),
            )
        }
        return results
    }
}
