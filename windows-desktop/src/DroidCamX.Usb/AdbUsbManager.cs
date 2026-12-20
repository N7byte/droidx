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
    private string? _adbPath;
    private ClientWebSocket? _ws;
    private CancellationTokenSource? _cts;
    private readonly SemaphoreSlim _sendLock = new(1, 1);

    public string? ResolvedAdbPath => _adbPath;
    public string? LastError { get; private set; }

    public event Action<byte[]>? JpegFrameReceived;
    public event Action<TelemetryPayload>? TelemetryReceived;
    public event Action<bool, string>? ConnectionChanged;

    public AdbUsbManager(string? bundledAdbPath = null)
    {
        _adbPath = ResolveAdbExecutable(bundledAdbPath);
    }

    private static string? ResolveAdbExecutable(string? explicitPath)
    {
        var candidates = new List<string>();
        if (!string.IsNullOrWhiteSpace(explicitPath))
            candidates.Add(explicitPath);

        var baseDir = AppContext.BaseDirectory;
        candidates.Add(Path.Combine(baseDir, "adb", "adb.exe"));
        candidates.Add(Path.Combine(baseDir, "platform-tools", "adb.exe"));
        candidates.Add(Path.Combine(baseDir, "adb.exe"));

        var localAppData = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
        if (!string.IsNullOrWhiteSpace(localAppData))
            candidates.Add(Path.Combine(localAppData, "Android", "Sdk", "platform-tools", "adb.exe"));

        var userProfile = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
        if (!string.IsNullOrWhiteSpace(userProfile))
            candidates.Add(Path.Combine(userProfile, "platform-tools", "adb.exe"));

        foreach (var envVar in new[] { "ANDROID_HOME", "ANDROID_SDK_ROOT" })
        {
            var sdk = Environment.GetEnvironmentVariable(envVar);
            if (!string.IsNullOrWhiteSpace(sdk))
                candidates.Add(Path.Combine(sdk, "platform-tools", "adb.exe"));
        }

        candidates.Add(@"C:\platform-tools\adb.exe");
        candidates.Add(@"C:\adb\adb.exe");

        foreach (var path in candidates)
        {
            if (File.Exists(path)) return path;
        }

        // Check PATH explicitly so we know before spawning whether adb exists
        var pathEnv = Environment.GetEnvironmentVariable("PATH") ?? "";
        foreach (var dir in pathEnv.Split(Path.PathSeparator, StringSplitOptions.RemoveEmptyEntries))
        {
            try
            {
                var exe = Path.Combine(dir.Trim(), "adb.exe");
                if (File.Exists(exe)) return exe;
            }
            catch { /* skip malformed PATH entries */ }
        }

        return null;
    }

    public async Task<List<AdbDeviceInfo>> ListDevicesAsync(CancellationToken ct = default)
    {
        LastError = null;
        _adbPath ??= ResolveAdbExecutable(null);
        if (string.IsNullOrEmpty(_adbPath))
        {
            LastError = "ADB (adb.exe) not found. Install Android Platform-Tools or place adb.exe inside an 'adb' folder next to DroidCamX.exe.";
            return new List<AdbDeviceInfo>();
        }

        var (exitCode, output) = await RunAdbAsync("devices -l", ct);
        if (exitCode != 0 && output.Contains("error:", StringComparison.OrdinalIgnoreCase))
        {
            LastError = output.Trim();
            return new List<AdbDeviceInfo>();
        }

        var list = new List<AdbDeviceInfo>();
        foreach (var rawLine in output.Split('\n', StringSplitOptions.RemoveEmptyEntries))
        {
            var line = rawLine.Trim();
            if (string.IsNullOrWhiteSpace(line) ||
                line.StartsWith("List of devices", StringComparison.OrdinalIgnoreCase) ||
                line.StartsWith("* daemon", StringComparison.OrdinalIgnoreCase) ||
                line.StartsWith("error:", StringComparison.OrdinalIgnoreCase) ||
                line.StartsWith("adb:", StringComparison.OrdinalIgnoreCase))
            {
                continue;
            }

            var parts = line.Split(new[] { ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries);
            if (parts.Length >= 2)
            {
                var serial = parts[0];
                var state = parts[1].ToLowerInvariant();
                if (state is not ("device" or "unauthorized" or "offline" or "recovery"))
                    continue;

                var modelPart = parts.FirstOrDefault(p => p.StartsWith("model:", StringComparison.OrdinalIgnoreCase));
                var model = modelPart?.Substring(6).Replace('_', ' ') ?? "Android Phone";
                list.Add(new AdbDeviceInfo(serial, state, model));
            }
        }
        return list;
    }

    public async Task<bool> ConnectUsbTunnelAsync(string? serial = null, CancellationToken ct = default)
    {
        Disconnect();
        LastError = null;
        _adbPath ??= ResolveAdbExecutable(null);
        if (string.IsNullOrEmpty(_adbPath))
        {
            var msg = "ADB (adb.exe) not found. Install Android Platform-Tools or place adb.exe in the 'adb' folder next to DroidCamX.exe.";
            LastError = msg;
            ConnectionChanged?.Invoke(false, msg);
            return false;
        }

        var serialArg = string.IsNullOrWhiteSpace(serial) ? "" : $"-s {serial} ";

        // Forward Windows localhost:47472 -> Android 127.0.0.1:47472
        var (fwdExit, fwd) = await RunAdbAsync($"{serialArg}forward tcp:{ProtocolConstants.UsbAdbPort} tcp:{ProtocolConstants.UsbAdbPort}", ct);
        if (fwdExit != 0 || fwd.Contains("error:", StringComparison.OrdinalIgnoreCase))
        {
            var msg = string.IsNullOrWhiteSpace(fwd) ? "ADB port forward failed." : fwd.Trim();
            LastError = msg;
            ConnectionChanged?.Invoke(false, msg);
            return false;
        }

        // Also attempt reverse port for WebRTC-over-ADB (optional — never fail USB forward if reverse fails)
        await RunAdbAsync($"{serialArg}reverse tcp:{ProtocolConstants.DefaultWsPort} tcp:{ProtocolConstants.DefaultWsPort}", ct);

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
            var msg = $"ADB ready; open DroidCamX on phone and select USB mode ({ex.Message})";
            LastError = msg;
            ConnectionChanged?.Invoke(false, msg);
            return false;
        }
    }

    public async Task SendRemoteControlAsync(RemoteControlPayload command)
    {
        if (_ws == null || _ws.State != WebSocketState.Open) return;
        await _sendLock.WaitAsync();
        try
        {
            if (_ws == null || _ws.State != WebSocketState.Open) return;
            var json = PairingCrypto.EncodeEnvelope(SignalTypes.RemoteControl, command);
            var bytes = Encoding.UTF8.GetBytes(json);
            await _ws.SendAsync(bytes, WebSocketMessageType.Text, true, CancellationToken.None);
        }
        catch { /* socket closing */ }
        finally
        {
            _sendLock.Release();
        }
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
                    try
                    {
                        var text = Encoding.UTF8.GetString(data);
                        var env = JsonSerializer.Deserialize<SignalEnvelope>(text, ProtocolConstants.JsonOptions);
                        if (env?.Type == SignalTypes.Telemetry)
                        {
                            var tel = JsonSerializer.Deserialize<TelemetryPayload>(env.Payload, ProtocolConstants.JsonOptions);
                            if (tel != null) TelemetryReceived?.Invoke(tel);
                        }
                    }
                    catch (JsonException) { }
                }
            }
        }
        catch (Exception ex) when (!ct.IsCancellationRequested)
        {
            ConnectionChanged?.Invoke(false, $"USB interrupted: {ex.Message}");
        }
    }

    private async Task<(int ExitCode, string Output)> RunAdbAsync(string arguments, CancellationToken ct)
    {
        if (string.IsNullOrEmpty(_adbPath))
            return (-1, "error: adb.exe not found");

        try
        {
            var psi = new ProcessStartInfo(_adbPath, arguments)
            {
                CreateNoWindow = true,
                RedirectStandardOutput = true,
                RedirectStandardError = true,
                UseShellExecute = false,
                WorkingDirectory = Path.GetDirectoryName(_adbPath) ?? AppContext.BaseDirectory
            };
            using var proc = Process.Start(psi);
            if (proc == null) return (-1, "error: adb failed to launch");
            var stdout = await proc.StandardOutput.ReadToEndAsync(ct);
            var stderr = await proc.StandardError.ReadToEndAsync(ct);
            await proc.WaitForExitAsync(ct);
            var combined = string.IsNullOrWhiteSpace(stderr) ? stdout : $"{stdout}\n{stderr}";
            return (proc.ExitCode, combined);
        }
        catch (Exception ex)
        {
            return (-1, $"error: {ex.Message}");
        }
    }

    public void Disconnect()
    {
        _cts?.Cancel();
        try { _ws?.Dispose(); } catch { }
        _ws = null;
        _cts?.Dispose();
        _cts = null;
    }

    public void Dispose()
    {
        Disconnect();
        _sendLock.Dispose();
    }
}
