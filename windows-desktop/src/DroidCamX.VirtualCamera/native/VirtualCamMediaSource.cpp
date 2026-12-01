// DroidCamX.VirtualCamSource.cpp
// Native Windows 11 Media Foundation IMFMediaSource + IMFMediaStream COM DLL
// Registered with regsvr32.exe and hosted by Windows Frame Server via MFCreateVirtualCamera.
// Reads NV12 frames from Local\DroidCamX_VideoFrame_v1 shared memory written by DroidCamX.Desktop.

#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <mfapi.h>
#include <mfidl.h>
#include <mferror.h>
#include <shlwapi.h>
#include <atomic>
#include <cstdint>
#include <cstring>

#pragma comment(lib, "mfplat.lib")
#pragma comment(lib, "mfuuid.lib")
#pragma comment(lib, "shlwapi.lib")

// {8F42B910-6D3A-4F8B-9D21-7A65E3C4B102}
static const GUID CLSID_DroidCamXMediaSource =
    { 0x8f42b910, 0x6d3a, 0x4f8b, { 0x9d, 0x21, 0x7a, 0x65, 0xe3, 0xc4, 0xb1, 0x02 } };

static constexpr wchar_t SHARED_MEM_NAME[] = L"Local\\DroidCamX_VideoFrame_v1";
static constexpr wchar_t FRAME_EVENT_NAME[] = L"Local\\DroidCamX_FrameReady_v1";
static constexpr size_t HEADER_SIZE = 32;
static constexpr size_t MAX_NV12_SIZE = 2560 * 1440 * 3 / 2;

static std::atomic<long> g_dllRefCount{ 0 };

struct SharedFrameHeader {
    uint32_t magic;
    int32_t width;
    int32_t height;
    int32_t stride;
    int64_t sequence;
    int64_t ticks;
};

class DroidCamXStream final : public IMFMediaStream {
public:
    explicit DroidCamXStream(IMFMediaSource* parent, IMFStreamDescriptor* sd)
        : m_ref(1), m_parent(parent), m_sd(sd) {
        m_parent->AddRef();
        m_sd->AddRef();
        MFCreateEventQueue(&m_eventQueue);
    }

    ~DroidCamXStream() {
        if (m_eventQueue) m_eventQueue->Release();
        if (m_sd) m_sd->Release();
        if (m_parent) m_parent->Release();
        if (m_mapView) UnmapViewOfFile(m_mapView);
        if (m_hMap) CloseHandle(m_hMap);
        if (m_hEvent) CloseHandle(m_hEvent);
    }

    STDMETHODIMP QueryInterface(REFIID riid, void** ppv) override {
        static const QITAB qit[] = {
            QITABENT(DroidCamXStream, IMFMediaStream),
            QITABENT(DroidCamXStream, IMFMediaEventGenerator),
            { 0 }
        };
        return QISearch(this, qit, riid, ppv);
    }
    STDMETHODIMP_(ULONG) AddRef() override { return InterlockedIncrement(&m_ref); }
    STDMETHODIMP_(ULONG) Release() override {
        ULONG c = InterlockedDecrement(&m_ref);
        if (c == 0) delete this;
        return c;
    }

    // IMFMediaEventGenerator
    STDMETHODIMP GetEvent(DWORD dwFlags, IMFMediaEvent** ppEvent) override {
        return m_eventQueue->GetEvent(dwFlags, ppEvent);
    }
    STDMETHODIMP BeginGetEvent(IMFAsyncCallback* pCb, IUnknown* pState) override {
        return m_eventQueue->BeginGetEvent(pCb, pState);
    }
    STDMETHODIMP EndGetEvent(IMFAsyncResult* pRes, IMFMediaEvent** ppEvent) override {
        return m_eventQueue->EndGetEvent(pRes, ppEvent);
    }
    STDMETHODIMP QueueEvent(MediaEventType met, REFGUID extType, HRESULT status, const PROPVARIANT* pv) override {
        return m_eventQueue->QueueEventParamVar(met, extType, status, pv);
    }

    // IMFMediaStream
    STDMETHODIMP GetMediaSource(IMFMediaSource** ppSource) override {
        *ppSource = m_parent;
        m_parent->AddRef();
        return S_OK;
    }
    STDMETHODIMP GetStreamDescriptor(IMFStreamDescriptor** ppSD) override {
        *ppSD = m_sd;
        m_sd->AddRef();
        return S_OK;
    }

    STDMETHODIMP RequestSample(IUnknown* pToken) override {
        EnsureSharedMemoryOpen();
        int width = 1920, height = 1080;
        const uint8_t* nv12Src = nullptr;

        if (m_mapView) {
            const auto* hdr = reinterpret_cast<const SharedFrameHeader*>(m_mapView);
            if (hdr->magic == 0x44435831 && hdr->width > 0 && hdr->height > 0) {
                width = hdr->width;
                height = hdr->height;
                nv12Src = reinterpret_cast<const uint8_t*>(m_mapView) + HEADER_SIZE;
            }
        }

        const DWORD cbFrame = static_cast<DWORD>(width * height * 3 / 2);
        IMFMediaBuffer* pBuffer = nullptr;
        HRESULT hr = MFCreateMemoryBuffer(cbFrame, &pBuffer);
        if (FAILED(hr)) return hr;

        BYTE* pDst = nullptr;
        pBuffer->Lock(&pDst, nullptr, nullptr);
        if (nv12Src) {
            memcpy(pDst, nv12Src, cbFrame);
        } else {
            // Solid dark studio fallback frame if stream paused
            memset(pDst, 16, width * height);
            memset(pDst + width * height, 128, width * height / 2);
        }
        pBuffer->Unlock();
        pBuffer->SetCurrentLength(cbFrame);

        IMFSample* pSample = nullptr;
        hr = MFCreateSample(&pSample);
        if (SUCCEEDED(hr)) {
            pSample->AddBuffer(pBuffer);
            LONGLONG now = MFGetSystemTime();
            pSample->SetSampleTime(now);
            pSample->SetSampleDuration(333333); // 30 fps nominal
            if (pToken) pSample->SetUnknown(MFSampleExtension_Token, pToken);
            hr = m_eventQueue->QueueEventParamUnk(MEMediaSample, GUID_NULL, S_OK, pSample);
            pSample->Release();
        }
        pBuffer->Release();
        return hr;
    }

    void NotifyStarted(const PROPVARIANT* varStart) {
        m_eventQueue->QueueEventParamVar(MEStreamStarted, GUID_NULL, S_OK, varStart);
    }
    void NotifyStopped() {
        m_eventQueue->QueueEventParamVar(MEStreamStopped, GUID_NULL, S_OK, nullptr);
    }

private:
    void EnsureSharedMemoryOpen() {
        if (!m_hMap) {
            m_hMap = OpenFileMappingW(FILE_MAP_READ, FALSE, SHARED_MEM_NAME);
            if (m_hMap) {
                m_mapView = MapViewOfFile(m_hMap, FILE_MAP_READ, 0, 0, HEADER_SIZE + MAX_NV12_SIZE);
            }
        }
        if (!m_hEvent) {
            m_hEvent = OpenEventW(SYNCHRONIZE, FALSE, FRAME_EVENT_NAME);
        }
    }

    long m_ref;
    IMFMediaSource* m_parent;
    IMFStreamDescriptor* m_sd;
    IMFMediaEventQueue* m_eventQueue = nullptr;
    HANDLE m_hMap = nullptr;
    void* m_mapView = nullptr;
    HANDLE m_hEvent = nullptr;
};

class DroidCamXMediaSource final : public IMFMediaSource {
public:
    DroidCamXMediaSource() : m_ref(1) {
        g_dllRefCount++;
        MFCreateEventQueue(&m_eventQueue);
        BuildDescriptors();
    }

    ~DroidCamXMediaSource() {
        if (m_stream) m_stream->Release();
        if (m_pd) m_pd->Release();
        if (m_eventQueue) m_eventQueue->Release();
        g_dllRefCount--;
    }

    STDMETHODIMP QueryInterface(REFIID riid, void** ppv) override {
        static const QITAB qit[] = {
            QITABENT(DroidCamXMediaSource, IMFMediaSource),
            QITABENT(DroidCamXMediaSource, IMFMediaEventGenerator),
            { 0 }
        };
        return QISearch(this, qit, riid, ppv);
    }
    STDMETHODIMP_(ULONG) AddRef() override { return InterlockedIncrement(&m_ref); }
    STDMETHODIMP_(ULONG) Release() override {
        ULONG c = InterlockedDecrement(&m_ref);
        if (c == 0) delete this;
        return c;
    }

    STDMETHODIMP GetEvent(DWORD dwFlags, IMFMediaEvent** ppEvent) override {
        return m_eventQueue->GetEvent(dwFlags, ppEvent);
    }
    STDMETHODIMP BeginGetEvent(IMFAsyncCallback* pCb, IUnknown* pState) override {
        return m_eventQueue->BeginGetEvent(pCb, pState);
    }
    STDMETHODIMP EndGetEvent(IMFAsyncResult* pRes, IMFMediaEvent** ppEvent) override {
        return m_eventQueue->EndGetEvent(pRes, ppEvent);
    }
    STDMETHODIMP QueueEvent(MediaEventType met, REFGUID extType, HRESULT status, const PROPVARIANT* pv) override {
        return m_eventQueue->QueueEventParamVar(met, extType, status, pv);
    }

    STDMETHODIMP GetCharacteristics(DWORD* pdwCharacteristics) override {
        *pdwCharacteristics = MFMEDIASOURCE_IS_LIVE;
        return S_OK;
    }
    STDMETHODIMP CreatePresentationDescriptor(IMFPresentationDescriptor** ppPD) override {
        return m_pd->Clone(ppPD);
    }
    STDMETHODIMP Start(IMFPresentationDescriptor* pPD, const GUID*, const PROPVARIANT* pvarStart) override {
        m_eventQueue->QueueEventParamUnk(MENewStream, GUID_NULL, S_OK, m_stream);
        m_eventQueue->QueueEventParamVar(MESourceStarted, GUID_NULL, S_OK, pvarStart);
        m_stream->NotifyStarted(pvarStart);
        return S_OK;
    }
    STDMETHODIMP Stop() override {
        m_stream->NotifyStopped();
        m_eventQueue->QueueEventParamVar(MESourceStopped, GUID_NULL, S_OK, nullptr);
        return S_OK;
    }
    STDMETHODIMP Pause() override { return MF_E_INVALID_STATE_TRANSITION; }
    STDMETHODIMP Shutdown() override {
        if (m_eventQueue) m_eventQueue->Shutdown();
        return S_OK;
    }

private:
    void BuildDescriptors() {
        IMFMediaType* pType = nullptr;
        MFCreateMediaType(&pType);
        pType->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Video);
        pType->SetGUID(MF_MT_SUBTYPE, MFVideoFormat_NV12);
        pType->SetUINT32(MF_MT_INTERLACE_MODE, MFVideoInterlace_Progressive);
        MFSetAttributeSize(pType, MF_MT_FRAME_SIZE, 1920, 1080);
        MFSetAttributeRatio(pType, MF_MT_FRAME_RATE, 30, 1);
        MFSetAttributeRatio(pType, MF_MT_PIXEL_ASPECT_RATIO, 1, 1);

        IMFStreamDescriptor* pSD = nullptr;
        MFCreateStreamDescriptor(0, 1, &pType, &pSD);
        IMFMediaTypeHandler* pHandler = nullptr;
        pSD->GetMediaTypeHandler(&pHandler);
        pHandler->SetCurrentMediaType(pType);
        pHandler->Release();
        pType->Release();

        MFCreatePresentationDescriptor(1, &pSD, &m_pd);
        m_pd->SelectStream(0);
        m_stream = new DroidCamXStream(this, pSD);
        pSD->Release();
    }

    long m_ref;
    IMFMediaEventQueue* m_eventQueue = nullptr;
    IMFPresentationDescriptor* m_pd = nullptr;
    DroidCamXStream* m_stream = nullptr;
};

class DroidCamXClassFactory final : public IClassFactory {
public:
    STDMETHODIMP QueryInterface(REFIID riid, void** ppv) override {
        static const QITAB qit[] = { QITABENT(DroidCamXClassFactory, IClassFactory), { 0 } };
        return QISearch(this, qit, riid, ppv);
    }
    STDMETHODIMP_(ULONG) AddRef() override { return 2; }
    STDMETHODIMP_(ULONG) Release() override { return 1; }
    STDMETHODIMP CreateInstance(IUnknown* pOuter, REFIID riid, void** ppv) override {
        if (pOuter) return CLASS_E_NOAGGREGATION;
        auto* src = new DroidCamXMediaSource();
        HRESULT hr = src->QueryInterface(riid, ppv);
        src->Release();
        return hr;
    }
    STDMETHODIMP LockServer(BOOL fLock) override {
        if (fLock) g_dllRefCount++; else g_dllRefCount--;
        return S_OK;
    }
};

static HMODULE g_hModule = nullptr;

BOOL APIENTRY DllMain(HMODULE hModule, DWORD reason, LPVOID) {
    if (reason == DLL_PROCESS_ATTACH) {
        g_hModule = hModule;
        DisableThreadLibraryCalls(hModule);
    }
    return TRUE;
}

STDAPI DllCanUnloadNow() { return g_dllRefCount == 0 ? S_OK : S_FALSE; }

STDAPI DllGetClassObject(REFCLSID rclsid, REFIID riid, void** ppv) {
    if (rclsid != CLSID_DroidCamXMediaSource) return CLASS_E_CLASSNOTAVAILABLE;
    static DroidCamXClassFactory factory;
    return factory.QueryInterface(riid, ppv);
}

STDAPI DllRegisterServer() {
    wchar_t path[MAX_PATH]{};
    GetModuleFileNameW(g_hModule, path, MAX_PATH);
    const wchar_t* subkey = L"Software\\Classes\\CLSID\\{8F42B910-6D3A-4F8B-9D21-7A65E3C4B102}\\InprocServer32";
    HKEY hKey = nullptr;
    if (RegCreateKeyExW(HKEY_LOCAL_MACHINE, subkey, 0, nullptr, 0, KEY_WRITE, nullptr, &hKey, nullptr) == ERROR_SUCCESS) {
        RegSetValueExW(hKey, nullptr, 0, REG_SZ, reinterpret_cast<const BYTE*>(path), static_cast<DWORD>((wcslen(path) + 1) * sizeof(wchar_t)));
        const wchar_t* model = L"Both";
        RegSetValueExW(hKey, L"ThreadingModel", 0, REG_SZ, reinterpret_cast<const BYTE*>(model), static_cast<DWORD>((wcslen(model) + 1) * sizeof(wchar_t)));
        RegCloseKey(hKey);
        return S_OK;
    }
    return E_ACCESSDENIED;
}

STDAPI DllUnregisterServer() {
    RegDeleteTreeW(HKEY_LOCAL_MACHINE, L"Software\\Classes\\CLSID\\{8F42B910-6D3A-4F8B-9D21-7A65E3C4B102}");
    return S_OK;
}
