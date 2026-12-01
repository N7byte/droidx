# DroidCamX Shared Communication Protocol (v1)

Both the Android sender (`com.example.protocol.SignalingProtocol`) and the Windows receiver (`DroidCamX.Protocol.SignalingProtocol`) implement identical discovery, cryptographic pairing, WebRTC signaling, USB ADB tunneling, and Bluetooth companion control messages.

## 1. Ports & Identifiers
| Transport | Protocol / Identifier | Port / UUID | Purpose |
|---|---|---|---|
| Wi-Fi Discovery | mDNS (`_droidcamx._tcp.`) + UDP Broadcast | `47470` | Auto-discover Windows receivers on local subnet |
| Wi-Fi Signaling | WebSocket (`ws://<host>:47471/ws`) | `47471` | HMAC-SHA256 auth, SDP/ICE exchange, telemetry, controls |
| Wi-Fi Media | WebRTC (DTLS-SRTP + H.264/VP8 + Opus) | Ephemeral ICE | Low-latency encrypted audio/video + DataChannel |
| USB (ADB) | RFC-6455 WebSocket over `adb forward` | `47472` | Direct localhost USB tunnel (`127.0.0.1:47472`) |
| Bluetooth | RFCOMM SPP | `8e7f1a20-4c9b-4d3e-9a11-7b2c3d4e5f01` | Discovery, Wi-Fi IP/token handoff, remote shutter/controls |

## 2. QR Code Pairing URI
```
droidcamx://pair?host=192.168.1.42&port=47471&token=<hex-128bit>&name=STUDIO-PC&fp=<sha256>&v=1
```

## 3. Authentication Handshake
1. Phone connects to `ws://<host>:47471/ws` and sends `auth_hello` (`deviceId`, `deviceName`, `transportMode`).
2. Windows replies with `auth_challenge` containing a random 128-bit hex `nonce`.
3. Phone computes `HMAC-SHA256(key = pairingToken, message = nonce)` and sends `auth_response`.
4. Windows verifies with constant-time comparison (`CryptographicOperations.FixedTimeEquals`) and returns `auth_ok` (`sessionId`, `preferredCodec`), or closes with `auth_fail`.

## 4. Signaling & Control Envelopes
All JSON envelopes follow:
```json
{
  "type": "sdp_offer | sdp_answer | ice_candidate | stream_config | remote_control | telemetry | heartbeat | bye",
  "sessionId": "a1b2c3d4e5f6",
  "timestampMs": 1796109347000,
  "payload": "{...}",
  "signature": "<optional-hmac-sha256>"
}
```

## 5. USB Binary Frame Framing
Over `127.0.0.1:47472` binary WebSocket messages:
- Byte `0` = frame type (`0x01` = JPEG frame, `0x02` = Annex-B H.264 NAL, `0x03` = PCM audio)
- Bytes `1..N` = compressed frame payload
