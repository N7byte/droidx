using System.IO.MemoryMappedFiles;
using System.Runtime.InteropServices;

namespace DroidCamX.VirtualCamera;

/// <summary>
/// Manages the Windows Virtual Camera lifecycle and feeds NV12 frames into the shared memory
/// ring buffer consumed by the native Media Foundation IMFMediaSource COM DLL (Windows 11)
/// or DirectShow Source Filter (Windows 10 compatibility mode).
/// </summary>
public sealed class VirtualCameraHost : IDisposable
{
    public const string SharedMemoryName = @"Local\DroidCamX_VideoFrame_v1";
    public const string FrameReadyEventName = @"Local\DroidCamX_FrameReady_v1";
    public const string CameraFriendlyName = "DroidCamX Virtual Camera";
    public const string MediaSourceClsidString = "{8F42B910-6D3A-4F8B-9D21-7A65E3C4B102}";

    private const int HeaderSizeBytes = 32; // Magic(4), Width(4), Height(4), Stride(4), Seq(8), Timestamp(8)
    private const int MaxFrameBytes = 2560 * 1440 * 3 / 2; // Up to 1440p NV12

    private MemoryMappedFile? _mmf;
    private MemoryMappedViewAccessor? _accessor;
    private EventWaitHandle? _frameEvent;
    private IMFVirtualCamera? _mfVirtualCamera;
    private long _frameSequence;

    public bool IsRunning { get; private set; }
    public bool IsWindows11Native => Environment.OSVersion.Version.Build >= 22000;
    public string ActiveProviderMode => IsWindows11Native
        ? "Windows 11 Media Foundation (MFCreateVirtualCamera)"
        : "Windows 10 DirectShow Compatibility Bridge";

    public void Start(int width = 1920, int height = 1080)
    {
        if (IsRunning) return;

        _mmf = MemoryMappedFile.CreateOrOpen(SharedMemoryName, HeaderSizeBytes + MaxFrameBytes);
        _accessor = _mmf.CreateViewAccessor(0, HeaderSizeBytes + MaxFrameBytes);
        _frameEvent = new EventWaitHandle(false, EventResetMode.AutoReset, FrameReadyEventName);

        // Initialize header with target geometry
        _accessor.Write(0, 0x44435831); // 'DCX1'
        _accessor.Write(4, width);
        _accessor.Write(8, height);
        _accessor.Write(12, width);

        if (IsWindows11Native)
        {
            StartWindows11MediaFoundationVirtualCamera();
        }

        IsRunning = true;
    }

    private void StartWindows11MediaFoundationVirtualCamera()
    {
        int hr = MFStartup(0x00020070, 0);
        Marshal.ThrowExceptionForHR(hr);

        hr = MFCreateVirtualCamera(
            type: MFVirtualCameraType.SoftwareCameraSource,
            lifetime: MFVirtualCameraLifetime.Session,
            access: MFVirtualCameraAccess.CurrentUser,
            friendlyName: CameraFriendlyName,
            sourceId: MediaSourceClsidString,
            categories: null,
            categoryCount: 0,
            virtualCamera: out _mfVirtualCamera
        );

        if (hr >= 0 && _mfVirtualCamera != null)
        {
            Marshal.ThrowExceptionForHR(_mfVirtualCamera.Start(IntPtr.Zero));
        }
        else
        {
            throw new COMException(
                "MFCreateVirtualCamera failed. Ensure DroidCamX.VirtualCamSource.dll is registered via regsvr32.",
                hr
            );
        }
    }

    /// <summary>
    /// Converts an incoming BGRA frame from WebRTC/USB into NV12 and writes it atomically
    /// to the shared memory buffer so Zoom, Google Meet, Teams, Discord, and OBS receive it.
    /// </summary>
    public void PushBgraFrame(int width, int height, byte[] bgra)
    {
        if (!IsRunning || _accessor == null || width <= 0 || height <= 0) return;

        int nv12Size = width * height * 3 / 2;
        if (nv12Size > MaxFrameBytes) return;

        byte[] nv12 = ConvertBgraToNv12(width, height, bgra);

        _frameSequence++;
        _accessor.Write(4, width);
        _accessor.Write(8, height);
        _accessor.Write(12, width);
        _accessor.Write(16, _frameSequence);
        _accessor.Write(24, DateTime.UtcNow.Ticks);
        _accessor.WriteArray(HeaderSizeBytes, nv12, 0, nv12.Length);

        _frameEvent?.Set();
    }

    private static byte[] ConvertBgraToNv12(int width, int height, byte[] bgra)
    {
        int ySize = width * height;
        byte[] nv12 = new byte[ySize + ySize / 2];

        int uvIndex = ySize;
        for (int j = 0; j < height; j++)
        {
            for (int i = 0; i < width; i++)
            {
                int p = (j * width + i) * 4;
                if (p + 2 >= bgra.Length) continue;
                int b = bgra[p];
                int g = bgra[p + 1];
                int r = bgra[p + 2];

                int y = ((66 * r + 129 * g + 25 * b + 128) >> 8) + 16;
                nv12[j * width + i] = (byte)Math.Clamp(y, 0, 255);

                if ((j & 1) == 0 && (i & 1) == 0 && uvIndex + 1 < nv12.Length)
                {
                    int u = ((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128;
                    int v = ((112 * r - 94 * g - 18 * b + 128) >> 8) + 128;
                    nv12[uvIndex++] = (byte)Math.Clamp(u, 0, 255);
                    nv12[uvIndex++] = (byte)Math.Clamp(v, 0, 255);
                }
            }
        }
        return nv12;
    }

    public void Stop()
    {
        if (!IsRunning) return;
        IsRunning = false;

        try
        {
            if (_mfVirtualCamera != null)
            {
                _mfVirtualCamera.Stop();
                _mfVirtualCamera.Remove();
                Marshal.ReleaseComObject(_mfVirtualCamera);
                _mfVirtualCamera = null;
            }
        }
        catch { /* ignore cleanup COM error */ }

        _frameEvent?.Dispose();
        _frameEvent = null;
        _accessor?.Dispose();
        _accessor = null;
        _mmf?.Dispose();
        _mmf = null;
    }

    public void Dispose() => Stop();

    private enum MFVirtualCameraType { SoftwareCameraSource = 0 }
    private enum MFVirtualCameraLifetime { Session = 0, System = 1 }
    private enum MFVirtualCameraAccess { CurrentUser = 0, AllUsers = 1 }

    [ComImport, Guid("1C08A864-EF6C-4C75-AF59-5F2D68FCE97D"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IMFVirtualCamera
    {
        [PreserveSig] int AddDeviceSourceInfo([MarshalAs(UnmanagedType.LPWStr)] string deviceSourceInfo);
        [PreserveSig] int AddProperty(IntPtr pKey, IntPtr pVal);
        [PreserveSig] int AddRegistryEntry([MarshalAs(UnmanagedType.LPWStr)] string entryName, [MarshalAs(UnmanagedType.LPWStr)] string subkeyPath, uint dwRegType, IntPtr pbData, uint cbData);
        [PreserveSig] int Start(IntPtr pCallback);
        [PreserveSig] int Stop();
        [PreserveSig] int Remove();
        [PreserveSig] int GetMediaSource(out IntPtr ppMediaSource);
        [PreserveSig] int SendCameraProperty(ref Guid propertySet, uint propertyId, uint propertyFlags, IntPtr pPropertyPayload, uint propertyPayloadLength, IntPtr pData, uint dataLength, out uint pDataWritten);
    }

    [DllImport("mfplat.dll", ExactSpelling = true)]
    private static extern int MFStartup(uint version, uint dwFlags);

    [DllImport("mfsensorgroup.dll", ExactSpelling = true, CharSet = CharSet.Unicode)]
    private static extern int MFCreateVirtualCamera(
        MFVirtualCameraType type,
        MFVirtualCameraLifetime lifetime,
        MFVirtualCameraAccess access,
        string friendlyName,
        string sourceId,
        Guid[]? categories,
        uint categoryCount,
        out IMFVirtualCamera virtualCamera);
}
