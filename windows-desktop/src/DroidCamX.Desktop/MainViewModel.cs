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
    private bool _darkTheme = true;
    private ImageSource? _previewBitmap;
    private ImageSource? _qrCodeBitmap;
    private string _localEndpointInfo = "";

    public event PropertyChangedEventHandler? PropertyChanged;

    public string ConnectedDeviceName { get => _connectedDeviceName; set => SetField(ref _connectedDeviceName, value); }
    public string ConnectionStatus { get => _connectionStatus; set => SetField(ref _connectionStatus, value); }
    public string ConnectionMode { get => _connectionMode; set => SetField(ref _connectionMode, value); }
    public string QualityStats { get => _qualityStats; set => SetField(ref _qualityStats, value); }
    public string VirtualCamStatus { get => _virtualCamStatus; set => SetField(ref _virtualCamStatus, value); }
    public bool IsVirtualCamRunning { get => _isVirtualCamRunning; set => SetField(ref _isVirtualCamRunning, value); }
    public bool IsStreaming { get => _isStreaming; set => SetField(ref _isStreaming, value); }
    public string SelectedResolution { get => _selectedResolution; set => SetField(ref _selectedResolution, value); }
    public int SelectedFps { get => _selectedFps; set => SetField(ref _selectedFps, value); }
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
    public ImageSource? PreviewBitmap { get => _previewBitmap; set => SetField(ref _previewBitmap, value); }
    public ImageSource? QrCodeBitmap { get => _qrCodeBitmap; set => SetField(ref _qrCodeBitmap, value); }
    public string LocalEndpointInfo { get => _localEndpointInfo; set => SetField(ref _localEndpointInfo, value); }

    public MainViewModel()
    {
        _selectedResolution = _settings.Current.ResolutionLabel;
        _selectedFps = _settings.Current.TargetFps;
        _launchOnStartup = _settings.Current.LaunchOnStartup;
        _autoReconnect = _settings.Current.AutoReconnect;
        _darkTheme = _settings.Current.DarkTheme;

        WireServices();
        StartServers();
    }

    private void WireServices()
    {
        _signaling.ClientAuthenticated += (_, deviceName) =>
        {
            System.Windows.Application.Current.Dispatcher.Invoke(() =>
            {
                ConnectedDeviceName = deviceName;
                ConnectionMode = "Wi-Fi (WebRTC)";
                ConnectionStatus = "Authenticated • Negotiating stream";
            });
        };

        _signaling.SdpOfferReceived += async offer =>
        {
            var answer = await _webRtc.HandleRemoteOfferAsync(offer);
            await _signaling.SendSdpAnswerAsync(answer);
        };

        _signaling.IceCandidateReceived += ice => _webRtc.AddRemoteIceCandidate(ice);
        _webRtc.LocalIceCandidateGenerated += async ice => await _signaling.SendIceCandidateAsync(ice);

        _webRtc.PeerConnectionStateChanged += connected =>
        {
            System.Windows.Application.Current.Dispatcher.Invoke(() =>
            {
                IsStreaming = connected;
                ConnectionStatus = connected ? "Live WebRTC Stream" : "Reconnecting…";
            });
        };

        _signaling.TelemetryReceived += tel =>
        {
            System.Windows.Application.Current.Dispatcher.Invoke(() =>
            {
                QualityStats = $"{tel.ActualFps} FPS • {tel.BitrateKbps} kbps • {tel.RttMs} ms • Bat {tel.BatteryPercent}% ({tel.BatteryTempCelsius:F0}°C)";
            });
        };

        _signaling.ClientDisconnected += reason =>
        {
            System.Windows.Application.Current.Dispatcher.Invoke(() =>
            {
                IsStreaming = false;
                ConnectionStatus = $"Disconnected: {reason}";
                _webRtc.ClosePeer();
            });
        };

        _webRtc.VideoFrameDecoded += (_, frame) =>
        {
            if (_virtualCamera.IsRunning)
            {
                _virtualCamera.PushBgraFrame(frame.Width, frame.Height, frame.BgraPixels);
            }
            UpdatePreviewBgra(frame.Width, frame.Height, frame.BgraPixels);
        };

        _usb.ConnectionChanged += (ok, msg) =>
        {
            System.Windows.Application.Current.Dispatcher.Invoke(() =>
            {
                IsStreaming = ok;
                ConnectionMode = "USB (ADB Tunnel)";
                ConnectionStatus = msg;
                if (ok) ConnectedDeviceName = "Android Phone (USB)";
            });
        };

        _usb.JpegFrameReceived += jpeg =>
        {
            DecodeAndDispatchJpeg(jpeg);
        };

        _usb.TelemetryReceived += tel =>
        {
            System.Windows.Application.Current.Dispatcher.Invoke(() =>
            {
                QualityStats = $"{tel.ActualFps} FPS • USB ADB • Bat {tel.BatteryPercent}%";
            });
        };

        _bluetooth.PeerConnected += name =>
        {
            System.Windows.Application.Current.Dispatcher.Invoke(() =>
            {
                ConnectionStatus = $"Bluetooth control paired: {name} (Wi-Fi/USB for video)";
            });
        };
    }

    private void StartServers()
    {
        var ip = _discovery.GetPrimaryLocalIpv4();
        _signaling.Start(ProtocolConstants.DefaultWsPort);
        _discovery.StartAdvertising(ProtocolConstants.DefaultWsPort);
        _bluetooth.StartServer(ip, ProtocolConstants.DefaultWsPort, _signaling.PairingToken);

        LocalEndpointInfo = $"IP: {ip}:{ProtocolConstants.DefaultWsPort}  •  Token: {_signaling.PairingToken[..8]}…";
        GenerateQrCode(ip, ProtocolConstants.DefaultWsPort, _signaling.PairingToken);

        if (_settings.Current.AutoStartVirtualCamera)
        {
            TryToggleVirtualCamera(forceStart: true);
        }
    }

    public void RegenerateQr()
    {
        var token = _signaling.RotatePairingToken();
        var ip = _discovery.GetPrimaryLocalIpv4();
        LocalEndpointInfo = $"IP: {ip}:{ProtocolConstants.DefaultWsPort}  •  Token: {token[..8]}…";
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
        var devices = await _usb.ListDevicesAsync();
        if (devices.Count == 0)
        {
            ConnectionStatus = "No ADB device found. Enable USB Debugging on Android.";
            return;
        }
        var first = devices[0];
        ConnectedDeviceName = $"{first.Model} (USB)";
        await _usb.ConnectUsbTunnelAsync(first.Serial);
    }

    public async Task SendRemoteCommandAsync(string command)
    {
        var payload = new RemoteControlPayload(command);
        await _signaling.SendRemoteControlAsync(payload);
        await _usb.SendRemoteControlAsync(payload);
        await _bluetooth.SendRemoteControlAsync(payload);
    }

    private (int Width, int Height) ParseSelectedResolution()
    {
        if (SelectedResolution.Contains("720p")) return (1280, 720);
        if (SelectedResolution.Contains("1440p")) return (2560, 1440);
        return (1920, 1080);
    }

    private void DecodeAndDispatchJpeg(byte[] jpeg)
    {
        System.Windows.Application.Current.Dispatcher.BeginInvoke(() =>
        {
            using var ms = new MemoryStream(jpeg);
            var decoder = BitmapDecoder.Create(ms, BitmapCreateOptions.PreservePixelFormat, BitmapCacheOption.OnLoad);
            var frame = decoder.Frames[0];
            int w = frame.PixelWidth;
            int h = frame.PixelHeight;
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
        });
    }

    private void UpdatePreviewBgra(int width, int height, byte[] bgra)
    {
        System.Windows.Application.Current.Dispatcher.BeginInvoke(() =>
        {
            var bmp = BitmapSource.Create(width, height, 96, 96, PixelFormats.Bgra32, null, bgra, width * 4);
            bmp.Freeze();
            PreviewBitmap = bmp;
        });
    }

    private bool SetField<T>(ref T field, T value, [CallerMemberName] string? name = null)
    {
        if (EqualityComparer<T>.Default.Equals(field, value)) return false;
        field = value;
        PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(name));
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
