using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace DroidCamX.Protocol;

public static class ProtocolConstants
{
    public const int ProtocolVersion = 1;
    public const string MdnsServiceType = "_droidcamx._tcp";
    public const int UdpDiscoveryPort = 47470;
    public const int DefaultWsPort = 47471;
    public const int UsbAdbPort = 47472;
    public static readonly Guid BluetoothSppUuid = Guid.Parse("8e7f1a20-4c9b-4d3e-9a11-7b2c3d4e5f01");

    public const byte BinaryFrameJpeg = 0x01;
    public const byte BinaryFrameH264 = 0x02;
    public const byte BinaryFramePcmAudio = 0x03;

    public static readonly JsonSerializerOptions JsonOptions = new()
    {
        PropertyNamingPolicy = JsonNamingPolicy.CamelCase,
        PropertyNameCaseInsensitive = true
    };
}

public static class SignalTypes
{
    public const string AuthHello = "auth_hello";
    public const string AuthChallenge = "auth_challenge";
    public const string AuthResponse = "auth_response";
    public const string AuthOk = "auth_ok";
    public const string AuthFail = "auth_fail";
    public const string SdpOffer = "sdp_offer";
    public const string SdpAnswer = "sdp_answer";
    public const string IceCandidate = "ice_candidate";
    public const string StreamConfig = "stream_config";
    public const string RemoteControl = "remote_control";
    public const string Telemetry = "telemetry";
    public const string Heartbeat = "heartbeat";
    public const string Bye = "bye";
}

public sealed record SignalEnvelope(
    [property: JsonPropertyName("type")] string Type,
    [property: JsonPropertyName("sessionId")] string SessionId = "",
    [property: JsonPropertyName("timestampMs")] long TimestampMs = 0,
    [property: JsonPropertyName("payload")] string Payload = "",
    [property: JsonPropertyName("signature")] string Signature = ""
);

public sealed record AuthHelloPayload(
    string DeviceId,
    string DeviceName,
    string AppVersion = "1.0.0",
    int ProtocolVersion = ProtocolConstants.ProtocolVersion,
    string TransportMode = "WIFI"
);

public sealed record AuthChallengePayload(string Nonce, string ServerName, bool RequireHmac = true);
public sealed record AuthResponsePayload(string DeviceId, string Nonce, string HmacHex);
public sealed record AuthOkPayload(string SessionId, string ServerName, bool VirtualCamReady = true, string PreferredCodec = "H264");
public sealed record SdpPayload(string SdpType, string Sdp);
public sealed record IceCandidatePayload(string SdpMid, int SdpMLineIndex, string Candidate);

public sealed record StreamConfigPayload(
    int Width,
    int Height,
    int Fps,
    string Codec = "H264",
    int MaxBitrateKbps = 6000,
    bool AudioEnabled = true,
    bool Mirror = false,
    int RotationDegrees = 0,
    string Transport = "WEBRTC"
);

public sealed record RemoteControlPayload(
    string Command,
    string StringArg = "",
    float FloatArg = 0f,
    int IntArg = 0
);

public sealed record TelemetryPayload(
    int BatteryPercent,
    float BatteryTempCelsius,
    bool IsCharging,
    int ActualFps,
    int BitrateKbps,
    int RttMs,
    float PacketLossPct,
    string EncoderName
);

public sealed record DiscoveryBeacon(
    string Magic,
    string PcName,
    string HostIp,
    int WsPort,
    string PairingTokenHint = "",
    int ProtocolVersion = ProtocolConstants.ProtocolVersion,
    bool VirtualCamActive = false,
    string Fingerprint = ""
);

public sealed record BluetoothHandshakePayload(
    string PcName,
    string WifiIp,
    int WsPort,
    string PairingToken,
    bool SupportsUsb = true
);

public static class PairingCrypto
{
    public static string GeneratePairingToken()
    {
        Span<byte> bytes = stackalloc byte[16];
        RandomNumberGenerator.Fill(bytes);
        return Convert.ToHexString(bytes).ToLowerInvariant();
    }

    public static string GenerateNonce()
    {
        Span<byte> bytes = stackalloc byte[16];
        RandomNumberGenerator.Fill(bytes);
        return Convert.ToHexString(bytes).ToLowerInvariant();
    }

    public static string ComputeHmacSha256Hex(string token, string message)
    {
        using var hmac = new HMACSHA256(Encoding.UTF8.GetBytes(token));
        var hash = hmac.ComputeHash(Encoding.UTF8.GetBytes(message));
        return Convert.ToHexString(hash).ToLowerInvariant();
    }

    public static bool ConstantTimeEquals(string a, string b)
    {
        var ba = Encoding.UTF8.GetBytes(a);
        var bb = Encoding.UTF8.GetBytes(b);
        return CryptographicOperations.FixedTimeEquals(ba, bb);
    }

    public static string BuildQrUri(string hostIp, int port, string token, string pcName, string fingerprint = "")
    {
        return $"droidcamx://pair?host={Uri.EscapeDataString(hostIp)}" +
               $"&port={port}" +
               $"&token={Uri.EscapeDataString(token)}" +
               $"&name={Uri.EscapeDataString(pcName)}" +
               $"&fp={Uri.EscapeDataString(fingerprint)}" +
               $"&v={ProtocolConstants.ProtocolVersion}";
    }

    public static string EncodeEnvelope<T>(string type, T payloadObj, string sessionId = "")
    {
        var payloadJson = JsonSerializer.Serialize(payloadObj, ProtocolConstants.JsonOptions);
        var env = new SignalEnvelope(
            Type: type,
            SessionId: sessionId,
            TimestampMs: DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
            Payload: payloadJson
        );
        return JsonSerializer.Serialize(env, ProtocolConstants.JsonOptions);
    }
}
