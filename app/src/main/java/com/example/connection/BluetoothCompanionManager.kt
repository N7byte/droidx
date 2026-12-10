package com.example.connection

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.protocol.BluetoothHandshakePayload
import com.example.protocol.PairingCrypto
import com.example.protocol.ProtocolConstants
import com.example.protocol.RemoteControlPayload
import com.example.protocol.SignalEnvelope
import com.example.protocol.SignalTypes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID

/**
 * Handles Bluetooth Classic discovery, pairing inspection, RFCOMM SPP handshake,
 * and remote camera control commands. Intentionally does NOT stream video over Bluetooth
 * due to bandwidth constraints; instead retrieves the PC's Wi-Fi IP or prompts USB upgrade.
 */
class BluetoothCompanionManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "DroidCamX_BT"
    }

    private val btManager: BluetoothManager? by lazy {
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    }

    private val _peers = MutableStateFlow<List<BluetoothPeerDevice>>(emptyList())
    val peers: StateFlow<List<BluetoothPeerDevice>> = _peers.asStateFlow()

    private val _connectedPeer = MutableStateFlow<BluetoothPeerDevice?>(null)
    val connectedPeer: StateFlow<BluetoothPeerDevice?> = _connectedPeer.asStateFlow()

    private val _statusMessage = MutableStateFlow("Bluetooth ready for discovery & remote control")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private var activeSocket: BluetoothSocket? = null
    private var activeWriter: BufferedWriter? = null
    private var readerJob: Job? = null
    private var receiverRegistered = false

    private var onHandshakeReceived: ((BluetoothHandshakePayload) -> Unit)? = null
    private var onRemoteCommandReceived: ((RemoteControlPayload) -> Unit)? = null

    fun setCallbacks(
        onHandshake: (BluetoothHandshakePayload) -> Unit,
        onRemoteCommand: (RemoteControlPayload) -> Unit
    ) {
        onHandshakeReceived = onHandshake
        onRemoteCommandReceived = onRemoteCommand
    }

    fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun isBluetoothEnabled(): Boolean = btManager?.adapter?.isEnabled == true

    private val discoveryReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != BluetoothDevice.ACTION_FOUND) return
            val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
            device ?: return
            if (!hasBluetoothPermissions()) return
            val name = device.name ?: return
            upsertPeer(
                BluetoothPeerDevice(
                    name = name,
                    address = device.address,
                    isBonded = device.bondState == BluetoothDevice.BOND_BONDED
                )
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshBondedAndScan() {
        if (!hasBluetoothPermissions()) {
            _statusMessage.value = "Bluetooth permission required"
            return
        }
        val adapter: BluetoothAdapter = btManager?.adapter ?: run {
            _statusMessage.value = "Bluetooth adapter unavailable"
            return
        }
        if (!adapter.isEnabled) {
            _statusMessage.value = "Enable Bluetooth in system settings"
            return
        }

        val bonded = adapter.bondedDevices.orEmpty().map { dev ->
            BluetoothPeerDevice(
                name = dev.name ?: dev.address,
                address = dev.address,
                isBonded = true,
                isConnected = _connectedPeer.value?.address == dev.address
            )
        }
        _peers.value = bonded

        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                context,
                discoveryReceiver,
                IntentFilter(BluetoothDevice.ACTION_FOUND),
                ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true
        }
        runCatching {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            adapter.startDiscovery()
            _statusMessage.value = "Scanning nearby Bluetooth PCs…"
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(address: String) {
        if (!hasBluetoothPermissions()) {
            _statusMessage.value = "Bluetooth permission required"
            return
        }
        val adapter = btManager?.adapter ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
                val device = adapter.getRemoteDevice(address)
                if (device.bondState != BluetoothDevice.BOND_BONDED) {
                    device.createBond()
                    _statusMessage.value = "Pairing with ${device.name ?: address}…"
                }

                val uuidCustom = UUID.fromString(ProtocolConstants.BLUETOOTH_SPP_UUID)
                val uuidSpp = UUID.fromString(ProtocolConstants.STANDARD_SPP_UUID)

                val socket = runCatching {
                    device.createRfcommSocketToServiceRecord(uuidCustom).apply { connect() }
                }.getOrElse {
                    device.createRfcommSocketToServiceRecord(uuidSpp).apply { connect() }
                }

                activeSocket = socket
                activeWriter = BufferedWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8))
                val peerName = device.name ?: address
                val connected = BluetoothPeerDevice(
                    name = peerName,
                    address = address,
                    isBonded = true,
                    isConnected = true
                )
                _connectedPeer.value = connected
                upsertPeer(connected)
                _statusMessage.value = "BT control link active — use Wi-Fi or USB for HD video"

                listenLoop(socket, peerName, address)
            }.onFailure { err ->
                Log.w(TAG, "BT connect failed: ${err.message}")
                _statusMessage.value = "Ensure DroidCamX Desktop is open & Bluetooth paired (${err.message})"
            }
        }
    }

    private fun listenLoop(socket: BluetoothSocket, peerName: String, address: String) {
        readerJob?.cancel()
        readerJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
                while (isActive) {
                    val line = reader.readLine() ?: break
                    val env = runCatching {
                        ProtocolConstants.json.decodeFromString<SignalEnvelope>(line)
                    }.getOrNull() ?: continue

                    when (env.type) {
                        "bt_handshake" -> {
                            val hs = runCatching {
                                ProtocolConstants.json.decodeFromString<BluetoothHandshakePayload>(env.payload)
                            }.getOrNull()
                            if (hs != null) {
                                _connectedPeer.value = BluetoothPeerDevice(
                                    name = peerName,
                                    address = address,
                                    isBonded = true,
                                    isConnected = true,
                                    discoveredWifiIp = hs.wifiIp,
                                    discoveredWsPort = hs.wsPort
                                )
                                onHandshakeReceived?.invoke(hs)
                            }
                        }

                        SignalTypes.REMOTE_CONTROL -> {
                            val cmd = runCatching {
                                ProtocolConstants.json.decodeFromString<RemoteControlPayload>(env.payload)
                            }.getOrNull()
                            if (cmd != null) onRemoteCommandReceived?.invoke(cmd)
                        }
                    }
                }
            }
            disconnect()
        }
    }

    fun sendRemoteCommand(command: RemoteControlPayload) {
        val writer = activeWriter ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                val msg = PairingCrypto.encodeEnvelope(SignalTypes.REMOTE_CONTROL, command)
                writer.write(msg)
                writer.newLine()
                writer.flush()
            }
        }
    }

    private fun upsertPeer(peer: BluetoothPeerDevice) {
        _peers.update { list ->
            val others = list.filterNot { it.address == peer.address }
            listOf(peer) + others
        }
    }

    fun disconnect() {
        readerJob?.cancel()
        readerJob = null
        runCatching { activeWriter?.close() }
        activeWriter = null
        runCatching { activeSocket?.close() }
        activeSocket = null
        val prev = _connectedPeer.value
        _connectedPeer.value = null
        if (prev != null) {
            upsertPeer(prev.copy(isConnected = false))
        }
    }

    fun release() {
        disconnect()
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(discoveryReceiver) }
            receiverRegistered = false
        }
    }
}
