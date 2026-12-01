using System.Diagnostics;
using System.IO;
using System.Net.WebSockets;
using System.Text;
using System.Text.Json;
using DroidCamX.Protocol;

namespace DroidCamX.Usb;

public sealed record AdbDeviceInfo(string Serial, string State, string Model);

public sealed class AdbUsbManager : IDisposable
{
    private readonly string _adbPath;
    private ClientWebSocket? _ws;
    private CancellationTokenSource? _cts;

    public event Action<byte[]>? JpegFrameReceived;
    public event Action<TelemetryPayload>? TelemetryReceived;
    public event Action<bool, string>? ConnectionChanged;

    public AdbUsbManager(string? bundledAdbPath = null)
    {
        _adbPath = bundledAdbPath ?? Path.Combine(AppContext.BaseDirectory, "adb", "adb.exe");
        if (!File.Exists(_adbPath))
        {
            _adbPath = "adb"; // Fallback to PATH
        }
    }

    public async Task<List<AdbDeviceInfo>> ListDevicesAsync(CancellationToken ct = default)
    {
        var output = await RunAdbAsync("devices -l", ct);
        var list = new List<AdbDeviceInfo>();
        foreach (var rawLine in output.Split('\n', StringSplitOptions.RemoveEmptyEntries))
        {
            var line = rawLine.Trim();
            if (line.StartsWith("List of devices", StringComparison.OrdinalIgnoreCase) || string.IsNullOrWhiteSpace(line))
                continue;
            var parts = line.Split(' ', StringSplitOptions.RemoveEmptyEntries);
            if (parts.Length >= 2)
            {
                var modelPart = parts.FirstOrDefault(p => p.StartsWith("model:", StringComparison.OrdinalIgnoreCase));
                var model = modelPart?.Substring(6).Replace('_', ' ') ?? "Android Phone";
                list.Add(new AdbDeviceInfo(parts[0], parts[1], model));
            }
        }
        return list;
    }

    public async Task<bool> ConnectUsbTunnelAsync(string? serial = null, CancellationToken ct = default)
    {
        Disconnect();
        var serialArg = string.IsNullOrWhiteSpace(serial) ? "" : $"-s {serial} ";

        // Forward Windows localhost:47472 -> Android 127.0.0.1:47472
        var fwd = await RunAdbAsync($"{serialArg}forward tcp:{ProtocolConstants.UsbAdbPort} tcp:{ProtocolConstants.UsbAdbPort}", ct);
        // Also reverse Windows signaling port so WebRTC-over-ADB works if desired
        await RunAdbAsync($"{serialArg}reverse tcp:{ProtocolConstants.DefaultWsPort} tcp:{ProtocolConstants.DefaultWsPort}", ct);

        if (fwd.Contains("error:", StringComparison.OrdinalIgnoreCase))
        {
            ConnectionChanged?.Invoke(false, fwd.Trim());
            return false;
        }

        _cts = new CancellationTokenSource();
        _ws = new ClientWebSocket();
        try
        {
            await _ws.ConnectAsync(new Uri($"ws://127.0.0.1:{ProtocolConstants.UsbAdbPort}/"), _cts.Token);
            ConnectionChanged?.Invoke(true, "USB ADB tunnel connected");
            _ = Task.Run(() => ReceiveLoopAsync(_cts.Token));
            return true;
        }
        catch (Exception ex)
        {
            ConnectionChanged?.Invoke(false, $"ADB forward ready; start USB tunnel on phone ({ex.Message})");
            return false;
        }
    }

    public async Task SendRemoteControlAsync(RemoteControlPayload command)
    {
        if (_ws == null || _ws.State != WebSocketState.Open) return;
        var json = PairingCrypto.EncodeEnvelope(SignalTypes.RemoteControl, command);
        var bytes = Encoding.UTF8.GetBytes(json);
        await _ws.SendAsync(bytes, WebSocketMessageType.Text, true, CancellationToken.None);
    }

    private async Task ReceiveLoopAsync(CancellationToken ct)
    {
        var buf = new byte[512 * 1024];
        using var ms = new MemoryStream();
        try
        {
            while (_ws != null && _ws.State == WebSocketState.Open && !ct.IsCancellationRequested)
            {
                ms.SetLength(0);
                WebSocketReceiveResult result;
                do
                {
                    result = await _ws.ReceiveAsync(buf, ct);
                    if (result.MessageType == WebSocketMessageType.Close)
                    {
                        ConnectionChanged?.Invoke(false, "USB tunnel closed");
                        return;
                    }
                    ms.Write(buf, 0, result.Count);
                } while (!result.EndOfMessage);

                var data = ms.ToArray();
                if (result.MessageType == WebSocketMessageType.Binary && data.Length > 1)
                {
                    if (data[0] == ProtocolConstants.BinaryFrameJpeg)
                    {
                        JpegFrameReceived?.Invoke(data[1..]);
                    }
                }
                else if (result.MessageType == WebSocketMessageType.Text)
                {
                    var text = Encoding.UTF8.GetString(data);
                    var env = JsonSerializer.Deserialize<SignalEnvelope>(text, ProtocolConstants.JsonOptions);
                    if (env?.Type == SignalTypes.Telemetry)
                    {
                        var tel = JsonSerializer.Deserialize<TelemetryPayload>(env.Payload, ProtocolConstants.JsonOptions);
                        if (tel != null) TelemetryReceived?.Invoke(tel);
                    }
                }
            }
        }
        catch (Exception ex) when (!ct.IsCancellationRequested)
        {
            ConnectionChanged?.Invoke(false, $"USB interrupted: {ex.Message}");
        }
    }

    private async Task<string> RunAdbAsync(string arguments, CancellationToken ct)
    {
        try
        {
            var psi = new ProcessStartInfo(_adbPath, arguments)
            {
                CreateNoWindow = true,
                RedirectStandardOutput = true,
                RedirectStandardError = true,
                UseShellExecute = false
            };
            using var proc = Process.Start(psi);
            if (proc == null) return "error: adb failed to launch";
            var stdout = await proc.StandardOutput.ReadToEndAsync(ct);
            var stderr = await proc.StandardError.ReadToEndAsync(ct);
            await proc.WaitForExitAsync(ct);
            return string.IsNullOrWhiteSpace(stderr) ? stdout : $"{stdout}\n{stderr}";
        }
        catch (Exception ex)
        {
            return $"error: {ex.Message}";
        }
    }

    public void Disconnect()
    {
        _cts?.Cancel();
        _ws?.Dispose();
        _ws = null;
    }

    public void Dispose() => Disconnect();
}
