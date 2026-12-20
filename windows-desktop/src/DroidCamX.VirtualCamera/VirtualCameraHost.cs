using System.IO.MemoryMappedFiles;
using System.Runtime.InteropServices;

namespace DroidCamX.VirtualCamera;

/// <summary>
/// Manages the Windows Virtual Camera lifecycle and feeds NV12 frames into a reusable shared-memory
/// buffer consumed by the native Media Foundation IMFMediaSource COM DLL (Windows 11)
/// or DirectShow Source Filter (Windows 10).
/// </summary>
public sealed class VirtualCameraHost : IDisposable
{
    public const string SharedMemoryName = @"Local\DroidCamX_VideoFrame_v1";
    public const string FrameReadyEventName = @"Local\DroidCamX_FrameReady_v1";
    public const string CameraFriendlyName = "LensLink Virtual Camera";
    public const string MediaSourceClsidString = "{8F42B910-6D3A-4F8B-9D21-7A65E3C4B102}";

    private const int HeaderSizeBytes = 32; // Magic(4), Width(4), Height(4), Stride(4), Seq(8), Timestamp(8)
    private const int MaxFrameBytes = 2560 * 1440 * 3 / 2; // Up to 1440p NV12

    private readonly object _sync = new();
    private MemoryMappedFile? _mmf;
    private MemoryMappedViewAccessor? _accessor;
    private EventWaitHandle? _frameEvent;
    private IMFVirtualCamera? _mfVirtualCamera;
    private byte[] _nv12Buffer = Array.Empty<byte>();
    private long _frameSequence;

    public bool IsRunning { get; private set; }
    public bool IsWindows11Native => Environment.OSVersion.Version.Build >= 22000;
    public string ActiveProviderMode => IsWindows11Native
        ? "Windows 11 Media Foundation"
        : "Shared Memory Bridge (Win 10)";

    public void Start(int width = 1920, int height = 1080)
    {
        lock (_sync)
        {
            if (IsRunning) return;

            _mmf = MemoryMappedFile.CreateOrOpen(SharedMemoryName, HeaderSizeBytes + MaxFrameBytes);
            _accessor = _mmf.CreateViewAccessor(0, HeaderSizeBytes + MaxFrameBytes);
            _frameEvent = new EventWaitHandle(false, EventResetMode.AutoReset, FrameReadyEventName);

            _accessor.Write(0, 0x44435831); // 'DCX1'
            _accessor.Write(4, width);
            _accessor.Write(8, height);
            _accessor.Write(12, width);

            if (IsWindows11Native)
            {
                try
                {
                    StartWindows11MediaFoundationVirtualCamera();
                }
                catch
                {
                    // Clean up handles before rethrowing so state stays consistent
                    CleanupLocked();
                    throw;
                }
            }

            IsRunning = true;
        }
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
                "MFCreateVirtualCamera failed. Register DroidCamX.VirtualCamSource.dll via regsvr32.",
                hr
            );
        }
    }

    /// <summary>
    /// Converts an incoming BGRA frame into NV12 using a reusable buffer (zero per-frame heap churn)
    /// and writes it atomically to shared memory for Zoom, Meet, Teams, Discord, and OBS.
    /// </summary>
    public void PushBgraFrame(int width, int height, byte[] bgra)
    {
        if (width <= 0 || height <= 0 || bgra == null) return;
        int nv12Size = width * height * 3 / 2;
        if (nv12Size <= 0 || nv12Size > MaxFrameBytes) return;

        lock (_sync)
        {
            if (!IsRunning || _accessor == null) return;

            if (_nv12Buffer.Length < nv12Size)
            {
                _nv12Buffer = new byte[nv12Size];
            }

            ConvertBgraToNv12(width, height, bgra, _nv12Buffer);

            _frameSequence++;
            _accessor.Write(4, width);
            _accessor.Write(8, height);
            _accessor.Write(12, width);
            _accessor.Write(16, _frameSequence);
            _accessor.Write(24, DateTime.UtcNow.Ticks);
            _accessor.WriteArray(HeaderSizeBytes, _nv12Buffer, 0, nv12Size);

            _frameEvent?.Set();
        }
    }

    private static void ConvertBgraToNv12(int width, int height, byte[] bgra, byte[] nv12)
    {
        int ySize = width * height;
        int uvIndex = ySize;
        int totalBgra = bgra.Length;

        for (int j = 0; j < height; j++)
        {
            int rowOffset = j * width;
            bool evenRow = (j & 1) == 0;
            for (int i = 0; i < width; i++)
            {
                int p = (rowOffset + i) * 4;
                if (p + 2 >= totalBgra) continue;
                int b = bgra[p];
                int g = bgra[p + 1];
                int r = bgra[p + 2];

                int y = ((66 * r + 129 * g + 25 * b + 128) >> 8) + 16;
                nv12[rowOffset + i] = (byte)(y < 0 ? 0 : y > 255 ? 255 : y);

                if (evenRow && (i & 1) == 0 && uvIndex + 1 < nv12.Length)
                {
                    int u = ((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128;
                    int v = ((112 * r - 94 * g - 18 * b + 128) >> 8) + 128;
                    nv12[uvIndex++] = (byte)(u < 0 ? 0 : u > 255 ? 255 : u);
                    nv12[uvIndex++] = (byte)(v < 0 ? 0 : v > 255 ? 255 : v);
                }
            }
        }
    }

    public void Stop()
    {
        lock (_sync)
        {
            if (!IsRunning && _mmf == null) return;
            IsRunning = false;
            CleanupLocked();
        }
    }

    private void CleanupLocked()
    {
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
