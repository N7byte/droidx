using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Net.Http;
using System.Net.WebSockets;
using System.Text;
using System.Text.Json;
using DroidCamX.Protocol;

namespace DroidCamX.Usb;

public sealed record AdbDeviceInfo(string Serial, string State, string Model);

public sealed class AdbUsbManager : IDisposable
{
    private const string PlatformToolsUrl = "https://dl.google.com/android/repository/platform-tools-latest-windows.zip";
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromMinutes(3) };

    private string? _adbPath;
    private ClientWebSocket? _ws;
    private CancellationTokenSource? _cts;
    private readonly SemaphoreSlim _sendLock = new(1, 1);
    private readonly SemaphoreSlim _installLock = new(1, 1);

    public string? ResolvedAdbPath => _adbPath;
    public string? LastError { get; private set; }

    public event Action<byte[]>? JpegFrameReceived;
    public event Action<TelemetryPayload>? TelemetryReceived;
    public event Action<bool, string>? ConnectionChanged;

    public AdbUsbManager(string? bundledAdbPath = null)
    {
        _adbPath = ResolveAdbExecutable(bundledAdbPath);
    }

    private static string GetManagedPlatformToolsDir()
    {
        var localAppData = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
        return Path.Combine(localAppData, "LensLink", "platform-tools");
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

        // Auto-downloaded managed copy (works even when only LensLink.exe is copied alone)
        candidates.Add(Path.Combine(GetManagedPlatformToolsDir(), "adb.exe"));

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

    /// <summary>
    /// Ensures adb.exe is available locally. If missing (e.g. standalone single-file LensLink.exe),
    /// downloads Google's official Android Platform-Tools once into %LocalAppData%\LensLink\platform-tools.
    /// </summary>
    public async Task<bool> EnsureAdbAvailableAsync(Action<string>? onProgress = null, CancellationToken ct = default)
    {
        _adbPath ??= ResolveAdbExecutable(null);
        if (!string.IsNullOrEmpty(_adbPath) && File.Exists(_adbPath))
            return true;

        await _installLock.WaitAsync(ct);
        try
        {
            _adbPath ??= ResolveAdbExecutable(null);
            if (!string.IsNullOrEmpty(_adbPath) && File.Exists(_adbPath))
                return true;

            LastError = null;
            onProgress?.Invoke("Setting up USB driver (downloading official Android ADB once)…");

            var targetDir = GetManagedPlatformToolsDir();
            Directory.CreateDirectory(targetDir);
            var tempZip = Path.Combine(Path.GetTempPath(), $"lenslink-platform-tools-{Guid.NewGuid():N}.zip");
            var tempExtract = Path.Combine(Path.GetTempPath(), $"lenslink-adb-{Guid.NewGuid():N}");

            try
            {
                using (var response = await Http.GetAsync(PlatformToolsUrl, HttpCompletionOption.ResponseHeadersRead, ct))
                {
                    response.EnsureSuccessStatusCode();
                    await using var src = await response.Content.ReadAsStreamAsync(ct);
                    await using var dst = File.Create(tempZip);
                    await src.CopyToAsync(dst, ct);
                }

                onProgress?.Invoke("Extracting Android ADB tools…");
                ZipFile.ExtractToDirectory(tempZip, tempExtract, overwriteFiles: true);

                var sourceRoot = Path.Combine(tempExtract, "platform-tools");
                if (!Directory.Exists(sourceRoot))
                    sourceRoot = tempExtract;

                foreach (var fileName in new[] { "adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll" })
                {
                    var srcFile = Path.Combine(sourceRoot, fileName);
                    if (File.Exists(srcFile))
                    {
                        File.Copy(srcFile, Path.Combine(targetDir, fileName), overwrite: true);
                    }
                }

                var installedAdb = Path.Combine(targetDir, "adb.exe");
                if (!File.Exists(installedAdb))
                {
                    LastError = "Downloaded platform-tools archive did not contain adb.exe.";
                    return false;
                }

                _adbPath = installedAdb;
                return true;
            }
            catch (Exception ex)
            {
                LastError = $"Could not auto-setup ADB ({ex.Message}). Check internet or place adb.exe in an 'adb' folder next to LensLink.exe.";
                return false;
            }
            finally
            {
                try { if (File.Exists(tempZip)) File.Delete(tempZip); } catch { }
                try { if (Directory.Exists(tempExtract)) Directory.Delete(tempExtract, recursive: true); } catch { }
            }
        }
        finally
        {
            _installLock.Release();
        }
    }

    public async Task<List<AdbDeviceInfo>> ListDevicesAsync(CancellationToken ct = default)
    {
        LastError = null;
        _adbPath ??= ResolveAdbExecutable(null);
        if (string.IsNullOrEmpty(_adbPath))
        {
            LastError = "ADB (adb.exe) not found. Connect to the internet to auto-setup USB tools, or place adb.exe in an 'adb' folder next to LensLink.exe.";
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
            var msg = "ADB (adb.exe) not found. Place adb.exe in the 'adb' folder next to LensLink.exe.";
            LastError = msg;
            ConnectionChanged?.Invoke(false, msg);
            return false;
        }

        var serialArg = string.IsNullOrWhiteSpace(serial) ? "" : $"-s {serial} ";

        var (fwdExit, fwd) = await RunAdbAsync($"{serialArg}forward tcp:{ProtocolConstants.UsbAdbPort} tcp:{ProtocolConstants.UsbAdbPort}", ct);
        if (fwdExit != 0 || fwd.Contains("error:", StringComparison.OrdinalIgnoreCase))
        {
            var msg = string.IsNullOrWhiteSpace(fwd) ? "ADB port forward failed." : fwd.Trim();
            LastError = msg;
            ConnectionChanged?.Invoke(false, msg);
            return false;
        }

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
            var msg = $"ADB ready; open LensLink on your phone and select USB mode ({ex.Message})";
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
        _installLock.Dispose();
    }
}
