package com.example.connection

import android.os.Build
import android.util.Log
import com.example.protocol.AuthChallengePayload
import com.example.protocol.AuthHelloPayload
import com.example.protocol.AuthOkPayload
import com.example.protocol.AuthResponsePayload
import com.example.protocol.IceCandidatePayload
import com.example.protocol.PairingCrypto
import com.example.protocol.ProtocolConstants
import com.example.protocol.RemoteControlPayload
import com.example.protocol.SdpPayload
import com.example.protocol.SignalEnvelope
import com.example.protocol.SignalTypes
import com.example.protocol.StreamConfigPayload
import com.example.protocol.TelemetryPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

interface SignalingListener {
    fun onAuthenticated(sessionId: String, serverName: String, preferredCodec: String)
    fun onSdpAnswer(sdp: SdpPayload)
    fun onRemoteIceCandidate(candidate: IceCandidatePayload)
    fun onRemoteControl(command: RemoteControlPayload)
    fun onDisconnected(reason: String, willRetry: Boolean)
}

/**
 * Authenticated WebSocket signaling client for connecting to the Windows Desktop receiver
 * over Wi-Fi LAN or ADB reverse (`127.0.0.1:47471`), with HMAC-SHA256 handshake and
 * automatic exponential-backoff reconnection.
 */
class SignalingClient(
    private val scope: CoroutineScope,
    private val listener: SignalingListener
) {
    companion object {
        private const val TAG = "DroidCamX_Signal"
    }

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(10, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null

    private var targetHost: String = ""
    private var targetPort: Int = ProtocolConstants.DEFAULT_WS_PORT
    private var pairingToken: String = ""
    private var transportMode: String = "WIFI"
    private var autoReconnect: Boolean = true
    private var manualDisconnect: Boolean = false
    private var reconnectAttempt: Int = 0
    private var sessionId: String = ""
    private var deviceId: String = "${Build.MANUFACTURER}_${Build.MODEL}".replace(" ", "_")

    fun connect(
        host: String,
        port: Int,
        pairingToken: String,
        transportMode: String,
        autoReconnect: Boolean
    ) {
        this.targetHost = host
        this.targetPort = port
        this.pairingToken = pairingToken
        this.transportMode = transportMode
        this.autoReconnect = autoReconnect
        this.manualDisconnect = false
        this.reconnectAttempt = 0
        openSocket()
    }

    private fun openSocket() {
        reconnectJob?.cancel()
        val previous = webSocket
        webSocket = null
        runCatching { previous?.close(1000, "Reconnect") }

        val formattedHost = if (targetHost.contains(':') && !targetHost.startsWith("[")) {
            "[$targetHost]"
        } else {
            targetHost
        }
        val url = "ws://$formattedHost:$targetPort/ws"
        val request = runCatching { Request.Builder().url(url).build() }.getOrElse { err ->
            listener.onDisconnected(err.message ?: "Invalid server address", false)
            return
        }

        webSocket = okHttp.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                if (ws !== webSocket) return
                Log.d(TAG, "WebSocket opened to $url")
                reconnectAttempt = 0
                val hello = AuthHelloPayload(
                    deviceId = deviceId,
                    deviceName = "${Build.MANUFACTURER} ${Build.MODEL}",
                    transportMode = transportMode
                )
                ws.send(PairingCrypto.encodeEnvelope(SignalTypes.AUTH_HELLO, hello))
            }

            override fun onMessage(ws: WebSocket, text: String) {
                if (ws !== webSocket) return
                handleEnvelope(ws, text)
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                ws.close(code, reason)
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (ws !== webSocket) return
                handleDisconnect("Closed ($code): $reason")
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                if (ws !== webSocket) return
                handleDisconnect(t.message ?: "Connection failure")
            }
        })
    }

    private fun handleEnvelope(ws: WebSocket, text: String) {
        val env = runCatching {
            ProtocolConstants.json.decodeFromString<SignalEnvelope>(text)
        }.getOrNull() ?: return

        when (env.type) {
            SignalTypes.AUTH_CHALLENGE -> {
                val challenge = runCatching {
                    ProtocolConstants.json.decodeFromString<AuthChallengePayload>(env.payload)
                }.getOrNull() ?: return
                val effectiveToken = pairingToken.ifBlank { "DROIDCAMX_OPEN_LAN" }
                val hmac = PairingCrypto.computeHmacSha256Hex(effectiveToken, challenge.nonce)
                val resp = AuthResponsePayload(
                    deviceId = deviceId,
                    nonce = challenge.nonce,
                    hmacHex = hmac
                )
                ws.send(PairingCrypto.encodeEnvelope(SignalTypes.AUTH_RESPONSE, resp))
            }

            SignalTypes.AUTH_OK -> {
                val ok = runCatching {
                    ProtocolConstants.json.decodeFromString<AuthOkPayload>(env.payload)
                }.getOrNull() ?: return
                sessionId = ok.sessionId
                startHeartbeat()
                listener.onAuthenticated(ok.sessionId, ok.serverName, ok.preferredCodec)
            }

            SignalTypes.AUTH_FAIL -> {
                manualDisconnect = true
                val failingWs = webSocket
                webSocket = null
                runCatching { failingWs?.close(1000, "Auth failed") }
                heartbeatJob?.cancel()
                reconnectJob?.cancel()
                listener.onDisconnected("Authentication failed — scan the latest QR code from DroidCamX Desktop", false)
            }

            SignalTypes.SDP_ANSWER -> {
                val sdp = runCatching {
                    ProtocolConstants.json.decodeFromString<SdpPayload>(env.payload)
                }.getOrNull() ?: return
                listener.onSdpAnswer(sdp)
            }

            SignalTypes.ICE_CANDIDATE -> {
                val ice = runCatching {
                    ProtocolConstants.json.decodeFromString<IceCandidatePayload>(env.payload)
                }.getOrNull() ?: return
                listener.onRemoteIceCandidate(ice)
            }

            SignalTypes.REMOTE_CONTROL -> {
                val cmd = runCatching {
                    ProtocolConstants.json.decodeFromString<RemoteControlPayload>(env.payload)
                }.getOrNull() ?: return
                listener.onRemoteControl(cmd)
            }
        }
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(5000L)
                webSocket?.send(
                    PairingCrypto.encodeEnvelope(
                        type = SignalTypes.HEARTBEAT,
                        payloadObj = mapOf("ts" to System.currentTimeMillis().toString()),
                        sessionId = sessionId
                    )
                )
            }
        }
    }

    private fun handleDisconnect(reason: String) {
        heartbeatJob?.cancel()
        if (manualDisconnect) {
            listener.onDisconnected(reason, false)
            return
        }
        val willRetry = autoReconnect && reconnectAttempt < 8
        listener.onDisconnected(reason, willRetry)
        if (willRetry) {
            val backoffMs = (1000L * (1 shl reconnectAttempt.coerceAtMost(4))).coerceAtMost(15_000L)
            reconnectAttempt++
            reconnectJob?.cancel()
            reconnectJob = scope.launch(Dispatchers.IO) {
                delay(backoffMs)
                if (!manualDisconnect && isActive) {
                    openSocket()
                }
            }
        }
    }

    fun sendSdpOffer(sdp: SdpPayload) {
        webSocket?.send(
            PairingCrypto.encodeEnvelope(
                type = SignalTypes.SDP_OFFER,
                payloadObj = sdp,
                sessionId = sessionId,
                signingToken = pairingToken
            )
        )
    }

    fun sendIceCandidate(candidate: IceCandidatePayload) {
        webSocket?.send(
            PairingCrypto.encodeEnvelope(
                type = SignalTypes.ICE_CANDIDATE,
                payloadObj = candidate,
                sessionId = sessionId,
                signingToken = pairingToken
            )
        )
    }

    fun sendStreamConfig(config: StreamConfigPayload) {
        webSocket?.send(
            PairingCrypto.encodeEnvelope(
                type = SignalTypes.STREAM_CONFIG,
                payloadObj = config,
                sessionId = sessionId,
                signingToken = pairingToken
            )
        )
    }

    fun sendTelemetry(telemetry: TelemetryPayload) {
        webSocket?.send(
            PairingCrypto.encodeEnvelope(
                type = SignalTypes.TELEMETRY,
                payloadObj = telemetry,
                sessionId = sessionId
            )
        )
    }

    fun disconnect() {
        manualDisconnect = true
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        val ws = webSocket
        webSocket = null
        runCatching {
            ws?.send(
                PairingCrypto.encodeEnvelope(
                    type = SignalTypes.BYE,
                    payloadObj = mapOf("reason" to "user_stopped"),
                    sessionId = sessionId
                )
            )
            ws?.close(1000, "Stopped")
        }
    }
}
