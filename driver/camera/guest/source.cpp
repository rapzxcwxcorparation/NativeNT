// The media source Windows' camera frame server loads for the NativeNT virtual camera. It reads
// NV12 frames from \Device\PntCamera (driver/common/camera.hpp), the device bridge to the phone's
// camera, and hands them to Media Foundation as 720p video at 30 fps.
//
// It behaves like a live software camera source of Windows 11: no seeking, no pausing, no D3D
// manager, synchronous pacing so the pipeline cannot free-run when the phone sends no new frame.
#include <initguid.h>

#include "defs.hpp"
#include "com.hpp"

#include <mferror.h>

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <new>
#include <vector>

#include "../../common/camera.hpp"

std::atomic<LONG> g_objects{0};

namespace {

// Diagnostics into the same camera.log pntcam.exe starts; a whole line per write, appended, so the
// frame server and other processes that load this DLL do not clobber each other's lines.
void cam_log(const wchar_t* text, HRESULT hr = S_OK, bool with_hr = false) {
    wchar_t dir[MAX_PATH], path[MAX_PATH];
    DWORD n = GetEnvironmentVariableW(L"ProgramData", dir, MAX_PATH);
    if (!n || n >= MAX_PATH) lstrcpynW(dir, L"C:\\ProgramData", MAX_PATH);
    lstrcatW(dir, L"\\NativeNT");
    CreateDirectoryW(dir, nullptr);
    lstrcpynW(path, dir, MAX_PATH);
    lstrcatW(path, L"\\camera.log");
    HANDLE file = CreateFileW(path, FILE_APPEND_DATA, FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr, OPEN_ALWAYS,
                              FILE_ATTRIBUTE_NORMAL, nullptr);
    if (file == INVALID_HANDLE_VALUE) return;
    SYSTEMTIME t{};
    GetLocalTime(&t);
    wchar_t line[384];
    int len = wsprintfW(line, L"[%02u:%02u:%02u] pntcam.dll: %s", t.wHour, t.wMinute, t.wSecond, text);
    if (with_hr && len > 0 && len < 340) len += wsprintfW(line + len, L" (0x%08lX)", static_cast<unsigned long>(hr));
    if (len > 0 && len < 380) {
        line[len++] = L'\r';
        line[len++] = L'\n';
        DWORD wrote = 0;
        WriteFile(file, line, static_cast<DWORD>(len) * sizeof(wchar_t), &wrote, nullptr);
    }
    CloseHandle(file);
}

class PntCameraSource;

class PntCameraStream final : public Object<IMFMediaStream2, IKsControl, IMFGetService> {
public:
    explicit PntCameraStream(PntCameraSource* source) : source_(source) { InitializeCriticalSection(&lock_); }
    ~PntCameraStream() override {
        close_device_locked();
        if (events_) events_->Release();
        if (descriptor_) descriptor_->Release();
        DeleteCriticalSection(&lock_);
    }

    HRESULT init() {
        HRESULT hr = MFCreateEventQueue(&events_);
        if (FAILED(hr)) return hr;

        IMFMediaType* type = nullptr;
        hr = create_media_type(&type);
        if (FAILED(hr)) return hr;
        IMFMediaType* types[] = {type};
        hr = MFCreateStreamDescriptor(0, 1, types, &descriptor_);
        type->Release();
        if (FAILED(hr)) return hr;
        // The frame server reads these from the stream descriptor and from GetStreamAttributes;
        // without the category and the color source type the camera is not listed as a capture device.
        descriptor_->SetGUID(PNT_DEVICESTREAM_STREAM_CATEGORY, PNT_PINNAME_VIDEO_CAPTURE);
        descriptor_->SetUINT32(PNT_DEVICESTREAM_STREAM_ID, 0);
        descriptor_->SetUINT32(PNT_DEVICESTREAM_FRAMESERVER_SHARED, 1);
        descriptor_->SetUINT32(PNT_DEVICESTREAM_ATTRIBUTE_FRAMESOURCE_TYPES, PNT_FRAMESOURCE_TYPES_COLOR);
        hr = set_current_type();
        if (FAILED(hr)) return hr;

        frame_.assign(kFrameBytes, 0x80);                    // neutral chroma
        memset(frame_.data(), 0x10, size_t(kFrameWidth) * kFrameHeight);  // black luma
        io_.resize(sizeof(camera::ReadHeader) + kFrameBytes);
        return S_OK;
    }

    void* find(REFIID id) override {
        if (IsEqualIID(id, __uuidof(IMFMediaStream2))) return static_cast<IMFMediaStream2*>(this);
        if (IsEqualIID(id, __uuidof(IMFMediaStream))) return static_cast<IMFMediaStream*>(this);
        if (IsEqualIID(id, __uuidof(IMFMediaEventGenerator))) return static_cast<IMFMediaEventGenerator*>(this);
        if (IsEqualIID(id, __uuidof(IKsControl))) return static_cast<IKsControl*>(this);
        if (IsEqualIID(id, __uuidof(IMFGetService))) return static_cast<IMFGetService*>(this);
        return nullptr;
    }

    // IMFGetService
    HRESULT STDMETHODCALLTYPE GetService(REFGUID service, REFIID iid, LPVOID* out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        if ((IsEqualGUID(service, GUID_NULL) || IsEqualGUID(service, __uuidof(IKsControl))) &&
            IsEqualIID(iid, __uuidof(IKsControl)))
            return QueryInterface(iid, out);
        return MF_E_UNSUPPORTED_SERVICE;
    }

    void detach_source() { source_ = nullptr; }

    // Starts or stops the camera device. Announcements are left to the source, as Windows' sources do.
    void set_active(bool on) {
        EnterCriticalSection(&lock_);
        if (on == active_) {
            LeaveCriticalSection(&lock_);
            return;
        }
        active_ = on;
        if (on) {
            last_seq_ = 0;
            delivered_ = false;
            device_frame_ = false;
            read_failed_ = false;
            fallback_logged_ = false;
            HRESULT opened = ensure_device_locked();
            if (SUCCEEDED(opened)) {
                refresh_status_locked();
                camera::StartRequest ask{kFrameWidth, kFrameHeight, front_ ? 1u : 0u, torch_ ? 1u : 0u};
                DWORD got = 0;
                if (!DeviceIoControl(device_, camera::kStart, &ask, sizeof ask, nullptr, 0, &got, nullptr))
                    cam_log(L"camera Start ioctl failed", HRESULT_FROM_WIN32(GetLastError()), true);
                else
                    cam_log(L"stream started");
            } else {
                cam_log(L"open \\\\.\\PntCamera failed", opened, true);
            }
        } else {
            close_device_locked();
        }
        LeaveCriticalSection(&lock_);
    }

    // Extended camera controls: Windows programs set the phone's flash through these, and the
    // source reports which side is in use and whether it has a flash at all.
    HRESULT flash_property(PKSPROPERTY property, LPVOID data, ULONG length, ULONG* written) {
        EnterCriticalSection(&lock_);
        const HRESULT hr = flash_property_locked(property, data, length, written);
        LeaveCriticalSection(&lock_);
        return hr;
    }

    HRESULT fire_started(const PROPVARIANT* position) {
        if (!events_) return MF_E_SHUTDOWN;
        return events_->QueueEventParamVar(MEStreamStarted, GUID_NULL, S_OK, position);
    }

    void note_stopped() {
        if (events_) events_->QueueEventParamVar(MEStreamStopped, GUID_NULL, S_OK, nullptr);
    }

    void shutdown() {
        EnterCriticalSection(&lock_);
        active_ = false;
        close_device_locked();
        LeaveCriticalSection(&lock_);
        if (events_) events_->Shutdown();
    }

    // IMFMediaEventGenerator
    HRESULT STDMETHODCALLTYPE GetEvent(DWORD flags, IMFMediaEvent** event) override {
        return events_ ? events_->GetEvent(flags, event) : MF_E_SHUTDOWN;
    }
    HRESULT STDMETHODCALLTYPE BeginGetEvent(IMFAsyncCallback* callback, IUnknown* state) override {
        return events_ ? events_->BeginGetEvent(callback, state) : MF_E_SHUTDOWN;
    }
    HRESULT STDMETHODCALLTYPE EndGetEvent(IMFAsyncResult* result, IMFMediaEvent** event) override {
        return events_ ? events_->EndGetEvent(result, event) : MF_E_SHUTDOWN;
    }
    HRESULT STDMETHODCALLTYPE QueueEvent(MediaEventType type, REFGUID extended, HRESULT status, const PROPVARIANT* value) override {
        return events_ ? events_->QueueEventParamVar(type, extended, status, value) : MF_E_SHUTDOWN;
    }

    // IMFMediaStream
    HRESULT STDMETHODCALLTYPE GetMediaSource(IMFMediaSource** out) override;
    HRESULT STDMETHODCALLTYPE GetStreamDescriptor(IMFStreamDescriptor** out) override {
        if (!out) return E_POINTER;
        *out = descriptor_;
        if (descriptor_) descriptor_->AddRef();
        return descriptor_ ? S_OK : E_FAIL;
    }
    HRESULT STDMETHODCALLTYPE RequestSample(IUnknown* token) override {
        EnterCriticalSection(&lock_);
        if (!active_) {
            LeaveCriticalSection(&lock_);
            return MF_E_MEDIA_SOURCE_WRONGSTATE;
        }
        HRESULT hr = S_OK;
        if (++status_poll_ >= 10) {
            status_poll_ = 0;
            refresh_status_locked();
        }
        // The first request goes out at once with a black frame: the pipeline should not wait for the
        // phone's camera to wake up before it has a sample. Later requests wait for a new frame.
        if (delivered_) {
            bool fresh = false;
            if (SUCCEEDED(ensure_device_locked())) {
                fresh = read_from_device_locked();
            } else {
                Sleep(30);  // no device: hold the pump at about a frame's time instead of free-running
            }
            (void)fresh;
        }
        hr = deliver_locked(token);
        delivered_ = true;
        LeaveCriticalSection(&lock_);
        return hr;
    }

    // IMFMediaStream2
    HRESULT STDMETHODCALLTYPE SetStreamState(MF_STREAM_STATE value) override {
        bool was_active = false;
        {
            EnterCriticalSection(&lock_);
            was_active = active_;
            LeaveCriticalSection(&lock_);
        }
        const bool run = value == MF_STREAM_STATE_RUNNING;
        set_active(run);
        if (run && !was_active) return events_ ? events_->QueueEventParamVar(MEStreamStarted, GUID_NULL, S_OK, nullptr) : MF_E_SHUTDOWN;
        if (!run && was_active) return events_ ? events_->QueueEventParamVar(MEStreamStopped, GUID_NULL, S_OK, nullptr) : MF_E_SHUTDOWN;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE GetStreamState(MF_STREAM_STATE* value) override {
        if (!value) return E_POINTER;
        EnterCriticalSection(&lock_);
        *value = active_ ? MF_STREAM_STATE_RUNNING : MF_STREAM_STATE_STOPPED;
        LeaveCriticalSection(&lock_);
        return S_OK;
    }

    // IKsControl
    HRESULT STDMETHODCALLTYPE KsProperty(PKSPROPERTY property, ULONG, LPVOID data, ULONG length, ULONG* written) override {
        return flash_property(property, data, length, written);
    }
    HRESULT STDMETHODCALLTYPE KsMethod(PKSMETHOD, ULONG, LPVOID, ULONG, ULONG*) override {
        return HRESULT_FROM_WIN32(ERROR_SET_NOT_FOUND);
    }
    HRESULT STDMETHODCALLTYPE KsEvent(PKSEVENT, ULONG, LPVOID, ULONG, ULONG*) override {
        return HRESULT_FROM_WIN32(ERROR_SET_NOT_FOUND);
    }

private:
    HRESULT create_media_type(IMFMediaType** out) {
        IMFMediaType* type = nullptr;
        HRESULT hr = MFCreateMediaType(&type);
        if (FAILED(hr)) return hr;
        if (FAILED(hr = type->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Video)) ||
            FAILED(hr = type->SetGUID(MF_MT_SUBTYPE, MFVideoFormat_NV12)) ||
            FAILED(hr = MFSetAttributeSize(type, MF_MT_FRAME_SIZE, kFrameWidth, kFrameHeight)) ||
            FAILED(hr = MFSetAttributeRatio(type, MF_MT_FRAME_RATE, kFrameRate, 1)) ||
            FAILED(hr = MFSetAttributeRatio(type, MF_MT_PIXEL_ASPECT_RATIO, 1, 1)) ||
            FAILED(hr = type->SetUINT32(MF_MT_INTERLACE_MODE, MFVideoInterlace_Progressive)) ||
            FAILED(hr = type->SetUINT32(MF_MT_ALL_SAMPLES_INDEPENDENT, TRUE)) ||
            FAILED(hr = type->SetUINT32(MF_MT_FIXED_SIZE_SAMPLES, TRUE)) ||
            FAILED(hr = type->SetUINT32(MF_MT_SAMPLE_SIZE, kFrameBytes)) ||
            FAILED(hr = type->SetUINT32(MF_MT_AVG_BITRATE, kFrameBytes * 8 * kFrameRate)) ||
            FAILED(hr = type->SetUINT32(MF_MT_DEFAULT_STRIDE, kFrameWidth)) ||
            FAILED(hr = type->SetUINT32(MF_MT_VIDEO_NOMINAL_RANGE, MFNominalRange_Normal)) ||
            FAILED(hr = type->SetUINT32(MF_MT_VIDEO_PRIMARIES, MFVideoPrimaries_BT709)) ||
            FAILED(hr = type->SetUINT32(MF_MT_YUV_MATRIX, MFVideoTransferMatrix_BT709)) ||
            FAILED(hr = type->SetUINT32(MF_MT_TRANSFER_FUNCTION, MFVideoTransFunc_709))) {
            type->Release();
            return hr;
        }
        *out = type;
        return S_OK;
    }

    HRESULT set_current_type() {
        IMFMediaTypeHandler* handler = nullptr;
        HRESULT hr = descriptor_->GetMediaTypeHandler(&handler);
        if (FAILED(hr)) return hr;
        IMFMediaType* chosen = nullptr;
        hr = handler->GetMediaTypeByIndex(0, &chosen);
        if (SUCCEEDED(hr)) {
            hr = handler->SetCurrentMediaType(chosen);
            chosen->Release();
        }
        handler->Release();
        return hr;
    }

    HRESULT ensure_device_locked() {
        if (device_ != INVALID_HANDLE_VALUE) return S_OK;
        device_ = CreateFileW(L"\\\\.\\PntCamera", GENERIC_READ | GENERIC_WRITE, FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr,
                              OPEN_EXISTING, 0, nullptr);
        return device_ == INVALID_HANDLE_VALUE ? HRESULT_FROM_WIN32(GetLastError()) : S_OK;
    }

    void close_device_locked() {
        if (device_ == INVALID_HANDLE_VALUE) return;
        DWORD got = 0;
        DeviceIoControl(device_, camera::kStop, nullptr, 0, nullptr, 0, &got, nullptr);
        CloseHandle(device_);
        device_ = INVALID_HANDLE_VALUE;
        torch_ = false;
    }

    void refresh_status_locked() {
        if (device_ == INVALID_HANDLE_VALUE) return;
        camera::Status st{};
        DWORD got = 0;
        if (DeviceIoControl(device_, camera::kStatus, nullptr, 0, &st, sizeof st, &got, nullptr) && got >= sizeof st) {
            front_ = st.want_front != 0;
            torch_ = st.want_torch != 0;
            flash_ = st.torch_available != 0;
            sides_ = st.sides;
        }
    }

    void configure_torch_locked(bool on) {
        if (device_ == INVALID_HANDLE_VALUE) {
            torch_ = on;
            return;
        }
        camera::Status st{};
        DWORD got = 0;
        uint32_t front = front_ ? 1u : 0u;
        if (DeviceIoControl(device_, camera::kStatus, nullptr, 0, &st, sizeof st, &got, nullptr) && got >= sizeof st) {
            front = st.want_front;
            sides_ = st.sides;
            flash_ = st.torch_available != 0;
        }
        const bool hasFlash = flash_ || sides_ == 0;
        const bool want = on && hasFlash;
        camera::ConfigureRequest cfg{front, want ? 1u : 0u};
        if (DeviceIoControl(device_, camera::kConfigure, &cfg, sizeof cfg, nullptr, 0, &got, nullptr))
            torch_ = want;
    }

    HRESULT flash_property_locked(PKSPROPERTY property, LPVOID data, ULONG length, ULONG* written) {
        if (!property || !written) return E_POINTER;
        *written = 0;
        if (!IsEqualGUID(property->Set, PNT_KSPROPERTYSETID_ExtendedCameraControl)) return HRESULT_FROM_WIN32(ERROR_SET_NOT_FOUND);
        const bool torchProp = property->Id == PNT_KSPROPERTY_CAMERACONTROL_EXTENDED_TORCHMODE;
        const bool flashProp = property->Id == PNT_KSPROPERTY_CAMERACONTROL_EXTENDED_FLASHMODE;
        if (!torchProp && !flashProp) return HRESULT_FROM_WIN32(ERROR_SET_NOT_FOUND);
        if (SUCCEEDED(ensure_device_locked())) refresh_status_locked();
        const bool known = sides_ != 0;
        const bool hasFlash = flash_ || !known;
        const ULONGLONG capability = hasFlash ? (torchProp ? PNT_KSCAMERA_EXTENDEDPROP_VIDEOTORCH_ON : PNT_KSCAMERA_EXTENDEDPROP_FLASH_ON) : 0;
        const ULONGLONG onFlag = torchProp ? PNT_KSCAMERA_EXTENDEDPROP_VIDEOTORCH_ON : PNT_KSCAMERA_EXTENDEDPROP_FLASH_ON;
        auto fill = [&](void* dst, ULONG bytes) {
            if (!dst || bytes < sizeof(PntExtendedPropHeader)) return;
            PntExtendedProp out{};
            out.Header.Version = 1;
            out.Header.PinId = PNT_KSCAMERA_EXTENDEDPROP_FILTERSCOPE;
            out.Header.Size = sizeof(PntExtendedProp);
            out.Header.Result = 0;
            out.Header.Flags = torch_ && hasFlash ? onFlag : 0;
            out.Header.Capability = capability;
            memcpy(dst, &out, bytes < sizeof out ? bytes : sizeof out);
        };
        if (property->Flags & KSPROPERTY_TYPE_GET) {
            if (!data || length < sizeof(PntExtendedProp)) return HRESULT_FROM_WIN32(ERROR_INSUFFICIENT_BUFFER);
            fill(data, length);
            *written = sizeof(PntExtendedProp);
            return S_OK;
        }
        if (property->Flags & KSPROPERTY_TYPE_SET) {
            if (!data || length < sizeof(PntExtendedPropHeader)) return E_INVALIDARG;
            PntExtendedPropHeader in{};
            memcpy(&in, data, sizeof in);
            bool on;
            if (torchProp) {
                on = (in.Flags & (PNT_KSCAMERA_EXTENDEDPROP_VIDEOTORCH_ON | PNT_KSCAMERA_EXTENDEDPROP_VIDEOTORCH_ON_ADJUSTABLEPOWER)) != 0;
            } else {
                on = (in.Flags & (PNT_KSCAMERA_EXTENDEDPROP_FLASH_ON | PNT_KSCAMERA_EXTENDEDPROP_FLASH_ON_ADJUSTABLEPOWER)) != 0;
            }
            configure_torch_locked(on && hasFlash);
            fill(data, length);
            if (length >= sizeof(PntExtendedProp)) *written = sizeof(PntExtendedProp);
            else *written = sizeof(PntExtendedPropHeader);
            return S_OK;
        }
        if (property->Flags & KSPROPERTY_TYPE_BASICSUPPORT) {
            if (!data || length < sizeof(ULONG)) return HRESULT_FROM_WIN32(ERROR_INSUFFICIENT_BUFFER);
            *reinterpret_cast<ULONG*>(data) = KSPROPERTY_TYPE_GET | KSPROPERTY_TYPE_SET;
            *written = sizeof(ULONG);
            return S_OK;
        }
        return HRESULT_FROM_WIN32(ERROR_NOT_SUPPORTED);
    }

    // Takes the newest frame from the device, if one is there within the device's short wait. A 720p
    // frame stays in io_ and goes from there into the sample, saving a copy; the phone's 480p
    // fallback is resampled into frame_. A failed read leaves io_ as it was, so the last frame can
    // still be delivered when the camera is slow.
    bool read_from_device_locked() {
        camera::ReadHeader ask{};
        ask.sequence = last_seq_;
        DWORD got = 0;
        if (!DeviceIoControl(device_, camera::kRead, &ask, sizeof ask, io_.data(), static_cast<DWORD>(io_.size()), &got, nullptr)) {
            if (!read_failed_) {
                read_failed_ = true;
                cam_log(L"camera frame read failed", HRESULT_FROM_WIN32(GetLastError()), true);
            }
            return false;
        }
        camera::ReadHeader head{};
        if (got < sizeof(camera::ReadHeader)) {
            device_frame_ = false;
            if (!read_failed_) {
                read_failed_ = true;
                cam_log(L"camera frame read short");
            }
            return false;
        }
        memcpy(&head, io_.data(), sizeof head);
        if (!head.width || !head.height || head.width > camera::kMaxWidth || head.height > camera::kMaxHeight || !head.sequence ||
            head.sequence == last_seq_) {
            device_frame_ = false;
            return false;
        }
        const size_t bytes = size_t(head.width) * head.height * 3 / 2;
        if (got < sizeof(camera::ReadHeader) + bytes) {
            device_frame_ = false;
            if (!read_failed_) {
                read_failed_ = true;
                cam_log(L"camera frame truncated");
            }
            return false;
        }
        if (read_failed_) cam_log(L"camera frames flowing again");
        read_failed_ = false;
        if (head.width == kFrameWidth && head.height == kFrameHeight) {
            device_frame_ = true;
        } else {
            if (!fallback_logged_) {
                fallback_logged_ = true;
                wchar_t what[96];
                wsprintfW(what, L"phone sent %ux%u, resampling to 1280x720", head.width, head.height);
                cam_log(what);
            }
            adopt_frame(io_.data() + sizeof(camera::ReadHeader), head.width, head.height);
            device_frame_ = false;
        }
        last_seq_ = head.sequence;
        return true;
    }

    // The phone's camera can fall back to 480p; Windows was promised 720p. Resample NV12 with
    // nearest neighbours through index tables built once per source size: one table lookup a
    // pixel instead of a 64-bit divide a pixel.
    void build_maps(uint32_t sw, uint32_t sh) {
        xmap_.resize(kFrameWidth);
        for (uint32_t x = 0; x < kFrameWidth; ++x)
            xmap_[x] = static_cast<uint16_t>(std::min(sw - 1, uint32_t(uint64_t(x) * sw / kFrameWidth)));
        ymap_.resize(kFrameHeight);
        for (uint32_t y = 0; y < kFrameHeight; ++y)
            ymap_[y] = static_cast<uint16_t>(std::min(sh - 1, uint32_t(uint64_t(y) * sh / kFrameHeight)));
        const uint32_t scw = std::max(1u, sw / 2), sch = std::max(1u, sh / 2);
        const uint32_t dcw = kFrameWidth / 2, dch = kFrameHeight / 2;
        cxmap_.resize(dcw);
        for (uint32_t x = 0; x < dcw; ++x)
            cxmap_[x] = static_cast<uint16_t>(2 * std::min(scw - 1, uint32_t(uint64_t(x) * scw / dcw)));
        cymap_.resize(dch);
        for (uint32_t y = 0; y < dch; ++y)
            cymap_[y] = static_cast<uint16_t>(std::min(sch - 1, uint32_t(uint64_t(y) * sch / dch)));
        map_sw_ = sw;
        map_sh_ = sh;
    }

    void adopt_frame(const uint8_t* src, uint32_t sw, uint32_t sh) {
        if (sw != map_sw_ || sh != map_sh_) build_maps(sw, sh);
        uint8_t* dst = frame_.data();
        for (uint32_t y = 0; y < kFrameHeight; ++y) {
            const uint8_t* srow = src + size_t(ymap_[y]) * sw;
            uint8_t* drow = dst + size_t(y) * kFrameWidth;
            for (uint32_t x = 0; x < kFrameWidth; ++x) drow[x] = srow[xmap_[x]];
        }
        const uint8_t* suv = src + size_t(sw) * sh;
        uint8_t* duv = dst + size_t(kFrameWidth) * kFrameHeight;
        for (uint32_t y = 0; y < kFrameHeight / 2; ++y) {
            const uint8_t* srow = suv + size_t(cymap_[y]) * sw;
            uint8_t* drow = duv + size_t(y) * kFrameWidth;
            for (uint32_t x = 0; x < kFrameWidth / 2; ++x) {
                const uint16_t sx = cxmap_[x];
                drow[2 * x] = srow[sx];
                drow[2 * x + 1] = srow[sx + 1];
            }
        }
    }

    HRESULT deliver_locked(IUnknown* token) {
        IMFMediaBuffer* buffer = nullptr;
        HRESULT hr = MFCreate2DMediaBuffer(kFrameWidth, kFrameHeight, 0x3231564E /* 'NV12' */, FALSE, &buffer);
        if (FAILED(hr)) return hr;
        IMF2DBuffer2* buffer2d = nullptr;
        hr = buffer->QueryInterface(__uuidof(IMF2DBuffer2), reinterpret_cast<void**>(&buffer2d));
        if (FAILED(hr)) {
            buffer->Release();
            return hr;
        }
        BYTE* scan0 = nullptr;
        LONG pitch = 0;
        BYTE* start = nullptr;
        DWORD length = 0;
        hr = buffer2d->Lock2DSize(MF2DBuffer_LockFlags_Write, &scan0, &pitch, &start, &length);
        if (SUCCEEDED(hr)) {
            const uint8_t* src = device_frame_ ? io_.data() + sizeof(camera::ReadHeader) : frame_.data();
            const ptrdiff_t step = pitch;
            if (step == ptrdiff_t(kFrameWidth)) {
                memcpy(scan0, src, kFrameBytes);  // contiguous buffer: one copy for luma and chroma
            } else {
                for (uint32_t row = 0; row < kFrameHeight; ++row)
                    memcpy(scan0 + step * row, src + size_t(kFrameWidth) * row, kFrameWidth);
                const uint8_t* src_uv = src + size_t(kFrameWidth) * kFrameHeight;
                BYTE* dst_uv = scan0 + step * kFrameHeight;
                for (uint32_t row = 0; row < kFrameHeight / 2; ++row)
                    memcpy(dst_uv + step * row, src_uv + size_t(kFrameWidth) * row, kFrameWidth);
            }
            buffer2d->Unlock2D();
            buffer->SetCurrentLength(kFrameBytes);
        }
        buffer2d->Release();
        if (FAILED(hr)) {
            buffer->Release();
            return hr;
        }

        IMFSample* sample = nullptr;
        hr = MFCreateSample(&sample);
        if (FAILED(hr)) {
            buffer->Release();
            return hr;
        }
        sample->AddBuffer(buffer);
        buffer->Release();
        sample->SetSampleTime(MFGetSystemTime());
        sample->SetSampleDuration(333333);  // 30 fps in 100 ns units
        if (token) sample->SetUnknown(MFSampleExtension_Token, token);
        hr = events_->QueueEventParamUnk(MEMediaSample, GUID_NULL, S_OK, sample);
        sample->Release();
        return hr;
    }

    CRITICAL_SECTION lock_;
    IMFMediaEventQueue* events_ = nullptr;
    IMFStreamDescriptor* descriptor_ = nullptr;
    PntCameraSource* source_ = nullptr;
    HANDLE device_ = INVALID_HANDLE_VALUE;
    bool active_ = false;
    bool delivered_ = false;
    bool device_frame_ = false;  // io_ holds the newest 720p frame
    bool read_failed_ = false;
    bool fallback_logged_ = false;
    bool front_ = true;
    bool torch_ = false;
    bool flash_ = false;
    uint32_t sides_ = 0;
    int status_poll_ = 0;
    uint32_t last_seq_ = 0;
    uint32_t map_sw_ = 0, map_sh_ = 0;
    std::vector<uint16_t> xmap_, ymap_, cxmap_, cymap_;
    std::vector<uint8_t> frame_;
    std::vector<uint8_t> io_;
};

class PntCameraSource final : public Object<IMFMediaSource2, IMFGetService, IKsControl, IMFRealTimeClientEx, IMFActivate> {
public:
    PntCameraSource() { InitializeCriticalSection(&lock_); }
    ~PntCameraSource() override {
        if (stream_) {
            stream_->detach_source();
            stream_->shutdown();
            stream_->Release();
        }
        if (events_) events_->Release();
        if (attrs_) attrs_->Release();
        DeleteCriticalSection(&lock_);
    }

    HRESULT init() {
        HRESULT hr = MFCreateEventQueue(&events_);
        if (FAILED(hr)) return hr;
        hr = MFCreateAttributes(&attrs_, 10);
        if (FAILED(hr)) {
            cam_log(L"MFCreateAttributes failed", hr, true);
            return hr;
        }
        attrs_->SetUINT32(MF_SA_D3D_AWARE, FALSE);
        attrs_->SetUINT32(MF_SA_D3D11_AWARE, FALSE);
        attrs_->SetUINT32(PNT_MF_VIRTUALCAMERA_PROVIDE_ASSOCIATED_CAMERA_SOURCES, 1);
        attrs_->SetGUID(MFT_TRANSFORM_CLSID_Attribute, PNT_CAMERA_CLSID);
        hr = add_sensor_profiles();
        const bool profiles = SUCCEEDED(hr);
        if (!profiles) cam_log(L"sensor profiles unavailable", hr, true);
        stream_ = new (std::nothrow) PntCameraStream(this);
        if (!stream_) return E_OUTOFMEMORY;
        hr = stream_->init();
        if (FAILED(hr)) {
            cam_log(L"stream init failed", hr, true);
            stream_->Release();
            stream_ = nullptr;
        } else {
            cam_log(profiles ? L"source ready" : L"source ready without sensor profiles");
        }
        return hr;
    }

    // The frame server will not enumerate a virtual camera that has no sensor profile collection.
    // Both profiles carry the same single 720p NV12 format; they only exist so the camera passes
    // validation. mfsensorgroup.dll is left loaded: the collection's code lives in it.
    HRESULT add_sensor_profiles() {
        HMODULE group = LoadLibraryW(L"mfsensorgroup.dll");
        if (!group) return HRESULT_FROM_WIN32(GetLastError());
        using CreateCollectionFn = HRESULT(WINAPI*)(IMFSensorProfileCollection**);
        using CreateProfileFn = HRESULT(WINAPI*)(REFGUID, UINT32, LPCWSTR, IMFSensorProfile**);
        auto create_collection = reinterpret_cast<CreateCollectionFn>(
            reinterpret_cast<void*>(GetProcAddress(group, "MFCreateSensorProfileCollection")));
        auto create_profile = reinterpret_cast<CreateProfileFn>(
            reinterpret_cast<void*>(GetProcAddress(group, "MFCreateSensorProfile")));
        if (!create_collection || !create_profile) return HRESULT_FROM_WIN32(ERROR_PROC_NOT_FOUND);
        IMFSensorProfileCollection* collection = nullptr;
        HRESULT hr = create_collection(&collection);
        if (FAILED(hr) || !collection) return FAILED(hr) ? hr : E_FAIL;
        auto add = [&](REFGUID type, LPCWSTR filter) -> HRESULT {
            IMFSensorProfile* profile = nullptr;
            HRESULT r = create_profile(type, 0, nullptr, &profile);
            if (SUCCEEDED(r) && profile) {
                r = profile->AddProfileFilter(0, filter);
                if (SUCCEEDED(r)) r = collection->AddProfile(profile);
                profile->Release();
            }
            return r;
        };
        hr = add(PNT_KSCAMERAPROFILE_LEGACY, L"((RES==;FRT<=30,1;SUT==))");
        if (SUCCEEDED(hr)) hr = add(PNT_KSCAMERAPROFILE_HIGHFRAMERATE, L"((RES==;FRT==;SUT==))");
        if (SUCCEEDED(hr)) hr = attrs_->SetUnknown(PNT_DEVICEMFT_SENSORPROFILE_COLLECTION, collection);
        collection->Release();
        return hr;
    }

    void* find(REFIID id) override {
        if (IsEqualIID(id, __uuidof(IMFMediaSource2)) || IsEqualIID(id, __uuidof(IMFMediaSourceEx)) ||
            IsEqualIID(id, __uuidof(IMFMediaSource)) || IsEqualIID(id, __uuidof(IMFMediaEventGenerator)))
            return static_cast<IMFMediaSource2*>(this);
        if (IsEqualIID(id, __uuidof(IMFGetService))) return static_cast<IMFGetService*>(this);
        if (IsEqualIID(id, __uuidof(IKsControl))) return static_cast<IKsControl*>(this);
        if (IsEqualIID(id, __uuidof(IMFRealTimeClientEx))) return static_cast<IMFRealTimeClientEx*>(this);
        if (IsEqualIID(id, __uuidof(IMFActivate))) return static_cast<IMFActivate*>(this);
        if (IsEqualIID(id, __uuidof(IMFAttributes))) return static_cast<IMFActivate*>(this);
        return nullptr;
    }

    // IMFActivate: the frame server creates this class and activates the source out of it, as
    // Windows' own virtual camera sources do.
    HRESULT STDMETHODCALLTYPE ActivateObject(REFIID id, void** out) override {
        if (!out) return E_POINTER;
        cam_log(L"ActivateObject");
        return QueryInterface(id, out);
    }
    HRESULT STDMETHODCALLTYPE ShutdownObject() override { return S_OK; }
    HRESULT STDMETHODCALLTYPE DetachObject() override { return S_OK; }

    // IMFAttributes (IMFActivate is one): the source's own store, the same one GetSourceAttributes
    // returns, so what the frame server sets or reads on the activator is seen there too.
    HRESULT STDMETHODCALLTYPE GetItem(REFGUID k, PROPVARIANT* v) override { return attrs_ ? attrs_->GetItem(k, v) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetItemType(REFGUID k, MF_ATTRIBUTE_TYPE* t) override { return attrs_ ? attrs_->GetItemType(k, t) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE CompareItem(REFGUID k, REFPROPVARIANT v, WINBOOL* r) override { return attrs_ ? attrs_->CompareItem(k, v, r) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE Compare(IMFAttributes* a, MF_ATTRIBUTES_MATCH_TYPE m, WINBOOL* r) override { return attrs_ ? attrs_->Compare(a, m, r) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetUINT32(REFGUID k, UINT32* v) override { return attrs_ ? attrs_->GetUINT32(k, v) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetUINT64(REFGUID k, UINT64* v) override { return attrs_ ? attrs_->GetUINT64(k, v) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetDouble(REFGUID k, double* v) override { return attrs_ ? attrs_->GetDouble(k, v) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetGUID(REFGUID k, GUID* v) override { return attrs_ ? attrs_->GetGUID(k, v) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetStringLength(REFGUID k, UINT32* n) override { return attrs_ ? attrs_->GetStringLength(k, n) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetString(REFGUID k, LPWSTR s, UINT32 c, UINT32* n) override { return attrs_ ? attrs_->GetString(k, s, c, n) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetAllocatedString(REFGUID k, LPWSTR* s, UINT32* n) override { return attrs_ ? attrs_->GetAllocatedString(k, s, n) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetBlobSize(REFGUID k, UINT32* n) override { return attrs_ ? attrs_->GetBlobSize(k, n) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetBlob(REFGUID k, UINT8* b, UINT32 c, UINT32* n) override { return attrs_ ? attrs_->GetBlob(k, b, c, n) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetAllocatedBlob(REFGUID k, UINT8** b, UINT32* n) override { return attrs_ ? attrs_->GetAllocatedBlob(k, b, n) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetUnknown(REFGUID k, REFIID i, LPVOID* p) override { return attrs_ ? attrs_->GetUnknown(k, i, p) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE SetItem(REFGUID k, REFPROPVARIANT v) override { return attrs_ ? attrs_->SetItem(k, v) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE DeleteItem(REFGUID k) override { return attrs_ ? attrs_->DeleteItem(k) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE DeleteAllItems() override { return attrs_ ? attrs_->DeleteAllItems() : E_FAIL; }
    HRESULT STDMETHODCALLTYPE SetUINT32(REFGUID k, UINT32 v) override { return attrs_ ? attrs_->SetUINT32(k, v) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE SetUINT64(REFGUID k, UINT64 v) override { return attrs_ ? attrs_->SetUINT64(k, v) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE SetDouble(REFGUID k, double v) override { return attrs_ ? attrs_->SetDouble(k, v) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE SetGUID(REFGUID k, REFGUID v) override { return attrs_ ? attrs_->SetGUID(k, v) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE SetString(REFGUID k, LPCWSTR v) override { return attrs_ ? attrs_->SetString(k, v) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE SetBlob(REFGUID k, const UINT8* b, UINT32 n) override { return attrs_ ? attrs_->SetBlob(k, b, n) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE SetUnknown(REFGUID k, IUnknown* v) override { return attrs_ ? attrs_->SetUnknown(k, v) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE LockStore() override { return attrs_ ? attrs_->LockStore() : E_FAIL; }
    HRESULT STDMETHODCALLTYPE UnlockStore() override { return attrs_ ? attrs_->UnlockStore() : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetCount(UINT32* n) override { return attrs_ ? attrs_->GetCount(n) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE GetItemByIndex(UINT32 i, GUID* k, PROPVARIANT* v) override { return attrs_ ? attrs_->GetItemByIndex(i, k, v) : E_FAIL; }
    HRESULT STDMETHODCALLTYPE CopyAllItems(IMFAttributes* d) override { return attrs_ ? attrs_->CopyAllItems(d) : E_FAIL; }

    // IMFMediaEventGenerator
    HRESULT STDMETHODCALLTYPE GetEvent(DWORD flags, IMFMediaEvent** event) override {
        return events_ ? events_->GetEvent(flags, event) : MF_E_SHUTDOWN;
    }
    HRESULT STDMETHODCALLTYPE BeginGetEvent(IMFAsyncCallback* callback, IUnknown* state) override {
        return events_ ? events_->BeginGetEvent(callback, state) : MF_E_SHUTDOWN;
    }
    HRESULT STDMETHODCALLTYPE EndGetEvent(IMFAsyncResult* result, IMFMediaEvent** event) override {
        return events_ ? events_->EndGetEvent(result, event) : MF_E_SHUTDOWN;
    }
    HRESULT STDMETHODCALLTYPE QueueEvent(MediaEventType type, REFGUID extended, HRESULT status, const PROPVARIANT* value) override {
        return events_ ? events_->QueueEventParamVar(type, extended, status, value) : MF_E_SHUTDOWN;
    }

    // IMFMediaSource
    HRESULT STDMETHODCALLTYPE GetCharacteristics(DWORD* out) override {
        if (!out) return E_POINTER;
        *out = MFMEDIASOURCE_IS_LIVE;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE CreatePresentationDescriptor(IMFPresentationDescriptor** out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        IMFStreamDescriptor* descriptor = nullptr;
        HRESULT hr = stream_ ? stream_->GetStreamDescriptor(&descriptor) : MF_E_SHUTDOWN;
        if (FAILED(hr)) return hr;
        IMFStreamDescriptor* descriptors[] = {descriptor};
        IMFPresentationDescriptor* presentation = nullptr;
        hr = MFCreatePresentationDescriptor(1, descriptors, &presentation);
        descriptor->Release();
        if (FAILED(hr)) return hr;
        hr = presentation->SelectStream(0);
        if (FAILED(hr)) {
            presentation->Release();
            return hr;
        }
        *out = presentation;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE Start(IMFPresentationDescriptor*, const GUID*, const PROPVARIANT* position) override {
        EnterCriticalSection(&lock_);
        if (state_ == State::Shutdown) {
            LeaveCriticalSection(&lock_);
            return MF_E_SHUTDOWN;
        }
        state_ = State::Started;
        if (!events_ || !stream_) {
            LeaveCriticalSection(&lock_);
            return MF_E_SHUTDOWN;
        }
        cam_log(L"source Start");
        stream_->set_active(true);
        HRESULT hr = events_->QueueEventParamUnk(MENewStream, GUID_NULL, S_OK, static_cast<IMFMediaStream*>(stream_));
        if (SUCCEEDED(hr)) hr = events_->QueueEventParamVar(MESourceStarted, GUID_NULL, S_OK, position);
        if (SUCCEEDED(hr)) hr = stream_->fire_started(position);
        if (FAILED(hr)) cam_log(L"source Start events failed", hr, true);
        LeaveCriticalSection(&lock_);
        return hr;
    }
    HRESULT STDMETHODCALLTYPE Stop() override {
        EnterCriticalSection(&lock_);
        if (state_ == State::Shutdown) {
            LeaveCriticalSection(&lock_);
            return MF_E_SHUTDOWN;
        }
        state_ = State::Stopped;
        if (stream_) {
            stream_->set_active(false);
            stream_->note_stopped();
        }
        if (events_) events_->QueueEventParamVar(MESourceStopped, GUID_NULL, S_OK, nullptr);
        LeaveCriticalSection(&lock_);
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE Pause() override { return MF_E_INVALID_STATE_TRANSITION; }
    HRESULT STDMETHODCALLTYPE Shutdown() override {
        EnterCriticalSection(&lock_);
        if (state_ == State::Shutdown) {
            LeaveCriticalSection(&lock_);
            return S_OK;
        }
        state_ = State::Shutdown;
        if (events_) events_->Shutdown();
        if (stream_) {
            stream_->set_active(false);
            stream_->shutdown();
            stream_->detach_source();
        }
        LeaveCriticalSection(&lock_);
        return S_OK;
    }

    // IMFMediaSourceEx
    HRESULT STDMETHODCALLTYPE GetSourceAttributes(IMFAttributes** out) override {
        if (!out) return E_POINTER;
        *out = attrs_;
        if (attrs_) attrs_->AddRef();
        return attrs_ ? S_OK : MF_E_SHUTDOWN;
    }
    HRESULT STDMETHODCALLTYPE GetStreamAttributes(DWORD stream_id, IMFAttributes** out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        if (stream_id != 0) return MF_E_INVALIDSTREAMNUMBER;
        IMFAttributes* attributes = nullptr;
        HRESULT hr = MFCreateAttributes(&attributes, 8);
        if (FAILED(hr)) return hr;
        attributes->SetGUID(PNT_DEVICESTREAM_STREAM_CATEGORY, PNT_PINNAME_VIDEO_CAPTURE);
        attributes->SetUINT32(PNT_DEVICESTREAM_STREAM_ID, stream_id);
        attributes->SetUINT32(PNT_DEVICESTREAM_FRAMESERVER_SHARED, 1);
        attributes->SetUINT32(PNT_DEVICESTREAM_ATTRIBUTE_FRAMESOURCE_TYPES, PNT_FRAMESOURCE_TYPES_COLOR);
        attributes->SetUINT32(MF_SA_D3D_AWARE, FALSE);
        attributes->SetUINT32(MF_SA_D3D11_AWARE, FALSE);
        *out = attributes;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE SetD3DManager(IUnknown*) override { return S_OK; }

    // IMFMediaSource2
    HRESULT STDMETHODCALLTYPE SetMediaType(DWORD stream_id, IMFMediaType* type) override {
        if (stream_id != 0 || !type) {
            cam_log(L"SetMediaType: bad stream or type");
            return MF_E_INVALIDSTREAMNUMBER;
        }
        GUID subtype{};
        if (FAILED(type->GetGUID(MF_MT_SUBTYPE, &subtype))) {
            cam_log(L"SetMediaType: no subtype");
            return MF_E_INVALIDMEDIATYPE;
        }
        UINT32 width = 0, height = 0;
        if (FAILED(MFGetAttributeSize(type, MF_MT_FRAME_SIZE, &width, &height))) {
            cam_log(L"SetMediaType: no frame size");
            return MF_E_INVALIDMEDIATYPE;
        }
        const bool ok = IsEqualGUID(subtype, MFVideoFormat_NV12) && width == kFrameWidth && height == kFrameHeight;
        if (!ok) {
            wchar_t what[128];
            wsprintfW(what, L"SetMediaType rejected: %ux%u subtype %08lX-%04X", width, height,
                      static_cast<unsigned long>(subtype.Data1), subtype.Data2);
            cam_log(what);
        }
        return ok ? S_OK : MF_E_INVALIDMEDIATYPE;
    }

    // IMFGetService
    HRESULT STDMETHODCALLTYPE GetService(REFGUID service, REFIID iid, LPVOID* out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        if ((IsEqualGUID(service, GUID_NULL) || IsEqualGUID(service, __uuidof(IKsControl))) &&
            IsEqualIID(iid, __uuidof(IKsControl)))
            return QueryInterface(iid, out);
        return MF_E_UNSUPPORTED_SERVICE;
    }

    // IKsControl: the pipeline routes camera controls through the source as well as the stream.
    HRESULT STDMETHODCALLTYPE KsProperty(PKSPROPERTY property, ULONG, LPVOID data, ULONG length, ULONG* written) override {
        if (!stream_) return HRESULT_FROM_WIN32(ERROR_SET_NOT_FOUND);
        return stream_->flash_property(property, data, length, written);
    }
    HRESULT STDMETHODCALLTYPE KsMethod(PKSMETHOD, ULONG, LPVOID, ULONG, ULONG*) override {
        return HRESULT_FROM_WIN32(ERROR_SET_NOT_FOUND);
    }
    HRESULT STDMETHODCALLTYPE KsEvent(PKSEVENT, ULONG, LPVOID, ULONG, ULONG*) override {
        return HRESULT_FROM_WIN32(ERROR_SET_NOT_FOUND);
    }

    // IMFRealTimeClientEx: no worker threads or work queue of our own.
    HRESULT STDMETHODCALLTYPE RegisterThreadsEx(DWORD* task_index, LPCWSTR, LONG) override {
        return task_index ? S_OK : E_POINTER;
    }
    HRESULT STDMETHODCALLTYPE UnregisterThreads() override { return S_OK; }
    HRESULT STDMETHODCALLTYPE SetWorkQueueEx(DWORD, LONG) override { return S_OK; }

private:
    enum class State { Stopped, Started, Shutdown };
    CRITICAL_SECTION lock_;
    State state_ = State::Stopped;
    IMFMediaEventQueue* events_ = nullptr;
    IMFAttributes* attrs_ = nullptr;
    PntCameraStream* stream_ = nullptr;
};

HRESULT STDMETHODCALLTYPE PntCameraStream::GetMediaSource(IMFMediaSource** out) {
    if (!out) return E_POINTER;
    *out = nullptr;
    if (!source_) return MF_E_SHUTDOWN;
    return source_->QueryInterface(__uuidof(IMFMediaSource), reinterpret_cast<void**>(out));
}

class Factory final : public IClassFactory {
public:
    Factory() { ++g_objects; }
    ~Factory() { --g_objects; }
    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID id, void** out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        if (IsEqualIID(id, IID_IUnknown) || IsEqualIID(id, IID_IClassFactory)) {
            *out = static_cast<IClassFactory*>(this);
            AddRef();
            return S_OK;
        }
        return E_NOINTERFACE;
    }
    ULONG STDMETHODCALLTYPE AddRef() override { return ++refs_; }
    ULONG STDMETHODCALLTYPE Release() override {
        ULONG n = --refs_;
        if (!n) delete this;
        return n;
    }
    HRESULT STDMETHODCALLTYPE CreateInstance(IUnknown* outer, REFIID id, void** out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        if (outer) return CLASS_E_NOAGGREGATION;
        auto* source = new (std::nothrow) PntCameraSource();
        if (!source) return E_OUTOFMEMORY;
        HRESULT hr = source->init();
        if (SUCCEEDED(hr)) hr = source->QueryInterface(id, out);
        source->Release();
        return hr;
    }
    HRESULT STDMETHODCALLTYPE LockServer(WINBOOL lock) override {
        lock ? ++g_objects : --g_objects;
        return S_OK;
    }

private:
    std::atomic<ULONG> refs_{1};
};

}  // namespace

extern "C" HRESULT WINAPI PntGetClassObject(REFCLSID cls, REFIID id, void** out) {
    if (!out) return E_POINTER;
    *out = nullptr;
    if (!IsEqualCLSID(cls, PNT_CAMERA_CLSID)) return CLASS_E_CLASSNOTAVAILABLE;
    auto* factory = new (std::nothrow) Factory();
    if (!factory) return E_OUTOFMEMORY;
    HRESULT hr = factory->QueryInterface(id, out);
    factory->Release();
    return hr;
}

extern "C" HRESULT WINAPI PntCanUnloadNow() { return g_objects.load() ? S_FALSE : S_OK; }
