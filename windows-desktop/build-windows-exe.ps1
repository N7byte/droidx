<#
.SYNOPSIS
    Builds DroidCamX.Desktop.exe, DroidCamX.VirtualCamSource.dll, and optionally DroidCamX-Setup-x64.exe on Windows 10/11.
.DESCRIPTION
    Run from PowerShell on Windows with .NET 8 SDK and Visual Studio 2022 (C++ Desktop & Windows 11 SDK) installed.
#>
$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path

Write-Host "==> 1/3 Publishing DroidCamX.Desktop.exe (self-contained win-x64)..." -ForegroundColor Cyan
dotnet publish "$Root\src\DroidCamX.Desktop\DroidCamX.Desktop.csproj" `
    -c Release `
    -r win-x64 `
    --self-contained true `
    -p:PublishSingleFile=true `
    -p:IncludeNativeLibrariesForSelfExtract=true

$PublishDir = "$Root\src\DroidCamX.Desktop\bin\Release\net8.0-windows10.0.22621.0\win-x64\publish"
Write-Host "    Standalone desktop executable created at: $PublishDir\DroidCamX.Desktop.exe" -ForegroundColor Green

Write-Host "==> 2/3 Building native Media Foundation Virtual Camera DLL (if MSBuild is available)..." -ForegroundColor Cyan
$VsWhere = "${env:ProgramFiles(x86)}\Microsoft Visual Studio\Installer\vswhere.exe"
$MsBuild = $null
if (Test-Path $VsWhere) {
    $MsBuild = & $VsWhere -latest -requires Microsoft.Component.MSBuild -find "MSBuild\**\Bin\MSBuild.exe" | Select-Object -First 1
}
if ($MsBuild -and (Test-Path $MsBuild)) {
    & $MsBuild "$Root\src\DroidCamX.VirtualCamera\native\DroidCamX.VirtualCamSource.vcxproj" /p:Configuration=Release /p:Platform=x64
    Write-Host "    Virtual Camera DLL built successfully." -ForegroundColor Green
} else {
    Write-Warning "MSBuild (VS 2022 C++ toolset) not found. Skipping native VirtualCamSource.dll build."
}

Write-Host "==> 3/3 Building Windows Installer .exe (if Inno Setup 6 is installed)..." -ForegroundColor Cyan
$Iscc = "${env:ProgramFiles(x86)}\Inno Setup 6\ISCC.exe"
if (Test-Path $Iscc) {
    & $Iscc "$Root\installer\DroidCamXSetup.iss"
    Write-Host "    Installer created at: $Root\installer\output\DroidCamX-Setup-x64.exe" -ForegroundColor Green
} else {
    Write-Warning "Inno Setup 6 (ISCC.exe) not found. You can still run $PublishDir\DroidCamX.Desktop.exe directly."
}
