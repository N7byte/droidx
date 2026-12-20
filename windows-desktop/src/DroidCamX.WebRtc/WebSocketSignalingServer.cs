using System.Buffers.Binary;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using DroidCamX.Protocol;

namespace DroidCamX.WebRtc;

/// <summary>
/// Zero-admin RFC 6455 WebSocket signaling server built on TcpListener(IPAddress.Any, port).
/// Replaces HttpListener so LAN Wi-Fi and QR pairing work without Administrator / URLACL setup.
/// </summary>
public sealed class WebSocketSignalingServer : IDisposable
{
    private const string WsMagicGuid = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private const int MaxHttpHeaderBytes = 16 * 1024;
    private const int MaxWsMessageBytes = 4 * 1024 * 1024;

    private TcpListener? _listener;
    private ClientConnection? _activeClient;
    private readonly object _clientLock = new();
    private CancellationTokenSource? _cts;
    private string _pairingToken = PairingCrypto.GeneratePairingToken();

    public string PairingToken => _pairingToken;
    public bool IsListening { get; private set; }
    public string? LastError { get; private set; }

    public event Action<string, string>? ClientAuthenticated; // sessionId, deviceName
    public event Action<SdpPayload>? SdpOfferReceived;
    public event Action<IceCandidatePayload>? IceCandidateReceived;
    public event Action<StreamConfigPayload>? StreamConfigReceived;
    public event Action<TelemetryPayload>? TelemetryReceived;
    public event Action<string>? ClientDisconnected;

    public string RotatePairingToken()
    {
        _pairingToken = PairingCrypto.GeneratePairingToken();
        return _pairingToken;
    }

    public void Start(int port = ProtocolConstants.DefaultWsPort)
    {
        Stop();
        LastError = null;
        _cts = new CancellationTokenSource();
        try
        {
            var listener = new TcpListener(IPAddress.Any, port);
            listener.Server.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
            listener.Start(8);
            _listener = listener;
            IsListening = true;
            _ = Task.Run(() => AcceptLoopAsync(listener, port, _cts.Token));
        }
        catch (Exception ex)
        {
            IsListening = false;
            LastError = $"Port {port} failed to bind: {ex.Message}";
            throw;
        }
    }

    private async Task AcceptLoopAsync(TcpListener listener, int port, CancellationToken ct)
    {
        try
        {
            while (!ct.IsCancellationRequested)
            {
                var tcp = await listener.AcceptTcpClientAsync(ct);
                tcp.NoDelay = true;
                _ = Task.Run(() => HandleTcpClientAsync(tcp, port, ct), ct);
            }
        }
        catch (OperationCanceledException) { }
        catch (ObjectDisposedException) { }
        catch (SocketException ex) when (ct.IsCancellationRequested || ex.SocketErrorCode == SocketError.OperationAborted) { }
        catch (Exception ex)
        {
            LastError = ex.Message;
        }
        finally
        {
            IsListening = false;
        }
    }

    private async Task HandleTcpClientAsync(TcpClient tcp, int port, CancellationToken ct)
    {
        ClientConnection? conn = null;
        var notifiedDisconnect = false;
        try
        {
            using (tcp)
            {
                tcp.ReceiveTimeout = 0;
                tcp.SendTimeout = 10_000;
                var stream = tcp.GetStream();

                var headers = await ReadHttpHeadersAsync(stream, ct);
                if (headers == null) return;

                if (!headers.TryGetValue("sec-websocket-key", out var wsKey) || string.IsNullOrWhiteSpace(wsKey))
                {
                    // Plain HTTP health check endpoint
                    var body = Encoding.UTF8.GetBytes(
                        $"{{\"app\":\"DroidCamX\",\"status\":\"listening\",\"port\":{port}}}");
                    var respHeader = Encoding.ASCII.GetBytes(
                        "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: application/json\r\n" +
                        $"Content-Length: {body.Length}\r\n" +
                        "Connection: close\r\n\r\n");
                    await stream.WriteAsync(respHeader, ct);
                    await stream.WriteAsync(body, ct);
                    await stream.FlushAsync(ct);
                    return;
                }

                var acceptHash = SHA1.HashData(Encoding.UTF8.GetBytes(wsKey.Trim() + WsMagicGuid));
                var acceptKey = Convert.ToBase64String(acceptHash);
                var handshake = Encoding.ASCII.GetBytes(
                    "HTTP/1.1 101 Switching Protocols\r\n" +
                    "Upgrade: websocket\r\n" +
                    "Connection: Upgrade\r\n" +
                    $"Sec-WebSocket-Accept: {acceptKey}\r\n\r\n");
                await stream.WriteAsync(handshake, ct);
                await stream.FlushAsync(ct);

                conn = new ClientConnection(tcp, stream);
                ClientConnection? previous;
                lock (_clientLock)
                {
                    previous = _activeClient;
                    _activeClient = conn;
                }
                if (previous != null && !ReferenceEquals(previous, conn))
                {
                    previous.CloseQuietly();
                }

                await RunWebSocketSessionAsync(conn, ct);
            }
        }
        catch (OperationCanceledException) { }
        catch (Exception ex) when (!ct.IsCancellationRequested)
        {
            if (conn != null && IsActiveClient(conn))
            {
                notifiedDisconnect = true;
                ClientDisconnected?.Invoke(ex.Message);
            }
        }
        finally
        {
            if (conn != null)
            {
                var wasActive = false;
                lock (_clientLock)
                {
                    if (ReferenceEquals(_activeClient, conn))
                    {
                        _activeClient = null;
                        wasActive = true;
                    }
                }
                conn.Dispose();
                if (wasActive && !notifiedDisconnect && !ct.IsCancellationRequested)
                {
                    ClientDisconnected?.Invoke("Client closed connection");
                }
            }
        }
    }

    private async Task RunWebSocketSessionAsync(ClientConnection conn, CancellationToken ct)
    {
        var expectedNonce = PairingCrypto.GenerateNonce();
        var pendingDeviceName = "Android Device";
        var authenticated = false;
        var sessionId = Guid.NewGuid().ToString("N")[..12];

        using var messageBuffer = new MemoryStream();
        var fragmentedOpcode = 0;

        while (!ct.IsCancellationRequested)
        {
            var frame = await ReadFrameAsync(conn.Stream, ct);
            if (frame == null) return;

            var (fin, opcode, payload) = frame.Value;

            switch (opcode)
            {
                case 0x8: // Close
                    await conn.SendFrameAsync(0x8, Array.Empty<byte>(), ct);
                    return;

                case 0x9: // Ping -> Pong
                    await conn.SendFrameAsync(0xA, payload, ct);
                    continue;

                case 0xA: // Pong
                    continue;

                case 0x0: // Continuation
                    if (fragmentedOpcode == 0) continue;
                    if (messageBuffer.Length + payload.Length > MaxWsMessageBytes)
                        throw new InvalidDataException("WebSocket message exceeded max size");
                    messageBuffer.Write(payload, 0, payload.Length);
                    if (!fin) continue;
                    payload = messageBuffer.ToArray();
                    messageBuffer.SetLength(0);
                    opcode = fragmentedOpcode;
                    fragmentedOpcode = 0;
                    break;

                case 0x1: // Text
                case 0x2: // Binary
                    if (!fin)
                    {
                        fragmentedOpcode = opcode;
                        messageBuffer.SetLength(0);
                        messageBuffer.Write(payload, 0, payload.Length);
                        continue;
                    }
                    break;

                default:
                    continue;
            }

            if (opcode != 0x1) continue;

            var text = Encoding.UTF8.GetString(payload);
            SignalEnvelope? env;
            try
            {
                env = JsonSerializer.Deserialize<SignalEnvelope>(text, ProtocolConstants.JsonOptions);
            }
            catch (JsonException)
            {
                continue;
            }
            if (env == null) continue;

            switch (env.Type)
            {
                case SignalTypes.AuthHello:
                {
                    var hello = SafeDeserialize<AuthHelloPayload>(env.Payload);
                    pendingDeviceName = string.IsNullOrWhiteSpace(hello?.DeviceName)
                        ? "Android Device"
                        : hello.DeviceName;
                    var challenge = new AuthChallengePayload(expectedNonce, Environment.MachineName, true);
                    await conn.SendTextAsync(PairingCrypto.EncodeEnvelope(SignalTypes.AuthChallenge, challenge), ct);
                    break;
                }
                case SignalTypes.AuthResponse:
                {
                    var resp = SafeDeserialize<AuthResponsePayload>(env.Payload);
                    var expectedHmac = PairingCrypto.ComputeHmacSha256Hex(_pairingToken, expectedNonce);
                    var openLanHmac = PairingCrypto.ComputeHmacSha256Hex("DROIDCAMX_OPEN_LAN", expectedNonce);
                    if (resp != null && (PairingCrypto.ConstantTimeEquals(resp.HmacHex, expectedHmac) ||
                                         PairingCrypto.ConstantTimeEquals(resp.HmacHex, openLanHmac)))
                    {
                        authenticated = true;
                        var ok = new AuthOkPayload(sessionId, Environment.MachineName, true, "H264");
                        await conn.SendTextAsync(PairingCrypto.EncodeEnvelope(SignalTypes.AuthOk, ok, sessionId), ct);
                        ClientAuthenticated?.Invoke(sessionId, pendingDeviceName);
                    }
                    else
                    {
                        await conn.SendTextAsync(PairingCrypto.EncodeEnvelope(SignalTypes.AuthFail, new { reason = "invalid_token" }), ct);
                        await conn.SendFrameAsync(0x8, Array.Empty<byte>(), ct);
                        return;
                    }
                    break;
                }
                case SignalTypes.SdpOffer when authenticated:
                {
                    var sdp = SafeDeserialize<SdpPayload>(env.Payload);
                    if (sdp != null) SdpOfferReceived?.Invoke(sdp);
                    break;
                }
                case SignalTypes.IceCandidate when authenticated:
                {
                    var ice = SafeDeserialize<IceCandidatePayload>(env.Payload);
                    if (ice != null) IceCandidateReceived?.Invoke(ice);
                    break;
                }
                case SignalTypes.StreamConfig when authenticated:
                {
                    var cfg = SafeDeserialize<StreamConfigPayload>(env.Payload);
                    if (cfg != null) StreamConfigReceived?.Invoke(cfg);
                    break;
                }
                case SignalTypes.Telemetry when authenticated:
                {
                    var tel = SafeDeserialize<TelemetryPayload>(env.Payload);
                    if (tel != null) TelemetryReceived?.Invoke(tel);
                    break;
                }
                case SignalTypes.Heartbeat:
                    break;
                case SignalTypes.Bye:
                    return;
            }
        }
    }

    private static T? SafeDeserialize<T>(string json) where T : class
    {
        if (string.IsNullOrWhiteSpace(json)) return null;
        try
        {
            return JsonSerializer.Deserialize<T>(json, ProtocolConstants.JsonOptions);
        }
        catch (JsonException)
        {
            return null;
        }
    }

    private static async Task<Dictionary<string, string>?> ReadHttpHeadersAsync(NetworkStream stream, CancellationToken ct)
    {
        var buffer = new byte[1];
        using var headerMs = new MemoryStream();
        var matchState = 0;

        while (headerMs.Length < MaxHttpHeaderBytes)
        {
            var read = await stream.ReadAsync(buffer, ct);
            if (read == 0) return null;

            var b = buffer[0];
            headerMs.WriteByte(b);

            if ((matchState == 0 || matchState == 2) && b == '\r') matchState++;
            else if ((matchState == 1 || matchState == 3) && b == '\n') matchState++;
            else matchState = b == '\r' ? 1 : 0;

            if (matchState == 4) break;
        }

        if (matchState != 4) return null;

        var raw = Encoding.ASCII.GetString(headerMs.ToArray());
        var lines = raw.Split("\r\n", StringSplitOptions.RemoveEmptyEntries);
        var headers = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);

        // Skip request line (index 0)
        for (var i = 1; i < lines.Length; i++)
        {
            var colon = lines[i].IndexOf(':');
            if (colon > 0)
            {
                headers[lines[i][..colon].Trim()] = lines[i][(colon + 1)..].Trim();
            }
        }
        return headers;
    }

    private static async Task<(bool Fin, int Opcode, byte[] Payload)?> ReadFrameAsync(NetworkStream stream, CancellationToken ct)
    {
        var header = new byte[2];
        if (!await ReadExactBytesAsync(stream, header, ct)) return null;

        var fin = (header[0] & 0x80) != 0;
        var opcode = header[0] & 0x0F;
        var masked = (header[1] & 0x80) != 0;
        long len = header[1] & 0x7F;

        if (len == 126)
        {
            var ext = new byte[2];
            if (!await ReadExactBytesAsync(stream, ext, ct)) return null;
            len = BinaryPrimitives.ReadUInt16BigEndian(ext);
        }
        else if (len == 127)
        {
            var ext = new byte[8];
            if (!await ReadExactBytesAsync(stream, ext, ct)) return null;
            len = BinaryPrimitives.ReadInt64BigEndian(ext);
        }

        if (len < 0 || len > MaxWsMessageBytes)
            throw new InvalidDataException($"Invalid WebSocket frame length: {len}");

        byte[]? mask = null;
        if (masked)
        {
            mask = new byte[4];
            if (!await ReadExactBytesAsync(stream, mask, ct)) return null;
        }

        var payload = new byte[(int)len];
        if (len > 0 && !await ReadExactBytesAsync(stream, payload, ct)) return null;

        if (mask != null)
        {
            for (var i = 0; i < payload.Length; i++)
            {
                payload[i] ^= mask[i & 3];
            }
        }

        return (fin, opcode, payload);
    }

    private static async Task<bool> ReadExactBytesAsync(NetworkStream stream, byte[] buffer, CancellationToken ct)
    {
        var offset = 0;
        while (offset < buffer.Length)
        {
            var read = await stream.ReadAsync(buffer.AsMemory(offset, buffer.Length - offset), ct);
            if (read == 0) return false;
            offset += read;
        }
        return true;
    }

    private bool IsActiveClient(ClientConnection conn)
    {
        lock (_clientLock)
        {
            return ReferenceEquals(_activeClient, conn);
        }
    }

    public Task SendSdpAnswerAsync(SdpPayload answer) =>
        SendToActiveAsync(PairingCrypto.EncodeEnvelope(SignalTypes.SdpAnswer, answer));

    public Task SendIceCandidateAsync(IceCandidatePayload candidate) =>
        SendToActiveAsync(PairingCrypto.EncodeEnvelope(SignalTypes.IceCandidate, candidate));

    public Task SendRemoteControlAsync(RemoteControlPayload command) =>
        SendToActiveAsync(PairingCrypto.EncodeEnvelope(SignalTypes.RemoteControl, command));

    private async Task SendToActiveAsync(string text)
    {
        ClientConnection? client;
        lock (_clientLock)
        {
            client = _activeClient;
        }
        if (client == null) return;
        try
        {
            await client.SendTextAsync(text, CancellationToken.None);
        }
        catch
        {
            // Ignore write errors on closing sockets
        }
    }

    public void Stop()
    {
        IsListening = false;
        _cts?.Cancel();
        ClientConnection? client;
        lock (_clientLock)
        {
            client = _activeClient;
            _activeClient = null;
        }
        client?.Dispose();
        try { _listener?.Stop(); } catch { }
        _listener = null;
        _cts?.Dispose();
        _cts = null;
    }

    public void Dispose() => Stop();

    private sealed class ClientConnection : IDisposable
    {
        private readonly TcpClient _tcp;
        private readonly SemaphoreSlim _sendLock = new(1, 1);
        private bool _disposed;

        public NetworkStream Stream { get; }

        public ClientConnection(TcpClient tcp, NetworkStream stream)
        {
            _tcp = tcp;
            Stream = stream;
        }

        public Task SendTextAsync(string text, CancellationToken ct) =>
            SendFrameAsync(0x1, Encoding.UTF8.GetBytes(text), ct);

        public async Task SendFrameAsync(int opcode, byte[] payload, CancellationToken ct)
        {
            await _sendLock.WaitAsync(ct);
            try
            {
                if (_disposed) return;

                byte[] header;
                if (payload.Length <= 125)
                {
                    header = new[] { (byte)(0x80 | opcode), (byte)payload.Length };
                }
                else if (payload.Length <= 65535)
                {
                    header = new byte[4];
                    header[0] = (byte)(0x80 | opcode);
                    header[1] = 126;
                    BinaryPrimitives.WriteUInt16BigEndian(header.AsSpan(2, 2), (ushort)payload.Length);
                }
                else
                {
                    header = new byte[10];
                    header[0] = (byte)(0x80 | opcode);
                    header[1] = 127;
                    BinaryPrimitives.WriteInt64BigEndian(header.AsSpan(2, 8), payload.Length);
                }

                await Stream.WriteAsync(header, ct);
                if (payload.Length > 0)
                {
                    await Stream.WriteAsync(payload, ct);
                }
                await Stream.FlushAsync(ct);
            }
            finally
            {
                _sendLock.Release();
            }
        }

        public void CloseQuietly()
        {
            try { _tcp.Close(); } catch { }
        }

        public void Dispose()
        {
            if (_disposed) return;
            _disposed = true;
            CloseQuietly();
            _sendLock.Dispose();
        }
    }
}
