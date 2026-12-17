package com.example.p2p

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.security.SecurityValidator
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
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class P2pDiscoveryManager(private val context: Context) {

    companion object {
        private const val BROADCAST_INTERVAL_MS = 2_000L
        private const val HOST_STALE_TTL_MS = 10_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val _discoveredHosts = MutableStateFlow<List<P2pProtocol.DiscoveredHost>>(emptyList())
    val discoveredHosts: StateFlow<List<P2pProtocol.DiscoveredHost>> = _discoveredHosts.asStateFlow()

    private val _discoveryStatus = MutableStateFlow("Idle")
    val discoveryStatus: StateFlow<String> = _discoveryStatus.asStateFlow()

    private val discoveredMap = ConcurrentHashMap<String, P2pProtocol.DiscoveredHost>()

    @Volatile
    private var multicastLock: WifiManager.MulticastLock? = null

    @Volatile
    private var broadcastJob: Job? = null

    @Volatile
    private var listenJob: Job? = null

    @Volatile
    private var listenSocket: DatagramSocket? = null

    @Volatile
    private var registrationListener: NsdManager.RegistrationListener? = null

    @Volatile
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    @Synchronized
    fun startHostAdvertising(
        hostId: String,
        deviceName: String,
        tcpPort: Int,
        hostIpv4: String?,
    ) {
        stopAll()
        val beaconId = UUID.randomUUID().toString().take(12)
        _discoveryStatus.value = "Advertising (UDP + NSD)"

        registerNsdService(hostId, deviceName, tcpPort)

        broadcastJob = scope.launch {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply { broadcast = true }
                val payload = P2pProtocol.DiscoveryBeacon(
                    hostId = hostId,
                    deviceName = deviceName,
                    servicePort = tcpPort,
                    beaconId = beaconId,
                    hostIpHint = hostIpv4,
                ).encodeBytes()

                while (isActive) {
                    val targets = collectBroadcastAddresses(hostIpv4)
                    for (target in targets) {
                        runCatching {
                            val packet = DatagramPacket(
                                payload,
                                payload.size,
                                target,
                                P2pProtocol.DISCOVERY_UDP_PORT,
                            )
                            socket.send(packet)
                        }
                    }
                    delay(BROADCAST_INTERVAL_MS)
                }
            } catch (e: Exception) {
                if (isActive) {
                    _discoveryStatus.value = "UDP broadcast degraded (${e.message ?: "error"}); QR/Manual active"
                }
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    @Synchronized
    fun startGuestListening(selfHostId: String? = null) {
        stopAll()
        discoveredMap.clear()
        emitDiscoveredHosts()
        _discoveryStatus.value = "Scanning hotspot network..."

        acquireMulticastLock()
        startNsdDiscovery(selfHostId)

        listenJob = scope.launch {
            var sock: DatagramSocket? = null
            try {
                sock = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 1500
                    bind(InetSocketAddress(P2pProtocol.DISCOVERY_UDP_PORT))
                }
                listenSocket = sock
                val buffer = ByteArray(P2pProtocol.MAX_DISCOVERY_PACKET_BYTES + 64)
                val packet = DatagramPacket(buffer, buffer.size)

                while (isActive) {
                    try {
                        sock.receive(packet)
                        val senderIp = packet.address?.hostAddress?.substringBefore('%') ?: continue
                        if (!SecurityValidator.isLocalNetworkIp(senderIp)) continue
                        val beacon = P2pProtocol.DiscoveryBeacon.parseBytes(packet.data, packet.length)
                            ?: continue
                        if (selfHostId != null && beacon.hostId == selfHostId) continue

                        val resolvedIp = beacon.hostIpHint?.takeIf {
                            SecurityValidator.isLocalNetworkIp(it)
                        } ?: senderIp

                        upsertHost(
                            P2pProtocol.DiscoveredHost(
                                hostId = beacon.hostId,
                                deviceName = beacon.deviceName,
                                ipAddress = resolvedIp,
                                port = beacon.servicePort,
                                source = "UDP",
                                lastSeenAtMs = System.currentTimeMillis(),
                            ),
                        )
                    } catch (_: SocketTimeoutException) {
                        pruneStaleHosts()
                    }
                }
            } catch (e: Exception) {
                if (isActive) {
                    _discoveryStatus.value = "Discovery limited (${e.message ?: "unavailable"}); use QR or Manual IP"
                }
            } finally {
                runCatching { sock?.close() }
                if (listenSocket === sock) listenSocket = null
            }
        }
    }

    @Synchronized
    fun stopAll() {
        broadcastJob?.cancel()
        broadcastJob = null
        listenJob?.cancel()
        listenJob = null
        runCatching { listenSocket?.close() }
        listenSocket = null

        registrationListener?.let { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
        }
        registrationListener = null

        discoveryListener?.let { listener ->
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        discoveryListener = null

        releaseMulticastLock()
        _discoveryStatus.value = "Idle"
    }

    private fun upsertHost(host: P2pProtocol.DiscoveredHost) {
        val key = "${host.hostId}:${host.ipAddress}:${host.port}"
        discoveredMap[key] = host
        emitDiscoveredHosts()
    }

    private fun pruneStaleHosts() {
        val cutoff = System.currentTimeMillis() - HOST_STALE_TTL_MS
        var removed = false
        val iter = discoveredMap.entries.iterator()
        while (iter.hasNext()) {
            if (iter.next().value.lastSeenAtMs < cutoff) {
                iter.remove()
                removed = true
            }
        }
        if (removed) emitDiscoveredHosts()
    }

    private fun emitDiscoveredHosts() {
        _discoveredHosts.value = discoveredMap.values
            .sortedByDescending { it.lastSeenAtMs }
            .toList()
    }

    private fun collectBroadcastAddresses(hostIpv4: String?): List<InetAddress> {
        val result = LinkedHashSet<InetAddress>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces != null && ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                for (ifAddr in iface.interfaceAddresses) {
                    val bcast = ifAddr.broadcast
                    if (bcast is Inet4Address && !bcast.isLoopbackAddress) {
                        result.add(bcast)
                    }
                }
            }
        }
        if (!hostIpv4.isNullOrBlank()) {
            val parts = hostIpv4.split('.')
            if (parts.size == 4) {
                runCatching {
                    result.add(InetAddress.getByName("${parts[0]}.${parts[1]}.${parts[2]}.255"))
                }
            }
        }
        runCatching { result.add(InetAddress.getByName("255.255.255.255")) }
        return result.toList()
    }

    private fun registerNsdService(hostId: String, deviceName: String, port: Int) {
        val manager = nsdManager ?: return
        val sanitized = deviceName.replace(Regex("[^a-zA-Z0-9 _-]"), "").trim().ifBlank { "LocalShare" }.take(24)
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "LS-$sanitized-${hostId.take(4)}"
            serviceType = P2pProtocol.NSD_SERVICE_TYPE
            setPort(port)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                runCatching {
                    setAttribute("hostId", hostId.take(32))
                    setAttribute("name", sanitized)
                }
            }
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching {
            manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun startNsdDiscovery(selfHostId: String?) {
        val manager = nsdManager ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains("_localsharep2p")) return
                @Suppress("DEPRECATION")
                runCatching {
                    manager.resolveService(
                        serviceInfo,
                        object : NsdManager.ResolveListener {
                            override fun onResolveFailed(si: NsdServiceInfo, errorCode: Int) = Unit
                            override fun onServiceResolved(resolved: NsdServiceInfo) {
                                @Suppress("DEPRECATION")
                                val hostAddr = resolved.host?.hostAddress?.substringBefore('%') ?: return
                                if (!SecurityValidator.isLocalNetworkIp(hostAddr)) return
                                val port = resolved.port
                                if (!SecurityValidator.isValidPort(port)) return
                                val attrs = resolved.attributes
                                val attrHostId = attrs["hostId"]?.let { String(it, Charsets.UTF_8) }
                                    ?.takeIf { it.isNotBlank() } ?: resolved.serviceName
                                if (selfHostId != null && attrHostId == selfHostId) return
                                val attrName = attrs["name"]?.let { String(it, Charsets.UTF_8) }
                                    ?.takeIf { it.isNotBlank() } ?: resolved.serviceName
                                upsertHost(
                                    P2pProtocol.DiscoveredHost(
                                        hostId = attrHostId,
                                        deviceName = attrName,
                                        ipAddress = hostAddr,
                                        port = port,
                                        source = "mDNS",
                                        lastSeenAtMs = System.currentTimeMillis(),
                                    ),
                                )
                            }
                        },
                    )
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
        }
        discoveryListener = listener
        runCatching {
            manager.discoverServices(P2pProtocol.NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun acquireMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) return
            multicastLock = wifiManager?.createMulticastLock("LocalShare:P2pDiscovery")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
        multicastLock = null
    }
}
