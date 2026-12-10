package com.example.connection

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Log
import com.example.protocol.DiscoveryBeacon
import com.example.protocol.ProtocolConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface

/**
 * Discovers Windows DroidCamX receivers on the local Wi-Fi network using both
 * Android NsdManager (mDNS `_droidcamx._tcp.`) and UDP broadcast beacons on port 47470.
 */
class WifiDiscoveryManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "DroidCamX_Discovery"
    }

    private val _discoveredPcs = MutableStateFlow<List<DiscoveredPc>>(emptyList())
    val discoveredPcs: StateFlow<List<DiscoveredPc>> = _discoveredPcs.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _localIpAddress = MutableStateFlow(resolveLocalIpv4())
    val localIpAddress: StateFlow<String> = _localIpAddress.asStateFlow()

    private val nsdManager: NsdManager? by lazy {
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    }

    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var udpJob: Job? = null
    private var udpSocket: DatagramSocket? = null

    fun refreshLocalIp() {
        _localIpAddress.value = resolveLocalIpv4()
    }

    fun startDiscovery() {
        refreshLocalIp()
        if (_isScanning.value && udpJob?.isActive == true) return
        _isScanning.value = true

        acquireMulticastLock()
        if (discoveryListener == null) {
            startMdnsDiscovery()
        }
        startUdpDiscoveryListener()
    }

    fun stopDiscovery() {
        _isScanning.value = false
        stopMdnsDiscovery()
        udpJob?.cancel()
        udpJob = null
        runCatching { udpSocket?.close() }
        udpSocket = null
        releaseMulticastLock()
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (multicastLock == null) {
                multicastLock = wifi?.createMulticastLock("DroidCamX_Discovery")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
    }

    private fun startMdnsDiscovery() {
        val manager = nsdManager ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                Log.d(TAG, "mDNS discovery started for $regType")
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType.contains("droidcamx", ignoreCase = true)) {
                    resolveNsdService(manager, serviceInfo)
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                _discoveredPcs.update { list ->
                    list.filterNot { it.name == serviceInfo.serviceName && it.source == "mDNS" }
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "mDNS start failed: $errorCode")
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        discoveryListener = listener
        runCatching {
            manager.discoverServices(
                ProtocolConstants.MDNS_SERVICE_TYPE,
                NsdManager.PROTOCOL_DNS_SD,
                listener
            )
        }.onFailure {
            Log.w(TAG, "discoverServices failed", it)
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNsdService(manager: NsdManager, info: NsdServiceInfo) {
        runCatching {
            manager.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.w(TAG, "mDNS resolve failed: $errorCode")
                }

                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    val host = resolved.host?.hostAddress ?: return
                    val port = resolved.port.takeIf { it > 0 } ?: ProtocolConstants.DEFAULT_WS_PORT
                    upsertDiscoveredPc(
                        DiscoveredPc(
                            id = "$host:$port",
                            name = resolved.serviceName,
                            hostIp = host,
                            port = port,
                            source = "mDNS"
                        )
                    )
                }
            })
        }
    }

    private fun stopMdnsDiscovery() {
        val listener = discoveryListener ?: return
        discoveryListener = null
        runCatching { nsdManager?.stopServiceDiscovery(listener) }
    }

    private fun startUdpDiscoveryListener() {
        udpJob?.cancel()
        udpJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 1500
                    bind(InetSocketAddress(ProtocolConstants.UDP_DISCOVERY_PORT))
                }
                udpSocket = socket

                // Also send an active probe packet so Windows responds immediately
                sendDiscoveryProbe(socket)

                val buffer = ByteArray(2048)
                var probeTick = 0
                while (isActive) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                        val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val beacon = runCatching {
                            ProtocolConstants.json.decodeFromString<DiscoveryBeacon>(text)
                        }.getOrNull()
                        if (beacon != null && beacon.magic == "DROIDCAMX_PC") {
                            val ip = beacon.hostIp.ifBlank { packet.address.hostAddress.orEmpty() }
                            if (ip.isNotBlank()) {
                                upsertDiscoveredPc(
                                    DiscoveredPc(
                                        id = "$ip:${beacon.wsPort}",
                                        name = beacon.pcName,
                                        hostIp = ip,
                                        port = beacon.wsPort,
                                        source = "UDP",
                                        fingerprint = beacon.fingerprint,
                                        virtualCamActive = beacon.virtualCamActive
                                    )
                                )
                            }
                        }
                    } catch (_: java.net.SocketTimeoutException) {
                        probeTick++
                        if (probeTick % 3 == 0) {
                            sendDiscoveryProbe(socket)
                        }
                        pruneStaleEntries()
                    }
                }
            }.onFailure {
                Log.w(TAG, "UDP discovery listener ended: ${it.message}")
            }
            delay(300)
        }
    }

    private fun sendDiscoveryProbe(socket: DatagramSocket) {
        runCatching {
            val probeBytes = """{"magic":"DROIDCAMX_PROBE","v":1}""".toByteArray(Charsets.UTF_8)
            val broadcastAddr = InetAddress.getByName("255.255.255.255")
            socket.send(
                DatagramPacket(
                    probeBytes,
                    probeBytes.size,
                    broadcastAddr,
                    ProtocolConstants.UDP_DISCOVERY_PORT
                )
            )
        }
    }

    private fun pruneStaleEntries() {
        val cutoff = System.currentTimeMillis() - 15_000L
        _discoveredPcs.update { list ->
            list.filter { it.source != "UDP" || it.lastSeenMs >= cutoff }
        }
    }

    private fun upsertDiscoveredPc(pc: DiscoveredPc) {
        _discoveredPcs.update { current ->
            val filtered = current.filterNot { it.hostIp == pc.hostIp && it.port == pc.port }
            (listOf(pc) + filtered).sortedByDescending { it.lastSeenMs }
        }
    }

    private fun resolveLocalIpv4(): String {
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork
            val props: LinkProperties? = cm?.getLinkProperties(network)
            val addr = props?.linkAddresses?.firstOrNull {
                it.address is Inet4Address && !it.address.isLoopbackAddress
            }?.address?.hostAddress
            if (!addr.isNullOrBlank()) return addr

            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val inet = addrs.nextElement()
                    if (inet is Inet4Address && !inet.isLoopbackAddress) {
                        return inet.hostAddress ?: continue
                    }
                }
            }
        }
        return "Unavailable"
    }
}
