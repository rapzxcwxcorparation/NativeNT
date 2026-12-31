// The process that has the system's audio. It mixes what the session's programs play into one stream
// and hands the microphone to those that record. The kernel starts it when a stream starts to run
// (kernel/src/win32k/host.cpp), with the session's sound memory as descriptor 3; when nothing has
// run for a while it ends by itself. The system's part is behind device.hpp: aaudio.cpp for Android,
// sdl.cpp for Linux, vsock.cpp for the Linux in the virtual machine on a Mac.
//
// POCKETNT_SOUND=file.wav writes what would be heard into a file instead, at the same speed.
#include <errno.h>
#include <linux/futex.h>
#include <math.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/syscall.h>
#include <time.h>
#include <unistd.h>

#include <algorithm>
#include <bit>
#include <memory>

#include "device.hpp"

using namespace sound;

Shared* g_shared;

namespace {

std::atomic<bool> g_failed{false};  // a stream broke off: open it anew

long futex(std::atomic<uint32_t>& w, int op, uint32_t val, const timespec* ts = nullptr) {
    return syscall(SYS_futex, reinterpret_cast<uint32_t*>(&w), op, val, ts, nullptr, 0);
}

float value(const std::atomic<uint32_t>& bits) { return std::bit_cast<float>(bits.load(std::memory_order_relaxed)); }

// The master stage leaves what is below the knee alone and bends louder peaks smoothly into 1, so
// that the extra loudness of the app's volume control does not turn into the crackle of hard clipping.
inline float soften(float x) {
    constexpr float knee = 0.85f, span = 1.0f - knee;
    float a = fabsf(x);
    if (!(a > knee)) return x;
    float y = knee + span * tanhf((a - knee) / span);
    return x < 0 ? -y : y;
}

}  // namespace

void ticked() {
    g_shared->tick.fetch_add(1);
    futex(g_shared->tick, FUTEX_WAKE, 0x7FFFFFFF);
}

void broke() {
    g_failed = true;
    g_shared->wake.fetch_add(1);
    futex(g_shared->wake, FUTEX_WAKE, 1);
}

void mix(Frame* out, uint32_t n) {
    memset(out, 0, n * sizeof(Frame));
    constexpr uint32_t mask = kRingFrames - 1;  // the ring has a power of two frames
    for (uint32_t i = 0; i < kStreams; ++i) {
        Stream& s = g_shared->streams[i];
        if (!s.pid || !s.running || s.recording) continue;
        uint64_t at = s.read, there = s.written;
        uint32_t k = there > at ? static_cast<uint32_t>(std::min<uint64_t>(n, there - at)) : 0;
        const Frame* ring = sound::ring(g_shared, i);
        float left = value(s.gain[0]), right = value(s.gain[1]), peak[2] = {};
        // Almost always the frames are one run of memory; only a ring wrap needs a second run.
        const uint32_t start = static_cast<uint32_t>(at) & mask, first = std::min(k, kRingFrames - start);
        const Frame* runs[2] = {ring + start, ring};
        const uint32_t counts[2] = {first, k - first};
        uint32_t done = 0;
        for (int part = 0; part < 2; ++part) {
            const Frame* f = runs[part];
            Frame* o = out + done;
            for (uint32_t j = 0; j < counts[part]; ++j) {
                o[j].left += f[j].left * left;
                o[j].right += f[j].right * right;
                peak[0] = std::max(peak[0], fabsf(f[j].left));
                peak[1] = std::max(peak[1], fabsf(f[j].right));
            }
            done += counts[part];
        }
        for (int c = 0; c < 2; ++c) s.peak[c] = std::bit_cast<uint32_t>(peak[c]);
        s.read.compare_exchange_strong(at, at + k);  // not if it was reset meanwhile
    }
    const float boost = value(g_shared->boost);
    const float gain = g_shared->mute ? 0 : value(g_shared->gain) * boost;
    float peak[2] = {};
    for (uint32_t j = 0; j < n; ++j) {
        out[j].left = soften(out[j].left * gain);
        out[j].right = soften(out[j].right * gain);
        peak[0] = std::max(peak[0], fabsf(out[j].left));
        peak[1] = std::max(peak[1], fabsf(out[j].right));
    }
    for (int c = 0; c < 2; ++c) g_shared->peak[c] = std::bit_cast<uint32_t>(peak[c]);
}

void record(const float* mono, uint32_t n) {
    for (uint32_t i = 0; i < kStreams; ++i) {
        Stream& s = g_shared->streams[i];
        if (!s.pid || !s.running || !s.recording) continue;
        uint64_t at = s.written;
        Frame* ring = sound::ring(g_shared, i);
        float gain = value(s.gain[0]), peak = 0;
        // Who does not fetch what was recorded loses the newest.
        uint32_t k = static_cast<uint32_t>(std::min<uint64_t>(n, kRingFrames - std::min<uint64_t>(at - s.read, kRingFrames)));
        const uint32_t start = static_cast<uint32_t>(at) & (kRingFrames - 1);
        for (uint32_t j = 0; j < k; ++j) {
            float v = mono ? mono[j] * gain : 0;
            peak = std::max(peak, fabsf(v));
            ring[(start + j) & (kRingFrames - 1)] = {v, v};
        }
        for (int c = 0; c < 2; ++c) s.peak[c] = std::bit_cast<uint32_t>(peak);
        s.written = at + k;
    }
}

namespace {

uint64_t now_ns() {
    timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return t.tv_sec * 1000000000ull + t.tv_nsec;
}

struct Wav {
    FILE* f = nullptr;
    uint32_t bytes = 0;
    explicit Wav(const char* path) : f(path ? fopen(path, "wb") : nullptr) { header(); }
    void header() {
        if (!f) return;
        struct {
            char riff[4] = {'R', 'I', 'F', 'F'};
            uint32_t size;
            char wave[8] = {'W', 'A', 'V', 'E', 'f', 'm', 't', ' '};
            uint32_t fmt = 16;
            uint16_t tag = 1, channels = 2;
            uint32_t rate = kRate, per_second = kRate * 4;
            uint16_t align = 4, bits = 16;
            char data[4] = {'d', 'a', 't', 'a'};
            uint32_t length;
        } h;
        h.size = 36 + bytes;
        h.length = bytes;
        fseek(f, 0, SEEK_SET);
        fwrite(&h, sizeof h, 1, f);
        fseek(f, 0, SEEK_END);
        fflush(f);
    }
    void add(const Frame* p, uint32_t n) {
        for (uint32_t i = 0; f && i < n; ++i) {
            int16_t v[2] = {static_cast<int16_t>(p[i].left * 32767), static_cast<int16_t>(p[i].right * 32767)};
            bytes += static_cast<uint32_t>(fwrite(v, 1, 4, f));
        }
    }
};

}  // namespace

int sound_main() {
    void* p = mmap(nullptr, kSize, PROT_READ | PROT_WRITE, MAP_SHARED, 3, 0);
    if (p == MAP_FAILED) return 1;
    g_shared = static_cast<Shared*>(p);
    signal(SIGPIPE, SIG_IGN);
    const char* file = getenv("POCKETNT_SOUND");
    Wav wav(file);
    g_shared->latency = 0;
    g_shared->wanted = 0;
    g_shared->alive = 1;
    std::unique_ptr<Device> out, in;
    uint64_t last_out = now_ns(), last_in = 0, last_look = 0, clock_at = now_ns(), retry_out = 0, retry_in = 0;
    for (;;) {
        uint32_t seen = g_shared->wake;
        uint64_t now = now_ns();
        bool plays = false, records = false;
        for (Stream& s : g_shared->streams) {
            uint32_t pid = s.pid;
            if (!pid) continue;
            if (now - last_look > 1000000000ull && kill(static_cast<pid_t>(pid), 0) != 0 && errno == ESRCH) {
                s.running = 0;
                s.pid.compare_exchange_strong(pid, 0);
                continue;
            }
            if (s.running) (s.recording ? records : plays) = true;
        }
        if (now - last_look > 1000000000ull) last_look = now;
        if (plays) last_out = now;
        if (records) last_in = now;
        if (g_failed.exchange(false)) out.reset(), in.reset();
        // The system's audio sleeps when nothing has played for some seconds.
        if (out && now - last_out > 3000000000ull) out.reset();
        if (in && now - last_in > 1000000000ull) in.reset();
        if (!file && plays && !out && now >= retry_out && !(out = open_device(false))) retry_out = now + 2000000000ull;
        if (!file && records && !in && now >= retry_in && !(in = open_device(true))) retry_in = now + 2000000000ull;
        if (!plays && !records && now - std::max(last_out, last_in) > 10000000000ull) {
            wav.header();
            g_shared->alive = 0;
            // Something may have started just now, and found this process alive.
            bool runs = false;
            for (Stream& s : g_shared->streams) runs |= s.pid && s.running;
            if (!runs) return 0;
            g_shared->alive = 1;
        }
        // Without a device the time still passes, for whoever plays or records.
        bool pace_out = plays && !out, pace_in = records && !in;
        if (pace_out || pace_in) {
            if (now > clock_at + 200000000ull) clock_at = now;
            while (clock_at <= now) {
                clock_at += uint64_t(kPeriod) * 1000000000 / kRate;
                Frame period[kPeriod];
                if (pace_out) mix(period, kPeriod), wav.add(period, kPeriod);
                if (pace_in) record(nullptr, kPeriod);
                ticked();
            }
            if (file) wav.header();
            timespec ts{0, static_cast<long>(clock_at - now_ns() < 20000000 ? clock_at - now_ns() : 1000000)};
            futex(g_shared->wake, FUTEX_WAIT, seen, &ts);
            continue;
        }
        timespec ts{0, 250000000};
        futex(g_shared->wake, FUTEX_WAIT, seen, &ts);
    }
}
