; LensLink Windows 11/10 Installer Script (Inno Setup 6)
; Produces LensLink-Setup-x64.exe and registers the Media Foundation Virtual Camera COM DLL.

#define MyAppName "LensLink"
#define MyAppVersion "1.0.0"
#define MyAppPublisher "LensLink"
#define MyAppExeName "LensLink.exe"

[Setup]
AppId={{8F42B910-6D3A-4F8B-9D21-7A65E3C4B102}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppPublisher={#MyAppPublisher}
DefaultDirName={autopf}\{#MyAppName}
DefaultGroupName={#MyAppName}
OutputDir=.\output
OutputBaseFilename=LensLink-Setup-x64
Compression=lzma2
SolidCompression=yes
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
PrivilegesRequired=admin
WizardStyle=modern

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"
Name: "startup"; Description: "Launch LensLink minimized on Windows startup"; GroupDescription: "Startup"

[Files]
Source: "..\src\DroidCamX.Desktop\bin\Release\net8.0-windows10.0.22621.0\win-x64\publish\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "..\src\DroidCamX.VirtualCamera\native\x64\Release\DroidCamX.VirtualCamSource.dll"; DestDir: "{app}"; Flags: ignoreversion regserver 64bit
Source: "..\third_party\platform-tools\adb.exe"; DestDir: "{app}\adb"; Flags: ignoreversion skipifsourcedoesntexist
Source: "..\third_party\platform-tools\AdbWinApi.dll"; DestDir: "{app}\adb"; Flags: ignoreversion skipifsourcedoesntexist
Source: "..\third_party\platform-tools\AdbWinUsbApi.dll"; DestDir: "{app}\adb"; Flags: ignoreversion skipifsourcedoesntexist

[Icons]
Name: "{group}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; Tasks: desktopicon

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "LensLink"; ValueData: """{app}\{#MyAppExeName}"" --minimized"; Flags: uninsdeletevalue; Tasks: startup

[Run]
Filename: "netsh"; Parameters: "advfirewall firewall add rule name=""LensLink Signaling"" dir=in action=allow protocol=TCP localport=47471"; Flags: runhidden
Filename: "netsh"; Parameters: "advfirewall firewall add rule name=""LensLink Discovery"" dir=in action=allow protocol=UDP localport=47470"; Flags: runhidden
Filename: "{app}\{#MyAppExeName}"; Description: "{cm:LaunchProgram,{#StringChange(MyAppName, '&', '&&')}}"; Flags: nowait postinstall skipifsilent
