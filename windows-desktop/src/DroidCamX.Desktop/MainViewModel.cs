using System.Collections.ObjectModel;
using System.ComponentModel;
using System.IO;
using System.Runtime.CompilerServices;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using DroidCamX.Discovery;
using DroidCamX.Protocol;
using DroidCamX.Settings;
using DroidCamX.Usb;
using DroidCamX.VirtualCamera;
using DroidCamX.WebRtc;
using QRCoder;

namespace DroidCamX.Desktop;

public sealed class MainViewModel : INotifyPropertyChanged, IDisposable
{
    private readonly LanDiscoveryService _discovery = new();
    private readonly WebSocketSignalingServer _signaling = new();
    private readonly WebRtcReceiverService _webRtc = new();
    private readonly AdbUsbManager _usb = new();
    private readonly BluetoothCompanionService _bluetooth = new();
    private readonly VirtualCameraHost _virtualCamera = new();
    private readonly DesktopSettingsService _settings = new();

    private string _connectedDeviceName = "Waiting for Android device…";
    private string _connectionStatus = "Listening on LAN & USB";
    private string _connectionMode = "Wi-Fi";
    private string _qualityStats = "0 FPS • 0 kbps • 0 ms";
    private string _virtualCamStatus = "Virtual Camera Stopped";
    private bool _isVirtualCamRunning;
    private bool _isStreaming;
    private string _selectedResolution = "1080p (1920x1080)";
    private int _selectedFps = 30;
    private bool _launchOnStartup;
    private bool _autoReconnect = true;
    private bool _autoStartVirtualCamera = true;
    private bool _darkTheme = true;
    private ImageSource? _previewBitmap;
    private ImageSource? _qrCodeBitmap;
    private string _localEndpointInfo = "";
    private string _endpointAddressOnly = "";
    private NetworkEndpointCandidate? _selectedEndpoint;
    private bool _suppressEndpointReload;
    private int _previewFramePending;
    private int _usbDecodePending;

    private static readonly System.Windows.Media.Brush EmeraldBrush = CreateFrozenBrush(0x05, 0x96, 0x69);
    private static readonly System.Windows.Media.Brush AmberBrush = CreateFrozenBrush(0xD9, 0x77, 0x06);
    private static readonly System.Windows.Media.Brush MutedBrush = CreateFrozenBrush(0x94, 0xA3, 0xB8);

    private static System.Windows.Media.Brush CreateFrozenBrush(byte r, byte g, byte b)
    {
        var brush = new System.Windows.Media.SolidColorBrush(System.Windows.Media.Color.FromRgb(r, g, b));
        brush.Freeze();
        return brush;
    }

    public ObservableCollection<NetworkEndpointCandidate> AvailableEndpoints { get; } = new();

    public event PropertyChangedEventHandler? PropertyChanged;

    public string ConnectedDeviceName { get => _connectedDeviceName; set => SetField(ref _connectedDeviceName, value); }
    public string ConnectionStatus
    {
        get => _connectionStatus;
        set
        {
            if (SetField(ref _connectionStatus, value))
            {
                OnPropertyChanged(nameof(StatusDotBrush));
            }
        }
    }
    public string ConnectionMode { get => _connectionMode; set => SetField(ref _connectionMode, value); }
    public string QualityStats { get => _qualityStats; set => SetField(ref _qualityStats, value); }
    public string VirtualCamStatus { get => _virtualCamStatus; set => SetField(ref _virtualCamStatus, value); }
    public bool IsVirtualCamRunning
    {
        get => _isVirtualCamRunning;
        set
        {
            if (SetField(ref _isVirtualCamRunning, value))
            {
                OnPropertyChanged(nameof(VirtualCamButtonText));
                OnPropertyChanged(nameof(VirtualCamDotBrush));
            }
        }
    }
    public string VirtualCamButtonText => IsVirtualCamRunning ? "Stop Virtual Camera" : "Start Virtual Camera";
    public System.Windows.Media.Brush VirtualCamDotBrush => IsVirtualCamRunning ? EmeraldBrush : MutedBrush;
    public bool IsStreaming
    {
        get => _isStreaming;
        set
        {
            if (SetField(ref _isStreaming, value))
            {
                OnPropertyChanged(nameof(StatusDotBrush));
            }
        }
    }
    public System.Windows.Media.Brush StatusDotBrush
    {
        get
        {
            if (IsStreaming) return EmeraldBrush;
            var s = ConnectionStatus ?? "";
            if (s.Contains("Negotiating", StringComparison.OrdinalIgnoreCase) ||
                s.Contains("Connecting", StringComparison.OrdinalIgnoreCase) ||
                s.Contains("Reconnecting", StringComparison.OrdinalIgnoreCase) ||
                s.Contains("answer sent", StringComparison.OrdinalIgnoreCase) ||
                s.Contains("Checking USB", StringComparison.OrdinalIgnoreCase) ||
                s.Contains("Downloading", StringComparison.OrdinalIgnoreCase) ||
                s.Contains("Extracting", StringComparison.OrdinalIgnoreCase) ||
                s.Contains("Setting up USB", StringComparison.OrdinalIgnoreCase))
            {
                return AmberBrush;
            }
            return MutedBrush;
        }
    }
    public string SelectedResolution
    {
        get => _selectedResolution;
        set
        {
            if (SetField(ref _selectedResolution, value))
            {
                _settings.Current.ResolutionLabel = value;
                _settings.Save(_settings.Current);
            }
        }
    }
    public int SelectedFps
    {
        get => _selectedFps;
        set
        {
            if (SetField(ref _selectedFps, value))
            {
                _settings.Current.TargetFps = value;
                _settings.Save(_settings.Current);
                OnPropertyChanged(nameof(SelectedFpsLabel));
            }
        }
    }
    public string SelectedFpsLabel
    {
        get => $"{_selectedFps} FPS";
        set
        {
            var parsed = !string.IsNullOrWhiteSpace(value) && value.StartsWith("60", StringComparison.Ordinal) ? 60 : 30;
            SelectedFps = parsed;
        }
    }
    public bool AutoStartVirtualCamera
    {
        get => _autoStartVirtualCamera;
        set
        {
            if (SetField(ref _autoStartVirtualCamera, value))
            {
                _settings.Current.AutoStartVirtualCamera = value;
                _settings.Save(_settings.Current);
            }
        }
    }
    public bool LaunchOnStartup
    {
        get => _launchOnStartup;
        set
        {
            if (SetField(ref _launchOnStartup, value))
            {
                _settings.Current.LaunchOnStartup = value;
                _settings.Save(_settings.Current);
            }
        }
    }
    public bool AutoReconnect
    {
        get => _autoReconnect;
        set
        {
            if (SetField(ref _autoReconnect, value))
            {
                _settings.Current.AutoReconnect = value;
                _settings.Save(_settings.Current);
            }
        }
    }
    public bool DarkTheme
    {
        get => _darkTheme;
        set
        {
            if (SetField(ref _darkTheme, value))
            {
                _settings.Current.DarkTheme = value;
                _settings.Save(_settings.Current);
            }
        }
    }
    public NetworkEndpointCandidate? SelectedEndpoint
    {
        get => _selectedEndpoint;
        set
        {
            if (SetField(ref _selectedEndpoint, value) && value != null && !_suppressEndpointReload)
            {
                _discovery.SetPreferredHostIp(value.IpAddress);
                UpdateEndpointAndQr(value.IpAddress, _signaling.PairingToken);
                try { _discovery.StartAdvertising(ProtocolConstants.DefaultWsPort); } catch { }
            }
        }
    }
    public ImageSource? PreviewBitmap
    {
        get => _previewBitmap;
        set
        {
            if (SetField(ref _previewBitmap, value))
            {
                OnPropertyChanged(nameof(ShowEmptyState));
            }
        }
    }
    public bool ShowEmptyState => _previewBitmap == null;
    public ImageSource? QrCodeBitmap { get => _qrCodeBitmap; set => SetField(ref _qrCodeBitmap, value); }
    public string LocalEndpointInfo { get => _localEndpointInfo; set => SetField(ref _localEndpointInfo, value); }
    public string EndpointAddressOnly { get => _endpointAddressOnly; set => SetField(ref _endpointAddressOnly, value); }

    public MainViewModel()
    {
        _selectedResolution = _settings.Current.ResolutionLabel;
        _selectedFps = _settings.Current.TargetFps;
        _launchOnStartup = _settings.Current.LaunchOnStartup;
        _autoReconnect = _settings.Current.AutoReconnect;
        _autoStartVirtualCamera = _settings.Current.AutoStartVirtualCamera;
        _darkTheme = _settings.Current.DarkTheme;

        WireServices();
        StartServers();
    }

    private static void RunOnUi(Action action)
    {
        var app = System.Windows.Application.Current;
        if (app?.Dispatcher == null) return;
        if (app.Dispatcher.CheckAccess()) action();
        else app.Dispatcher.BeginInvoke(action);
    }

    private void WireServices()
    {
        _signaling.ClientAuthenticated += (_, deviceName) =>
        {
            RunOnUi(() =>
            {
                ConnectedDeviceName = deviceName;
                ConnectionMode = "Wi-Fi (WebRTC)";
                ConnectionStatus = "Authenticated • Negotiating video stream…";
            });
        };

        _signaling.SdpOfferReceived += async offer =>
        {
            try
            {
                var answer = await _webRtc.HandleRemoteOfferAsync(offer);
                await _signaling.SendSdpAnswerAsync(answer);
                RunOnUi(() => ConnectionStatus = "WebRTC answer sent • Connecting video…");
            }
            catch (Exception ex)
            {
                RunOnUi(() =>
                {
                    IsStreaming = false;
                    ConnectionStatus = $"WebRTC error: {ex.Message}";
                });
            }
        };

        _signaling.IceCandidateReceived += ice => _webRtc.AddRemoteIceCandidate(ice);
        _webRtc.LocalIceCandidateGenerated += async ice =>
        {
            try
            {
                await _signaling.SendIceCandidateAsync(ice);
            }
            catch { /* socket closing */ }
        };

        _webRtc.PeerConnectionStateChanged += connected =>
        {
            RunOnUi(() =>
            {
                IsStreaming = connected;
                ConnectionStatus = connected ? "Live WebRTC Stream" : "WebRTC negotiating / reconnecting…";
            });
        };

        _signaling.StreamConfigReceived += cfg =>
        {
            RunOnUi(() =>
            {
                ConnectionStatus = $"Stream configured • {cfg.Width}×{cfg.Height} @ {cfg.Fps} FPS ({cfg.Codec})";
            });
        };

        _signaling.TelemetryReceived += tel =>
        {
            RunOnUi(() =>
            {
                QualityStats = $"{tel.ActualFps} FPS • {tel.BitrateKbps} kbps • {tel.RttMs} ms • Bat {tel.BatteryPercent}% ({tel.BatteryTempCelsius:F0}°C)";
            });
        };

        _signaling.ClientDisconnected += reason =>
        {
            RunOnUi(() =>
            {
                IsStreaming = false;
                ConnectionStatus = $"Disconnected: {reason}";
                _webRtc.ClosePeer();
            });
        };

        _webRtc.VideoFrameDecoded += (_, frame) =>
        {
            try
            {
                if (_virtualCamera.IsRunning)
                {
                    _virtualCamera.PushBgraFrame(frame.Width, frame.Height, frame.BgraPixels);
                }
                UpdatePreviewBgra(frame.Width, frame.Height, frame.BgraPixels);
            }
            catch { /* ignore malformed frame */ }
        };

        _usb.ConnectionChanged += (ok, msg) =>
        {
            RunOnUi(() =>
            {
                IsStreaming = ok;
                ConnectionMode = "USB (ADB Tunnel)";
                ConnectionStatus = msg;
                if (ok && ConnectedDeviceName.StartsWith("Waiting", StringComparison.Ordinal))
                {
                    ConnectedDeviceName = "Android Phone (USB)";
                }
            });
        };

        _usb.JpegFrameReceived += DecodeAndDispatchJpeg;

        _usb.TelemetryReceived += tel =>
        {
            RunOnUi(() =>
            {
                QualityStats = $"{tel.ActualFps} FPS • USB ADB • Bat {tel.BatteryPercent}%";
            });
        };

        _bluetooth.PeerConnected += name =>
        {
            RunOnUi(() =>
            {
                ConnectionStatus = $"Bluetooth control paired: {name} (Wi-Fi/USB for video)";
            });
        };
    }

    private void StartServers()
    {
        RefreshNetworkEndpoints(restartAdvertising: false);
        var ip = _discovery.GetPrimaryLocalIpv4();
        var notices = new List<string>();

        try
        {
            _signaling.Start(ProtocolConstants.DefaultWsPort);
        }
        catch (Exception ex)
        {
            notices.Add($"Signaling port {ProtocolConstants.DefaultWsPort} error: {ex.Message}");
        }

        try
        {
            _discovery.StartAdvertising(ProtocolConstants.DefaultWsPort);
            if (!string.IsNullOrWhiteSpace(_discovery.LastError))
            {
                notices.Add(_discovery.LastError);
            }
        }
        catch (Exception ex)
        {
            notices.Add($"LAN discovery notice: {ex.Message}");
        }

        try
        {
            _bluetooth.StartServer(ip, ProtocolConstants.DefaultWsPort, _signaling.PairingToken);
        }
        catch { /* Bluetooth adapter optional */ }

        UpdateEndpointAndQr(ip, _signaling.PairingToken);

        ConnectionStatus = notices.Count == 0
            ? $"Ready • Listening on {ip}:{ProtocolConstants.DefaultWsPort} (allow in Windows Firewall if prompted)"
            : string.Join(" | ", notices);

        if (_settings.Current.AutoStartVirtualCamera)
        {
            TryToggleVirtualCamera(forceStart: true);
        }
    }

    public void RefreshNetworkEndpoints(bool restartAdvertising = true)
    {
        var previousIp = _selectedEndpoint?.IpAddress;
        var endpoints = _discovery.GetCandidateEndpoints();

        _suppressEndpointReload = true;
        try
        {
            AvailableEndpoints.Clear();
            foreach (var ep in endpoints)
            {
                AvailableEndpoints.Add(ep);
            }

            var pick = endpoints.FirstOrDefault(e => e.IpAddress == previousIp)
                ?? endpoints.FirstOrDefault();
            _selectedEndpoint = pick;
            PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(nameof(SelectedEndpoint)));
            if (pick != null)
            {
                _discovery.SetPreferredHostIp(pick.IpAddress);
            }
        }
        finally
        {
            _suppressEndpointReload = false;
        }

        if (restartAdvertising)
        {
            try { _discovery.StartAdvertising(ProtocolConstants.DefaultWsPort); } catch { }
            UpdateEndpointAndQr(_discovery.GetPrimaryLocalIpv4(), _signaling.PairingToken);
        }
    }

    public void RegenerateQr()
    {
        RefreshNetworkEndpoints(restartAdvertising: true);
        var token = _signaling.RotatePairingToken();
        var ip = _discovery.GetPrimaryLocalIpv4();
        UpdateEndpointAndQr(ip, token);
    }

    public void CopyEndpointToClipboard()
    {
        if (string.IsNullOrWhiteSpace(EndpointAddressOnly)) return;
        try
        {
            System.Windows.Clipboard.SetText(EndpointAddressOnly);
            ConnectionStatus = $"Copied {EndpointAddressOnly} to clipboard";
        }
        catch (Exception ex)
        {
            ConnectionStatus = $"Clipboard unavailable: {ex.Message}";
        }
    }

    private void UpdateEndpointAndQr(string ip, string token)
    {
        var tokenPreview = token.Length >= 8 ? token[..8] : token;
        EndpointAddressOnly = $"{ip}:{ProtocolConstants.DefaultWsPort}";
        LocalEndpointInfo = $"ws://{ip}:{ProtocolConstants.DefaultWsPort}  •  Token: {tokenPreview}…";
        GenerateQrCode(ip, ProtocolConstants.DefaultWsPort, token);
    }

    private void GenerateQrCode(string ip, int port, string token)
    {
        var uri = PairingCrypto.BuildQrUri(ip, port, token, Environment.MachineName);
        using var gen = new QRCodeGenerator();
        using var data = gen.CreateQrCode(uri, QRCodeGenerator.ECCLevel.M);
        var png = new PngByteQRCode(data);
        var bytes = png.GetGraphic(8);
        using var ms = new MemoryStream(bytes);
        var img = new BitmapImage();
        img.BeginInit();
        img.CacheOption = BitmapCacheOption.OnLoad;
        img.StreamSource = ms;
        img.EndInit();
        img.Freeze();
        QrCodeBitmap = img;
    }

    public void TryToggleVirtualCamera(bool? forceStart = null)
    {
        bool shouldStart = forceStart ?? !IsVirtualCamRunning;
        try
        {
            if (shouldStart)
            {
                var (w, h) = ParseSelectedResolution();
                _virtualCamera.Start(w, h);
                IsVirtualCamRunning = true;
                _discovery.IsVirtualCamActive = true;
                VirtualCamStatus = $"Active ({_virtualCamera.ActiveProviderMode})";
            }
            else
            {
                _virtualCamera.Stop();
                IsVirtualCamRunning = false;
                _discovery.IsVirtualCamActive = false;
                VirtualCamStatus = "Virtual Camera Stopped";
            }
        }
        catch (Exception ex)
        {
            IsVirtualCamRunning = false;
            VirtualCamStatus = $"Virtual Camera notice: {ex.Message}";
        }
    }

    public async Task ConnectUsbAsync()
    {
        ConnectionMode = "USB (ADB Tunnel)";
        ConnectionStatus = "Checking USB driver (ADB)…";

        var adbReady = await _usb.EnsureAdbAvailableAsync(
            onProgress: msg => RunOnUi(() => ConnectionStatus = msg)
        );
        if (!adbReady)
        {
            ConnectedDeviceName = "USB Setup Required";
            ConnectionStatus = _usb.LastError ?? "ADB could not be set up.";
            return;
        }

        ConnectionStatus = "Checking USB devices via ADB…";

        var devices = await _usb.ListDevicesAsync();
        if (!string.IsNullOrWhiteSpace(_usb.LastError))
        {
            ConnectedDeviceName = "USB Setup Required";
            ConnectionStatus = _usb.LastError;
            return;
        }

        if (devices.Count == 0)
        {
            ConnectedDeviceName = "No USB phone detected";
            ConnectionStatus = "Plug in Android via USB, enable USB Debugging, and tap Allow on your phone.";
            return;
        }

        var first = devices[0];
        if (first.State == "unauthorized")
        {
            ConnectedDeviceName = $"{first.Model} (Unauthorized)";
            ConnectionStatus = "Unlock your phone and tap 'Allow USB debugging' in the prompt, then click Connect USB again.";
            return;
        }
        if (first.State == "offline")
        {
            ConnectedDeviceName = $"{first.Model} (Offline)";
            ConnectionStatus = "Phone shows offline in ADB. Replug the USB cable and try again.";
            return;
        }

        ConnectedDeviceName = $"{first.Model} (USB)";
        await _usb.ConnectUsbTunnelAsync(first.Serial);
    }

    public async Task SendRemoteCommandAsync(string command)
    {
        var payload = new RemoteControlPayload(command);
        try { await _signaling.SendRemoteControlAsync(payload); } catch { }
        try { await _usb.SendRemoteControlAsync(payload); } catch { }
        try { await _bluetooth.SendRemoteControlAsync(payload); } catch { }
    }

    private (int Width, int Height) ParseSelectedResolution()
    {
        if (SelectedResolution.Contains("720p")) return (1280, 720);
        if (SelectedResolution.Contains("1440p")) return (2560, 1440);
        return (1920, 1080);
    }

    private void DecodeAndDispatchJpeg(byte[] jpeg)
    {
        if (jpeg == null || jpeg.Length == 0) return;
        if (System.Windows.Application.Current?.Dispatcher == null) return;
        if (Interlocked.CompareExchange(ref _usbDecodePending, 1, 0) != 0) return;

        RunOnUi(() =>
        {
            try
            {
                using var ms = new MemoryStream(jpeg);
                var decoder = BitmapDecoder.Create(ms, BitmapCreateOptions.PreservePixelFormat, BitmapCacheOption.OnLoad);
                if (decoder.Frames.Count == 0) return;
                var frame = decoder.Frames[0];
                int w = frame.PixelWidth;
                int h = frame.PixelHeight;
                if (w <= 0 || h <= 0) return;

                var converted = new FormatConvertedBitmap(frame, PixelFormats.Bgra32, null, 0);
                int stride = w * 4;
                byte[] bgra = new byte[stride * h];
                converted.CopyPixels(bgra, stride, 0);
                converted.Freeze();
                PreviewBitmap = converted;

                if (_virtualCamera.IsRunning)
                {
                    _virtualCamera.PushBgraFrame(w, h, bgra);
                }
            }
            catch { /* drop corrupt JPEG frame */ }
            finally
            {
                Interlocked.Exchange(ref _usbDecodePending, 0);
            }
        });
    }

    private void UpdatePreviewBgra(int width, int height, byte[] bgra)
    {
        if (width <= 0 || height <= 0 || bgra == null) return;
        int stride = width * 4;
        if (bgra.Length < stride * height) return;
        if (System.Windows.Application.Current?.Dispatcher == null) return;
        if (Interlocked.CompareExchange(ref _previewFramePending, 1, 0) != 0) return;

        RunOnUi(() =>
        {
            try
            {
                var bmp = BitmapSource.Create(width, height, 96, 96, PixelFormats.Bgra32, null, bgra, stride);
                bmp.Freeze();
                PreviewBitmap = bmp;
            }
            catch { /* ignore invalid frame buffer */ }
            finally
            {
                Interlocked.Exchange(ref _previewFramePending, 0);
            }
        });
    }

    private void OnPropertyChanged([CallerMemberName] string? name = null)
    {
        PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(name));
    }

    private bool SetField<T>(ref T field, T value, [CallerMemberName] string? name = null)
    {
        if (EqualityComparer<T>.Default.Equals(field, value)) return false;
        field = value;
        OnPropertyChanged(name);
        return true;
    }

    public void Dispose()
    {
        _virtualCamera.Dispose();
        _webRtc.Dispose();
        _signaling.Dispose();
        _usb.Dispose();
        _bluetooth.Dispose();
        _discovery.Dispose();
    }
}
