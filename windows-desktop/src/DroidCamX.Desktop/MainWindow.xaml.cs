using System.ComponentModel;
using System.IO;
using System.Windows;
using WinForms = System.Windows.Forms;

namespace DroidCamX.Desktop;

public partial class MainWindow : Window
{
    private readonly MainViewModel _vm = new();
    private WinForms.NotifyIcon? _trayIcon;
    private bool _reallyClosing;

    public MainWindow()
    {
        InitializeComponent();
        DataContext = _vm;
        SetupTrayIcon();
    }

    private void SetupTrayIcon()
    {
        System.Drawing.Icon trayIconAsset = System.Drawing.SystemIcons.Application;
        try
        {
            var icoPath = Path.Combine(AppContext.BaseDirectory, "Assets", "droidcamx.ico");
            if (File.Exists(icoPath))
            {
                trayIconAsset = new System.Drawing.Icon(icoPath);
            }
            else if (!string.IsNullOrWhiteSpace(Environment.ProcessPath))
            {
                trayIconAsset = System.Drawing.Icon.ExtractAssociatedIcon(Environment.ProcessPath)
                    ?? System.Drawing.SystemIcons.Application;
            }
        }
        catch { /* fallback to default system icon */ }

        _trayIcon = new WinForms.NotifyIcon
        {
            Text = "DroidCamX Studio",
            Icon = trayIconAsset,
            Visible = true
        };
        var menu = new WinForms.ContextMenuStrip();
        menu.Items.Add("Open DroidCamX Studio", null, (_, _) => RestoreFromTray());
        menu.Items.Add("Start / Stop Virtual Camera", null, (_, _) => Dispatcher.Invoke(() => _vm.TryToggleVirtualCamera()));
        menu.Items.Add("Exit", null, (_, _) =>
        {
            _reallyClosing = true;
            _trayIcon.Visible = false;
            Close();
        });
        _trayIcon.ContextMenuStrip = menu;
        _trayIcon.DoubleClick += (_, _) => RestoreFromTray();
    }

    private void RestoreFromTray()
    {
        Dispatcher.Invoke(() =>
        {
            Show();
            WindowState = WindowState.Normal;
            Activate();
        });
    }

    protected override void OnClosing(CancelEventArgs e)
    {
        if (!_reallyClosing)
        {
            e.Cancel = true;
            Hide();
            return;
        }
        _trayIcon?.Dispose();
        _vm.Dispose();
        base.OnClosing(e);
    }

    private void OnToggleVirtualCameraClick(object sender, RoutedEventArgs e) => _vm.TryToggleVirtualCamera();
    private async void OnConnectUsbClick(object sender, RoutedEventArgs e) => await _vm.ConnectUsbAsync();
    private async void OnFlipCameraClick(object sender, RoutedEventArgs e) => await _vm.SendRemoteCommandAsync("SWITCH_CAMERA");
    private async void OnToggleMirrorClick(object sender, RoutedEventArgs e) => await _vm.SendRemoteCommandAsync("TOGGLE_MIRROR");
    private async void OnRotateCameraClick(object sender, RoutedEventArgs e) => await _vm.SendRemoteCommandAsync("ROTATE_VIDEO");
    private async void OnToggleMicClick(object sender, RoutedEventArgs e) => await _vm.SendRemoteCommandAsync("TOGGLE_MIC");
    private async void OnToggleTorchClick(object sender, RoutedEventArgs e) => await _vm.SendRemoteCommandAsync("TOGGLE_TORCH");
    private async void OnShutterClick(object sender, RoutedEventArgs e) => await _vm.SendRemoteCommandAsync("SHUTTER");
    private void OnRegenerateQrClick(object sender, RoutedEventArgs e) => _vm.RegenerateQr();
    private void OnCopyEndpointClick(object sender, RoutedEventArgs e) => _vm.CopyEndpointToClipboard();
}
