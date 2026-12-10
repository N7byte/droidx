package com.example.connection

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.Settings
import android.util.Base64
import android.util.Log
import com.example.protocol.ProtocolConstants
import com.example.protocol.RemoteControlPayload
import com.example.protocol.SignalEnvelope
import com.example.protocol.SignalTypes
import com.example.protocol.StreamConfigPayload
import com.example.protocol.TelemetryPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Localhost RFC-6455 WebSocket server on `127.0.0.1:47472` for ADB USB tunneling.
 * When Windows executes `adb forward tcp:47472 tcp:47472`, the desktop receiver connects
 * directly to this socket over USB with ultra-low latency and zero Wi-Fi dependency.
 */
class UsbTunnelServer(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "DroidCamX_USB"
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    }

    private val _status = MutableStateFlow(UsbTunnelStatus())
    val status: StateFlow<UsbTunnelStatus> = _status.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var activeClientOut: BufferedOutputStream? = null
    private var activeClientSocket: Socket? = null
    private val writeLock = Any()
    private val isSendingFrame = AtomicBoolean(false)

    private var onRemoteControl: ((RemoteControlPayload) -> Unit)? = null
    private var onClientStateChanged: ((Boolean) -> Unit)? = null

    fun setCallbacks(
        onRemoteControl: (RemoteControlPayload) -> Unit,
        onClientStateChanged: (Boolean) -> Unit
    ) {
        this.onRemoteControl = onRemoteControl
        this.onClientStateChanged = onClientStateChanged
    }

    fun refreshUsbHardwareStatus() {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val usbPlugged = (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0
        val adbEnabled = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)

        _status.update {
            it.copy(
                usbPowerConnected = usbPlugged,
                adbDebuggingEnabled = adbEnabled
            )
        }
    }

    fun startServer() {
        refreshUsbHardwareStatus()
        if (acceptJob?.isActive == true) return
        acceptJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val ss = ServerSocket(
                    ProtocolConstants.USB_ADB_PORT,
                    4,
                    InetAddress.getByName("127.0.0.1")
                ).apply { reuseAddress = true }
                serverSocket = ss
                _status.update { it.copy(serverListening = true) }
                Log.d(TAG, "USB ADB Tunnel listening on 127.0.0.1:${ProtocolConstants.USB_ADB_PORT}")

                while (isActive) {
                    val client = ss.accept()
                    handleClient(client)
                }
            }.onFailure {
                Log.w(TAG, "USB Tunnel server stopped: ${it.message}")
            }
            _status.update { it.copy(serverListening = false, desktopConnected = false) }
        }
    }

    private fun handleClient(socket: Socket) {
        runCatching {
            socket.tcpNoDelay = true
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())

            val headers = readHttpHeaders(input)
            val wsKey = headers["sec-websocket-key"]
            if (wsKey.isNullOrBlank()) {
                // Plain HTTP health check
                val body = """{"app":"DroidCamX","usbReady":true,"port":${ProtocolConstants.USB_ADB_PORT}}"""
                val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\n\r\n$body"
                output.write(resp.toByteArray())
                output.flush()
                socket.close()
                return
            }

            val acceptHash = MessageDigest.getInstance("SHA-1")
                .digest((wsKey.trim() + WS_GUID).toByteArray(Charsets.UTF_8))
            val acceptKey = Base64.encodeToString(acceptHash, Base64.NO_WRAP)
            val handshake = "HTTP/1.1 101 Switching Protocols\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Accept: $acceptKey\r\n\r\n"
            output.write(handshake.toByteArray(Charsets.US_ASCII))
            output.flush()

            activeClientSocket = socket
            activeClientOut = output
            _status.update { it.copy(desktopConnected = true) }
            onClientStateChanged?.invoke(true)

            readWebSocketLoop(input)
        }.onFailure {
            Log.d(TAG, "USB client disconnected: ${it.message}")
        }

        synchronized(writeLock) {
            activeClientOut = null
            runCatching { activeClientSocket?.close() }
            activeClientSocket = null
        }
        _status.update { it.copy(desktopConnected = false) }
        onClientStateChanged?.invoke(false)
    }

    private fun readHttpHeaders(input: BufferedInputStream): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val lineBuf = ByteArrayOutputStream()
        while (true) {
            lineBuf.reset()
            var prev = -1
            while (true) {
                val b = input.read()
                if (b == -1) throw EOFException("EOF during HTTP headers")
                if (prev == '\r'.code && b == '\n'.code) break
                if (b != '\r'.code) lineBuf.write(b)
                prev = b
            }
            val line = lineBuf.toString("UTF-8")
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                map[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
        }
        return map
    }

    private fun readWebSocketLoop(input: BufferedInputStream) {
        while (true) {
            val b0 = input.read()
            if (b0 == -1) break
            val b1 = input.read()
            if (b1 == -1) break
            val opcode = b0 and 0x0F
            val masked = (b1 and 0x80) != 0
            var len = (b1 and 0x7F).toLong()
            if (len == 126L) {
                len = ((input.read() shl 8) or input.read()).toLong()
            } else if (len == 127L) {
                var ext = 0L
                repeat(8) { ext = (ext shl 8) or input.read().toLong() }
                len = ext
            }
            if (len < 0L || len > 16_777_216L) {
                throw EOFException("Invalid WS payload length: $len")
            }
            val mask = if (masked) ByteArray(4) { input.read().toByte() } else null
            val payload = ByteArray(len.toInt())
            var read = 0
            while (read < payload.size) {
                val r = input.read(payload, read, payload.size - read)
                if (r <= 0) throw EOFException("Unexpected EOF in WS frame")
                read += r
            }
            if (mask != null) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
                }
            }
            when (opcode) {
                0x8 -> break // close
                0x9 -> sendFrame(0xA, payload) // pong
                0x1 -> {
                    val text = String(payload, Charsets.UTF_8)
                    val env = runCatching {
                        ProtocolConstants.json.decodeFromString<SignalEnvelope>(text)
                    }.getOrNull()
                    if (env?.type == SignalTypes.REMOTE_CONTROL) {
                        val cmd = runCatching {
                            ProtocolConstants.json.decodeFromString<RemoteControlPayload>(env.payload)
                        }.getOrNull()
                        if (cmd != null) onRemoteControl?.invoke(cmd)
                    }
                }
            }
        }
    }

    fun sendVideoJpegFrame(jpegBytes: ByteArray) {
        if (activeClientOut == null) return
        if (!isSendingFrame.compareAndSet(false, true)) return
        try {
            val framed = ByteArray(jpegBytes.size + 1)
            framed[0] = ProtocolConstants.BINARY_FRAME_JPEG
            System.arraycopy(jpegBytes, 0, framed, 1, jpegBytes.size)
            sendFrame(0x2, framed)
        } finally {
            isSendingFrame.set(false)
        }
    }

    fun sendStreamConfig(config: StreamConfigPayload) {
        val text = com.example.protocol.PairingCrypto.encodeEnvelope(SignalTypes.STREAM_CONFIG, config)
        sendFrame(0x1, text.toByteArray(Charsets.UTF_8))
    }

    fun sendTelemetry(telemetry: TelemetryPayload) {
        val text = com.example.protocol.PairingCrypto.encodeEnvelope(SignalTypes.TELEMETRY, telemetry)
        sendFrame(0x1, text.toByteArray(Charsets.UTF_8))
    }

    private fun sendFrame(opcode: Int, data: ByteArray) {
        synchronized(writeLock) {
            val out = activeClientOut ?: return
            runCatching {
                out.write(0x80 or opcode)
                when {
                    data.size <= 125 -> out.write(data.size)
                    data.size <= 65535 -> {
                        out.write(126)
                        out.write((data.size ushr 8) and 0xFF)
                        out.write(data.size and 0xFF)
                    }
                    else -> {
                        out.write(127)
                        val len = data.size.toLong()
                        for (shift in 56 downTo 0 step 8) {
                            out.write(((len ushr shift) and 0xFF).toInt())
                        }
                    }
                }
                out.write(data)
                out.flush()
            }.onFailure {
                runCatching { activeClientSocket?.close() }
                activeClientOut = null
                _status.update { s -> s.copy(desktopConnected = false) }
            }
        }
    }

    fun stopServer() {
        acceptJob?.cancel()
        acceptJob = null
        synchronized(writeLock) {
            runCatching { activeClientSocket?.close() }
            activeClientSocket = null
            activeClientOut = null
        }
        runCatching { serverSocket?.close() }
        serverSocket = null
        _status.update { it.copy(serverListening = false, desktopConnected = false) }
    }
}
