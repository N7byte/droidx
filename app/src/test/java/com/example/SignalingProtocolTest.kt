package com.example

import com.example.data.ResolutionPreset
import com.example.protocol.AuthHelloPayload
import com.example.protocol.DiscoveryBeacon
import com.example.protocol.PairingCrypto
import com.example.protocol.ProtocolConstants
import com.example.protocol.SignalEnvelope
import com.example.protocol.SignalTypes
import com.example.protocol.StreamConfigPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalingProtocolTest {

    @Test
    fun `hmac sha256 challenge response verifies cleanly`() {
        val token = "shared-256bit-pairing-key"
        val nonce = PairingCrypto.generateNonce()
        val sig1 = PairingCrypto.computeHmacSha256Hex(token, nonce)
        val sig2 = PairingCrypto.computeHmacSha256Hex(token, nonce)
        val badSig = PairingCrypto.computeHmacSha256Hex("wrong-token", nonce)

        assertTrue(PairingCrypto.constantTimeEquals(sig1, sig2))
        assertFalse(PairingCrypto.constantTimeEquals(sig1, badSig))
    }

    @Test
    fun `envelope serialization round trips auth hello payload`() {
        val encoded = PairingCrypto.encodeEnvelope(
            type = SignalTypes.AUTH_HELLO,
            payloadObj = AuthHelloPayload(deviceId = "pixel9", deviceName = "Pixel 9 Pro"),
            sessionId = "sess-1",
            signingToken = "tok"
        )
        val env = ProtocolConstants.json.decodeFromString<SignalEnvelope>(encoded)
        assertEquals(SignalTypes.AUTH_HELLO, env.type)
        assertEquals("sess-1", env.sessionId)
        assertTrue(env.signature.isNotBlank())
        val inner = ProtocolConstants.json.decodeFromString<AuthHelloPayload>(env.payload)
        assertEquals("Pixel 9 Pro", inner.deviceName)
    }

    @Test
    fun `stream config and discovery beacon json round trip cleanly`() {
        val cfg = StreamConfigPayload(
            width = ResolutionPreset.FHD_1080P.width,
            height = ResolutionPreset.FHD_1080P.height,
            fps = 60,
            codec = "H264",
            maxBitrateKbps = 6500,
            audioEnabled = true,
            mirror = true,
            rotationDegrees = 90,
            transport = "WEBRTC"
        )
        val rawCfg = ProtocolConstants.json.encodeToString(StreamConfigPayload.serializer(), cfg)
        val decodedCfg = ProtocolConstants.json.decodeFromString<StreamConfigPayload>(rawCfg)
        assertEquals(1920, decodedCfg.width)
        assertEquals(1080, decodedCfg.height)
        assertEquals(60, decodedCfg.fps)
        assertTrue(decodedCfg.mirror)

        val beacon = DiscoveryBeacon(
            pcName = "WORKSTATION-WIN11",
            hostIp = "192.168.1.42",
            wsPort = ProtocolConstants.DEFAULT_WS_PORT,
            virtualCamActive = true
        )
        val rawBeacon = ProtocolConstants.json.encodeToString(DiscoveryBeacon.serializer(), beacon)
        val decodedBeacon = ProtocolConstants.json.decodeFromString<DiscoveryBeacon>(rawBeacon)
        assertEquals("WORKSTATION-WIN11", decodedBeacon.pcName)
        assertTrue(decodedBeacon.virtualCamActive)
    }
}
