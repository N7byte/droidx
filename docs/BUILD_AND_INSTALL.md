# DroidCamX Build & Installation Guide

## 1. Android Application (APK)
### Requirements
- Android Studio Ladybug / Narwhal or Gradle CLI with JDK 17+ and Android SDK 36.

### Build APK
```bash
gradle :app:assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk

# Or release bundle:
gradle :app:bundleRelease
```

### Run JVM & Robolectric Tests
```bash
gradle :app:testDebugUnitTest
```

---

## 2. Windows Desktop Application & Virtual Camera (Windows 11 + Windows 10 Path)
### Requirements (Windows Build Host)
- Windows 11 SDK (`10.0.22621.0` or newer)
- Visual Studio 2022 (`17.10+`) with:
  - **.NET 8 Desktop Development**
  - **Desktop development with C++** (MSVC v143)
- **Inno Setup 6** (for `.exe` installer packaging)
- Android Platform Tools (`adb.exe`, `AdbWinApi.dll`, `AdbWinUsbApi.dll`) placed in `windows-desktop/third_party/platform-tools/`

### Step A: Build Native Media Foundation Virtual Camera COM DLL
Open `x64 Native Tools Command Prompt for VS 2022` and build:
```powershell
msbuild windows-desktop\src\DroidCamX.VirtualCamera\native\DroidCamX.VirtualCamSource.vcxproj /p:Configuration=Release /p:Platform=x64
```
Register the COM source (Administrator prompt):
```powershell
regsvr32 windows-desktop\src\DroidCamX.VirtualCamera\native\x64\Release\DroidCamX.VirtualCamSource.dll
```

### Step B: Publish .NET 8 WPF Desktop App
```powershell
dotnet publish windows-desktop\src\DroidCamX.Desktop\DroidCamX.Desktop.csproj -c Release -r win-x64 --self-contained true
```

### Step C: Build Windows Installer (`.exe`)
Open `windows-desktop/installer/DroidCamXSetup.iss` in Inno Setup Compiler and press **Build → Compile** to produce `windows-desktop/installer/output/DroidCamX-Setup-x64.exe`.

### Windows 11 vs Windows 10 Compatibility
- **Windows 11 (Build 22000+):** Uses Microsoft's native `MFCreateVirtualCamera` API (`mfsensorgroup.dll`). When you click **Start / Stop Virtual Camera**, Windows registers `"DroidCamX Virtual Camera"` in the system camera stack; it appears automatically in **Zoom, Google Meet, Microsoft Teams, Discord, and OBS Studio**.
- **Windows 10 (Build 19041–19045):** `MFCreateVirtualCamera` is only available starting in Windows 11. `VirtualCameraHost` detects `Environment.OSVersion.Version.Build < 22000` and routes frames to the shared memory buffer (`Local\DroidCamX_VideoFrame_v1`) consumed by a DirectShow Source Filter (`regsvr32` registered `IBaseFilter` / `IAMStreamConfig` exposing `CLSID_VideoInputDeviceCategory`). Note: UWP Store apps on Windows 10 require Media Foundation kernel drivers, whereas Win32 desktop apps (Zoom, OBS, Discord, Chrome/Meet, Teams) enumerate DirectShow virtual cameras directly.
