#include <jni.h>
#include <dlfcn.h>
#include <android/log.h>
#include <algorithm>
#include <atomic>
#include <cctype>
#include <cerrno>
#include <chrono>
#include <cstdint>
#include <cstring>
#include <limits>
#include <mutex>
#include <new>
#include <string>
#include <thread>
#include <vector>
#include <fcntl.h>
#include <poll.h>
#include <unistd.h>
#include <elf.h>
#include <link.h>
#include <cstdlib>

#include "../auris_native_bridge/loaded_image.h"

namespace {

// ---------------------------------------------------------------------------
// Bridge contract codes. ReferenceNativeBridge.nativePawsErrorText maps each
// of these to an exact string; every other code is reported as unknown.
// ---------------------------------------------------------------------------
constexpr jint PAWS_OK = 0;
constexpr jint PAWS_ERR_NOT_LOADED = -1;         // engine not loaded / invalid argument
constexpr jint PAWS_ERR_PIPE_CLOSED = -2;        // closed pipe
constexpr jint PAWS_ERR_OVERFLOW = -6;           // output buffer overflow
constexpr jint PAWS_ERR_STALE_GENERATION = -30;  // generation fence rejected the call
constexpr jint PAWS_ERR_NOT_WHOLE_FRAME = -31;   // positive read not a multiple of frameBytes
constexpr jint PAWS_ERR_VA_DRIFT = -40;          // VA drift / SHA-256 mismatch
constexpr jint PAWS_ERR_TIMEOUT = -50;           // read timeout

constexpr const char *TAG = "PAWS_PCM";

// PAWS PCM format enum values (see PawsAbi). PCM_FLOAT64 and raw DSD are
// rejected explicitly by nativePawsOpenInput.
constexpr jint PCM_S16 = 1;
constexpr jint PCM_S32 = 2;
constexpr jint PCM_FLOAT32 = 3;
constexpr jint PCM_FLOAT64 = 4;
constexpr jint PCM_S24_PACKED = 20;

constexpr size_t RING_BYTES = 1 << 22;       // 4 MiB input ring
constexpr size_t OUTPUT_CAP_BYTES = 1 << 20; // 1 MiB output array cap
constexpr int WRITE_POLL_MS = 1;             // 1 ms poll
constexpr auto MAX_WRITE_STALL = std::chrono::milliseconds(10000); // 10 s: Cc warm-up/flush

int bytesPerSample(jint pcmFormat) {
    switch (pcmFormat) {
        case PCM_S16: return 2;
        case PCM_S32: return 4;
        case PCM_FLOAT32: return 4;
        case PCM_S24_PACKED: return 3;
        default: return 0;
    }
}

// Dynamic 44-byte WAV header. 0xFFFFFFFF is treated as an unbounded stream by
// the vendor decoder, which then waits for a multi-second prebuffer before it
// starts. A finite (but effectively unlimited) size lets it start as soon as
// the first PCM blocks arrive; 0xFFFFFF00 is ~4.4 h at 48 kHz stereo float.
void buildWavHeader(uint8_t header[44], int sampleRate, int channels, jint pcmFormat) {
    const int sampleBytes = bytesPerSample(pcmFormat);
    const uint16_t formatTag = pcmFormat == PCM_FLOAT32 ? 3 : 1; // IEEE float32 vs integer PCM
    const uint16_t bits = static_cast<uint16_t>(sampleBytes * 8);
    const uint16_t blockAlign = static_cast<uint16_t>(channels * sampleBytes);
    const uint32_t rate = static_cast<uint32_t>(sampleRate);
    const uint32_t byteRate = rate * blockAlign;
    const uint32_t streamSize = 0xFFFFFF00U;
    std::memset(header, 0, 44);
    std::memcpy(header, "RIFF", 4);
    std::memcpy(header + 4, &streamSize, 4);
    std::memcpy(header + 8, "WAVEfmt ", 8);
    const uint32_t fmtSize = 16;
    std::memcpy(header + 16, &fmtSize, 4);
    std::memcpy(header + 20, &formatTag, 2);
    const uint16_t channelCount = static_cast<uint16_t>(channels);
    std::memcpy(header + 22, &channelCount, 2);
    std::memcpy(header + 24, &rate, 4);
    std::memcpy(header + 28, &byteRate, 4);
    std::memcpy(header + 32, &blockAlign, 2);
    std::memcpy(header + 34, &bits, 2);
    std::memcpy(header + 36, "data", 4);
    std::memcpy(header + 40, &streamSize, 4);
}

struct WriteResult {
    size_t bytes = 0;
    int error = 0;
    bool cancelled = false;
};

WriteResult writeAll(int fd, const uint8_t *data, size_t size,
                     const std::atomic<bool> *cancel) {
    WriteResult result;
    std::chrono::steady_clock::time_point stallStart{};
    while (result.bytes < size) {
        // cancel points at the input's running flag: cancellation is requested
        // when running goes false (close), not while the stream is live.
        if (cancel && !cancel->load(std::memory_order_acquire)) {
            result.cancelled = true;
            return result;
        }
        const ssize_t written = ::write(fd, data + result.bytes, size - result.bytes);
        if (written > 0) {
            result.bytes += static_cast<size_t>(written);
            stallStart = {};
            continue;
        }
        if (written == 0) {
            result.error = EIO;
            return result;
        }
        if (errno == EINTR) continue;
        if (errno != EAGAIN && errno != EWOULDBLOCK) {
            result.error = errno;
            return result;
        }

        const auto now = std::chrono::steady_clock::now();
        if (stallStart == std::chrono::steady_clock::time_point{}) stallStart = now;
        if (now - stallStart >= MAX_WRITE_STALL) {
            result.error = ETIMEDOUT;
            return result;
        }
        pollfd descriptor{fd, POLLOUT, 0};
        const int pollResult = ::poll(&descriptor, 1, WRITE_POLL_MS);
        if (pollResult < 0) {
            if (errno == EINTR) continue;
            result.error = errno;
            return result;
        }
        if (pollResult > 0 && (descriptor.revents & (POLLERR | POLLHUP | POLLNVAL))) {
            result.error = (descriptor.revents & POLLNVAL) ? EBADF : EPIPE;
            return result;
        }
    }
    return result;
}

bool validPcmFormat(int sampleRate, int channels, int sampleBytes) {
    if (sampleRate <= 0 || channels <= 0 || sampleBytes <= 0) return false;
    const uint64_t blockAlign = static_cast<uint64_t>(channels) * static_cast<uint64_t>(sampleBytes);
    const uint64_t byteRate = static_cast<uint64_t>(sampleRate) * blockAlign;
    return blockAlign <= std::numeric_limits<uint16_t>::max() &&
           byteRate <= std::numeric_limits<uint32_t>::max();
}

struct PawsInput {
    int readFd = -1;
    int writeFd = -1;
    std::atomic<jlong> generation{0};
    std::atomic<bool> running{false};
    std::atomic<int> writerError{0};
    std::atomic<size_t> head{0};
    std::atomic<size_t> tail{0};
    std::thread writer;
    std::vector<uint8_t> ring = std::vector<uint8_t>(RING_BYTES);

    ~PawsInput() { close(); }

    bool start(int sampleRate, int channels, jint pcmFormat) {
        const int sampleBytes = bytesPerSample(pcmFormat);
        if (!validPcmFormat(sampleRate, channels, sampleBytes)) return false;

        // An open creates a fresh PawsInput. Reset the SPSC cursors before the
        // writer can observe them so no bytes from a previous session are visible.
        head.store(0, std::memory_order_relaxed);
        tail.store(0, std::memory_order_relaxed);
        writerError.store(0, std::memory_order_relaxed);
        running.store(false, std::memory_order_relaxed);

        int descriptors[2] = {-1, -1};
        if (::pipe(descriptors) != 0) return false;
        readFd = descriptors[0];
        writeFd = descriptors[1];
        const int flags = ::fcntl(writeFd, F_GETFL, 0);
        if (flags < 0 || ::fcntl(writeFd, F_SETFL, flags | O_NONBLOCK) < 0) {
            closeDescriptors();
            return false;
        }

        uint8_t header[44];
        buildWavHeader(header, sampleRate, channels, pcmFormat);
        const WriteResult headerResult = writeAll(writeFd, header, sizeof(header), nullptr);
        if (headerResult.error != 0 || headerResult.bytes != sizeof(header)) {
            closeDescriptors();
            return false;
        }

        running.store(true, std::memory_order_release);
        try {
            writer = std::thread([this] {
                size_t cursor = 0;
                while (running.load(std::memory_order_acquire)) {
                    const size_t headValue = head.load(std::memory_order_acquire);
                    if (cursor == headValue) {
                        std::this_thread::yield();
                        continue;
                    }
                    const size_t available = headValue - cursor;
                    const size_t contiguous = std::min(available, RING_BYTES - (cursor % RING_BYTES));
                    const WriteResult result = writeAll(
                            writeFd, ring.data() + (cursor % RING_BYTES), contiguous, &running);
                    if (result.bytes > 0) {
                        cursor += result.bytes;
                        tail.store(cursor, std::memory_order_release);
                    }
                    if (result.error != 0) {
                        writerError.store(-result.error, std::memory_order_release);
                        running.store(false, std::memory_order_release);
                        break;
                    }
                    if (result.cancelled) break;
                }
            });
        } catch (...) {
            running.store(false, std::memory_order_release);
            closeDescriptors();
            return false;
        }
        return true;
    }

    // Single producer: only the audio thread calls produce for a session.
    int produce(const uint8_t *data, size_t size) {
        const int error = writerError.load(std::memory_order_acquire);
        if (error != 0) return error;
        if (!running.load(std::memory_order_acquire)) return -1;
        if (!data && size != 0) return -2;
        const size_t headValue = head.load(std::memory_order_relaxed);
        const size_t tailValue = tail.load(std::memory_order_acquire);
        const size_t available = RING_BYTES - (headValue - tailValue);
        const size_t count = std::min(size, available);
        if (count == 0) return 0;
        const size_t first = std::min(count, RING_BYTES - (headValue % RING_BYTES));
        std::memcpy(ring.data() + (headValue % RING_BYTES), data, first);
        if (count > first) std::memcpy(ring.data(), data + first, count - first);
        head.store(headValue + count, std::memory_order_release);
        return static_cast<int>(count);
    }

    void closeDescriptors() {
        if (readFd >= 0) ::close(readFd);
        if (writeFd >= 0) ::close(writeFd);
        readFd = writeFd = -1;
    }

    void close() {
        running.store(false, std::memory_order_release);
        // writeAll polls cancellation every WRITE_POLL_MS, including EAGAIN stalls.
        if (writer.joinable()) writer.join();
        closeDescriptors();
        // Do not clear ring here: an in-flight producer may still own this session.
    }
};

// ---------------------------------------------------------------------------
// Output tap buffer. Allocated by nativePawsPrepareOutput, sized by frameBytes
// and capped at 1 MiB; nativePawsReadOutput grows it once on a native -6.
// ---------------------------------------------------------------------------
struct OutputBuffer {
    std::atomic<jlong> generation{0};
    std::atomic<jbyteArray> array{nullptr};
    std::atomic<jint> capacity{0};
};

using GetSamples = jint (*)(JNIEnv *, jclass, jlong, jbyteArray);

// ---------------------------------------------------------------------------
// SHA-256, used only by nativePawsPrepareTap to bind the on-disk core binary
// to a verified native_get_samples VA. Never on the PCM steady-state path.
// ---------------------------------------------------------------------------
struct Sha256 {
    uint32_t state[8];
    uint64_t totalBits = 0;
    uint8_t block[64];
    size_t blockLength = 0;

    static uint32_t rotr(uint32_t value, int bits) {
        return (value >> bits) | (value << (32 - bits));
    }

    void init() {
        static const uint32_t INITIAL[8] = {
            0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
            0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
        };
        std::memcpy(state, INITIAL, sizeof(state));
        totalBits = 0;
        blockLength = 0;
    }

    void transform(const uint8_t *chunk) {
        static const uint32_t K[64] = {
            0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
            0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
            0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
            0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
            0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
            0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
            0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
            0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
        };
        uint32_t w[64];
        for (int i = 0; i < 16; ++i) {
            w[i] = (static_cast<uint32_t>(chunk[i * 4]) << 24) |
                   (static_cast<uint32_t>(chunk[i * 4 + 1]) << 16) |
                   (static_cast<uint32_t>(chunk[i * 4 + 2]) << 8) |
                   static_cast<uint32_t>(chunk[i * 4 + 3]);
        }
        for (int i = 16; i < 64; ++i) {
            const uint32_t s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3);
            const uint32_t s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16] + s0 + w[i - 7] + s1;
        }
        uint32_t a = state[0], b = state[1], c = state[2], d = state[3];
        uint32_t e = state[4], f = state[5], g = state[6], h = state[7];
        for (int i = 0; i < 64; ++i) {
            const uint32_t s1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
            const uint32_t choice = (e & f) ^ (~e & g);
            const uint32_t t1 = h + s1 + choice + K[i] + w[i];
            const uint32_t s0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
            const uint32_t majority = (a & b) ^ (a & c) ^ (b & c);
            const uint32_t t2 = s0 + majority;
            h = g; g = f; f = e; e = d + t1;
            d = c; c = b; b = a; a = t1 + t2;
        }
        state[0] += a; state[1] += b; state[2] += c; state[3] += d;
        state[4] += e; state[5] += f; state[6] += g; state[7] += h;
    }

    void update(const uint8_t *data, size_t length) {
        totalBits += static_cast<uint64_t>(length) * 8;
        while (length > 0) {
            const size_t take = std::min(length, sizeof(block) - blockLength);
            std::memcpy(block + blockLength, data, take);
            blockLength += take;
            data += take;
            length -= take;
            if (blockLength == sizeof(block)) {
                transform(block);
                blockLength = 0;
            }
        }
    }

    void final(uint8_t digest[32]) {
        const uint64_t bits = totalBits;
        const uint8_t one = 0x80;
        update(&one, 1);
        const uint8_t zero = 0;
        while (blockLength != 56) update(&zero, 1);
        uint8_t lengthBytes[8];
        for (int i = 0; i < 8; ++i) lengthBytes[i] = static_cast<uint8_t>(bits >> (56 - 8 * i));
        update(lengthBytes, sizeof(lengthBytes));
        for (int i = 0; i < 8; ++i) {
            digest[i * 4] = static_cast<uint8_t>(state[i] >> 24);
            digest[i * 4 + 1] = static_cast<uint8_t>(state[i] >> 16);
            digest[i * 4 + 2] = static_cast<uint8_t>(state[i] >> 8);
            digest[i * 4 + 3] = static_cast<uint8_t>(state[i]);
        }
    }
};

[[maybe_unused]] std::string sha256FileHex(const char *path) {
    const int fd = ::open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) return {};
    Sha256 sha;
    sha.init();
    std::vector<uint8_t> buffer(64 * 1024);
    ssize_t count;
    while ((count = ::read(fd, buffer.data(), buffer.size())) > 0) {
        sha.update(buffer.data(), static_cast<size_t>(count));
    }
    const bool readFailed = count < 0;
    ::close(fd);
    if (readFailed) return {};
    uint8_t digest[32];
    sha.final(digest);
    static const char *HEX = "0123456789abcdef";
    std::string hex(64, '0');
    for (int i = 0; i < 32; ++i) {
        hex[i * 2] = HEX[digest[i] >> 4];
        hex[i * 2 + 1] = HEX[digest[i] & 0xF];
    }
    return hex;
}

// VA table: SHA-256 -> native_get_samples offset. Only the exact packaged
// ARM64 libauriscore.so has a verified VA; any other hash fails closed (-40).
// This packaged runtime is also patched at 0x309370: the
// avformat_find_stream_info call is replaced with `mov w0,#0`. The host input
// is always a complete WAV pipe header, and the stock analysis was the 4 s
// start/seek prebuffer.
struct VaEntry {
    const char *sha256;
    uintptr_t getSamplesOffset;
};
[[maybe_unused]] constexpr VaEntry VA_TABLE[] = {
    {"9998171ca962aca5a4f28ccdcd6b63186af6cb849cae9a5b3c7540018a502dfa", 0x31b488},
};

[[maybe_unused]] const VaEntry *findVaEntry(const std::string &sha256) {
    for (const VaEntry &entry : VA_TABLE) {
        if (sha256 == entry.sha256) return &entry;
    }
    return nullptr;
}

// ---------------------------------------------------------------------------
// Global state. Lifecycle calls (prepareTap/open/prepareOutput/close) serialize
// on g_lifecycle_mutex. The steady-state write/read path never takes it: it
// uses the atomic slots plus g_active_readers, so a detached input/output stays
// alive until the last in-flight caller returns — with no heap, mutex, syscall,
// or FindClass on that path.
// ---------------------------------------------------------------------------
std::mutex g_lifecycle_mutex;
std::atomic<jlong> g_generation{0};
std::atomic<PawsInput *> g_input{nullptr};
std::atomic<OutputBuffer *> g_output{nullptr};
std::atomic<GetSamples> g_get_samples{nullptr};
std::atomic<uint64_t> g_active_readers{0};

struct ReaderGuard {
    ReaderGuard() { g_active_readers.fetch_add(1, std::memory_order_acq_rel); }
    ~ReaderGuard() { g_active_readers.fetch_sub(1, std::memory_order_acq_rel); }
};

void drainReaders() {
    while (g_active_readers.load(std::memory_order_acquire) != 0) std::this_thread::yield();
}

// Retire a detached input/output after its atomic slot was exchanged. Only
// called from lifecycle paths; waits for in-flight steady-state callers before
// freeing, so a concurrent write/read on the previous generation stays safe.
void destroyRetiredInput(PawsInput *input) {
    if (!input) return;
    input->close();   // stop the writer thread, close both pipe ends
    drainReaders();   // wait for an in-flight produce() on the old ring
    delete input;     // frees the 4 MiB ring
}

void destroyRetiredOutput(JNIEnv *env, OutputBuffer *output) {
    if (!output) return;
    drainReaders();   // wait for an in-flight nativePawsReadOutput
    env->DeleteGlobalRef(output->array.load(std::memory_order_acquire));
    delete output;
}


// ---------------------------------------------------------------------------
// Route A: runtime ccoutput gate. 0x98f060 is a writable global pointer in
// the third PT_LOAD (RW). The blob is produced by the APK signature verifier;
// ccoutput_init only needs byte +0x355 == 3 to register output.cc. No text
// patch, no mprotect, no disk edit.
// ---------------------------------------------------------------------------
struct CoreGateImage {
    uintptr_t base = 0;
    bool gateWritable = false;
    bool codeValid = false;
    Elf64_Addr textMin = UINT64_MAX;
    Elf64_Addr textMax = 0;
};

static std::mutex g_gateMutex;
static CoreGateImage g_gateImage;

static int gate_phdr_cb(struct dl_phdr_info* info, size_t, void* data) {
    if (!info || !info->dlpi_name || !std::strstr(info->dlpi_name, "libauriscore.so")) return 0;
    auto* out = static_cast<CoreGateImage*>(data);
    out->base = static_cast<uintptr_t>(info->dlpi_addr);
    out->gateWritable = false;
    out->codeValid = false;
    out->textMin = UINT64_MAX;
    out->textMax = 0;
    for (Elf64_Half i = 0; i < info->dlpi_phnum; ++i) {
        const auto& ph = info->dlpi_phdr[i];
        if (ph.p_type != PT_LOAD) continue;
        const Elf64_Addr start = ph.p_vaddr;
        const Elf64_Addr end = ph.p_vaddr + ph.p_memsz;
        if ((ph.p_flags & PF_W) && 0x98f060ULL >= start && 0x98f060ULL + sizeof(uint8_t*) <= end) {
            out->gateWritable = true;
        }
        if (ph.p_flags & PF_X) {
            if (start < out->textMin) out->textMin = start;
            if (end > out->textMax) out->textMax = end;
            out->codeValid = true;
        }
    }
    return 1;
}

static bool resolve_gate_image_locked() {
    CoreGateImage image{};
    dl_iterate_phdr(gate_phdr_cb, &image);
    if (image.base == 0) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "gate: libauriscore.so not loaded");
        return false;
    }
    if (!image.gateWritable) {
        __android_log_print(ANDROID_LOG_ERROR, TAG,
                "gate: 0x98f060 is not in a PF_W PT_LOAD (base=0x%zx)", static_cast<size_t>(image.base));
        return false;
    }
    g_gateImage = image;
    return true;
}

/**
 * The same signature-verifier allocation also carries two DSPI config bytes the
 * vendor app writes after verification. A re-signed APK leaves them at random
 * certificate bytes; the DSPI then treats +0x269 as a payload multiplier (so
 * every 0x15 gain message fails its size check) and +0x22b as a filter-type
 * multiplier (so filters are built with garbage types). Both are required to be
 * exactly 1 by the native checks at 0x3077a8/0x3077b4.
 */
static void force_dsp_config_locked(uint8_t* blob) {
    if (!blob) return;
    // Native checks in float_dspi_handle_msg: +0x256 must be zero (a non-zero
    // byte makes every 0x15 gain message return -1 before it is parsed).
    blob[0x256] = 0;
    blob[0x269] = 1;
    blob[0x22b] = 1;
}

static bool force_gate_locked() {
    if (g_gateImage.base == 0 || !g_gateImage.gateWritable) {
        if (!resolve_gate_image_locked()) return false;
    }
    auto** slot = reinterpret_cast<uint8_t**>(g_gateImage.base + 0x98f060ULL);
    uint8_t* blob = *slot;
    if (!blob) {
        blob = static_cast<uint8_t*>(std::calloc(1, 0x1000));
        if (!blob) {
            __android_log_print(ANDROID_LOG_ERROR, TAG, "gate: calloc(0x1000) failed");
            return false;
        }
        *slot = blob;
        __android_log_print(ANDROID_LOG_WARN, TAG, "gate: allocated 0x1000 blob");
    }
    blob[0x355] = 3;
    force_dsp_config_locked(blob);
    __android_log_print(ANDROID_LOG_INFO, TAG,
            "gate: [[0x%zx+0x98f060]+0x355]=%u +0x256=%u +0x269=%u +0x22b=%u",
            static_cast<size_t>(g_gateImage.base),
            static_cast<unsigned>(blob[0x355]),
            static_cast<unsigned>(blob[0x256]),
            static_cast<unsigned>(blob[0x269]),
            static_cast<unsigned>(blob[0x22b]));
    return true;
}

static void ensure_plugin_package_locked() {
    if (g_gateImage.base == 0) return;
    auto** slot = reinterpret_cast<char**>(g_gateImage.base + 0x98f210ULL);
    if (*slot) return;
    using SetPackageFn = void (*)(const char*);
    auto fn = reinterpret_cast<SetPackageFn>(g_gateImage.base + 0x2dcbb4ULL);
    fn("com.auris.audioplayer");
    __android_log_print(ANDROID_LOG_INFO, TAG,
            "gate: internal_plugininterface_set_package -> %s", *slot ? *slot : "null");
}

static int invoke_ccoutput_init_locked(uint64_t va, int protoMode, JNIEnv* env) {
    if (g_gateImage.base == 0 || !g_gateImage.codeValid) {
        if (!resolve_gate_image_locked()) return -10;
    }
    if (va == 0 || va < g_gateImage.textMin || va >= g_gateImage.textMax || (va & 0x3ULL) != 0) {
        __android_log_print(ANDROID_LOG_ERROR, TAG,
                "ccoutput_init: invalid VA 0x%llx (text 0x%llx..0x%llx)",
                static_cast<unsigned long long>(va),
                static_cast<unsigned long long>(g_gateImage.textMin),
                static_cast<unsigned long long>(g_gateImage.textMax));
        return -11;
    }
    auto** slot = reinterpret_cast<uint8_t**>(g_gateImage.base + 0x98f060ULL);
    if (!*slot || (*slot)[0x355] != 3) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "ccoutput_init: gate != 3");
        return -12;
    }
    ensure_plugin_package_locked();
    auto fn = reinterpret_cast<void*>(g_gateImage.base + static_cast<uintptr_t>(va));
    __android_log_print(ANDROID_LOG_INFO, TAG,
            "ccoutput_init: invoke VA=0x%llx runtime=%p proto=%d",
            static_cast<unsigned long long>(va), fn, protoMode);
    int result;
    if (protoMode == 1) {
        using Fn = int (*)(void*);
        result = reinterpret_cast<Fn>(fn)(reinterpret_cast<void*>(env));
    } else if (protoMode == 0) {
        using Fn = void (*)();
        reinterpret_cast<Fn>(fn)();
        result = 0;
    } else {
        return -13;
    }
    // ccoutput_init may have re-parsed/replaced the verifier allocation. Force
    // the two DSPI multipliers again after it returns so the live engine sees 1.
    auto** postSlot = reinterpret_cast<uint8_t**>(g_gateImage.base + 0x98f060ULL);
    uint8_t* postBlob = postSlot ? *postSlot : nullptr;
    force_dsp_config_locked(postBlob);
    if (postBlob) {
        __android_log_print(ANDROID_LOG_INFO, TAG,
                "ccoutput_init: post config +0x256=%u +0x269=%u +0x22b=%u gate=%u",
                static_cast<unsigned>(postBlob[0x256]),
                static_cast<unsigned>(postBlob[0x269]),
                static_cast<unsigned>(postBlob[0x22b]),
                static_cast<unsigned>(postBlob[0x355]));
    }
    return result;
}

static jint route_a_invoke(JNIEnv* env, jclass, jlong va, jint protoMode) {
    std::lock_guard<std::mutex> lock(g_gateMutex);
    int rc = invoke_ccoutput_init_locked(static_cast<uint64_t>(va), static_cast<int>(protoMode), env);
    if (env->ExceptionCheck()) {
        env->ExceptionDescribe();
        env->ExceptionClear();
        if (rc == 0) rc = -14;
    }
    return static_cast<jint>(rc);
}

} // namespace

extern "C" {
JNIEXPORT jobject JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativeNewPlayerCoreHandler(
        JNIEnv *env, jobject, jclass k21Class, jclass ouClass, jobject looper, jobject core) {
    jobject handler = env->AllocObject(k21Class);
    if (!handler) return nullptr;
    jmethodID ctor = env->GetMethodID(
            ouClass, "<init>",
            "(Landroid/os/Looper;Lcom/auris/audioplayer/player/PlayerServiceCore;)V");
    if (!ctor) return nullptr;
    env->CallNonvirtualVoidMethod(handler, ouClass, ctor, looper, core);
    if (env->ExceptionCheck()) {
        env->ExceptionDescribe();
        env->ExceptionClear();
        env->DeleteLocalRef(handler);
        return nullptr;
    }
    return handler;
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativeRegisterRouteA(
        JNIEnv *env, jobject, jclass routeAClass) {
    JNINativeMethod method{
        const_cast<char*>("nativeInvokeCcOutputInit"),
        const_cast<char*>("(JI)I"),
        reinterpret_cast<void*>(route_a_invoke),
    };
    return env->RegisterNatives(routeAClass, &method, 1);
}


JNIEXPORT jboolean JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsForceCcOutput(
        JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_gateMutex);
    return force_gate_locked() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsReadGate(
        JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_gateMutex);
    if (g_gateImage.base == 0 || !g_gateImage.gateWritable) {
        if (!resolve_gate_image_locked()) return -1;
    }
    auto** slot = reinterpret_cast<uint8_t**>(g_gateImage.base + 0x98f060ULL);
    if (!*slot) return -1;
    return static_cast<jint>((*slot)[0x355]);
}

/** Packed DSPI config bytes for tracing: +0x269 | (+0x22b << 8). */
JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsReadDspConfig(
        JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_gateMutex);
    if (g_gateImage.base == 0 || !g_gateImage.gateWritable) {
        if (!resolve_gate_image_locked()) return -1;
    }
    auto** slot = reinterpret_cast<uint8_t**>(g_gateImage.base + 0x98f060ULL);
    if (!*slot) return -1;
    const uint8_t* blob = *slot;
    return static_cast<jint>(
            static_cast<unsigned>(blob[0x269]) |
            (static_cast<unsigned>(blob[0x22b]) << 8) |
            (static_cast<unsigned>(blob[0x256]) << 16));
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsInvokeCcOutputInit(
        JNIEnv *env, jobject, jlong ccInitVaddr, jint protoMode) {
    std::lock_guard<std::mutex> lock(g_gateMutex);
    return static_cast<jint>(invoke_ccoutput_init_locked(
            static_cast<uint64_t>(ccInitVaddr), static_cast<int>(protoMode), env));
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsPrepareTap(
        JNIEnv *env, jobject, jstring absoluteCorePath, jstring expectedSha256) {
    if (!absoluteCorePath || !expectedSha256) return PAWS_ERR_NOT_LOADED;
    const char *pathChars = env->GetStringUTFChars(absoluteCorePath, nullptr);
    if (!pathChars) return PAWS_ERR_NOT_LOADED;
    std::string path(pathChars);
    env->ReleaseStringUTFChars(absoluteCorePath, pathChars);
    if (path.empty() || path.front() != '/') {
        __android_log_print(ANDROID_LOG_ERROR, TAG,
                "nativePawsPrepareTap: expected a non-empty absolute path: %s", path.c_str());
        return PAWS_ERR_NOT_LOADED;
    }
    const char *shaChars = env->GetStringUTFChars(expectedSha256, nullptr);
    if (!shaChars) return PAWS_ERR_NOT_LOADED;
    std::string expected(shaChars);
    env->ReleaseStringUTFChars(expectedSha256, shaChars);
    for (char &c : expected) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));

    // Resolve the mapped image process-wide. The host loads the core through
    // its own DexClassLoader linker namespace, where dlopen(RTLD_NOLOAD) from
    // this library cannot see it. dl_iterate_phdr covers every namespace.
    auris::LoadedImage image;
    std::string image_error;
    if (!auris::findLoadedImage(path, &image, &image_error) || image.base == 0) {
        __android_log_print(ANDROID_LOG_ERROR, TAG,
                "nativePawsPrepareTap findLoadedImage(%s): %s", path.c_str(),
                image_error.empty() ? "zero load bias" : image_error.c_str());
        return PAWS_ERR_NOT_LOADED;
    }

#if !defined(__aarch64__)
    // native_get_samples VA is verified only for arm64-v8a.
    __android_log_print(ANDROID_LOG_ERROR, TAG,
            "nativePawsPrepareTap: native_get_samples VA is verified only for arm64-v8a");
    return PAWS_ERR_VA_DRIFT;
#else
    // Bind the on-disk bytes to a verified VA: the file hash must equal the
    // expected hash, and the expected hash must have a VA-table entry.
    const std::string actual = sha256FileHex(path.c_str());
    const VaEntry *entry = (actual.empty() || actual != expected) ? nullptr : findVaEntry(expected);
    if (!entry) {
        __android_log_print(ANDROID_LOG_ERROR, TAG,
                "nativePawsPrepareTap: VA drift/hash mismatch for %s", path.c_str());
        return PAWS_ERR_VA_DRIFT;
    }

    auto fn = reinterpret_cast<GetSamples>(reinterpret_cast<void *>(
            image.base + entry->getSamplesOffset));
    if (!fn) return PAWS_ERR_VA_DRIFT;
    g_get_samples.store(fn, std::memory_order_release);
    __android_log_print(ANDROID_LOG_INFO, TAG,
            "nativePawsPrepareTap: %s base=%p native_get_samples=%p", path.c_str(),
            reinterpret_cast<void *>(image.base), reinterpret_cast<void *>(fn));
    return PAWS_OK;
#endif
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsOpenInput(
        JNIEnv *env, jobject, jint sampleRate, jint channels, jint pcmFormat) {
    if (pcmFormat == PCM_FLOAT64) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "nativePawsOpenInput: PCM_FLOAT64 is rejected");
        return PAWS_ERR_NOT_LOADED;
    }
    if (bytesPerSample(pcmFormat) == 0) {
        // Includes raw DSD: it has no WAV tag on this tap and must fail closed.
        __android_log_print(ANDROID_LOG_ERROR, TAG,
                "nativePawsOpenInput: unsupported pcmFormat=%d (raw DSD rejected)", pcmFormat);
        return PAWS_ERR_NOT_LOADED;
    }
    auto *replacement = new (std::nothrow) PawsInput;
    if (!replacement) return PAWS_ERR_NOT_LOADED;
    if (!replacement->start(sampleRate, channels, pcmFormat)) {
        delete replacement;
        return PAWS_ERR_NOT_LOADED;
    }

    PawsInput *previousInput;
    OutputBuffer *previousOutput;
    jlong generation;
    {
        std::lock_guard<std::mutex> lock(g_lifecycle_mutex);
        generation = g_generation.fetch_add(1, std::memory_order_acq_rel) + 1;
        replacement->generation.store(generation, std::memory_order_release);
        // Atomic swap: the previous input is NOT closed before the replacement
        // is visible. The output array is reset for the new generation; the
        // host allocates the new one via nativePawsPrepareOutput.
        previousInput = g_input.exchange(replacement, std::memory_order_acq_rel);
        previousOutput = g_output.exchange(nullptr, std::memory_order_acq_rel);
    }
    __android_log_print(ANDROID_LOG_INFO, "AurisTrace",
            "PAWS.NATIVE openInput generation=%lld rate=%d ch=%d fmt=%d previousInput=%d previousOutput=%d",
            static_cast<long long>(generation), static_cast<int>(sampleRate),
            static_cast<int>(channels), static_cast<int>(pcmFormat),
            previousInput != nullptr, previousOutput != nullptr);
    // Retired outside the lock: joining the old writer thread and draining
    // readers must never happen while holding g_lifecycle_mutex.
    destroyRetiredInput(previousInput);
    destroyRetiredOutput(env, previousOutput);
    return PAWS_OK;
}

JNIEXPORT jlong JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsCurrentGeneration(
        JNIEnv *, jobject) {
    return g_generation.load(std::memory_order_acquire);
}

// Direct-sink mode: Pipeline2.native_request_open receives this read end as the
// optional ParcelFileDescriptor argument and opens "pipe:<fd>". The bridge keeps
// the write end and the WAV header is already queued, so PAWS decodes the same
// PCM the tap path produces.
JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsInputFd(
        JNIEnv *, jobject) {
    ReaderGuard guard;
    PawsInput *input = g_input.load(std::memory_order_acquire);
    if (!input) return -1;
    return input->readFd;
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsWriteInput(
        JNIEnv *env, jobject, jobject buffer, jint byteOffset, jint byteCount, jlong generation) {
    if (byteOffset < 0 || byteCount < 0) return PAWS_ERR_NOT_LOADED;
    if (generation != g_generation.load(std::memory_order_acquire)) return PAWS_ERR_STALE_GENERATION;
    const auto *base = static_cast<const uint8_t *>(env->GetDirectBufferAddress(buffer));
    if (!base && byteCount != 0) return PAWS_ERR_NOT_LOADED;
    const jlong bufferCapacity = env->GetDirectBufferCapacity(buffer);
    if (bufferCapacity < 0 || static_cast<jlong>(byteOffset) + byteCount > bufferCapacity) {
        return PAWS_ERR_NOT_LOADED;
    }
    // Steady state: atomics + memcpy only — no heap, mutex, syscall, FindClass.
    ReaderGuard guard;
    PawsInput *input = g_input.load(std::memory_order_acquire);
    if (!input) return PAWS_ERR_PIPE_CLOSED;
    if (input->generation.load(std::memory_order_acquire) != generation) return PAWS_ERR_STALE_GENERATION;
    const uint8_t *data = base ? base + byteOffset : nullptr;
    const int result = input->produce(data, static_cast<size_t>(byteCount));
    if (result == -EPIPE || result == -EBADF) return PAWS_ERR_PIPE_CLOSED;
    return result;
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsPrepareOutput(
        JNIEnv *env, jobject, jlong generation, jint frameBytes) {
    if (generation != g_generation.load(std::memory_order_acquire)) return PAWS_ERR_STALE_GENERATION;
    if (frameBytes <= 0) return PAWS_ERR_NOT_LOADED;
    const jint capacity = static_cast<jint>(
            std::min<size_t>(static_cast<size_t>(frameBytes), OUTPUT_CAP_BYTES));
    auto *replacement = new (std::nothrow) OutputBuffer;
    if (!replacement) return PAWS_ERR_NOT_LOADED;
    jbyteArray local = env->NewByteArray(capacity);
    if (!local) {
        delete replacement;
        return PAWS_ERR_NOT_LOADED;
    }
    jbyteArray global = static_cast<jbyteArray>(env->NewGlobalRef(local));
    env->DeleteLocalRef(local);
    if (!global) {
        delete replacement;
        return PAWS_ERR_NOT_LOADED;
    }
    replacement->array.store(global, std::memory_order_release);
    replacement->capacity.store(capacity, std::memory_order_release);
    replacement->generation.store(generation, std::memory_order_release);

    OutputBuffer *previous;
    {
        std::lock_guard<std::mutex> lock(g_lifecycle_mutex);
        if (generation != g_generation.load(std::memory_order_acquire)) {
            env->DeleteGlobalRef(global);
            delete replacement;
            return PAWS_ERR_STALE_GENERATION;
        }
        previous = g_output.exchange(replacement, std::memory_order_acq_rel);
    }
    destroyRetiredOutput(env, previous);
    __android_log_print(ANDROID_LOG_INFO, "AurisTrace",
            "PAWS.NATIVE prepareOutput generation=%lld capacity=%d previous=%d",
            static_cast<long long>(generation), static_cast<int>(capacity), previous != nullptr);
    return PAWS_OK;
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsReadOutput(
        JNIEnv *env, jobject, jlong generation, jlong nativeRef, jint frameBytes, jobject destination) {
    if (generation != g_generation.load(std::memory_order_acquire)) return PAWS_ERR_STALE_GENERATION;
    const GetSamples fn = g_get_samples.load(std::memory_order_acquire);
    if (!fn) return PAWS_ERR_VA_DRIFT;
    if (frameBytes <= 0) return PAWS_ERR_NOT_LOADED;
    // Steady state: atomics + the PAWS call + one array-to-direct-buffer copy.
    // Single reader: only the audio thread calls nativePawsReadOutput.
    ReaderGuard guard;
    OutputBuffer *output = g_output.load(std::memory_order_acquire);
    if (!output) return PAWS_ERR_PIPE_CLOSED;
    if (output->generation.load(std::memory_order_acquire) != generation) return PAWS_ERR_STALE_GENERATION;
    jbyteArray array = output->array.load(std::memory_order_acquire);
    jint capacity = output->capacity.load(std::memory_order_acquire);
    jint result = fn(env, nullptr, nativeRef, array);
    if (result == PAWS_ERR_OVERFLOW && capacity < static_cast<jint>(OUTPUT_CAP_BYTES)) {
        // One grow (bounded by the 1 MiB cap), then exactly one retry.
        const jint grown = static_cast<jint>(std::min<size_t>(
                OUTPUT_CAP_BYTES, static_cast<size_t>(capacity) * 2));
        jbyteArray grownLocal = env->NewByteArray(grown);
        jbyteArray grownGlobal =
                grownLocal ? static_cast<jbyteArray>(env->NewGlobalRef(grownLocal)) : nullptr;
        if (grownLocal) env->DeleteLocalRef(grownLocal);
        if (grownGlobal) {
            jbyteArray old = output->array.exchange(grownGlobal, std::memory_order_acq_rel);
            output->capacity.store(grown, std::memory_order_release);
            if (old) env->DeleteGlobalRef(old);
            array = grownGlobal;
            capacity = grown;
            result = fn(env, nullptr, nativeRef, array);
        }
    }
    if (result == PAWS_ERR_OVERFLOW) return PAWS_ERR_OVERFLOW;
    if (result < 0) return result; // e.g. -50 timeout reported by the native side
    if (result % frameBytes != 0) return PAWS_ERR_NOT_WHOLE_FRAME;
    if (result > capacity) return PAWS_ERR_OVERFLOW;
    auto *bytes = static_cast<uint8_t *>(env->GetDirectBufferAddress(destination));
    const jlong destinationCapacity = env->GetDirectBufferCapacity(destination);
    if (!bytes || destinationCapacity < result) return PAWS_ERR_NOT_LOADED;
    env->GetByteArrayRegion(array, 0, result, reinterpret_cast<jbyte *>(bytes));
    if (env->ExceptionCheck()) return PAWS_ERR_OVERFLOW;
    return result;
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsClose(
        JNIEnv *env, jobject, jlong generation) {
    // Only the matching generation closes; anything else is a no-op.
    if (generation != g_generation.load(std::memory_order_acquire)) return;
    PawsInput *input;
    OutputBuffer *output;
    {
        std::lock_guard<std::mutex> lock(g_lifecycle_mutex);
        if (generation != g_generation.load(std::memory_order_acquire)) return;
        input = g_input.exchange(nullptr, std::memory_order_acq_rel);
        output = g_output.exchange(nullptr, std::memory_order_acq_rel);
    }
    __android_log_print(ANDROID_LOG_INFO, "AurisTrace",
            "PAWS.NATIVE close generation=%lld input=%d output=%d",
            static_cast<long long>(generation), input != nullptr, output != nullptr);
    // Single close: a repeated close of the same generation finds both slots null.
    destroyRetiredInput(input);
    destroyRetiredOutput(env, output);
}

JNIEXPORT jstring JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsErrorText(
        JNIEnv *env, jobject, jint code) {
    const char *text;
    switch (code) {
        case PAWS_ERR_NOT_LOADED:
            text = "PAWS engine not loaded or invalid argument";
            break;
        case PAWS_ERR_PIPE_CLOSED:
            text = "PAWS pipe closed";
            break;
        case PAWS_ERR_OVERFLOW:
            text = "PAWS output buffer overflow";
            break;
        case PAWS_ERR_STALE_GENERATION:
            text = "PAWS stale generation";
            break;
        case PAWS_ERR_NOT_WHOLE_FRAME:
            text = "PAWS output is not a whole frame";
            break;
        case PAWS_ERR_VA_DRIFT:
            text = "PAWS native VA drift or SHA-256 mismatch";
            break;
        case PAWS_ERR_TIMEOUT:
            text = "PAWS read timeout";
            break;
        default: {
            const std::string unknown = "PAWS unknown error " + std::to_string(code);
            return env->NewStringUTF(unknown.c_str());
        }
    }
    return env->NewStringUTF(text);
}

} // extern "C"
