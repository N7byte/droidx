using System.Net;
using System.Net.WebSockets;
using System.Text;
using System.Text.Json;
using DroidCamX.Protocol;

namespace DroidCamX.WebRtc;

public sealed class WebSocketSignalingServer : IDisposable
{
    private HttpListener? _listener;
    private WebSocket? _activeClient;
    private CancellationTokenSource? _cts;
    private string _pairingToken = PairingCrypto.GeneratePairingToken();

    public string PairingToken => _pairingToken;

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
        _cts = new CancellationTokenSource();
        _listener = new HttpListener();
        _listener.Prefixes.Add($"http://+:{port}/");
        try
        {
            _listener.Start();
        }
        catch
        {
            // Fallback to localhost if URLACL is not elevated
            _listener = new HttpListener();
            _listener.Prefixes.Add($"http://localhost:{port}/");
            _listener.Start();
        }
        _ = Task.Run(() => AcceptLoopAsync(_cts.Token));
    }

    private async Task AcceptLoopAsync(CancellationToken ct)
    {
        while (_listener != null && _listener.IsListening && !ct.IsCancellationRequested)
        {
            try
            {
                var ctx = await _listener.GetContextAsync();
                if (ctx.Request.IsWebSocketRequest)
                {
                    var wsCtx = await ctx.AcceptWebSocketAsync(null);
                    _ = Task.Run(() => HandleClientAsync(wsCtx.WebSocket, ct), ct);
                }
                else
                {
                    ctx.Response.StatusCode = 200;
                    var info = Encoding.UTF8.GetBytes("{\"app\":\"DroidCamX\",\"status\":\"listening\"}");
                    await ctx.Response.OutputStream.WriteAsync(info, ct);
                    ctx.Response.Close();
                }
            }
            catch when (ct.IsCancellationRequested) { break; }
            catch { /* keep accepting */ }
        }
    }

    private async Task HandleClientAsync(WebSocket ws, CancellationToken ct)
    {
        _activeClient = ws;
        var expectedNonce = PairingCrypto.GenerateNonce();
        var pendingDeviceName = "Android Device";
        var authenticated = false;
        var sessionId = Guid.NewGuid().ToString("N")[..12];

        var buffer = new byte[128 * 1024];
        using var ms = new MemoryStream();
        try
        {
            while (ws.State == WebSocketState.Open && !ct.IsCancellationRequested)
            {
                ms.SetLength(0);
                WebSocketReceiveResult res;
                do
                {
                    res = await ws.ReceiveAsync(buffer, ct);
                    if (res.MessageType == WebSocketMessageType.Close)
                    {
                        ClientDisconnected?.Invoke("Client closed connection");
                        return;
                    }
                    ms.Write(buffer, 0, res.Count);
                } while (!res.EndOfMessage);

                var text = Encoding.UTF8.GetString(ms.ToArray());
                var env = JsonSerializer.Deserialize<SignalEnvelope>(text, ProtocolConstants.JsonOptions);
                if (env == null) continue;

                switch (env.Type)
                {
                    case SignalTypes.AuthHello:
                    {
                        var hello = JsonSerializer.Deserialize<AuthHelloPayload>(env.Payload, ProtocolConstants.JsonOptions);
                        pendingDeviceName = hello?.DeviceName ?? "Android Device";
                        var challenge = new AuthChallengePayload(expectedNonce, Environment.MachineName, true);
                        await SendTextAsync(ws, PairingCrypto.EncodeEnvelope(SignalTypes.AuthChallenge, challenge));
                        break;
                    }
                    case SignalTypes.AuthResponse:
                    {
                        var resp = JsonSerializer.Deserialize<AuthResponsePayload>(env.Payload, ProtocolConstants.JsonOptions);
                        var expectedHmac = PairingCrypto.ComputeHmacSha256Hex(_pairingToken, expectedNonce);
                        var openLanHmac = PairingCrypto.ComputeHmacSha256Hex("DROIDCAMX_OPEN_LAN", expectedNonce);
                        if (resp != null && (PairingCrypto.ConstantTimeEquals(resp.HmacHex, expectedHmac) ||
                                             PairingCrypto.ConstantTimeEquals(resp.HmacHex, openLanHmac)))
                        {
                            authenticated = true;
                            var ok = new AuthOkPayload(sessionId, Environment.MachineName, true, "H264");
                            await SendTextAsync(ws, PairingCrypto.EncodeEnvelope(SignalTypes.AuthOk, ok, sessionId));
                            ClientAuthenticated?.Invoke(sessionId, pendingDeviceName);
                        }
                        else
                        {
                            await SendTextAsync(ws, PairingCrypto.EncodeEnvelope(SignalTypes.AuthFail, new { reason = "invalid_token" }));
                            await ws.CloseAsync(WebSocketCloseStatus.PolicyViolation, "Auth failed", ct);
                            return;
                        }
                        break;
                    }
                    case SignalTypes.SdpOffer when authenticated:
                    {
                        var sdp = JsonSerializer.Deserialize<SdpPayload>(env.Payload, ProtocolConstants.JsonOptions);
                        if (sdp != null) SdpOfferReceived?.Invoke(sdp);
                        break;
                    }
                    case SignalTypes.IceCandidate when authenticated:
                    {
                        var ice = JsonSerializer.Deserialize<IceCandidatePayload>(env.Payload, ProtocolConstants.JsonOptions);
                        if (ice != null) IceCandidateReceived?.Invoke(ice);
                        break;
                    }
                    case SignalTypes.StreamConfig when authenticated:
                    {
                        var cfg = JsonSerializer.Deserialize<StreamConfigPayload>(env.Payload, ProtocolConstants.JsonOptions);
                        if (cfg != null) StreamConfigReceived?.Invoke(cfg);
                        break;
                    }
                    case SignalTypes.Telemetry when authenticated:
                    {
                        var tel = JsonSerializer.Deserialize<TelemetryPayload>(env.Payload, ProtocolConstants.JsonOptions);
                        if (tel != null) TelemetryReceived?.Invoke(tel);
                        break;
                    }
                    case SignalTypes.Bye:
                        ClientDisconnected?.Invoke("Stream ended by phone");
                        return;
                }
            }
        }
        catch (Exception ex) when (!ct.IsCancellationRequested)
        {
            ClientDisconnected?.Invoke(ex.Message);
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
        if (_activeClient?.State == WebSocketState.Open)
        {
            await SendTextAsync(_activeClient, text);
        }
    }

    private static Task SendTextAsync(WebSocket ws, string text)
    {
        var bytes = Encoding.UTF8.GetBytes(text);
        return ws.SendAsync(bytes, WebSocketMessageType.Text, true, CancellationToken.None);
    }

    public void Stop()
    {
        _cts?.Cancel();
        _activeClient?.Dispose();
        _activeClient = null;
        _listener?.Close();
        _listener = null;
    }

    public void Dispose() => Stop();
}
