// The process that has the phone's camera. The kernel starts it when a Windows program opens
// \Device\PntCamera (kernel/src/win32k/host.cpp), with the session's camera memory as descriptor 3.
// It opens the phone's camera with the NDK's Camera2 API, reads YUV frames and writes NV12 frames
// into the shared slots. When nothing wants it for a few seconds it ends by itself.
#include <android/native_window.h>
#include <camera/NdkCameraCaptureSession.h>
#include <camera/NdkCameraDevice.h>
#include <camera/NdkCameraError.h>
#include <camera/NdkCameraManager.h>
#include <camera/NdkCameraMetadata.h>
#include <camera/NdkCaptureRequest.h>
#include <media/NdkImage.h>
#include <media/NdkImageReader.h>

#include <fcntl.h>
#include <linux/futex.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/syscall.h>
#include <time.h>
#include <unistd.h>

#include <atomic>
#include <string>

#include "../common/camera.hpp"

using namespace camera;

namespace {

Shared* g_shared;

uint64_t now_ms() {
    timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return uint64_t(t.tv_sec) * 1000 + uint64_t(t.tv_nsec) / 1000000;
}

long futex(std::atomic<uint32_t>& w, int op, uint32_t val) {
    return syscall(SYS_futex, reinterpret_cast<uint32_t*>(&w), op, val, nullptr, nullptr, 0);
}

struct Engine {
    ACameraManager* manager = nullptr;
    ACameraDevice* device = nullptr;
    ACameraCaptureSession* session = nullptr;
    ACaptureSessionOutputContainer* outputs = nullptr;
    ACaptureSessionOutput* output = nullptr;
    ACameraOutputTarget* target = nullptr;
    ACaptureRequest* request = nullptr;
    AImageReader* reader = nullptr;
    ANativeWindow* window = nullptr;
    std::string id;
    int width = 0, height = 0;
    int orientation = 90;
    bool front = false;
    bool flash = false;
    bool torch = false;
    bool closing = false;
    std::atomic<bool> failed{false};
    std::atomic<int> error{0};
};

// YUV_420_888 to NV12, upright as the phone is held in landscape. The back sensor is taken to be
// mounted at 90 degrees and the front one at 270: the front's raw image is half a turn round and is
// mirrored, as a webcam shows it. A sensor mounted at 180 or 270 degrees (the ones whose raw image
// is upside down in landscape) is turned half a turn; one at 0 or 90 is already upright.
bool convert(AImage* image, uint8_t* out, int32_t w, int32_t h, const Engine& e) {
    uint8_t *y = nullptr, *u = nullptr, *v = nullptr;
    int yLen = 0, uLen = 0, vLen = 0;
    if (AImage_getPlaneData(image, 0, &y, &yLen) != AMEDIA_OK || !y ||
        AImage_getPlaneData(image, 1, &u, &uLen) != AMEDIA_OK || !u ||
        AImage_getPlaneData(image, 2, &v, &vLen) != AMEDIA_OK || !v)
        return false;
    int32_t yStride = 0, uStride = 0, vStride = 0, uPixel = 1, vPixel = 1;
    if (AImage_getPlaneRowStride(image, 0, &yStride) != AMEDIA_OK ||
        AImage_getPlaneRowStride(image, 1, &uStride) != AMEDIA_OK ||
        AImage_getPlaneRowStride(image, 2, &vStride) != AMEDIA_OK ||
        AImage_getPlanePixelStride(image, 1, &uPixel) != AMEDIA_OK ||
        AImage_getPlanePixelStride(image, 2, &vPixel) != AMEDIA_OK)
        return false;
    if (yStride <= 0 || uStride <= 0 || vStride <= 0 || uPixel <= 0 || vPixel <= 0) return false;
    const bool rot180 = e.orientation == 180 || e.orientation == 270;
    const bool flipX = e.front != rot180;
    const bool flipY = rot180;
    uint8_t* dstY = out;
    for (int32_t row = 0; row < h; ++row) {
        const int32_t sy = flipY ? h - 1 - row : row;
        const uint8_t* src = y + size_t(sy) * yStride;
        uint8_t* dst = dstY + size_t(row) * w;
        if (!flipX) {
            memcpy(dst, src, size_t(w));
        } else {
            for (int32_t x = 0; x < w; ++x) dst[x] = src[w - 1 - x];
        }
    }
    const int32_t hw = w / 2, hh = h / 2;
    uint8_t* dstUV = out + size_t(w) * h;
    // Phones hand over YUV_420_888 as NV12 (U and V interleaved, V one byte after U), NV21 (the
    // other way round) or two planes. Those are the common ones; the rest go pixel by pixel.
    const bool nv12 = uPixel == 2 && vPixel == 2 && uStride >= w && vStride >= w;
    for (int32_t row = 0; row < hh; ++row) {
        const int32_t sy = flipY ? hh - 1 - row : row;
        const uint8_t* uRow = u + size_t(sy) * uStride;
        const uint8_t* vRow = v + size_t(sy) * vStride;
        uint8_t* dst = dstUV + size_t(row) * w;
        if (nv12 && vRow == uRow + 1) {
            if (!flipX) {
                memcpy(dst, uRow, size_t(w));
            } else {
                for (int32_t x = 0; x < hw; ++x) {
                    const uint8_t* s = uRow + 2 * (hw - 1 - x);
                    dst[2 * x] = s[0];
                    dst[2 * x + 1] = s[1];
                }
            }
        } else if (nv12 && vRow + 1 == uRow) {
            for (int32_t x = 0; x < hw; ++x) {
                const uint8_t* s = vRow + 2 * (flipX ? hw - 1 - x : x);
                dst[2 * x] = s[1];
                dst[2 * x + 1] = s[0];
            }
        } else if (uPixel == 1 && vPixel == 1) {
            if (!flipX) {
                for (int32_t x = 0; x < hw; ++x) {
                    dst[2 * x] = uRow[x];
                    dst[2 * x + 1] = vRow[x];
                }
            } else {
                for (int32_t x = 0; x < hw; ++x) {
                    const int32_t sx = hw - 1 - x;
                    dst[2 * x] = uRow[sx];
                    dst[2 * x + 1] = vRow[sx];
                }
            }
        } else if (!flipX) {
            for (int32_t x = 0; x < hw; ++x) {
                dst[2 * x] = uRow[size_t(x) * uPixel];
                dst[2 * x + 1] = vRow[size_t(x) * vPixel];
            }
        } else {
            for (int32_t x = 0; x < hw; ++x) {
                const int32_t sx = hw - 1 - x;
                dst[2 * x] = uRow[size_t(sx) * uPixel];
                dst[2 * x + 1] = vRow[size_t(sx) * vPixel];
            }
        }
    }
    return true;
}

void publish(Engine* e, AImage* image) {
    int32_t w = 0, h = 0;
    if (AImage_getWidth(image, &w) != AMEDIA_OK || AImage_getHeight(image, &h) != AMEDIA_OK) return;
    if (w <= 0 || h <= 0 || w > int(kMaxWidth) || h > int(kMaxHeight)) return;
    const uint32_t seq = g_shared->sequence.load(std::memory_order_relaxed) + 1;
    const uint32_t index = seq % kSlots;
    Slot& slot = g_shared->slots[index];
    slot.seq.store(seq * 2 + 1, std::memory_order_release);
    uint8_t* out = slot_data(g_shared, index);
    if (convert(image, out, w, h, *e)) {
        slot.width.store(uint32_t(w), std::memory_order_relaxed);
        slot.height.store(uint32_t(h), std::memory_order_relaxed);
        slot.seq.store(seq * 2 + 2, std::memory_order_release);
        g_shared->width.store(uint32_t(w), std::memory_order_relaxed);
        g_shared->height.store(uint32_t(h), std::memory_order_relaxed);
        g_shared->latest.store(index, std::memory_order_relaxed);
        g_shared->sequence.store(seq, std::memory_order_release);
        g_shared->tick.fetch_add(1, std::memory_order_release);
        futex(g_shared->tick, FUTEX_WAKE, 0x7FFFFFFF);
    } else {
        slot.seq.store(seq * 2 + 2, std::memory_order_release);
    }
}

void on_image(void* context, AImageReader* reader) {
    AImage* image = nullptr;
    if (AImageReader_acquireLatestImage(reader, &image) != AMEDIA_OK || !image) return;
    Engine* e = static_cast<Engine*>(context);
    if (!e->failed) publish(e, image);
    AImage_delete(image);
}

void on_disconnected(void* context, ACameraDevice*) {
    Engine* e = static_cast<Engine*>(context);
    if (e->closing) return;
    e->error.store(kInUse);
    e->failed.store(true);
}

void on_device_error(void* context, ACameraDevice*, int error) {
    Engine* e = static_cast<Engine*>(context);
    if (error == ERROR_CAMERA_IN_USE || error == ERROR_MAX_CAMERAS_IN_USE) e->error.store(kInUse);
    else if (error == ERROR_CAMERA_DISABLED) e->error.store(kDenied);
    else e->error.store(kFailed);
    if (!e->closing) e->failed.store(true);
}

void on_closed(void*, ACameraCaptureSession*) {}
void on_ready(void*, ACameraCaptureSession*) {}
void on_active(void*, ACameraCaptureSession*) {}

void close_stream(Engine& e) {
    if (e.reader) {
        AImageReader_ImageListener none{};
        AImageReader_setImageListener(e.reader, &none);
    }
    if (e.session) {
        ACameraCaptureSession_stopRepeating(e.session);
        ACameraCaptureSession_close(e.session);
        e.session = nullptr;
    }
    if (e.request) ACaptureRequest_free(e.request), e.request = nullptr;
    if (e.target) ACameraOutputTarget_free(e.target), e.target = nullptr;
    if (e.outputs) ACaptureSessionOutputContainer_free(e.outputs), e.outputs = nullptr;
    if (e.output) ACaptureSessionOutput_free(e.output), e.output = nullptr;
    if (e.reader) AImageReader_delete(e.reader), e.reader = nullptr;
    e.window = nullptr;
}

void close_device(Engine& e) {
    e.closing = true;
    close_stream(e);
    if (e.device) ACameraDevice_close(e.device), e.device = nullptr;
    if (e.manager) ACameraManager_delete(e.manager), e.manager = nullptr;
}

bool choose_camera(Engine& e, bool front) {
    ACameraIdList* ids = nullptr;
    if (ACameraManager_getCameraIdList(e.manager, &ids) != ACAMERA_OK || !ids) return false;
    bool found = false, haveFirst = false;
    std::string firstId;
    int firstOrient = 90, firstSide = -1;
    bool firstFlash = false;
    uint32_t sides = 0;
    for (int i = 0; i < ids->numCameras; ++i) {
        ACameraMetadata* meta = nullptr;
        if (ACameraManager_getCameraCharacteristics(e.manager, ids->cameraIds[i], &meta) != ACAMERA_OK || !meta) continue;
        ACameraMetadata_const_entry facing{}, orient{}, flash{};
        int side = -1, degrees = 90;
        bool hasFlash = false;
        if (ACameraMetadata_getConstEntry(meta, ACAMERA_LENS_FACING, &facing) == ACAMERA_OK && facing.count > 0)
            side = facing.data.u8[0];
        if (ACameraMetadata_getConstEntry(meta, ACAMERA_SENSOR_ORIENTATION, &orient) == ACAMERA_OK && orient.count > 0)
            degrees = orient.data.i32[0];
        if (ACameraMetadata_getConstEntry(meta, ACAMERA_FLASH_INFO_AVAILABLE, &flash) == ACAMERA_OK && flash.count > 0)
            hasFlash = flash.data.u8[0] != 0;
        ACameraMetadata_free(meta);
        if (side == ACAMERA_LENS_FACING_FRONT) sides |= 2;
        else if (side == ACAMERA_LENS_FACING_BACK) sides |= 1;
        if (!haveFirst) {
            firstId = ids->cameraIds[i];
            firstOrient = degrees;
            firstSide = side;
            firstFlash = hasFlash;
            haveFirst = true;
        }
        if (!found && side == (front ? ACAMERA_LENS_FACING_FRONT : ACAMERA_LENS_FACING_BACK)) {
            e.id = ids->cameraIds[i];
            e.orientation = degrees;
            e.front = side == ACAMERA_LENS_FACING_FRONT;
            e.flash = hasFlash;
            found = true;
        }
    }
    if (!found && haveFirst) {
        e.id = firstId;
        e.orientation = firstOrient;
        e.front = firstSide == ACAMERA_LENS_FACING_FRONT;
        e.flash = firstFlash;
        found = true;
    }
    ACameraManager_deleteCameraIdList(ids);
    if (found) {
        g_shared->sides.store(sides, std::memory_order_relaxed);
        g_shared->torch_available.store(e.flash && sides ? 1u : 0u, std::memory_order_relaxed);
    }
    return found;
}

bool config_matches(uint32_t want_w, uint32_t want_h, bool front) {
    uint32_t cw = g_shared->want_width.load(), ch = g_shared->want_height.load();
    if (cw != 1280 && cw != 640) cw = 1280, ch = 720;
    else if (cw == 640) ch = 480;
    else ch = 720;
    return cw == want_w && ch == want_h && (g_shared->want_front.load() != 0) == front;
}

// Opens the camera and streams into the shared slots for as long as it is wanted with this
// configuration. Returns kOk when it was stopped or asked for another configuration, or a camera::Error.
int run_camera(uint32_t want_w, uint32_t want_h, bool front) {
    Engine e;
    e.front = front;
    e.manager = ACameraManager_create();
    if (!e.manager) return kFailed;
    if (!choose_camera(e, front)) {
        close_device(e);
        return kNoCamera;
    }
    ACameraDevice_StateCallbacks deviceCallbacks{&e, on_disconnected, on_device_error};
    if (ACameraManager_openCamera(e.manager, e.id.c_str(), &deviceCallbacks, &e.device) != ACAMERA_OK || !e.device) {
        e.device = nullptr;
        close_device(e);
        return kInUse;
    }
    // The requested size, and the other of 720p and 480p when the first cannot be had.
    const uint32_t dims[2][2] = {{want_w, want_h}, {want_w == 1280 ? 640u : 1280u, want_w == 1280 ? 480u : 720u}};
    int last = kFailed;
    for (const auto& dim : dims) {
        if (!g_shared->wanted.load()) break;
        e.width = static_cast<int>(dim[0]);
        e.height = static_cast<int>(dim[1]);
        e.failed.store(false);
        if (AImageReader_new(e.width, e.height, AIMAGE_FORMAT_YUV_420_888, kSlots, &e.reader) != AMEDIA_OK || !e.reader) {
            e.reader = nullptr;
            last = kFailed;
            continue;
        }
        AImageReader_ImageListener listener{&e, on_image};
        AImageReader_setImageListener(e.reader, &listener);
        if (AImageReader_getWindow(e.reader, &e.window) != AMEDIA_OK || !e.window) {
            close_stream(e);
            last = kFailed;
            continue;
        }
        bool ok = ACaptureSessionOutputContainer_create(&e.outputs) == ACAMERA_OK &&
                  ACaptureSessionOutput_create(e.window, &e.output) == ACAMERA_OK &&
                  ACaptureSessionOutputContainer_add(e.outputs, e.output) == ACAMERA_OK &&
                  ACameraOutputTarget_create(e.window, &e.target) == ACAMERA_OK &&
                  ACameraDevice_createCaptureRequest(e.device, TEMPLATE_PREVIEW, &e.request) == ACAMERA_OK &&
                  ACaptureRequest_addTarget(e.request, e.target) == ACAMERA_OK;
        if (ok) {
            const int32_t aeOn = ACAMERA_CONTROL_AE_MODE_ON;
            ACaptureRequest_setEntry_i32(e.request, ACAMERA_CONTROL_AE_MODE, 1, &aeOn);
            const int32_t afVideo = ACAMERA_CONTROL_AF_MODE_CONTINUOUS_VIDEO;
            ACaptureRequest_setEntry_i32(e.request, ACAMERA_CONTROL_AF_MODE, 1, &afVideo);
            e.torch = g_shared->want_torch.load(std::memory_order_relaxed) != 0 && e.flash;
            const uint8_t flashMode = e.torch ? ACAMERA_FLASH_MODE_TORCH : ACAMERA_FLASH_MODE_OFF;
            ACaptureRequest_setEntry_u8(e.request, ACAMERA_FLASH_MODE, 1, &flashMode);
            ACameraCaptureSession_stateCallbacks sessionCallbacks{&e, on_closed, on_ready, on_active};
            ok = ACameraDevice_createCaptureSession(e.device, e.outputs, &sessionCallbacks, &e.session) == ACAMERA_OK &&
                 e.session &&
                 ACameraCaptureSession_setRepeatingRequest(e.session, nullptr, 1, &e.request, nullptr) == ACAMERA_OK;
        }
        if (!ok) {
            close_stream(e);
            last = kFailed;
            g_shared->torch_on.store(0, std::memory_order_relaxed);
            continue;
        }
        g_shared->width.store(static_cast<uint32_t>(e.width), std::memory_order_relaxed);
        g_shared->height.store(static_cast<uint32_t>(e.height), std::memory_order_relaxed);
        g_shared->error.store(kOk);
        g_shared->running.store(1);
        g_shared->torch_on.store(e.torch ? 1u : 0u, std::memory_order_relaxed);
        while (g_shared->wanted.load(std::memory_order_relaxed) && !e.failed.load()) {
            if (!config_matches(want_w, want_h, front)) break;
            const bool torch = g_shared->want_torch.load(std::memory_order_relaxed) != 0 && e.flash;
            if (torch != e.torch) {
                const uint8_t mode = torch ? ACAMERA_FLASH_MODE_TORCH : ACAMERA_FLASH_MODE_OFF;
                if (ACaptureRequest_setEntry_u8(e.request, ACAMERA_FLASH_MODE, 1, &mode) == ACAMERA_OK &&
                    ACameraCaptureSession_setRepeatingRequest(e.session, nullptr, 1, &e.request, nullptr) == ACAMERA_OK) {
                    e.torch = torch;
                    g_shared->torch_on.store(torch ? 1u : 0u, std::memory_order_relaxed);
                }
            }
            usleep(20000);
        }
        g_shared->running.store(0);
        g_shared->torch_on.store(0, std::memory_order_relaxed);
        g_shared->torch_available.store(e.flash ? 1u : 0u, std::memory_order_relaxed);
        last = e.failed.load() ? e.error.load() : kOk;
        close_stream(e);
        close_device(e);
        return last;
    }
    g_shared->torch_on.store(0, std::memory_order_relaxed);
    close_device(e);
    return last;
}

}  // namespace

int main() {
    signal(SIGPIPE, SIG_IGN);
    void* p = mmap(nullptr, kSize, PROT_READ | PROT_WRITE, MAP_SHARED, 3, 0);
    if (p == MAP_FAILED) return 1;
    g_shared = static_cast<Shared*>(p);
    for (Slot& s : g_shared->slots) s.seq.store(0);
    g_shared->latest.store(0);
    g_shared->sequence.store(0);
    g_shared->tick.store(0);
    g_shared->running.store(0);
    g_shared->width.store(0);
    g_shared->height.store(0);
    g_shared->torch_on.store(0);
    g_shared->error.store(kOk);
    g_shared->pid.store(static_cast<uint32_t>(getpid()));
    g_shared->alive.store(1);
    uint64_t idle_since = 0;
    int failures = 0;
    bool low = false;
    uint32_t tried_w = 0, tried_h = 0;
    bool tried_front = false;
    for (;;) {
        if (!g_shared->wanted.load()) {
            if (!idle_since) idle_since = now_ms();
            if (now_ms() - idle_since > 3000) break;
            usleep(20000);
            continue;
        }
        idle_since = 0;
        uint32_t want_w = g_shared->want_width.load(), want_h = g_shared->want_height.load();
        if (want_w != 1280 && want_w != 640) want_w = 1280, want_h = 720;
        else if (want_w == 640) want_h = 480;
        else want_h = 720;
        const bool front = g_shared->want_front.load() != 0;
        if (want_w != tried_w || want_h != tried_h || front != tried_front) {
            tried_w = want_w, tried_h = want_h, tried_front = front;
            failures = 0;
            low = false;
        }
        const uint32_t use_w = low ? 640 : want_w, use_h = low ? 480 : want_h;
        int r = run_camera(use_w, use_h, front);
        if (!g_shared->wanted.load()) continue;
        if (r == kOk) continue;  // stopped or asked for another configuration
        g_shared->error.store(static_cast<uint32_t>(r));
        g_shared->torch_on.store(0, std::memory_order_relaxed);
        if (r == kNoCamera || r == kDenied) g_shared->torch_available.store(0, std::memory_order_relaxed);
        if (++failures >= 2 && want_w == 1280) low = true;
        // Wait a moment before opening again, so a missing permission can be granted meanwhile.
        for (int i = 0; i < 50 && g_shared->wanted.load(); ++i) usleep(20000);
    }
    g_shared->running.store(0);
    g_shared->alive.store(0);
    g_shared->pid.store(0);
    return 0;
}
