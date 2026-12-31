// How the phone's camera gets to Windows programs. Three parts share this file: the kernel
// device \Device\PntCamera, the process that has Android's camera (driver/camera), and the
// Windows virtual camera that reads frames from the device (driver/camera/guest).
//
// The camera process writes NV12 frames into a ring of slots in memory the whole session
// shares. A reader takes the newest complete slot, checked against the slot's sequence, so
// a frame being overwritten is never copied half written.
#pragma once
#include <stdint.h>

namespace camera {

constexpr uint32_t kMaxWidth = 1280, kMaxHeight = 720;
constexpr uint32_t kFrameBytes = kMaxWidth * kMaxHeight * 3 / 2;
constexpr uint32_t kSlots = 3;      // about 4 MB in all: one being written, one newest, one read
constexpr uint32_t kHeader = 4096;
constexpr uint32_t kSlotStride = (kFrameBytes + 4095) & ~4095u;
constexpr uint64_t kSize = uint64_t(kHeader) + uint64_t(kSlots) * kSlotStride;

enum Error : uint32_t {
    kOk = 0,
    kNoCamera = 1,   // no camera of that side
    kInUse = 2,      // another program has it, or it would not open
    kDenied = 3,     // the user did not allow the camera
    kFailed = 4,     // the stream could not be set up
};

#ifndef _WIN32
}  // namespace camera
#include <atomic>
namespace camera {

struct Slot {
    std::atomic<uint32_t> seq;  // 2 * sequence + 1 while written, 2 * sequence + 2 when complete
    std::atomic<uint32_t> width, height;
};

struct Shared {
    std::atomic<uint32_t> tick;        // changes with every frame; what waiters wait on
    std::atomic<uint32_t> wanted;      // the camera process is to run
    std::atomic<uint32_t> alive;       // the camera process runs
    std::atomic<uint32_t> running;     // a reader has the stream started
    std::atomic<uint32_t> asks;        // each start: Android is asked for the camera again
    std::atomic<uint32_t> width, height;             // of the frames being written
    std::atomic<uint32_t> want_width, want_height;   // what the reader asked for
    std::atomic<uint32_t> want_front;                // 1: the side that faces the user
    std::atomic<uint32_t> want_torch;                // 1: the flash is to stay lit
    std::atomic<uint32_t> torch_available;           // the chosen camera has a flash unit
    std::atomic<uint32_t> torch_on;                  // the flash is lit as a torch now
    std::atomic<uint32_t> sides;                     // bit 0: back camera, bit 1: front camera
    std::atomic<uint32_t> sequence;                  // of the newest complete frame
    std::atomic<uint32_t> latest;                    // its slot
    std::atomic<uint32_t> error;                     // camera::Error
    std::atomic<uint32_t> pid;                       // of the camera process
    Slot slots[kSlots];
};
static_assert(sizeof(Shared) <= kHeader);

inline uint8_t* slot_data(Shared* s, uint32_t slot) {
    return reinterpret_cast<uint8_t*>(s) + kHeader + uint64_t(slot) * kSlotStride;
}
inline const uint8_t* slot_data(const Shared* s, uint32_t slot) {
    return reinterpret_cast<const uint8_t*>(s) + kHeader + uint64_t(slot) * kSlotStride;
}
#endif

// Requests to the device, as control codes: {Request} in, and frames or a Status out.
constexpr uint32_t code(uint32_t n) { return 0x00228000 | n << 2; }
constexpr uint32_t kStart = code(1);     // StartRequest in
constexpr uint32_t kStop = code(2);
constexpr uint32_t kRead = code(3);      // ReadHeader and NV12 out; only when there is a newer frame
constexpr uint32_t kStatus = code(4);    // Status out
constexpr uint32_t kConfigure = code(5); // ConfigureRequest in: change side or torch without asking Android again

struct StartRequest {
    uint32_t width, height;  // 0: what the camera offers, up to kMaxWidth x kMaxHeight
    uint32_t front;          // 1: front, 0: back
    uint32_t torch;          // 1: torch on, where the camera has a flash
};
struct ConfigureRequest {
    uint32_t front, torch;
};
struct ReadHeader {
    uint32_t width, height;
    uint32_t sequence;  // of the frame, not zero
    uint32_t reserved;
};
struct Status {
    uint32_t running, width, height, error, sequence, pid;
    uint32_t want_front, want_torch, torch_available, torch_on, sides;
};

}  // namespace camera
