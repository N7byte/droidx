using System.ComponentModel;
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
        _trayIcon = new WinForms.NotifyIcon
        {
            Text = "DroidCamX Virtual Webcam",
            Icon = System.Drawing.SystemIcons.Application,
            Visible = true
        };
        var menu = new WinForms.ContextMenuStrip();
        menu.Items.Add("Show DroidCamX", null, (_, _) => RestoreFromTray());
        menu.Items.Add("Toggle Virtual Camera", null, (_, _) => Dispatcher.Invoke(() => _vm.TryToggleVirtualCamera()));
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
    private async void OnShutterClick(object sender, RoutedEventArgs e) => await _vm.SendRemoteCommandAsync("SHUTTER");
    private void OnRegenerateQrClick(object sender, RoutedEventArgs e) => _vm.RegenerateQr();
}
