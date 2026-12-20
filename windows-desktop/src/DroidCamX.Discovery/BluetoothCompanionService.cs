using System.IO;
using System.Text;
using System.Text.Json;
using DroidCamX.Protocol;
using InTheHand.Net.Sockets;

namespace DroidCamX.Discovery;

public sealed class BluetoothCompanionService : IDisposable
{
    private BluetoothListener? _listener;
    private BluetoothClient? _activeClient;
    private StreamWriter? _writer;
    private CancellationTokenSource? _cts;

    public event Action<string>? PeerConnected;
    public event Action<RemoteControlPayload>? RemoteControlReceived;

    public void StartServer(string wifiIp, int wsPort, string pairingToken)
    {
        Stop();
        _cts = new CancellationTokenSource();
        _ = Task.Run(async () =>
        {
            try
            {
                _listener = new BluetoothListener(ProtocolConstants.BluetoothSppUuid);
                _listener.Start();

                while (!_cts.Token.IsCancellationRequested)
                {
                    var client = await Task.Run(() => _listener.AcceptBluetoothClient(), _cts.Token);
                    _activeClient = client;
                    PeerConnected?.Invoke(client.RemoteMachineName ?? "Android Device");

                    var stream = client.GetStream();
                    _writer = new StreamWriter(stream, Encoding.UTF8) { AutoFlush = true };

                    var handshake = new BluetoothHandshakePayload(
                        PcName: Environment.MachineName,
                        WifiIp: wifiIp,
                        WsPort: wsPort,
                        PairingToken: pairingToken,
                        SupportsUsb: true
                    );
                    await _writer.WriteLineAsync(PairingCrypto.EncodeEnvelope("bt_handshake", handshake));

                    using var reader = new StreamReader(stream, Encoding.UTF8);
                    while (!_cts.Token.IsCancellationRequested)
                    {
                        var line = await reader.ReadLineAsync(_cts.Token);
                        if (line == null) break;
                        var env = JsonSerializer.Deserialize<SignalEnvelope>(line, ProtocolConstants.JsonOptions);
                        if (env?.Type == SignalTypes.RemoteControl)
                        {
                            var cmd = JsonSerializer.Deserialize<RemoteControlPayload>(env.Payload, ProtocolConstants.JsonOptions);
                            if (cmd != null) RemoteControlReceived?.Invoke(cmd);
                        }
                    }
                }
            }
            catch { /* Bluetooth adapter unavailable or cancelled */ }
        });
    }

    public async Task SendRemoteControlAsync(RemoteControlPayload command)
    {
        var writer = _writer;
        if (writer == null) return;
        try
        {
            var json = PairingCrypto.EncodeEnvelope(SignalTypes.RemoteControl, command);
            await writer.WriteLineAsync(json);
        }
        catch { /* Bluetooth peer disconnected */ }
    }

    public void Stop()
    {
        _cts?.Cancel();
        _writer?.Dispose();
        _writer = null;
        _activeClient?.Dispose();
        _activeClient = null;
        _listener?.Stop();
        _listener = null;
    }

    public void Dispose() => Stop();
}
