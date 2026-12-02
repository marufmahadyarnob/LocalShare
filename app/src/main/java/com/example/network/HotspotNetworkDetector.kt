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
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface

class HotspotNetworkDetector(
    private val context: Context,
) {
    companion object {
        private const val TAG = "LocalShareHotspot"
        private const val ACTION_WIFI_AP_STATE_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED"
        private const val ACTION_TETHER_STATE_CHANGED = "android.net.conn.TETHER_STATE_CHANGED"
        private const val EXTRA_WIFI_AP_STATE = "wifi_state"
        private const val EXTRA_ACTIVE_TETHER = "tetherArray"
        private const val EXTRA_ACTIVE_TETHER_ALT = "activeArray"
        private val RETRY_DELAYS_MS = longArrayOf(400L, 900L, 1_500L, 2_500L, 4_000L)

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

    @Volatile
    private var lastTetherHintInterfaces: Set<String> = readStickyTetherHintInterfaces()

    private val _hotspotState = MutableStateFlow(detectCurrentState())
    val hotspotState: StateFlow<HotspotNetworkState> = _hotspotState.asStateFlow()

    private var callbackRegistered = false
    private var receiverRegistered = false
    private var isMonitoring = false
    private var retryJob: Job? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refresh(triggerRetryBurst = true)
        }

        override fun onLost(network: Network) {
            refresh(triggerRetryBurst = true)
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            refresh(triggerRetryBurst = false)
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            refresh(triggerRetryBurst = true)
        }
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                ACTION_WIFI_AP_STATE_CHANGED -> {
                    lastWifiApStateHint = mapWifiApState(intent.getIntExtra(EXTRA_WIFI_AP_STATE, -1))
                    if (lastWifiApStateHint == WifiApStateHint.DISABLED ||
                        lastWifiApStateHint == WifiApStateHint.DISABLING
                    ) {
                        lastTetherHintInterfaces = emptySet()
                    }
                }
                ACTION_TETHER_STATE_CHANGED -> {
                    lastTetherHintInterfaces = extractTetherHintInterfaces(intent)
                }
            }
            refresh(triggerRetryBurst = true)
        }
    }

    @Synchronized
    fun startMonitoring() {
        isMonitoring = true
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
                } else if (sticky?.action == ACTION_TETHER_STATE_CHANGED) {
                    lastTetherHintInterfaces = extractTetherHintInterfaces(sticky)
                }
                receiverRegistered = true
            }
        }

        lastWifiApStateHint = readStickyWifiApStateHint().takeIf { it != WifiApStateHint.UNKNOWN }
            ?: lastWifiApStateHint
        readStickyTetherHintInterfaces().takeIf { it.isNotEmpty() }?.let {
            lastTetherHintInterfaces = it
        }

        refresh(triggerRetryBurst = true)
    }

    @Synchronized
    fun stopMonitoring() {
        isMonitoring = false
        retryJob?.cancel()
        retryJob = null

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

    fun refresh(): HotspotNetworkState = refresh(triggerRetryBurst = true)

    private fun refresh(triggerRetryBurst: Boolean): HotspotNetworkState {
        val next = detectCurrentState()
        val current = _hotspotState.value
        val changed = !current.sameDetectionMeaning(next)
        if (changed) {
            _hotspotState.value = next
            logDiagnostics("State updated", next)
        } else if (next.status == HotspotDetectionStatus.IP_UNAVAILABLE ||
            next.status == HotspotDetectionStatus.ERROR
        ) {
            logDiagnostics("Detection unresolved", next)
        }

        if (next.status == HotspotDetectionStatus.STARTING ||
            next.status == HotspotDetectionStatus.IP_UNAVAILABLE
        ) {
            if (triggerRetryBurst && isMonitoring) {
                scheduleBoundedRetries()
            }
        } else {
            cancelRetries()
        }

        return _hotspotState.value
    }

    @Synchronized
    private fun scheduleBoundedRetries() {
        if (!isMonitoring) return
        retryJob?.cancel()
        retryJob = scope.launch {
            for (delayMs in RETRY_DELAYS_MS) {
                delay(delayMs)
                if (!isMonitoring) break
                val state = detectCurrentState()
                val current = _hotspotState.value
                if (!current.sameDetectionMeaning(state)) {
                    _hotspotState.value = state
                    logDiagnostics("Retry updated", state)
                }
                if (state.status != HotspotDetectionStatus.STARTING &&
                    state.status != HotspotDetectionStatus.IP_UNAVAILABLE
                ) {
                    break
                }
            }
        }
    }

    @Synchronized
    private fun cancelRetries() {
        retryJob?.cancel()
        retryJob = null
    }

    private fun detectCurrentState(): HotspotNetworkState {
        return try {
            val environmentBuild = buildSystemEnvironment()
            val observedResult = collectObservedInterfaces(environmentBuild.supplementaryInterfaces)
            HotspotIpSelector.selectHotspotHost(
                observedInterfaces = observedResult.interfaces,
                environment = environmentBuild.environment,
                enumerationError = observedResult.error,
            )
        } catch (e: SecurityException) {
            HotspotNetworkState(
                status = HotspotDetectionStatus.ERROR,
                statusReason = "Network state access denied (${e.message ?: "SecurityException"})",
                wifiApStateHint = lastWifiApStateHint,
                isHotspotEnabled = false,
                isInterfaceDetected = false,
                isIpv4Detected = false,
                diagnosticSummary = "SecurityException: ${e.message}",
                lastUpdatedAtMs = System.currentTimeMillis(),
            )
        } catch (e: Exception) {
            HotspotNetworkState(
                status = HotspotDetectionStatus.ERROR,
                statusReason = "Unable to inspect Hotspot interfaces (${e.message ?: "error"})",
                wifiApStateHint = lastWifiApStateHint,
                isHotspotEnabled = false,
                isInterfaceDetected = false,
                isIpv4Detected = false,
                diagnosticSummary = "Exception: ${e.javaClass.simpleName}: ${e.message}",
                lastUpdatedAtMs = System.currentTimeMillis(),
            )
        }
    }

    private data class EnvironmentBuildResult(
        val environment: SystemNetworkEnvironment,
        val supplementaryInterfaces: List<ObservedNetworkInterface>,
    )

    private data class ObservedInterfacesResult(
        val interfaces: List<ObservedNetworkInterface>,
        val error: String?,
    )

    private fun buildSystemEnvironment(): EnvironmentBuildResult {
        val wifiClientInterfaces = LinkedHashSet<String>()
        val wifiClientAddresses = LinkedHashSet<String>()
        val excludedInterfaces = LinkedHashSet<String>()
        val excludedAddresses = LinkedHashSet<String>()
        val linkPropertyDiagnostics = mutableListOf<String>()
        val structuredLinkProperties = mutableListOf<LinkPropertiesDiagnostic>()
        val supplementaryInterfaces = mutableListOf<ObservedNetworkInterface>()

        @Suppress("DEPRECATION")
        val networks = runCatching { connectivityManager?.allNetworks.orEmpty() }.getOrDefault(emptyArray())
        for (network in networks) {
            val linkProps = runCatching { connectivityManager?.getLinkProperties(network) }.getOrNull() ?: continue
            val caps = runCatching { connectivityManager?.getNetworkCapabilities(network) }.getOrNull()

            val ifaceName = linkProps.interfaceName?.trim().orEmpty()
            val observedLinkIpv4 = mutableListOf<ObservedIpv4Address>()
            val observedLinkIpv6 = mutableListOf<ObservedIpv6Address>()

            for (linkAddr in linkProps.linkAddresses) {
                val addr = linkAddr.address
                val prefix = linkAddr.prefixLength.takeIf { it in 1..128 }?.toShort()
                when (addr) {
                    is Inet4Address -> {
                        val host = addr.hostAddress?.trim()
                        if (!host.isNullOrEmpty()) {
                            observedLinkIpv4.add(
                                ObservedIpv4Address(
                                    address = host,
                                    prefixLength = prefix?.takeIf { it in 1..32 },
                                ),
                            )
                        }
                    }
                    is java.net.Inet6Address -> {
                        val host = addr.hostAddress?.substringBefore('%')?.trim()
                        if (!host.isNullOrEmpty()) {
                            observedLinkIpv6.add(
                                ObservedIpv6Address(
                                    address = host,
                                    prefixLength = prefix,
                                ),
                            )
                        }
                    }
                }
            }

            val ipv4List = observedLinkIpv4.map { it.address }
            val ipv4Formatted = observedLinkIpv4.map {
                if (it.prefixLength != null) "${it.address}/${it.prefixLength}" else it.address
            }
            val ipv6Formatted = observedLinkIpv6.map {
                if (it.prefixLength != null) "${it.address}/${it.prefixLength}" else it.address
            }

            val transports = if (caps == null) {
                listOf("UNKNOWN")
            } else {
                buildList {
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("WIFI")
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("CELL")
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) add("BT")
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("ETH")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_USB)
                    ) {
                        add("USB")
                    }
                }.ifEmpty { listOf("OTHER") }
            }

            val routesSummary = runCatching {
                linkProps.routes.mapNotNull { route ->
                    val dest = route.destination.toString()
                    val gw = route.gateway?.hostAddress?.substringBefore('%')
                    if (gw != null && gw != "0.0.0.0" && gw != "::") "$dest->$gw" else dest
                }.distinct().take(6)
            }.getOrDefault(emptyList())

            structuredLinkProperties.add(
                LinkPropertiesDiagnostic(
                    interfaceName = ifaceName.ifEmpty { "(unnamed)" },
                    transports = transports,
                    ipv4Addresses = ipv4Formatted,
                    ipv6Addresses = ipv6Formatted,
                    routes = routesSummary,
                ),
            )
            linkPropertyDiagnostics.add(
                "${ifaceName.ifEmpty { "?" }}(${transports.joinToString("+")}): ips=${ipv4List.ifEmpty { listOf("none") }.joinToString(",")}",
            )

            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                if (ifaceName.isNotEmpty()) wifiClientInterfaces.add(ifaceName)
                wifiClientAddresses.addAll(ipv4List)
            }

            val isNonHotspotTransport = caps != null && (
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_USB))
                )

            if (isNonHotspotTransport) {
                if (ifaceName.isNotEmpty()) excludedInterfaces.add(ifaceName)
                excludedAddresses.addAll(ipv4List)
            } else if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true && ifaceName.isNotEmpty()) {
                supplementaryInterfaces.add(
                    ObservedNetworkInterface(
                        name = ifaceName,
                        isUp = true,
                        isUpKnown = true,
                        ipv4Addresses = observedLinkIpv4,
                        ipv6Addresses = observedLinkIpv6,
                    ),
                )
            }
        }

        @Suppress("DEPRECATION")
        val wifiStaEnabled = runCatching { wifiManager?.isWifiEnabled }.getOrNull()

        val environment = SystemNetworkEnvironment(
            wifiClientInterfaces = wifiClientInterfaces,
            wifiClientAddresses = wifiClientAddresses,
            excludedInterfaces = excludedInterfaces,
            excludedAddresses = excludedAddresses,
            tetherHintInterfaces = lastTetherHintInterfaces,
            linkPropertyDiagnostics = linkPropertyDiagnostics,
            linkProperties = structuredLinkProperties,
            isWifiStaEnabled = wifiStaEnabled,
            isAirplaneModeOn = isAirplaneModeOn(),
            wifiApStateHint = lastWifiApStateHint,
        )
        return EnvironmentBuildResult(
            environment = environment,
            supplementaryInterfaces = supplementaryInterfaces,
        )
    }

    private fun collectObservedInterfaces(
        supplementaryInterfaces: List<ObservedNetworkInterface>,
    ): ObservedInterfacesResult {
        val byName = LinkedHashMap<String, ObservedNetworkInterface>()
        var enumerationError: String? = null
        val enumeration = try {
            NetworkInterface.getNetworkInterfaces()
        } catch (t: Throwable) {
            enumerationError = "${t.javaClass.simpleName}: ${t.message}"
            null
        }

        while (enumeration != null && enumeration.hasMoreElements()) {
            val iface = try {
                enumeration.nextElement()
            } catch (t: Throwable) {
                enumerationError = "${t.javaClass.simpleName}: ${t.message}"
                break
            }
            val name = iface.name?.trim()?.takeIf { it.isNotEmpty() } ?: continue

            var isUpKnown = true
            var flagError: String? = null
            val isUp = try {
                iface.isUp
            } catch (t: Throwable) {
                isUpKnown = false
                flagError = "${t.javaClass.simpleName}: ${t.message}"
                true
            }
            val isLoopback = runCatching { iface.isLoopback }.getOrDefault(false)
            val isVirtual = runCatching { iface.isVirtual }.getOrDefault(false)
            val isPointToPoint = runCatching { iface.isPointToPoint }.getOrDefault(false)

            val mergedIpv4 = LinkedHashMap<String, ObservedIpv4Address>()
            val mergedIpv6 = LinkedHashMap<String, ObservedIpv6Address>()

            val ifaceAddrs = runCatching { iface.interfaceAddresses }.getOrDefault(emptyList())
            for (interfaceAddr in ifaceAddrs) {
                when (val addr = interfaceAddr.address) {
                    is Inet4Address -> {
                        val host = addr.hostAddress?.trim()
                        if (!host.isNullOrEmpty()) {
                            mergedIpv4[host] = ObservedIpv4Address(
                                address = host,
                                prefixLength = interfaceAddr.networkPrefixLength.takeIf { it in 1..32 },
                            )
                        }
                    }
                    is java.net.Inet6Address -> {
                        val host = addr.hostAddress?.substringBefore('%')?.trim()
                        if (!host.isNullOrEmpty()) {
                            mergedIpv6[host] = ObservedIpv6Address(
                                address = host,
                                prefixLength = interfaceAddr.networkPrefixLength.takeIf { it in 1..128 },
                            )
                        }
                    }
                }
            }

            val inetAddrs = runCatching { iface.inetAddresses }.getOrNull()
            while (inetAddrs != null && inetAddrs.hasMoreElements()) {
                when (val addr = inetAddrs.nextElement()) {
                    is Inet4Address -> {
                        val host = addr.hostAddress?.trim()
                        if (!host.isNullOrEmpty() && !mergedIpv4.containsKey(host)) {
                            mergedIpv4[host] = ObservedIpv4Address(address = host)
                        }
                    }
                    is java.net.Inet6Address -> {
                        val host = addr.hostAddress?.substringBefore('%')?.trim()
                        if (!host.isNullOrEmpty() && !mergedIpv6.containsKey(host)) {
                            mergedIpv6[host] = ObservedIpv6Address(address = host)
                        }
                    }
                }
            }

            byName[name.lowercase()] = ObservedNetworkInterface(
                name = name,
                isUp = isUp,
                isLoopback = isLoopback,
                isVirtual = isVirtual,
                isPointToPoint = isPointToPoint,
                ipv4Addresses = mergedIpv4.values.toList(),
                isUpKnown = isUpKnown,
                ipv6Addresses = mergedIpv6.values.toList(),
                flagError = flagError,
            )
        }

        // Merge any supplementary LinkProperties interfaces/addresses not returned by NetworkInterface
        for (supp in supplementaryInterfaces) {
            val key = supp.name.trim().lowercase()
            val existing = byName[key]
            if (existing == null) {
                byName[key] = supp
            } else {
                val merged4 = LinkedHashMap<String, ObservedIpv4Address>()
                existing.ipv4Addresses.forEach { merged4[it.address] = it }
                supp.ipv4Addresses.forEach { merged4.putIfAbsent(it.address, it) }

                val merged6 = LinkedHashMap<String, ObservedIpv6Address>()
                existing.ipv6Addresses.forEach { merged6[it.address] = it }
                supp.ipv6Addresses.forEach { merged6.putIfAbsent(it.address, it) }

                byName[key] = existing.copy(
                    ipv4Addresses = merged4.values.toList(),
                    ipv6Addresses = merged6.values.toList(),
                )
            }
        }

        return ObservedInterfacesResult(
            interfaces = byName.values.toList(),
            error = enumerationError,
        )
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

    private fun readStickyTetherHintInterfaces(): Set<String> {
        return runCatching {
            val sticky = ContextCompat.registerReceiver(
                context.applicationContext,
                null,
                IntentFilter(ACTION_TETHER_STATE_CHANGED),
                ContextCompat.RECEIVER_EXPORTED,
            )
            extractTetherHintInterfaces(sticky)
        }.getOrDefault(emptySet())
    }

    private fun extractTetherHintInterfaces(intent: Intent?): Set<String> {
        if (intent == null) return emptySet()
        val combined = LinkedHashSet<String>()
        for (extraKey in listOf(EXTRA_ACTIVE_TETHER, EXTRA_ACTIVE_TETHER_ALT)) {
            val list = runCatching { intent.getStringArrayListExtra(extraKey) }.getOrNull().orEmpty()
            for (raw in list) {
                val clean = raw?.trim().orEmpty()
                if (clean.isNotEmpty() && !HotspotIpSelector.isExcludedInterfaceName(clean)) {
                    combined.add(clean)
                }
            }
        }
        return combined
    }

    private fun logDiagnostics(event: String, state: HotspotNetworkState) {
        runCatching {
            Log.d(
                TAG,
                "$event -> status=${state.status}, enabled=${state.isHotspotEnabled}, " +
                    "iface=${state.isInterfaceDetected}(${state.interfaceName}), " +
                    "ipv4=${state.isIpv4Detected}(${state.ipv4Address}) | ${state.diagnosticSummary.orEmpty()}",
            )
        }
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
