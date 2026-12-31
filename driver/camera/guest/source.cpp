// The media source Windows' camera frame server loads for the ForHerNT virtual camera. It reads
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

class PntCameraSource;

class PntCameraStream final : public Object<IMFMediaStream2, IKsControl> {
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
        return nullptr;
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
            if (SUCCEEDED(ensure_device_locked())) {
                camera::StartRequest ask{kFrameWidth, kFrameHeight, 1, 0};  // front camera
                DWORD got = 0;
                DeviceIoControl(device_, camera::kStart, &ask, sizeof ask, nullptr, 0, &got, nullptr);
            }
        } else {
            close_device_locked();
        }
        LeaveCriticalSection(&lock_);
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

    // IKsControl: the source has no kernel streaming properties.
    HRESULT STDMETHODCALLTYPE KsProperty(PKSPROPERTY, ULONG, LPVOID, ULONG, ULONG*) override {
        return HRESULT_FROM_WIN32(ERROR_SET_NOT_FOUND);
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
    }

    // Takes the newest frame from the device, if one is there within the device's short wait. A 720p
    // frame stays in io_ and goes from there into the sample, saving a copy; the phone's 480p
    // fallback is resampled into frame_. A failed read leaves io_ as it was, so the last frame can
    // still be delivered when the camera is slow.
    bool read_from_device_locked() {
        camera::ReadHeader ask{};
        ask.sequence = last_seq_;
        DWORD got = 0;
        if (!DeviceIoControl(device_, camera::kRead, &ask, sizeof ask, io_.data(), static_cast<DWORD>(io_.size()), &got, nullptr))
            return false;
        camera::ReadHeader head{};
        if (got < sizeof(camera::ReadHeader)) {
            device_frame_ = false;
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
            return false;
        }
        if (head.width == kFrameWidth && head.height == kFrameHeight) {
            device_frame_ = true;
        } else {
            adopt_frame(io_.data() + sizeof(camera::ReadHeader), head.width, head.height);
            device_frame_ = false;
        }
        last_seq_ = head.sequence;
        return true;
    }

    // The phone's camera can fall back to 480p; Windows was promised 720p. Resample NV12 with
    // nearest neighbours so every frame still fits the advertised media type.
    void adopt_frame(const uint8_t* src, uint32_t sw, uint32_t sh) {
        uint8_t* dst = frame_.data();
        for (uint32_t y = 0; y < kFrameHeight; ++y) {
            const uint32_t sy = std::min(sh - 1, uint32_t(uint64_t(y) * sh / kFrameHeight));
            const uint8_t* srow = src + size_t(sy) * sw;
            uint8_t* drow = dst + size_t(y) * kFrameWidth;
            for (uint32_t x = 0; x < kFrameWidth; ++x) drow[x] = srow[std::min(sw - 1, uint32_t(uint64_t(x) * sw / kFrameWidth))];
        }
        const uint32_t scw = std::max(1u, sw / 2), sch = std::max(1u, sh / 2);
        const uint32_t dcw = kFrameWidth / 2, dch = kFrameHeight / 2;
        const uint8_t* suv = src + size_t(sw) * sh;
        uint8_t* duv = dst + size_t(kFrameWidth) * kFrameHeight;
        for (uint32_t y = 0; y < dch; ++y) {
            const uint32_t sy = std::min(sch - 1, uint32_t(uint64_t(y) * sch / dch));
            const uint8_t* srow = suv + size_t(sy) * sw;
            uint8_t* drow = duv + size_t(y) * kFrameWidth;
            for (uint32_t x = 0; x < dcw; ++x) {
                const uint32_t sx = std::min(scw - 1, uint32_t(uint64_t(x) * scw / dcw));
                drow[2 * x] = srow[2 * sx];
                drow[2 * x + 1] = srow[2 * sx + 1];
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
            for (uint32_t row = 0; row < kFrameHeight; ++row)
                memcpy(scan0 + step * row, src + size_t(kFrameWidth) * row, kFrameWidth);
            const uint8_t* src_uv = src + size_t(kFrameWidth) * kFrameHeight;
            BYTE* dst_uv = scan0 + step * kFrameHeight;
            for (uint32_t row = 0; row < kFrameHeight / 2; ++row)
                memcpy(dst_uv + step * row, src_uv + size_t(kFrameWidth) * row, kFrameWidth);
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
    uint32_t last_seq_ = 0;
    std::vector<uint8_t> frame_;
    std::vector<uint8_t> io_;
};

class PntCameraSource final : public Object<IMFMediaSource2, IMFGetService, IKsControl, IMFRealTimeClientEx> {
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
        hr = MFCreateAttributes(&attrs_, 8);
        if (FAILED(hr)) return hr;
        attrs_->SetUINT32(MF_SA_D3D_AWARE, FALSE);
        attrs_->SetUINT32(MF_SA_D3D11_AWARE, FALSE);
        stream_ = new (std::nothrow) PntCameraStream(this);
        if (!stream_) return E_OUTOFMEMORY;
        hr = stream_->init();
        if (FAILED(hr)) {
            stream_->Release();
            stream_ = nullptr;
        }
        return hr;
    }

    void* find(REFIID id) override {
        if (IsEqualIID(id, __uuidof(IMFMediaSource2)) || IsEqualIID(id, __uuidof(IMFMediaSourceEx)) ||
            IsEqualIID(id, __uuidof(IMFMediaSource)) || IsEqualIID(id, __uuidof(IMFMediaEventGenerator)))
            return static_cast<IMFMediaSource2*>(this);
        if (IsEqualIID(id, __uuidof(IMFGetService))) return static_cast<IMFGetService*>(this);
        if (IsEqualIID(id, __uuidof(IKsControl))) return static_cast<IKsControl*>(this);
        if (IsEqualIID(id, __uuidof(IMFRealTimeClientEx))) return static_cast<IMFRealTimeClientEx*>(this);
        return nullptr;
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
        stream_->set_active(true);
        HRESULT hr = events_->QueueEventParamUnk(MENewStream, GUID_NULL, S_OK, static_cast<IMFMediaStream*>(stream_));
        if (SUCCEEDED(hr)) hr = events_->QueueEventParamVar(MESourceStarted, GUID_NULL, S_OK, position);
        if (SUCCEEDED(hr)) hr = stream_->fire_started(position);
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
        IMFAttributes* attributes = nullptr;
        HRESULT hr = MFCreateAttributes(&attributes, 8);
        if (FAILED(hr)) return hr;
        attributes->SetGUID(PNT_DEVICESTREAM_STREAM_CATEGORY, PNT_PINNAME_VIDEO_CAPTURE);
        attributes->SetUINT32(PNT_DEVICESTREAM_STREAM_ID, stream_id);
        attributes->SetUINT32(PNT_DEVICESTREAM_FRAMESERVER_SHARED, 1);
        attributes->SetUINT32(MF_SA_D3D_AWARE, FALSE);
        attributes->SetUINT32(MF_SA_D3D11_AWARE, FALSE);
        *out = attributes;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE SetD3DManager(IUnknown*) override { return S_OK; }

    // IMFMediaSource2
    HRESULT STDMETHODCALLTYPE SetMediaType(DWORD stream_id, IMFMediaType* type) override {
        if (stream_id != 0 || !type) return MF_E_INVALIDSTREAMNUMBER;
        GUID subtype{};
        if (FAILED(type->GetGUID(MF_MT_SUBTYPE, &subtype))) return MF_E_INVALIDMEDIATYPE;
        UINT32 width = 0, height = 0;
        if (FAILED(MFGetAttributeSize(type, MF_MT_FRAME_SIZE, &width, &height))) return MF_E_INVALIDMEDIATYPE;
        return IsEqualGUID(subtype, MFVideoFormat_NV12) && width == kFrameWidth && height == kFrameHeight ? S_OK : MF_E_INVALIDMEDIATYPE;
    }

    // IMFGetService
    HRESULT STDMETHODCALLTYPE GetService(REFGUID, REFIID, LPVOID* out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        return MF_E_UNSUPPORTED_SERVICE;
    }

    // IKsControl
    HRESULT STDMETHODCALLTYPE KsProperty(PKSPROPERTY, ULONG, LPVOID, ULONG, ULONG*) override {
        return HRESULT_FROM_WIN32(ERROR_SET_NOT_FOUND);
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
