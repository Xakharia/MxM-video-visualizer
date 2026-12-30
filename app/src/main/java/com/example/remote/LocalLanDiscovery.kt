package com.example.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "LocalLanDiscovery"
private const val NSD_SERVICE_TYPE = "_clubviz._tcp."
const val LAN_DISCOVERY_UDP_PORT = 8766
private const val STALE_DEVICE_TIMEOUT_MS = 18_000L

data class DiscoveredTvDevice(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val lastSeenMs: Long = System.currentTimeMillis(),
) {
    val baseUrl: String get() = "http://$host:$port"
}

/**
 * Dual-transport same-Wi-Fi discovery engine using both Android NSD (mDNS/DNS-SD)
 * and lightweight UDP broadcast beacons so phones and TVs find each other quickly
 * on home routers without any pairing code or manual confirmation.
 */
class LocalLanDiscovery(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val selfId: String = UUID.randomUUID().toString().replace("-", "").take(12)
    val selfName: String = sanitizeDeviceName(Build.MODEL.orEmpty().ifBlank { "Android Device" })

    private val _discoveredTvs = MutableStateFlow<List<DiscoveredTvDevice>>(emptyList())
    val discoveredTvs: StateFlow<List<DiscoveredTvDevice>> = _discoveredTvs.asStateFlow()

    private val devicesById = ConcurrentHashMap<String, DiscoveredTvDevice>()
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    @Volatile private var resolving = false

    private var multicastLock: WifiManager.MulticastLock? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var udpSocket: DatagramSocket? = null
    private var udpListenJob: Job? = null
    private var broadcastJob: Job? = null
    private var probeJob: Job? = null
    private var pruneJob: Job? = null

    @Volatile private var advertisedPort: Int = 0
    @Volatile private var isAdvertising: Boolean = false
    @Volatile private var isDiscovering: Boolean = false

    fun startAdvertising(port: Int, role: String = "tv") {
        if (port <= 0) return
        advertisedPort = port
        if (isAdvertising) return
        isAdvertising = true
        acquireMulticastLock()
        ensureUdpListener()

        // 1. Register mDNS/NSD service
        runCatching {
            val info = NsdServiceInfo().apply {
                serviceName = "ClubViz-$selfName-${selfId.take(4)}"
                serviceType = NSD_SERVICE_TYPE
                setPort(port)
                setAttribute("id", selfId)
                setAttribute("name", selfName)
                setAttribute("role", role)
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                    Log.d(TAG, "NSD registered: ${serviceInfo.serviceName}")
                }
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.w(TAG, "NSD registration failed: $errorCode")
                }
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            }
            registrationListener = listener
            nsdManager?.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            Log.w(TAG, "Unable to register NSD service", it)
        }

        // 2. Periodic UDP LAN broadcast beacon (for routers that throttle mDNS)
        broadcastJob?.cancel()
        broadcastJob = scope.launch {
            val payload = buildBeaconJson(port, role).toByteArray(Charsets.UTF_8)
            while (isActive && isAdvertising) {
                sendUdpBroadcast(payload)
                delay(2_500L)
            }
        }
    }

    fun stopAdvertising() {
        isAdvertising = false
        broadcastJob?.cancel()
        broadcastJob = null
        registrationListener?.let { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
        }
        registrationListener = null
        if (!isDiscovering) releaseResources()
    }

    fun startDiscovery() {
        if (isDiscovering) return
        isDiscovering = true
        acquireMulticastLock()
        ensureUdpListener()

        // 1. Start NSD discovery
        runCatching {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {
                    Log.d(TAG, "NSD discovery started for $regType")
                }
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (service.serviceType.contains("clubviz", ignoreCase = true)) {
                        enqueueResolve(service)
                    }
                }
                override fun onServiceLost(service: NsdServiceInfo) {
                    val lostName = service.serviceName
                    devicesById.entries.removeIf { (_, dev) ->
                        lostName.endsWith("-${dev.id.take(4)}", ignoreCase = true)
                    }
                    publishDevices()
                }
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    Log.w(TAG, "NSD start discovery failed: $errorCode")
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }
            discoveryListener = listener
            nsdManager?.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            Log.w(TAG, "Unable to start NSD discovery", it)
        }

        // 2. Send immediate & periodic UDP discovery probes so TVs answer in milliseconds
        probeJob?.cancel()
        probeJob = scope.launch {
            val probePayload = JSONObject().apply {
                put("app", "clubviz")
                put("type", "discover")
                put("id", selfId)
                put("name", selfName)
            }.toString().toByteArray(Charsets.UTF_8)

            while (isActive && isDiscovering) {
                sendUdpBroadcast(probePayload)
                delay(if (devicesById.isEmpty()) 2_000L else 7_000L)
            }
        }

        // 3. Prune stale devices if TV shuts down or leaves Wi-Fi
        pruneJob?.cancel()
        pruneJob = scope.launch {
            while (isActive && isDiscovering) {
                delay(5_000L)
                val now = System.currentTimeMillis()
                val removed = devicesById.entries.removeIf { (_, dev) ->
                    now - dev.lastSeenMs > STALE_DEVICE_TIMEOUT_MS
                }
                if (removed) publishDevices()
            }
        }
    }

    fun triggerImmediateProbe() {
        if (!isDiscovering) startDiscovery()
        scope.launch {
            val probePayload = JSONObject().apply {
                put("app", "clubviz")
                put("type", "discover")
                put("id", selfId)
                put("name", selfName)
            }.toString().toByteArray(Charsets.UTF_8)
            sendUdpBroadcast(probePayload)
        }
    }

    fun stopDiscovery() {
        isDiscovering = false
        probeJob?.cancel()
        probeJob = null
        pruneJob?.cancel()
        pruneJob = null
        discoveryListener?.let { listener ->
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
        synchronized(resolveQueue) {
            resolveQueue.clear()
            resolving = false
        }
        if (!isAdvertising) releaseResources()
    }

    fun release() {
        stopAdvertising()
        stopDiscovery()
        releaseResources()
        scope.cancel()
    }

    private fun ensureUdpListener() {
        if (udpListenJob?.isActive == true) return
        val socket = runCatching {
            DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(LAN_DISCOVERY_UDP_PORT))
            }
        }.getOrElse {
            Log.w(TAG, "UDP port $LAN_DISCOVERY_UDP_PORT busy, falling back to ephemeral port", it)
            runCatching {
                DatagramSocket().apply { broadcast = true }
            }.getOrNull()
        } ?: return

        udpSocket = socket
        udpListenJob = scope.launch {
            val buffer = ByteArray(1024)
            while (isActive && !socket.isClosed) {
                val packet = DatagramPacket(buffer, buffer.size)
                val ok = runCatching { socket.receive(packet) }.isSuccess
                if (!ok) break
                val sender = packet.address ?: continue
                if (!isLocalLanAddress(sender)) continue
                val senderHost = sender.hostAddress ?: continue
                val text = runCatching { String(packet.data, 0, packet.length, Charsets.UTF_8) }.getOrNull() ?: continue
                val json = runCatching { JSONObject(text) }.getOrNull() ?: continue
                if (json.optString("app") != "clubviz") continue
                val remoteId = json.optString("id")
                if (remoteId.isBlank() || remoteId == selfId) continue

                when (json.optString("type")) {
                    "discover" -> {
                        if (isAdvertising && advertisedPort > 0) {
                            val reply = buildBeaconJson(advertisedPort, "tv").toByteArray(Charsets.UTF_8)
                            runCatching {
                                socket.send(DatagramPacket(reply, reply.size, sender, packet.port))
                            }
                        }
                    }
                    "beacon" -> {
                        val port = json.optInt("port", -1)
                        if (port in 1..65535 && isDiscovering) {
                            val name = sanitizeDeviceName(json.optString("name", "ClubViz TV"))
                            upsertDevice(DiscoveredTvDevice(id = remoteId, name = name, host = senderHost, port = port))
                        }
                    }
                }
            }
        }
    }

    private fun enqueueResolve(service: NsdServiceInfo) {
        synchronized(resolveQueue) {
            resolveQueue.add(service)
            if (resolving) return
            resolving = true
        }
        resolveNext()
    }

    private fun resolveNext() {
        val next = synchronized(resolveQueue) {
            resolveQueue.poll() ?: run {
                resolving = false
                return
            }
        }
        runCatching {
            @Suppress("DEPRECATION")
            nsdManager?.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    resolveNext()
                }
                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    val hostAddr = serviceInfo.host
                    val port = serviceInfo.port
                    val attrs = serviceInfo.attributes
                    val remoteId = attrs["id"]?.toString(Charsets.UTF_8).orEmpty()
                    val remoteName = attrs["name"]?.toString(Charsets.UTF_8).orEmpty()
                        .ifBlank { serviceInfo.serviceName.removePrefix("ClubViz-") }
                    if (
                        hostAddr != null &&
                        isLocalLanAddress(hostAddr) &&
                        port in 1..65535 &&
                        remoteId != selfId
                    ) {
                        val hostStr = hostAddr.hostAddress
                        if (!hostStr.isNullOrBlank()) {
                            val stableId = remoteId.ifBlank { "$hostStr:$port" }
                            upsertDevice(
                                DiscoveredTvDevice(
                                    id = stableId,
                                    name = sanitizeDeviceName(remoteName),
                                    host = hostStr,
                                    port = port,
                                )
                            )
                        }
                    }
                    resolveNext()
                }
            })
        }.onFailure {
            resolveNext()
        }
    }

    private fun upsertDevice(device: DiscoveredTvDevice) {
        val existing = devicesById[device.id]
        devicesById[device.id] = device.copy(lastSeenMs = System.currentTimeMillis())
        if (existing == null || existing.host != device.host || existing.port != device.port || existing.name != device.name) {
            publishDevices()
        }
    }

    private fun publishDevices() {
        _discoveredTvs.value = devicesById.values.sortedBy { it.name.lowercase() }
    }

    private fun buildBeaconJson(port: Int, role: String): String = JSONObject().apply {
        put("app", "clubviz")
        put("type", "beacon")
        put("role", role)
        put("id", selfId)
        put("name", selfName)
        put("port", port)
    }.toString()

    private fun sendUdpBroadcast(payload: ByteArray) {
        val socket = udpSocket ?: return
        val targets = linkedSetOf<InetAddress>()
        runCatching { targets.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()?.forEach { ni ->
                if (!ni.isUp || ni.isLoopback) return@forEach
                ni.interfaceAddresses.forEach { ia ->
                    val bcast = ia.broadcast
                    if (bcast is Inet4Address) targets.add(bcast)
                }
            }
        }
        targets.forEach { target ->
            runCatching {
                socket.send(DatagramPacket(payload, payload.size, target, LAN_DISCOVERY_UDP_PORT))
            }
        }
    }

    private fun acquireMulticastLock() {
        if (multicastLock?.isHeld == true) return
        runCatching {
            multicastLock = wifiManager?.createMulticastLock("clubviz_lan_discovery")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseResources() {
        udpListenJob?.cancel()
        udpListenJob = null
        runCatching { udpSocket?.close() }
        udpSocket = null
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
    }
}

internal fun isLocalLanAddress(address: InetAddress?): Boolean {
    if (address == null) return false
    return address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress
}

internal fun sanitizeDeviceName(raw: String): String {
    val cleaned = raw.trim().replace(Regex("[^A-Za-z0-9 ._-]"), "").take(36).trim()
    return cleaned.ifBlank { "ClubViz Device" }
}
