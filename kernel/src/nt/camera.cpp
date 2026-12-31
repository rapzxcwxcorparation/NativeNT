// The camera device. The Windows virtual camera opens \Device\PntCamera and asks for frames; the
// process with the phone's camera (driver/camera) writes them into a ring of slots in memory the
// session shares, and the host starts that process when a reader asks for the stream.
#include "camera.hpp"

#include <linux/futex.h>
#include <sys/mman.h>
#include <sys/syscall.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <cstring>

#include "../../../driver/common/camera.hpp"
#include "../win32k/session.hpp"
#include "../win32k/window.hpp"

namespace pn {
namespace {

using camera::ConfigureRequest, camera::ReadHeader, camera::Shared, camera::Slot, camera::StartRequest, camera::Status;

Shared* shared() {
    static Shared* s = [] {
        void* p = mmap(nullptr, camera::kSize, PROT_READ | PROT_WRITE, MAP_SHARED, win32k::kCameraFd, 0);
        return p == MAP_FAILED ? nullptr : static_cast<Shared*>(p);
    }();
    return s;
}

long futex(std::atomic<u32>& w, int op, u32 val, const timespec* ts = nullptr) {
    return syscall(SYS_futex, reinterpret_cast<u32*>(&w), op, val, ts, nullptr, 0);
}

}  // namespace

void camera_open(File&) {}

NTSTATUS camera_ioctl(File&, u32 code, u64 in, u32 in_len, u64 out, u32 out_len, u64& info) {
    Shared* all = shared();
    if (!all) return st::OBJECT_NAME_NOT_FOUND;
    switch (code) {
        case camera::kStart: {
            StartRequest r{};
            if (in && in_len) std::memcpy(&r, gp<void>(in), std::min<u32>(in_len, sizeof r));
            u32 w = r.width ? r.width : camera::kMaxWidth, h = r.height ? r.height : camera::kMaxHeight;
            if (w > camera::kMaxWidth) w = camera::kMaxWidth;
            if (h > camera::kMaxHeight) h = camera::kMaxHeight;
            all->want_width.store(w, std::memory_order_relaxed);
            all->want_height.store(h, std::memory_order_relaxed);
            all->want_front.store(r.front ? 1u : 0u, std::memory_order_relaxed);
            all->want_torch.store(r.torch ? 1u : 0u, std::memory_order_relaxed);
            all->error.store(camera::kOk, std::memory_order_relaxed);
            all->asks.fetch_add(1, std::memory_order_acq_rel);
            if (!all->wanted.exchange(1)) win32k::display().ev.notify_all();
            return st::SUCCESS;
        }
        case camera::kConfigure: {
            ConfigureRequest r{};
            if (in && in_len) std::memcpy(&r, gp<void>(in), std::min<u32>(in_len, sizeof r));
            all->want_front.store(r.front ? 1u : 0u, std::memory_order_relaxed);
            all->want_torch.store(r.torch ? 1u : 0u, std::memory_order_relaxed);
            return st::SUCCESS;
        }
        case camera::kStop:
            all->wanted.store(0, std::memory_order_release);
            return st::SUCCESS;
        case camera::kStatus: {
            if (out_len < sizeof(Status)) return st::BUFFER_TOO_SMALL;
            *gp<Status>(out) = {all->wanted.load(std::memory_order_relaxed), all->width.load(std::memory_order_relaxed),
                                all->height.load(std::memory_order_relaxed), all->error.load(std::memory_order_relaxed),
                                all->sequence.load(std::memory_order_relaxed), all->pid.load(std::memory_order_relaxed),
                                all->want_front.load(std::memory_order_relaxed),
                                all->want_torch.load(std::memory_order_relaxed),
                                all->torch_available.load(std::memory_order_relaxed),
                                all->torch_on.load(std::memory_order_relaxed),
                                all->sides.load(std::memory_order_relaxed)};
            info = sizeof(Status);
            return st::SUCCESS;
        }
        case camera::kRead: {
            ReadHeader h{};
            if (in && in_len) std::memcpy(&h, gp<void>(in), std::min<u32>(in_len, sizeof h));
            if (out_len < sizeof(ReadHeader)) return st::BUFFER_TOO_SMALL;
            auto fresh = [&](u32 seq) { return seq != 0 && seq != h.sequence; };
            u32 seq = all->sequence.load(std::memory_order_acquire);
            for (int wait = 0; wait < 2 && !fresh(seq); ++wait) {
                u32 seen = all->tick.load(std::memory_order_acquire);
                timespec ts{0, 50'000'000};
                futex(all->tick, FUTEX_WAIT, seen, &ts);
                seq = all->sequence.load(std::memory_order_acquire);
            }
            if (!fresh(seq)) return st::NO_MORE_ENTRIES;
            for (int attempt = 0; attempt < 4; ++attempt) {
                u32 index = all->latest.load(std::memory_order_acquire) % camera::kSlots;
                Slot& slot = all->slots[index];
                u32 before = slot.seq.load(std::memory_order_acquire);
                if (before & 1) continue;
                if (before / 2 != seq) {
                    seq = all->sequence.load(std::memory_order_acquire);
                    if (!fresh(seq)) return st::NO_MORE_ENTRIES;
                    continue;
                }
                const u32 w = slot.width.load(std::memory_order_relaxed), ht = slot.height.load(std::memory_order_relaxed);
                if (!w || !ht || w > camera::kMaxWidth || ht > camera::kMaxHeight) return st::INVALID_DEVICE_REQUEST;
                const u64 bytes = u64(w) * ht * 3 / 2;
                if (out_len < sizeof(ReadHeader) + bytes) return st::BUFFER_TOO_SMALL;
                const ReadHeader head{w, ht, seq, 0};
                std::memcpy(gp<void>(out), &head, sizeof(ReadHeader));
                std::memcpy(gp<u8>(out) + sizeof(ReadHeader), camera::slot_data(all, index), bytes);
                const u32 after = slot.seq.load(std::memory_order_acquire);
                if (before == after) {
                    info = sizeof(ReadHeader) + bytes;
                    return st::SUCCESS;
                }
            }
            return st::NO_MORE_ENTRIES;
        }
    }
    return st::INVALID_DEVICE_REQUEST;
}

}  // namespace pn
