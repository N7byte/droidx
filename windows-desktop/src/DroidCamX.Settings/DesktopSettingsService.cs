using System.IO;
using System.Text.Json;
using Microsoft.Win32;

namespace DroidCamX.Settings;

public sealed class DesktopSettings
{
    public bool DarkTheme { get; set; } = true;
    public string ResolutionLabel { get; set; } = "1080p (1920x1080)";
    public int TargetFps { get; set; } = 30;
    public bool AutoReconnect { get; set; } = true;
    public bool MinimizeToTray { get; set; } = true;
    public bool LaunchOnStartup { get; set; } = false;
    public bool AutoStartVirtualCamera { get; set; } = true;
}

public sealed class DesktopSettingsService
{
    private const string RunKeyPath = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private const string AppValueName = "LensLink";

    private readonly string _settingsFile;

    public DesktopSettings Current { get; private set; } = new();

    public DesktopSettingsService()
    {
        var appData = Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData);
        var dir = Path.Combine(appData, "LensLink");
        Directory.CreateDirectory(dir);
        _settingsFile = Path.Combine(dir, "settings.json");

        // Seamless migration from legacy DroidCamX settings
        var legacyFile = Path.Combine(appData, "DroidCamX", "settings.json");
        if (!File.Exists(_settingsFile) && File.Exists(legacyFile))
        {
            try { File.Copy(legacyFile, _settingsFile, overwrite: false); } catch { }
        }

        Load();
    }

    public void Load()
    {
        if (!File.Exists(_settingsFile)) return;
        try
        {
            var json = File.ReadAllText(_settingsFile);
            Current = JsonSerializer.Deserialize<DesktopSettings>(json) ?? new DesktopSettings();
        }
        catch { Current = new DesktopSettings(); }
    }

    public void Save(DesktopSettings settings)
    {
        Current = settings;
        var json = JsonSerializer.Serialize(settings, new JsonSerializerOptions { WriteIndented = true });
        File.WriteAllText(_settingsFile, json);
        ApplyStartupRegistry(settings.LaunchOnStartup);
    }

    private static void ApplyStartupRegistry(bool enabled)
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(RunKeyPath, writable: true);
            if (key == null) return;
            if (enabled)
            {
                var exePath = Environment.ProcessPath;
                if (!string.IsNullOrWhiteSpace(exePath))
                {
                    key.SetValue(AppValueName, $"\"{exePath}\" --minimized");
                }
            }
            else
            {
                key.DeleteValue(AppValueName, throwOnMissingValue: false);
            }
        }
        catch { /* ignore registry permissions issues */ }
    }
}
