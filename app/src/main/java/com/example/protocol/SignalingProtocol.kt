package com.example.protocol

import android.net.Uri
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Shared communication protocol v1 between DroidCamX Android sender and Windows desktop receiver.
 * Identical message types and HMAC-SHA256 challenge-response authentication are implemented in
 * the Windows C#/.NET project (`DroidCamX.Protocol`).
 */
object ProtocolConstants {
    const val PROTOCOL_VERSION = 1
    const val MDNS_SERVICE_TYPE = "_droidcamx._tcp."
    const val UDP_DISCOVERY_PORT = 47470
    const val DEFAULT_WS_PORT = 47471
    const val USB_ADB_PORT = 47472
    const val BLUETOOTH_SPP_UUID = "8e7f1a20-4c9b-4d3e-9a11-7b2c3d4e5f01"
    const val STANDARD_SPP_UUID = "00001101-0000-1000-8000-00805F9B34FB"
    const val QR_SCHEME = "lenslink"
    const val LEGACY_QR_SCHEME = "droidcamx"
    const val QR_HOST = "pair"

    // Binary frame headers over USB/WebSocket direct fallback transport
    const val BINARY_FRAME_JPEG: Byte = 0x01
    const val BINARY_FRAME_H264: Byte = 0x02
    const val BINARY_FRAME_PCM_AUDIO: Byte = 0x03

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
}

@Serializable
data class SignalEnvelope(
    val type: String,
    val sessionId: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
    val payload: String = "",
    val signature: String = ""
)

object SignalTypes {
    const val AUTH_HELLO = "auth_hello"
    const val AUTH_CHALLENGE = "auth_challenge"
    const val AUTH_RESPONSE = "auth_response"
    const val AUTH_OK = "auth_ok"
    const val AUTH_FAIL = "auth_fail"

    const val SDP_OFFER = "sdp_offer"
    const val SDP_ANSWER = "sdp_answer"
    const val ICE_CANDIDATE = "ice_candidate"

    const val STREAM_CONFIG = "stream_config"
    const val REMOTE_CONTROL = "remote_control"
    const val TELEMETRY = "telemetry"
    const val HEARTBEAT = "heartbeat"
    const val BYE = "bye"
}

@Serializable
data class AuthHelloPayload(
    val deviceId: String,
    val deviceName: String,
    val appVersion: String = "1.0.0",
    val protocolVersion: Int = ProtocolConstants.PROTOCOL_VERSION,
    val transportMode: String = "WIFI"
)

@Serializable
data class AuthChallengePayload(
    val nonce: String,
    val serverName: String,
    val requireHmac: Boolean = true
)

@Serializable
data class AuthResponsePayload(
    val deviceId: String,
    val nonce: String,
    val hmacHex: String
)

@Serializable
data class AuthOkPayload(
    val sessionId: String,
    val serverName: String,
    val virtualCamReady: Boolean = true,
    val preferredCodec: String = "H264"
)

@Serializable
data class SdpPayload(
    val sdpType: String,
    val sdp: String
)

@Serializable
data class IceCandidatePayload(
    val sdpMid: String,
    val sdpMLineIndex: Int,
    val candidate: String
)

@Serializable
data class StreamConfigPayload(
    val width: Int,
    val height: Int,
    val fps: Int,
    val codec: String = "H264",
    val maxBitrateKbps: Int = 6000,
    val audioEnabled: Boolean = true,
    val mirror: Boolean = false,
    val rotationDegrees: Int = 0,
    val transport: String = "WEBRTC" // WEBRTC or USB_BINARY
)

@Serializable
data class RemoteControlPayload(
    val command: String, // SHUTTER, SWITCH_CAMERA, TOGGLE_TORCH, TOGGLE_MIC, SET_ZOOM, SET_QUALITY, START_STREAM, STOP_STREAM
    val stringArg: String = "",
    val floatArg: Float = 0f,
    val intArg: Int = 0
)

@Serializable
data class TelemetryPayload(
    val batteryPercent: Int,
    val batteryTempCelsius: Float,
    val isCharging: Boolean,
    val actualFps: Int,
    val bitrateKbps: Int,
    val rttMs: Int,
    val packetLossPct: Float,
    val encoderName: String
)

@Serializable
data class DiscoveryBeacon(
    val magic: String = "DROIDCAMX_PC",
    val pcName: String,
    val hostIp: String,
    val wsPort: Int = ProtocolConstants.DEFAULT_WS_PORT,
    val pairingTokenHint: String = "",
    val protocolVersion: Int = ProtocolConstants.PROTOCOL_VERSION,
    val virtualCamActive: Boolean = false,
    val fingerprint: String = ""
)

@Serializable
data class BluetoothHandshakePayload(
    val pcName: String,
    val wifiIp: String,
    val wsPort: Int,
    val pairingToken: String,
    val supportsUsb: Boolean = true
)

data class QrPairingPayload(
    val host: String,
    val port: Int,
    val token: String,
    val pcName: String,
    val fingerprint: String
) {
    fun toUriString(): String {
        return Uri.Builder()
            .scheme(ProtocolConstants.QR_SCHEME)
            .authority(ProtocolConstants.QR_HOST)
            .appendQueryParameter("host", host)
            .appendQueryParameter("port", port.toString())
            .appendQueryParameter("token", token)
            .appendQueryParameter("name", pcName)
            .appendQueryParameter("fp", fingerprint)
            .appendQueryParameter("v", ProtocolConstants.PROTOCOL_VERSION.toString())
            .build()
            .toString()
    }

    companion object {
        fun parse(raw: String): QrPairingPayload? {
            return runCatching {
                val uri = Uri.parse(raw.trim())
                val isSupportedScheme = uri.scheme.equals(ProtocolConstants.QR_SCHEME, ignoreCase = true) ||
                    uri.scheme.equals(ProtocolConstants.LEGACY_QR_SCHEME, ignoreCase = true)
                if (!isSupportedScheme ||
                    !uri.host.equals(ProtocolConstants.QR_HOST, ignoreCase = true)
                ) {
                    return null
                }
                val host = uri.getQueryParameter("host")?.trim()?.takeIf { it.isNotBlank() } ?: return null
                val port = uri.getQueryParameter("port")?.trim()?.toIntOrNull()
                    ?.takeIf { it in 1..65535 } ?: ProtocolConstants.DEFAULT_WS_PORT
                val token = uri.getQueryParameter("token")?.trim()?.takeIf { it.isNotBlank() } ?: return null
                val name = uri.getQueryParameter("name")?.trim()?.takeIf { it.isNotBlank() } ?: "Windows PC"
                val fp = uri.getQueryParameter("fp")?.trim().orEmpty()
                QrPairingPayload(
                    host = host,
                    port = port,
                    token = token,
                    pcName = name,
                    fingerprint = fp
                )
            }.getOrNull()
        }
    }
}

object PairingCrypto {
    private val secureRandom = SecureRandom()

    fun generateNonce(bytes: Int = 16): String {
        val buf = ByteArray(bytes)
        secureRandom.nextBytes(buf)
        return buf.joinToString("") { "%02x".format(it) }
    }

    fun computeHmacSha256Hex(token: String, message: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        val secretKey = SecretKeySpec(token.toByteArray(Charsets.UTF_8), "HmacSHA256")
        mac.init(secretKey)
        val digest = mac.doFinal(message.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(
            a.toByteArray(Charsets.UTF_8),
            b.toByteArray(Charsets.UTF_8)
        )
    }

    inline fun <reified T> encodeEnvelope(
        type: String,
        payloadObj: T,
        sessionId: String = "",
        signingToken: String? = null
    ): String {
        val payloadJson = ProtocolConstants.json.encodeToString(payloadObj)
        val sig = if (!signingToken.isNullOrBlank()) {
            computeHmacSha256Hex(signingToken, "$type|$sessionId|$payloadJson")
        } else {
            ""
        }
        return ProtocolConstants.json.encodeToString(
            SignalEnvelope(
                type = type,
                sessionId = sessionId,
                payload = payloadJson,
                signature = sig
            )
        )
    }
}
