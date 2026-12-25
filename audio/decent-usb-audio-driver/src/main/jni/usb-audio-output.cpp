/**
 * @file usb-audio-output.cpp
 * @brief Direct USB audio output via Linux usbdevfs isochronous transfers.
 *
 * Pipeline: pre-allocated ring buffer of USB_AUDIO_NUM_URBS (= 80) URBs.
 * No malloc/free during streaming — completely avoids ARM MTE pointer tag
 * issues on Samsung devices.
 *
 * ISO URBs with ISO_ASAP complete in FIFO order, so we use a simple ring
 * with submit/reap indices. No need to identify which URB was reaped.
 */

#include "usb-audio-output.h"

#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <cerrno>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <new>
#include <unistd.h>
#include <time.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <sys/resource.h>
#include <sched.h>
#include <pthread.h>
#include <linux/usbdevice_fs.h>
#include <linux/usb/ch9.h>

#ifndef USBDEVFS_URB_ISO_ASAP
#define USBDEVFS_URB_ISO_ASAP 0x02
#endif

#define TAG "UsbAudioOutput"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN,  TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

// ── Phase 2 helpers: thread priority, feedback format, ring geometry ──

static int64_t nowMonotonicMs() {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000LL + ts.tv_nsec / 1000000LL;
}

/**
 * Raise the calling thread for the isochronous submit/reap loop.
 * Order: SCHED_FIFO prio 80 (needs CAP_SYS_NICE, usually unavailable to
 * apps) → nice -19 (also needs privilege on modern Android, best effort)
 * → mlockall so the ring and URB structs never page out mid-stream.
 * Every step is best-effort: failure just falls through to the next.
 * Returns a short string describing what was achieved, for diagnostics.
 */
static const char *configureAudioThreadPriority() {
    struct sched_param sp = {};
    sp.sched_priority = 80;
    if (pthread_setschedparam(pthread_self(), SCHED_FIFO, &sp) == 0) {
        mlockall(MCL_CURRENT | MCL_FUTURE);
        return "SCHED_FIFO:80+mlock";
    }
    if (setpriority(PRIO_PROCESS, 0, -19) == 0) {
        mlockall(MCL_CURRENT | MCL_FUTURE);
        return "nice:-19+mlock";
    }
    // Unprivileged fallback: still lock what we can; the kernel may refuse.
    mlockall(MCL_CURRENT);
    return "default+mlock(current)";
}

double parseFeedbackValue(const uint8_t *fb, int packetSize) {
    if (!fb) return 0;
    if (packetSize == 4) {
        // UAC2 async feedback: Q16.16 frames-per-microframe.
        uint32_t raw = fb[0] | (fb[1] << 8) | (fb[2] << 16) |
                       (static_cast<uint32_t>(fb[3]) << 24);
        return raw / 65536.0;
    }
    if (packetSize == 3) {
        // UAC1-style async feedback: Q10.14 frames-per-microframe.
        uint32_t raw = fb[0] | (fb[1] << 8) | (fb[2] << 16);
        return raw / 16384.0;
    }
    return 0;
}

int numUrbsForRingMs(int ringDurationMs, int usbSpeed, int dataInterval) {
    const int interval = dataInterval > 0 ? dataInterval : 1;
    double msPerUrb;
    if (usbSpeed == USB_SPEED_FULL) {
        // Full-speed bInterval counts 1 ms frames; 8 packets = 8 ms per URB.
        msPerUrb = 8.0 * interval;
    } else {
        const int exponent = std::min(interval - 1, 15);
        // 8 packets × 2^exponent microframes, 8 microframes per ms.
        msPerUrb = (static_cast<double>(1u << exponent) * USB_AUDIO_PACKETS_PER_URB) / 8.0;
    }
    if (msPerUrb <= 0) msPerUrb = 1.0;
    int urbs = (int)std::lround(ringDurationMs / msPerUrb);
    if (urbs < USB_AUDIO_MIN_URBS) urbs = USB_AUDIO_MIN_URBS;
    if (urbs > USB_AUDIO_MAX_URBS) urbs = USB_AUDIO_MAX_URBS;
    return urbs;
}

// ── Float → PCM conversion ──────────────────────────────────────────

static inline float clampf(float v) { return v > 1.0f ? 1.0f : (v < -1.0f ? -1.0f : v); }

// Bit-perfect float→int conversion matching FFmpeg's libswresample normalization.
// FFmpeg normalizes: int / 2^N (e.g., int16 / 32768.0).
// Reconversion: float × 2^N gives exact round-trip for 16-bit and 24-bit because:
//   - 2^N is exactly representable in float32 (power of 2)
//   - float32 has 24-bit mantissa, covering int16 (16-bit) and int24 (24-bit) exactly
// Clamp after scaling to handle the asymmetry: -1.0 × 32768 = -32768 (valid min),
// but +1.0 × 32768 = 32768 (exceeds max 32767, needs clamping).

static void convertFloatToInt16(const float *src, uint8_t *dst, int n) {
    auto *out = reinterpret_cast<int16_t *>(dst);
    for (int i = 0; i < n; i++) {
        float s = clampf(src[i]) * 32768.0f;
        long v = std::lrintf(s);
        if (v > 32767L) v = 32767L;
        if (v < -32768L) v = -32768L;
        out[i] = static_cast<int16_t>(v);
    }
}
static void convertFloatToInt24(const float *src, uint8_t *dst, int n) {
    for (int i = 0; i < n; i++) {
        float s = clampf(src[i]) * 8388608.0f;
        long v = std::lrintf(s);
        if (v > 8388607L) v = 8388607L;
        if (v < -8388608L) v = -8388608L;
        dst[i*3] = v & 0xFF; dst[i*3+1] = (v>>8) & 0xFF; dst[i*3+2] = (v>>16) & 0xFF;
    }
}
static void convertFloatToInt32(const float *src, uint8_t *dst, int n) {
    auto *out = reinterpret_cast<int32_t *>(dst);
    for (int i = 0; i < n; i++) {
        // Use double: float32 can't represent 2147483648.0 exactly (needs 31 bits,
        // float32 has 24-bit mantissa). Double has 53-bit mantissa — sufficient.
        double s = (double)clampf(src[i]) * 2147483648.0;
        long long v = std::llround(s);
        if (v > 2147483647LL) v = 2147483647LL;
        if (v < -2147483648LL) v = -2147483648LL;
        out[i] = static_cast<int32_t>(v);
    }
}

// ── Ring buffer management ──────────────────────────────────────────

/**
 * Allocate all URB slots in the ring buffer.
 * Called once at stream creation. All memory stays alive until destroy.
 */
static bool allocRing(UsbAudioContext *ctx) {
    size_t urbStructSize = sizeof(struct usbdevfs_urb) +
                           USB_AUDIO_PACKETS_PER_URB * sizeof(struct usbdevfs_iso_packet_desc);
    for (int i = 0; i < USB_AUDIO_NUM_URBS; i++) {
        ctx->ring[i].urb = (struct usbdevfs_urb *)calloc(1, urbStructSize);
        ctx->ring[i].buffer = (uint8_t *)malloc(USB_AUDIO_URB_BUFFER_SIZE);
        ctx->ring[i].dataLength = 0;
        if (!ctx->ring[i].urb || !ctx->ring[i].buffer) {
            LOGE("allocRing: OOM at slot %d", i);
            // Free what we allocated
            for (int j = 0; j <= i; j++) {
                free(ctx->ring[j].urb);
                free(ctx->ring[j].buffer);
            }
            return false;
        }
    }
    ctx->ringAllocated = true;
    return true;
}

/**
 * Free all URB slots. Called once at stream destruction.
 */
static void freeRing(UsbAudioContext *ctx) {
    if (!ctx->ringAllocated) return;
    for (int i = 0; i < USB_AUDIO_NUM_URBS; i++) {
        free(ctx->ring[i].urb);
        free(ctx->ring[i].buffer);
        ctx->ring[i].urb = nullptr;
        ctx->ring[i].buffer = nullptr;
    }
    ctx->ringAllocated = false;
}

// ── USB helpers ─────────────────────────────────────────────────────

static double packetPeriodMicroframes(const UsbAudioContext *ctx) {
    const int interval = ctx->dataInterval > 0 ? ctx->dataInterval : 1;
    if (ctx->usbSpeed == USB_SPEED_FULL) {
        // Full-speed bInterval counts 1 ms frames, not an exponent.
        return 8.0 * interval;
    }
    const int exponent = std::min(interval - 1, 15);
    return static_cast<double>(1u << exponent);
}

static double readFeedback(int fd, int ep, int feedbackPacketSize) {
    if (feedbackPacketSize != 3 && feedbackPacketSize != 4) return 0;
    uint8_t fb[4] = {};
    size_t sz = sizeof(struct usbdevfs_urb) + sizeof(struct usbdevfs_iso_packet_desc);
    auto *u = (struct usbdevfs_urb *)calloc(1, sz);
    if (!u) return 0;
    u->type = USBDEVFS_URB_TYPE_ISO;
    u->flags = USBDEVFS_URB_ISO_ASAP;
    u->endpoint = (unsigned char)ep;
    u->buffer = fb;
    u->buffer_length = feedbackPacketSize;
    u->number_of_packets = 1;
    u->iso_frame_desc[0].length = feedbackPacketSize;
    if (ioctl(fd, USBDEVFS_SUBMITURB, u) < 0) { free(u); return 0; }
    struct usbdevfs_urb *c = nullptr;
    usleep(2000);
    if (ioctl(fd, USBDEVFS_REAPURBNDELAY, &c) < 0) {
        ioctl(fd, USBDEVFS_DISCARDURB, u);
        ioctl(fd, USBDEVFS_REAPURBNDELAY, &c);
        free(u); return 0;
    }
    double r = 0;
    if (u->iso_frame_desc[0].actual_length >= static_cast<unsigned>(feedbackPacketSize)) {
        // 4-byte payload = Q16.16, 3-byte payload = Q10.14 (UAC1-style).
        r = parseFeedbackValue(fb, feedbackPacketSize);
    }
    free(u);
    return r;
}

// ── Ring epoch ──────────────────────────────────────────────────────

/** Start a new ring epoch: every completion stamped before this point is
 *  stale and must be bailed out by the reap path. */
static void bumpRingEpoch(UsbAudioContext *ctx) {
    ctx->ringEpoch.fetch_add(1, std::memory_order_acq_rel);
    ctx->epochBaseGeneration = ctx->urbGeneration.load(std::memory_order_acquire) + 1;
}

// ── Detach watchdog / 3-strike recovery ─────────────────────────────

static bool isTransportError(int err) {
    return err == EPROTO || err == EXDEV || err == ENODEV || err == ESHUTDOWN;
}

/**
 * Record a transport error on submit/reap. After USB_AUDIO_MAX_TRANSPORT_STRIKES
 * (-EPROTO/-EXDEV family) the detach watchdog declares the device gone,
 * stops the stream (fail closed — no fake silence into the mixer), and runs
 * the recovery sequence once: USBDEVFS_RESET + reclaim + alt restore.
 * Returns true when the caller must stop streaming.
 */
static bool noteTransportStrike(UsbAudioContext *ctx, int err) {
    if (!isTransportError(err)) return false;
    int strikes = ctx->transportStrikes.fetch_add(1) + 1;
    LOGW("transport strike #%d errno=%d (%s)", strikes, err, strerror(err));
    if (strikes < USB_AUDIO_MAX_TRANSPORT_STRIKES) return false;

    ctx->detached.store(true);
    ctx->running.store(false);

    if (!ctx->recoveryAttempted.exchange(true)) {
        LOGW("3 strikes reached — running detach recovery (RESET + reclaim + alt)");
        int r = ioctl(ctx->fd, USBDEVFS_RESET, 0);
        LOGW("recovery USBDEVFS_RESET ret=%d errno=%d", r, errno);
        int ifno = ctx->interfaceId;
        ioctl(ctx->fd, USBDEVFS_CLAIMINTERFACE, &ifno);
        struct usbdevfs_setinterface si = {};
        si.interface = (unsigned)ctx->interfaceId;
        si.altsetting = 0;
        ioctl(ctx->fd, USBDEVFS_SETINTERFACE, &si);
    }
    return true;
}

// ── Continuous feedback ─────────────────────────────────────────────

/**
 * Allocate and initialize the feedback URB (called once at creation).
 */
static bool allocFeedbackUrb(UsbAudioContext *ctx) {
    size_t sz = sizeof(struct usbdevfs_urb) + sizeof(struct usbdevfs_iso_packet_desc);
    ctx->feedbackUrb = (struct usbdevfs_urb *)calloc(1, sz);
    if (!ctx->feedbackUrb) return false;
    ctx->feedbackInFlight = false;
    memset(ctx->feedbackBuffer, 0, sizeof(ctx->feedbackBuffer));
    return true;
}

/**
 * Submit the feedback URB to read the DAC's async feedback endpoint.
 * The endpoint returns 4 bytes (Q16.16 format) reporting the DAC's
 * actual frames-per-microframe.
 */
static bool submitFeedbackUrb(UsbAudioContext *ctx) {
    // Continuous feedback is off by default: ISO IN feedback URBs on the
    // same usbdevfs fd disrupt ISO OUT timing on Android xHCI (see header).
    // It can be enabled per-DAC via the quirk profile (create-ex param);
    // the compile-time macro remains the build-wide default.
    if (!USB_AUDIO_ENABLE_CONTINUOUS_FEEDBACK && !ctx->continuousFeedback) return false;
    if (ctx->endpointFeedback <= 0 || !ctx->feedbackUrb || ctx->feedbackInFlight)
        return false;

    struct usbdevfs_urb *u = ctx->feedbackUrb;
    size_t sz = sizeof(struct usbdevfs_urb) + sizeof(struct usbdevfs_iso_packet_desc);
    memset(u, 0, sz);
    u->type = USBDEVFS_URB_TYPE_ISO;
    u->flags = USBDEVFS_URB_ISO_ASAP;
    u->endpoint = (unsigned char)ctx->endpointFeedback;
    u->buffer = ctx->feedbackBuffer;
    u->buffer_length = ctx->feedbackPacketSize;
    u->number_of_packets = 1;
    u->iso_frame_desc[0].length = ctx->feedbackPacketSize;

    if (ioctl(ctx->fd, USBDEVFS_SUBMITURB, u) < 0) {
        LOGW("submitFeedbackUrb: failed errno=%d (%s)", errno, strerror(errno));
        return false;
    }
    ctx->feedbackInFlight = true;
    return true;
}

/**
 * Process a completed feedback URB: parse the DAC's clock rate and
 * update calibratedFpmf for real-time clock tracking.
 */
static void handleFeedbackCompletion(UsbAudioContext *ctx) {
    ctx->feedbackInFlight = false;
    const int64_t feedbackCount = ctx->feedbackCount.fetch_add(1) + 1;

    if (ctx->feedbackUrb->iso_frame_desc[0].actual_length >=
            static_cast<unsigned>(ctx->feedbackPacketSize)) {
        uint8_t *fb = ctx->feedbackBuffer;
        // Async feedback pacing: Q16.16 (4 B) or Q10.14 (3 B) frames-per-microframe.
        double newFpmf = parseFeedbackValue(fb, ctx->feedbackPacketSize);

        // Feedback describes its service interval; scale to the data
        // endpoint's interval before sizing packets.
        const double period = ctx->usbSpeed == USB_SPEED_FULL
                ? static_cast<double>(ctx->dataInterval)
                : packetPeriodMicroframes(ctx);
        const double nominal = ctx->sampleRate * period / 8000.0;
        newFpmf *= period;
        if (newFpmf > nominal * 0.99 && newFpmf < nominal * 1.01) {
            ctx->calibratedFpmf = newFpmf;
            ctx->feedbackRateHz.store(newFpmf * 8000.0, std::memory_order_relaxed);
            // Log only every 10000th feedback — logging in the audio path is expensive
            if (feedbackCount % 10000 == 0) {
                LOGI("Feedback #%lld: fpmf=%.4f (%.1f Hz)",
                     (long long)feedbackCount, newFpmf, newFpmf * 8000.0);
            }
        }
    }

    // Resubmit for continuous tracking
    submitFeedbackUrb(ctx);
}

// ── ISO URB submission / reap ───────────────────────────────────────

/**
 * Submit the URB at ring[submitIdx] with the given packet layout.
 * @param numPackets  Actual number of packets (no zero-length padding)
 * Returns 0 on success, -1 on error.
 */
static int submitRingUrb(UsbAudioContext *ctx, const int *pktSizes, int numPackets, int totalBytes) {
    UrbSlot *slot = &ctx->ring[ctx->submitIdx];
    struct usbdevfs_urb *u = slot->urb;

    // Clear the full URB struct including iso_frame_desc (stale actual_length/status)
    size_t clearSize = sizeof(struct usbdevfs_urb) +
                       numPackets * sizeof(struct usbdevfs_iso_packet_desc);
    memset(u, 0, clearSize);

    u->type = USBDEVFS_URB_TYPE_ISO;
    u->flags = USBDEVFS_URB_ISO_ASAP;
    u->endpoint = (unsigned char)ctx->endpointOut;
    u->buffer = slot->buffer;
    u->buffer_length = totalBytes;
    u->number_of_packets = numPackets;
    for (int i = 0; i < numPackets; i++)
        u->iso_frame_desc[i].length = (unsigned)pktSizes[i];

    slot->dataLength = totalBytes;
    // Atomic uint64_t generation stamp: reaping compares this against the
    // ring epoch to detect stale completions from a previous epoch.
    slot->generation = ctx->urbGeneration.fetch_add(1, std::memory_order_acq_rel) + 1;

    int ret = ioctl(ctx->fd, USBDEVFS_SUBMITURB, u);
    if (ret < 0) {
        LOGE("SUBMITURB FAILED slot=%d ep=0x%02x bytes=%d pkts=%d errno=%d (%s)",
             ctx->submitIdx, ctx->endpointOut, totalBytes, numPackets, errno, strerror(errno));
        noteTransportStrike(ctx, errno);
        return -1;
    }

    slot->pending = true;
    ctx->submitIdx = (ctx->submitIdx + 1) % ctx->numUrbs;
    ctx->urbsInFlight++;
    return 0;
}

/**
 * Books a completed audio URB the kernel handed back. It is known by its own slot and
 * not by its turn: with one answer missed or counted twice the turns were out of step
 * for good, every later answer was taken for a stranger's, and a drain waited 1.9 s
 * for answers it had already thrown away (each tap on a song of another rate).
 *
 * @return true when it belongs to the running ring, false for a leftover of a drained one
 */
static bool bookCompletion(UsbAudioContext *ctx, const struct usbdevfs_urb *c) {
    for (int n = 0; n < ctx->numUrbs; n++) {
        const int idx = (ctx->reapIdx + n) % ctx->numUrbs;
        UrbSlot &slot = ctx->ring[idx];
        if (slot.urb != c) continue;
        const bool live = slot.pending && slot.generation >= ctx->epochBaseGeneration;
        slot.pending = false;
        if (!live) return false;
        ctx->reapIdx = (idx + 1) % ctx->numUrbs;
        if (ctx->urbsInFlight > 0) ctx->urbsInFlight--;
        return true;
    }
    return false;
}

/**
 * Reap one submitted URB. ISO URBs with ISO_ASAP complete in FIFO order, so
 * it is the oldest one; [bookCompletion] finds out which that is.
 *
 * IMPORTANT: REAPURBNDELAY returns ANY completed URB — audio or feedback.
 * If we get a feedback URB, we process it (update fpmf, resubmit) and
 * retry. This implements continuous real-time clock calibration on the
 * same thread as audio URB recycling — no second thread, no extra
 * synchronization.
 *
 * @param timeoutMs  Maximum wait in milliseconds
 * @return 0 = success (audio URB reaped), -1 = error, -2 = timeout
 */
static int reapOldestUrb(UsbAudioContext *ctx, int timeoutMs) {
    struct usbdevfs_urb *c = nullptr;

    // Poll with 125µs interval matching USB high-speed microframe timing.
    int iterations = timeoutMs * 8;  // 8 iterations per ms (125µs each)
    for (int i = 0; i < iterations; i++) {
        int ret = ioctl(ctx->fd, USBDEVFS_REAPURBNDELAY, &c);
        if (ret == 0 && c != nullptr) {
            // Check if this is a feedback URB (not an audio URB)
            if (c == ctx->feedbackUrb) {
                handleFeedbackCompletion(ctx);
                c = nullptr;  // retry — we need an audio URB
                continue;
            }
            // A leftover from a drained ring counts neither as consumed nor
            // as an error — just drop it and keep reaping.
            if (!bookCompletion(ctx, c)) {
                LOGW("reapOldestUrb: stale completion %p — dropped", (void *)c);
                c = nullptr;
                continue;
            }
            return 0;
        }
        if (ret < 0 && errno != EAGAIN) {
            LOGE("reapOldestUrb: error errno=%d (%s)", errno, strerror(errno));
            if (noteTransportStrike(ctx, errno)) return -3;  // detached
            return -1;
        }
        usleep(125);  // 125µs = 1 USB microframe
    }
    return -2;  // timeout
}

/**
 * Drain ALL in-flight URBs. Blocks until every URB is reaped or timeout.
 * @return Number of URBs successfully drained
 */
static int drainAllUrbs(UsbAudioContext *ctx) {
    int drained = 0;
    int initialCount = ctx->urbsInFlight;
    LOGI("drainAllUrbs: draining %d URBs (feedback=%s)...",
         initialCount, ctx->feedbackInFlight ? "in-flight" : "idle");

    // Discard the feedback URB first so it doesn't interfere with draining
    if (ctx->feedbackInFlight && ctx->feedbackUrb) {
        ioctl(ctx->fd, USBDEVFS_DISCARDURB, ctx->feedbackUrb);
        struct usbdevfs_urb *c = nullptr;
        for (int i = 0; i < 50; i++) {
            if (ioctl(ctx->fd, USBDEVFS_REAPURBNDELAY, &c) == 0 && c != nullptr) {
                if (c == ctx->feedbackUrb) break;
                // An audio URB that ended meanwhile: swallowed here, it was missed below.
                if (bookCompletion(ctx, c)) drained++;
                continue;
            }
            usleep(100);
        }
        ctx->feedbackInFlight = false;
    }

    // Phase 1: try to reap naturally (URBs that completed normally). The whole
    // ring is 80 ms at most, and one URB follows the other within a few.
    while (ctx->urbsInFlight > 0) {
        int result = reapOldestUrb(ctx, 60);
        if (result == 0) {
            drained++;
        } else {
            break;
        }
    }

    if (ctx->urbsInFlight > 0) {
        LOGW("drainAllUrbs: %d/%d reaped naturally, discarding remaining %d",
             drained, initialCount, ctx->urbsInFlight);

        // Phase 2: DISCARD all remaining URBs first
        int toDiscard = 0;
        for (int i = 0; i < ctx->numUrbs; i++) {
            if (!ctx->ring[i].pending) continue;
            ioctl(ctx->fd, USBDEVFS_DISCARDURB, ctx->ring[i].urb);
            toDiscard++;
        }

        // Phase 3: Reap ALL pending completions from the event ring.
        // CRITICAL: Don't match 1:1 with discards — REAPURBNDELAY returns
        // completions from ANY endpoint in ANY order. We must drain the
        // entire completion queue to prevent event ring accumulation that
        // would corrupt future streams.
        int reaped = 0;
        for (int attempt = 0; attempt < 150 && reaped < toDiscard; attempt++) {
            struct usbdevfs_urb *c = nullptr;
            int ret = ioctl(ctx->fd, USBDEVFS_REAPURBNDELAY, &c);
            if (ret == 0 && c != nullptr) {
                bookCompletion(ctx, c);
                reaped++;
            } else if (ret < 0 && errno != EAGAIN) {
                LOGE("drainAllUrbs: reap error errno=%d", errno);
                break;
            } else {
                usleep(1000);  // 1ms
            }
        }
        LOGI("drainAllUrbs: discarded %d, reaped %d completions", toDiscard, reaped);
        drained += reaped;

        // Phase 4: Flush any remaining stale completions (from previous
        // sessions' leaked feedback URBs, etc.)
        for (int i = 0; i < 10; i++) {
            struct usbdevfs_urb *c = nullptr;
            if (ioctl(ctx->fd, USBDEVFS_REAPURBNDELAY, &c) == 0 && c != nullptr) {
                LOGW("drainAllUrbs: flushed stale completion %p", c);
                drained++;
            } else {
                break;
            }
        }
    }

    // Reset ring to clean state. Bumping the epoch invalidates every slot
    // stamp, so any completion still in the kernel event ring is bailed
    // out as stale by reapOldestUrb instead of corrupting the fresh ring.
    bumpRingEpoch(ctx);
    for (int i = 0; i < USB_AUDIO_NUM_URBS; i++) ctx->ring[i].pending = false;
    ctx->urbsInFlight = 0;
    ctx->submitIdx = 0;
    ctx->reapIdx = 0;
    ctx->lastConsumeMs.store(nowMonotonicMs(), std::memory_order_release);
    if (ctx->running.load() && ctx->endpointFeedback > 0 && !ctx->feedbackInFlight) {
        submitFeedbackUrb(ctx);
    }

    LOGI("drainAllUrbs: drained %d/%d, ring reset", drained, initialCount);
    return drained;
}

// ── JNI entry points ────────────────────────────────────────────────

// Forward declaration (defined after integer padding functions, non-static for native-audio-engine)
void submitPcmToUrbs(UsbAudioContext *ctx, const uint8_t *pcmData, int totalBytes);

extern "C" {

static jlong createContext(jint fd, jint ifId, jint epOut, jint epFb,
                           jint rate, jint ch, jint bits, jint maxPkt,
                           jint dataInterval, jint feedbackPacketSize,
                           jint feedbackInterval, jint ringDurationMs,
                           jint settleDelayMs, jboolean continuousFeedback) {
    const int usbSpeed = ioctl(fd, USBDEVFS_GET_SPEED, 0);
    if (usbSpeed != USB_SPEED_FULL && usbSpeed != USB_SPEED_HIGH &&
        usbSpeed != USB_SPEED_SUPER && usbSpeed != USB_SPEED_SUPER_PLUS) {
        LOGE("Create: unsupported or unknown USB bus speed=%d; using Android audio output",
             usbSpeed);
        return 0;
    }
    LOGI("Create: fd=%d ep=0x%02x rate=%d ch=%d bits=%d maxPkt=%d ringMs=%d settleMs=%d",
         fd, epOut, rate, ch, bits, maxPkt, ringDurationMs, settleDelayMs);
    auto *ctx = new(std::nothrow) UsbAudioContext();
    if (!ctx) return 0;
    ctx->fd = fd;
    ctx->interfaceId = ifId;
    ctx->endpointOut = epOut;
    ctx->endpointFeedback = epFb;
    ctx->sampleRate = rate;
    ctx->channelCount = ch;
    ctx->bitDepth = bits;
    ctx->bytesPerSample = bits / 8;
    ctx->bytesPerFrame = (bits / 8) * ch;
    ctx->maxPacketSize = maxPkt;
    ctx->dataInterval = dataInterval > 0 ? dataInterval : 1;
    ctx->feedbackPacketSize = feedbackPacketSize == 3 || feedbackPacketSize == 4
            ? feedbackPacketSize : 4;
    ctx->feedbackInterval = feedbackInterval > 0 ? feedbackInterval : ctx->dataInterval;
    ctx->usbSpeed = usbSpeed;
    LOGI("Create descriptors: speed=%d dataInterval=%d feedbackPacket=%d "
         "feedbackInterval=%d maxPacket=%d", ctx->usbSpeed, ctx->dataInterval,
         ctx->feedbackPacketSize, ctx->feedbackInterval, ctx->maxPacketSize);
    ctx->running.store(false);
    ctx->transferBuffer = nullptr;
    ctx->transferBufferCapacity = 0;
    ctx->framesWritten = 0;
    ctx->interfaceClaimed = true;
    ctx->submitIdx = 0;
    ctx->reapIdx = 0;
    ctx->urbsInFlight = 0;
    ctx->ringAllocated = false;
    ctx->frameAccumulator = 0.0;
    ctx->calibratedFpmf = rate * packetPeriodMicroframes(ctx) / 8000.0;
    ctx->residualBytes = 0;
    memset(ctx->residualBuffer, 0, sizeof(ctx->residualBuffer));
    memset(ctx->ring, 0, sizeof(ctx->ring));
    ctx->feedbackUrb = nullptr;
    ctx->feedbackInFlight = false;
    memset(ctx->feedbackBuffer, 0, sizeof(ctx->feedbackBuffer));

    // Phase 2 USB core defaults.
    ctx->settleDelayMs = settleDelayMs > 0 ? settleDelayMs : USB_AUDIO_DEFAULT_SETTLE_DELAY_MS;
    ctx->continuousFeedback = continuousFeedback == JNI_TRUE;
    ctx->urbGeneration.store(0, std::memory_order_release);
    ctx->ringEpoch.store(1, std::memory_order_release);
    ctx->epochBaseGeneration = 1;
    ctx->transportStrikes.store(0);
    ctx->detached.store(false);
    ctx->recoveryAttempted.store(false);
    ctx->framesConsumed.store(0);
    ctx->stallDetected.store(false);
    ctx->submittedHash.store(14695981039346656037ULL, std::memory_order_relaxed);
    ctx->submittedBytes.store(0, std::memory_order_relaxed);
    ctx->feedbackRateHz.store(0.0, std::memory_order_relaxed);
    ctx->feedbackCount.store(0, std::memory_order_relaxed);
    ctx->xrunCount.store(0, std::memory_order_relaxed);
    ctx->lastConsumeMs.store(nowMonotonicMs(), std::memory_order_release);
    // Ring duration is ms-derived and clamped to [16, 80] URBs; the array
    // itself stays allocated at the compile-time maximum.
    ctx->ringDurationMs = ringDurationMs > 0 ? ringDurationMs : 28;
    ctx->numUrbs = numUrbsForRingMs(ctx->ringDurationMs, usbSpeed, ctx->dataInterval);
    for (int i = 0; i < USB_AUDIO_NUM_URBS; i++) ctx->ring[i].generation = 0;
    LOGI("Create: ring=%d URBs from %d ms (speed=%d interval=%d), settle=%d ms",
         ctx->numUrbs, ctx->ringDurationMs, usbSpeed, ctx->dataInterval, ctx->settleDelayMs);

    if (!allocRing(ctx)) {
        delete ctx;
        return 0;
    }

    if (!allocFeedbackUrb(ctx)) {
        freeRing(ctx);
        delete ctx;
        return 0;
    }

    return reinterpret_cast<jlong>(ctx);
}

JNIEXPORT jlong JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioCreate(
        JNIEnv *, jobject, jint fd, jint ifId, jint epOut, jint epFb,
        jint rate, jint ch, jint bits, jint maxPkt, jint dataInterval,
        jint feedbackPacketSize, jint feedbackInterval) {
    // Legacy signature kept for native-audio-engine: default ring (~28 ms),
    // default 35 ms settle, continuous feedback off (xHCI-safe default).
    return createContext(fd, ifId, epOut, epFb, rate, ch, bits, maxPkt,
                         dataInterval, feedbackPacketSize, feedbackInterval,
                         28, USB_AUDIO_DEFAULT_SETTLE_DELAY_MS, JNI_FALSE);
}

JNIEXPORT jlong JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioCreateEx(
        JNIEnv *, jobject, jint fd, jint ifId, jint epOut, jint epFb,
        jint rate, jint ch, jint bits, jint maxPkt, jint dataInterval,
        jint feedbackPacketSize, jint feedbackInterval,
        jint ringDurationMs, jint settleDelayMs, jboolean continuousFeedback) {
    return createContext(fd, ifId, epOut, epFb, rate, ch, bits, maxPkt,
                         dataInterval, feedbackPacketSize, feedbackInterval,
                         ringDurationMs, settleDelayMs, continuousFeedback);
}

JNIEXPORT jboolean JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioSetAltSetting(
        JNIEnv *, jobject, jlong h, jint alt) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return JNI_FALSE;
    struct usbdevfs_setinterface si = {};
    si.interface = (unsigned)ctx->interfaceId;
    si.altsetting = (unsigned)alt;
    int r = ioctl(ctx->fd, USBDEVFS_SETINTERFACE, &si);
    LOGI("setAlt(%d,%d): ret=%d errno=%d", ctx->interfaceId, alt, r, errno);
    if (r >= 0 && alt != 0) {
        // DAC PLL/reconfiguration settle: after the alt (format) changes the
        // DAC re-locks its PLL; feeding it ISO data before that produces
        // garbage. Configurable, 35 ms default.
        usleep((useconds_t)ctx->settleDelayMs * 1000);
    }
    return r >= 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioSetSampleRate(
        JNIEnv *, jobject, jlong h, jint rate, jint csId) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return JNI_FALSE;
    ctx->sampleRate = rate;
    // A new clock frequency means the DAC's PLL re-locks; wait out the
    // configurable settle delay (default 35 ms) before more data flows.
    if (ctx->settleDelayMs > 0) usleep((useconds_t)ctx->settleDelayMs * 1000);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioStart(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return JNI_FALSE;
    ctx->running.store(true);
    ctx->framesWritten = 0;
    ctx->submitIdx = 0;
    ctx->reapIdx = 0;
    ctx->urbsInFlight = 0;
    ctx->frameAccumulator = 0.0;
    ctx->residualBytes = 0;
    // New ring epoch: completions stamped with an older epoch are bailed.
    bumpRingEpoch(ctx);
    for (int i = 0; i < USB_AUDIO_NUM_URBS; i++) ctx->ring[i].pending = false;
    ctx->framesConsumed.store(0);
    ctx->stallDetected.store(false);
    ctx->submittedHash.store(14695981039346656037ULL, std::memory_order_relaxed);
    ctx->submittedBytes.store(0, std::memory_order_relaxed);
    ctx->feedbackRateHz.store(0.0, std::memory_order_relaxed);
    ctx->feedbackCount.store(0, std::memory_order_relaxed);
    ctx->xrunCount.store(0, std::memory_order_relaxed);
    ctx->lastConsumeMs.store(nowMonotonicMs(), std::memory_order_release);
    // SCHED_FIFO prio 80 → nice -19 → mlock, best effort (see helper).
    LOGI("Start: thread priority = %s", configureAudioThreadPriority());

    // Initial calibration from the DAC's async feedback endpoint.
    // Pipeline is empty here, so REAPURBNDELAY can only return the feedback URB.
    const double packetPeriod = packetPeriodMicroframes(ctx);
    double nominalFpmf = ctx->sampleRate * packetPeriod / 8000.0;
    ctx->calibratedFpmf = nominalFpmf;

    if (ctx->endpointFeedback > 0 &&
        (USB_AUDIO_ENABLE_CONTINUOUS_FEEDBACK || ctx->continuousFeedback)) {
        double fb = readFeedback(ctx->fd, ctx->endpointFeedback, ctx->feedbackPacketSize);
        if (fb > 0) {
            const double period = ctx->usbSpeed == USB_SPEED_FULL
                    ? static_cast<double>(ctx->dataInterval) : packetPeriod;
            const double candidate = fb * period;
            if (candidate >= nominalFpmf * 0.98 && candidate <= nominalFpmf * 1.02) {
                ctx->calibratedFpmf = candidate;
                LOGI("Start: initial feedback=%.4f fpmf (%.1f Hz), nominal=%.4f (%.1f Hz)",
                     fb, fb * 8000.0, nominalFpmf, nominalFpmf * 8000.0);
            } else {
                LOGW("Start: feedback %.4f outside ±2%% of nominal %.4f; keeping nominal",
                     candidate, nominalFpmf);
            }
        } else {
            LOGW("Start: feedback not responding, using nominal %.4f fpmf", nominalFpmf);
        }

        // Start continuous feedback: submit a feedback URB that will be
        // automatically recycled in the reap loop during streaming.
        // The host controller schedules the feedback endpoint once per
        // microframe (~1 ms effective interval).
        submitFeedbackUrb(ctx);
    }

    LOGI("Start: rate=%d ch=%d bits=%d ring=%d slots×%dpkt fpmf=%.4f feedback=%s",
         ctx->sampleRate, ctx->channelCount, ctx->bitDepth,
         USB_AUDIO_NUM_URBS, USB_AUDIO_PACKETS_PER_URB,
         ctx->calibratedFpmf,
         ctx->feedbackInFlight ? "continuous" : "one-shot");
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioWrite(
        JNIEnv *env, jobject, jlong h, jfloatArray pcm) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx || !ctx->running.load()) return;

    jint totalSamples = env->GetArrayLength(pcm);
    if (totalSamples <= 0) return;
    int totalFrames = totalSamples / ctx->channelCount;
    int totalBytes = totalSamples * ctx->bytesPerSample;

    // Resize transfer buffer if needed
    if (!ctx->transferBuffer || ctx->transferBufferCapacity < totalBytes) {
        free(ctx->transferBuffer);
        ctx->transferBuffer = (uint8_t *)malloc(totalBytes);
        ctx->transferBufferCapacity = totalBytes;
    }

    struct timespec writeStart, writeEnd;
    clock_gettime(CLOCK_MONOTONIC, &writeStart);
    static long writeCallCount = 0;
    writeCallCount++;

    // Convert float PCM to target bit depth
    jfloat *f = env->GetFloatArrayElements(pcm, nullptr);
    if (!f) return;
    switch (ctx->bitDepth) {
        case 16: convertFloatToInt16(f, ctx->transferBuffer, totalSamples); break;
        case 24: convertFloatToInt24(f, ctx->transferBuffer, totalSamples); break;
        case 32: convertFloatToInt32(f, ctx->transferBuffer, totalSamples); break;
        default: env->ReleaseFloatArrayElements(pcm, f, JNI_ABORT); return;
    }
    env->ReleaseFloatArrayElements(pcm, f, JNI_ABORT);

    // Submit converted PCM to USB pipeline (shared with raw path)
    submitPcmToUrbs(ctx, ctx->transferBuffer, totalBytes);

    ctx->framesWritten += totalFrames;

    clock_gettime(CLOCK_MONOTONIC, &writeEnd);
    long writeUs = (writeEnd.tv_sec - writeStart.tv_sec) * 1000000L +
                   (writeEnd.tv_nsec - writeStart.tv_nsec) / 1000L;
    // Log every call that took > 10ms, or every 100th call
    if (writeUs > 10000 || writeCallCount % 100 == 0) {
        LOGI("nativeWrite #%ld: %d samples, %ldus (%.1fms), inflight=%d",
             writeCallCount, totalSamples, writeUs, writeUs / 1000.0, ctx->urbsInFlight);
    }

    // Periodic logging (~once per second)
    if (ctx->framesWritten % ctx->sampleRate < (int64_t)totalFrames) {
        LOGI("Write: %lld frames (~%.0f sec) inflight=%d fpmf=%.4f (%.1f Hz)",
             (long long)ctx->framesWritten, (double)ctx->framesWritten/ctx->sampleRate,
             ctx->urbsInFlight, ctx->calibratedFpmf, ctx->calibratedFpmf * 8000.0);
    }
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioStop(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return;
    ctx->running.store(false);
    LOGI("Stop: %lld frames, %d URBs in flight",
         (long long)ctx->framesWritten, ctx->urbsInFlight);
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativePump(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx || !ctx->running.load()) return;
    // Reap completions while ExoPlayer is fetching the next bytes. If nobody
    // reaps during that gap, the ring stays full and the next write times out.
    for (int i = 0; i < 32 && (ctx->urbsInFlight > 0 || ctx->feedbackInFlight); i++) {
        struct usbdevfs_urb *c = nullptr;
        int ret = ioctl(ctx->fd, USBDEVFS_REAPURBNDELAY, &c);
        if (ret == 0 && c != nullptr) {
            if (c == ctx->feedbackUrb) {
                handleFeedbackCompletion(ctx);
                continue;
            }
            bookCompletion(ctx, c);
            continue;
        }
        break;
    }
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeFlush(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return;
    ctx->frameAccumulator = 0.0;
    ctx->residualBytes = 0;
    LOGI("Flush: frameAccumulator and residual reset (framesWritten=%lld)",
         (long long)ctx->framesWritten);
}

JNIEXPORT jint JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeDrainUrbs(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return 0;
    ctx->running.store(false);
    return drainAllUrbs(ctx);
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioDestroy(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return;
    ctx->running.store(false);

    if (ctx->urbsInFlight > 0) {
        drainAllUrbs(ctx);
    }

    freeRing(ctx);
    free(ctx->feedbackUrb);
    ctx->feedbackUrb = nullptr;
    free(ctx->transferBuffer);
    LOGI("Destroy: %lld frames total", (long long)ctx->framesWritten);
    delete ctx;
}

JNIEXPORT jboolean JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeIsRunning(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return JNI_FALSE;
    return ctx->running.load() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeGetFramesWritten(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return 0;
    return (jlong)ctx->framesWritten;
}

JNIEXPORT jint JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbSpeed(
        JNIEnv *, jclass, jint fd) {
    return ioctl(fd, USBDEVFS_GET_SPEED, 0);
}

JNIEXPORT jint JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbReset(
        JNIEnv *, jclass, jint fd) {
    LOGI("USBDEVFS_RESET fd=%d", fd);
    int ret = ioctl(fd, USBDEVFS_RESET, 0);
    if (ret < 0) { LOGE("RESET FAILED errno=%d", errno); return ret; }
    LOGI("RESET OK, claiming interfaces...");
    struct usbdevfs_ioctl cmd = {}; cmd.ifno = 0; cmd.ioctl_code = USBDEVFS_DISCONNECT;
    ioctl(fd, USBDEVFS_IOCTL, &cmd);
    int i0 = 0; ioctl(fd, USBDEVFS_CLAIMINTERFACE, &i0);
    cmd.ifno = 1; ioctl(fd, USBDEVFS_IOCTL, &cmd);
    int i1 = 1; ioctl(fd, USBDEVFS_CLAIMINTERFACE, &i1);
    struct usbdevfs_setinterface si = {}; si.interface = 1; si.altsetting = 0;
    ioctl(fd, USBDEVFS_SETINTERFACE, &si);
    return 0;
}

// ── Phase 2 USB core JNI surface ────────────────────────────────────

JNIEXPORT jint JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeSetRingDurationMs(
        JNIEnv *, jobject, jlong h, jint ringDurationMs) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return 0;
    ctx->ringDurationMs = ringDurationMs > 0 ? ringDurationMs : 28;
    ctx->numUrbs = numUrbsForRingMs(ctx->ringDurationMs, ctx->usbSpeed, ctx->dataInterval);
    return ctx->numUrbs;
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeSetSettleDelayMs(
        JNIEnv *, jobject, jlong h, jint settleDelayMs) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return;
    ctx->settleDelayMs = settleDelayMs > 0 ? settleDelayMs : USB_AUDIO_DEFAULT_SETTLE_DELAY_MS;
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeSetContinuousFeedback(
        JNIEnv *, jobject, jlong h, jboolean enabled) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return;
    ctx->continuousFeedback = enabled == JNI_TRUE;
}

JNIEXPORT jint JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeGetTransportStrikes(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return 0;
    return ctx->transportStrikes.load();
}

JNIEXPORT jboolean JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeIsDetached(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return JNI_FALSE;
    return ctx->detached.load() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeGetFramesConsumed(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return 0;
    return (jlong)ctx->framesConsumed.load(std::memory_order_acquire);
}

/**
 * Exact last-consumed-frame resume: after a recover, position tracking and
 * the frame accumulator continue from the frame the DAC actually consumed,
 * so the stream resumes without a gap or a repeat.
 */
JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeResumeFromFrame(
        JNIEnv *, jobject, jlong h, jlong frame) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return;
    ctx->framesConsumed.store(frame, std::memory_order_release);
    ctx->framesWritten = frame;
    ctx->frameAccumulator = 0.0;
    ctx->residualBytes = 0;
    ctx->stallDetected.store(false);
    ctx->submittedHash.store(14695981039346656037ULL, std::memory_order_relaxed);
    ctx->submittedBytes.store(0, std::memory_order_relaxed);
    ctx->feedbackRateHz.store(0.0, std::memory_order_relaxed);
    ctx->feedbackCount.store(0, std::memory_order_relaxed);
    ctx->xrunCount.store(0, std::memory_order_relaxed);
    ctx->lastConsumeMs.store(nowMonotonicMs(), std::memory_order_release);
    LOGI("resumeFromFrame: %lld", (long long)frame);
}

JNIEXPORT jstring JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeConfigureAudioThread(
        JNIEnv *env, jobject) {
    const char *result = configureAudioThreadPriority();
    return env->NewStringUTF(result);
}

JNIEXPORT jlong JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeGetSubmittedHash(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    return ctx ? static_cast<jlong>(ctx->submittedHash.load(std::memory_order_relaxed)) : 0L;
}

JNIEXPORT jlong JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeGetSubmittedBytes(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    return ctx ? static_cast<jlong>(ctx->submittedBytes.load(std::memory_order_relaxed)) : 0L;
}

JNIEXPORT jdouble JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeGetFeedbackRateHz(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    return ctx ? ctx->feedbackRateHz.load(std::memory_order_relaxed) : 0.0;
}

JNIEXPORT jlong JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeGetFeedbackCount(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    return ctx ? static_cast<jlong>(ctx->feedbackCount.load(std::memory_order_relaxed)) : 0L;
}

JNIEXPORT jlong JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeGetXrunCount(
        JNIEnv *, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    return ctx ? static_cast<jlong>(ctx->xrunCount.load(std::memory_order_relaxed)) : 0L;
}

} // extern "C" — pause for non-JNI functions used by native-audio-engine

// ── Integer padding (lossless, zero float) ──────────────────────────

// 16-bit → 24-bit packed: zero-fill LSB byte, copy 2 bytes
void padInt16ToInt24(const uint8_t *src, uint8_t *dst, int numSamples) {
    for (int i = 0; i < numSamples; i++) {
        dst[i * 3]     = 0;
        dst[i * 3 + 1] = src[i * 2];
        dst[i * 3 + 2] = src[i * 2 + 1];
    }
}

// 16-bit → 32-bit: shift left 16
void padInt16ToInt32(const uint8_t *src, uint8_t *dst, int numSamples) {
    auto *out = reinterpret_cast<int32_t *>(dst);
    auto *in16 = reinterpret_cast<const int16_t *>(src);
    for (int i = 0; i < numSamples; i++) out[i] = (int32_t)in16[i] << 16;
}

// int32 (24-bit sign-extended from libFLAC) → 32-bit: shift left 8
void shiftInt32From24(const uint8_t *src, uint8_t *dst, int numSamples) {
    auto *out = reinterpret_cast<int32_t *>(dst);
    auto *in32 = reinterpret_cast<const int32_t *>(src);
    for (int i = 0; i < numSamples; i++) out[i] = in32[i] << 8;
}

// 24-bit packed (3 bytes/sample) → 32-bit: read 3 bytes, sign-extend, shift left 8
void padInt24ToInt32(const uint8_t *src, uint8_t *dst, int numSamples) {
    auto *out = reinterpret_cast<int32_t *>(dst);
    for (int i = 0; i < numSamples; i++) {
        int32_t s = src[i*3] | (src[i*3+1] << 8) | (src[i*3+2] << 16);
        if (s & 0x800000) s |= 0xFF000000;  // sign-extend from 24 to 32 bits
        out[i] = s << 8;  // shift to fill 32-bit range
    }
}

// 32-bit → 24-bit packed (3 bytes/sample)
void packInt32ToInt24(const uint8_t *src, uint8_t *dst, int numSamples) {
    // Take the top 3 of 4 bytes (standard 32→24 truncation, equivalent to >>8).
    // Do NOT sniff for "right-aligned 24-bit" and take the low 3 bytes: that
    // discards the MSB of a full-scale 32-bit sample and swings level wildly.
    for (int i = 0; i < numSamples; i++) {
        dst[i * 3]     = src[i * 4 + 1];
        dst[i * 3 + 1] = src[i * 4 + 2];
        dst[i * 3 + 2] = src[i * 4 + 3];
    }
}

// 24-bit packed → 16-bit (for 16-bit-only DACs)
void packInt24ToInt16(const uint8_t *src, uint8_t *dst, int numSamples) {
    for (int i = 0; i < numSamples; i++) {
        dst[i * 2]     = src[i * 3 + 1];
        dst[i * 2 + 1] = src[i * 3 + 2];
    }
}

// 32-bit → 16-bit (for 16-bit-only DACs)
void packInt32ToInt16(const uint8_t *src, uint8_t *dst, int numSamples) {
    for (int i = 0; i < numSamples; i++) {
        dst[i * 2]     = src[i * 4 + 2];
        dst[i * 2 + 1] = src[i * 4 + 3];
    }
}

// 24-bit-in-32-bit (right-aligned, 4 B/sample) → S32_LE padded (left-
// justified): shift left 8. Lossless — the low byte was zero padding.
void pad24In32ToS32LE(const uint8_t *src, uint8_t *dst, int numSamples) {
    shiftInt32From24(src, dst, numSamples);
}

// S32_LE → S24_3LE (3-byte packed little-endian): top 3 of 4 bytes.
void packS32LEToS24_3LE(const uint8_t *src, uint8_t *dst, int numSamples) {
    packInt32ToInt24(src, dst, numSamples);
}

// S16_LE → S24_3LE: zero-fill the LSB byte.
void padS16LEToS24_3LE(const uint8_t *src, uint8_t *dst, int numSamples) {
    padInt16ToInt24(src, dst, numSamples);
}

// ── Shared URB submission logic ─────────────────────────────────────

/**
 * Submit PCM data (already in the target bit depth) to the USB pipeline.
 * Used by both nativeUsbAudioWrite (float path) and nativeUsbAudioWriteRaw.
 */
static uint64_t fnv1aHash(const uint8_t *data, int bytes, uint64_t hash) {
    for (int i = 0; i < bytes; ++i) {
        hash ^= data[i];
        hash *= 1099511628211ULL;
    }
    return hash;
}

void submitPcmToUrbs(UsbAudioContext *ctx, const uint8_t *pcmData, int totalBytes) {
    if (pcmData && totalBytes > 0) {
        uint64_t hash = ctx->submittedHash.load(std::memory_order_relaxed);
        hash = fnv1aHash(pcmData, totalBytes, hash);
        ctx->submittedHash.store(hash, std::memory_order_relaxed);
        ctx->submittedBytes.fetch_add(static_cast<uint64_t>(totalBytes),
                                      std::memory_order_relaxed);
        const int64_t limit = ctx->captureLimit.load(std::memory_order_relaxed);
        if (limit > 0) {
            std::lock_guard<std::mutex> guard(ctx->captureLock);
            const int64_t room = limit - static_cast<int64_t>(ctx->capture.size());
            if (room > 0) {
                const int n = static_cast<int>(room < totalBytes ? room : totalBytes);
                ctx->capture.insert(ctx->capture.end(), pcmData, pcmData + n);
            }
        }
    }
    // Prepend any residual bytes from the previous call to avoid
    // micro-discontinuities (pops) at buffer boundaries.
    const uint8_t *data = pcmData;
    int dataLen = totalBytes;
    uint8_t *mergedBuf = nullptr;

    if (ctx->residualBytes > 0 && totalBytes > 0) {
        dataLen = ctx->residualBytes + totalBytes;
        mergedBuf = (uint8_t *)malloc(dataLen);
        if (mergedBuf) {
            memcpy(mergedBuf, ctx->residualBuffer, ctx->residualBytes);
            memcpy(mergedBuf + ctx->residualBytes, pcmData, totalBytes);
            data = mergedBuf;
        }
        ctx->residualBytes = 0;
    }

    int offset = 0;
    // Use calibrated fpmf from DAC's async feedback endpoint (read at start).
    // This matches the DAC's actual hardware clock instead of the nominal rate.
    double fpmf = ctx->calibratedFpmf;

    while (offset < dataLen && ctx->running.load()) {
        int pktSizes[USB_AUDIO_PACKETS_PER_URB];
        int numPackets = 0;
        int urbBytes = 0;
        const double savedAccumulator = ctx->frameAccumulator;

        for (int p = 0; p < USB_AUDIO_PACKETS_PER_URB; p++) {
            int remaining = dataLen - offset - urbBytes;
            if (remaining <= 0) break;

            ctx->frameAccumulator += fpmf;
            int frames = (int)ctx->frameAccumulator;
            ctx->frameAccumulator -= frames;
            int b = frames * ctx->bytesPerFrame;

            if (ctx->maxPacketSize > 0 && b > ctx->maxPacketSize) {
                LOGE("Packet exceeds endpoint wMaxPacketSize: bytes=%d max=%d rate=%d interval=%d",
                     b, ctx->maxPacketSize, ctx->sampleRate, ctx->dataInterval);
                ctx->running.store(false);
                break;
            }

            if (urbBytes + b > USB_AUDIO_URB_BUFFER_SIZE) {
                break;
            }

            if (b > remaining) {
                // Not enough data for a full packet — don't truncate.
                // Save remaining data for next call to avoid short ISO packets
                // that create silence microframes in the xHCI schedule.
                break;
            }

            pktSizes[p] = b;
            urbBytes += b;
            numPackets++;
        }
        if (numPackets <= 0 || urbBytes <= 0) {
            ctx->frameAccumulator = savedAccumulator;
            break;
        }

        // Never submit short URBs (< full packet count). Short URBs create
        // empty ISO microframes in the xHCI schedule — the DAC receives
        // silence for those microframes → audible click/pop.
        // Instead, roll back frameAccumulator and save leftover data for the next write() call.
        if (numPackets < USB_AUDIO_PACKETS_PER_URB) {
            ctx->frameAccumulator = savedAccumulator;
            int leftover = dataLen - offset;
            if (leftover > 0 && leftover <= (int)sizeof(ctx->residualBuffer)) {
                memcpy(ctx->residualBuffer, data + offset, leftover);
                ctx->residualBytes = leftover;
            }
            break;
        }

        if (ctx->urbsInFlight >= ctx->numUrbs) {
            int result = reapOldestUrb(ctx, 200);
            if (result == -2) {
                // 250 ms zero-consumption stall guard: the ring has been full
                // and nothing was reaped for USB_AUDIO_STALL_GUARD_MS, which
                // means the DAC stopped clocking (usually a detach). Count it
                // as a transport strike and recover instead of spinning.
                int64_t nowMs = nowMonotonicMs();
                int64_t lastMs = ctx->lastConsumeMs.load(std::memory_order_acquire);
                if (nowMs - lastMs >= USB_AUDIO_STALL_GUARD_MS) {
                    LOGW("submitPcmToUrbs: zero-consumption stall %lld ms — stall guard fired",
                         (long long)(nowMs - lastMs));
                    ctx->stallDetected.store(true);
                    if (noteTransportStrike(ctx, EPROTO)) {
                        free(mergedBuf);
                        return;  // detached: fail closed
                    }
                    ctx->lastConsumeMs.store(nowMs, std::memory_order_release);
                }
                // A forward seek leaves the ring full while the next network
                // bytes are still downloading. Killing the stream here is what
                // stops audio after ~2s and sticks ExoPlayer on BUFFERING.
                LOGW("submitPcmToUrbs: reap timeout, inflight=%d — drain and continue",
                     ctx->urbsInFlight);
                ctx->xrunCount.fetch_add(1, std::memory_order_relaxed);
                drainAllUrbs(ctx);
                continue;
            } else if (result < 0) {
                ctx->running.store(false);
                free(mergedBuf);
                return;
            }
        }

        UrbSlot *slot = &ctx->ring[ctx->submitIdx];
        memcpy(slot->buffer, data + offset, urbBytes);

        if (submitRingUrb(ctx, pktSizes, numPackets, urbBytes) < 0) {
            LOGE("submitPcmToUrbs: submit failed, stopping stream");
            ctx->running.store(false);
            free(mergedBuf);
            return;
        }
        offset += urbBytes;
        // Exact last-consumed-frame bookkeeping: resume after a recover
        // continues from the frame the DAC actually received last.
        if (ctx->bytesPerFrame > 0) {
            ctx->framesConsumed.store(
                    ctx->framesConsumed.load(std::memory_order_relaxed) + urbBytes / ctx->bytesPerFrame,
                    std::memory_order_release);
        }
        ctx->lastConsumeMs.store(nowMonotonicMs(), std::memory_order_release);
    }

    // Save any leftover bytes for the next call.
    // This catches sub-frame leftovers (the short-URB case is handled above).
    int leftover = dataLen - offset;
    if (leftover > 0 && leftover <= (int)sizeof(ctx->residualBuffer) && ctx->residualBytes == 0) {
        memcpy(ctx->residualBuffer, data + offset, leftover);
        ctx->residualBytes = leftover;
    }

    free(mergedBuf);
}

// ── Raw bytes write (no float, for libFLAC integer path) ────────────

extern "C" {  // resume JNI functions

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioWriteRaw(
        JNIEnv *env, jobject, jlong h, jbyteArray pcm, jint inputBitDepth) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx || !ctx->running.load()) return;

    jint inputBytes = env->GetArrayLength(pcm);
    if (inputBytes <= 0) return;

    int inputBps = inputBitDepth / 8;
    int totalSamples = inputBytes / inputBps;
    int totalFrames = totalSamples / ctx->channelCount;
    int outputBytes = totalSamples * ctx->bytesPerSample;

    // Resize transfer buffer if needed
    if (!ctx->transferBuffer || ctx->transferBufferCapacity < outputBytes) {
        free(ctx->transferBuffer);
        ctx->transferBuffer = (uint8_t *)malloc(outputBytes);
        ctx->transferBufferCapacity = outputBytes;
    }

    jbyte *rawData = env->GetByteArrayElements(pcm, nullptr);
    if (!rawData) return;

    // Bit-depth matching: pad/pack input to DAC's bit depth (lossless integer ops)
    if (inputBitDepth == 32 && ctx->bitDepth == 32) {
        // Pass through unchanged. Do NOT sniff for "right-aligned 24-bit"
        // samples and shift them up 8 bits — that raises level ~48 dB and
        // clips/distorts. The producer must deliver correctly scaled 32-bit.
        memcpy(ctx->transferBuffer, rawData, inputBytes);
    } else if (inputBitDepth == ctx->bitDepth) {
        // Same bit depth (16->16 or 24->24): zero-copy
        memcpy(ctx->transferBuffer, rawData, inputBytes);
    } else if (inputBitDepth == 16 && ctx->bitDepth == 24) {
        padInt16ToInt24((uint8_t *)rawData, ctx->transferBuffer, totalSamples);
    } else if (inputBitDepth == 16 && ctx->bitDepth == 32) {
        padInt16ToInt32((uint8_t *)rawData, ctx->transferBuffer, totalSamples);
    } else if (inputBitDepth == 24 && ctx->bitDepth == 32) {
        // 24-bit packed (3 bytes/sample) → 32-bit: sign-extend + shift left 8
        padInt24ToInt32((uint8_t *)rawData, ctx->transferBuffer, totalSamples);
    } else if (inputBitDepth == 32 && ctx->bitDepth == 24) {
        packInt32ToInt24((uint8_t *)rawData, ctx->transferBuffer, totalSamples);
    } else if (inputBitDepth == 24 && ctx->bitDepth == 16) {
        packInt24ToInt16((uint8_t *)rawData, ctx->transferBuffer, totalSamples);
    } else if (inputBitDepth == 32 && ctx->bitDepth == 16) {
        packInt32ToInt16((uint8_t *)rawData, ctx->transferBuffer, totalSamples);
    } else {
        LOGE("WriteRaw: unsupported bit-depth conversion %d → %d", inputBitDepth, ctx->bitDepth);
        env->ReleaseByteArrayElements(pcm, rawData, JNI_ABORT);
        return;
    }

    env->ReleaseByteArrayElements(pcm, rawData, JNI_ABORT);

    // Submit to USB pipeline
    submitPcmToUrbs(ctx, ctx->transferBuffer, outputBytes);

    ctx->framesWritten += totalFrames;
    if (ctx->framesWritten % ctx->sampleRate < (int64_t)totalFrames) {
        LOGI("WriteRaw: %lld frames (~%.0f sec) inflight=%d inputBits=%d fpmf=%.4f fb#%lld",
             (long long)ctx->framesWritten, (double)ctx->framesWritten/ctx->sampleRate,
             ctx->urbsInFlight, inputBitDepth, ctx->calibratedFpmf,
             (long long)ctx->feedbackCount.load(std::memory_order_relaxed));
    }
}

// Wire format codes for nativeUsbAudioWriteRawEx.
#define USB_FMT_S16_LE        16
#define USB_FMT_S24_3LE       24
#define USB_FMT_S24_IN_32_LE  25  // 24-bit right-aligned in a 32-bit container
#define USB_FMT_S32_LE        32

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioWriteRawEx(
        JNIEnv *env, jobject, jlong h, jbyteArray pcm, jint inputFormat) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx || !ctx->running.load()) return;

    jint inputBytes = env->GetArrayLength(pcm);
    if (inputBytes <= 0) return;

    // Bytes per input sample for each wire format.
    int inputBps;
    switch (inputFormat) {
        case USB_FMT_S16_LE:       inputBps = 2; break;
        case USB_FMT_S24_3LE:      inputBps = 3; break;
        case USB_FMT_S24_IN_32_LE: inputBps = 4; break;
        case USB_FMT_S32_LE:       inputBps = 4; break;
        default:
            LOGE("WriteRawEx: unsupported wire format %d", inputFormat);
            return;
    }
    int totalSamples = inputBytes / inputBps;
    int totalFrames = totalSamples / ctx->channelCount;
    int outputBytes = totalSamples * ctx->bytesPerSample;

    if (!ctx->transferBuffer || ctx->transferBufferCapacity < outputBytes) {
        free(ctx->transferBuffer);
        ctx->transferBuffer = (uint8_t *)malloc(outputBytes);
        ctx->transferBufferCapacity = outputBytes;
    }

    jbyte *rawData = env->GetByteArrayElements(pcm, nullptr);
    if (!rawData) return;

    // Route the explicit wire format to the DAC's subslot, padded 24-in-32
    // S32_LE included. Unsupported combinations fail closed (return without
    // submitting) — never fake PCM into the mixer.
    bool routed = true;
    const uint8_t *in = (const uint8_t *)rawData;
    switch (inputFormat) {
        case USB_FMT_S32_LE:
            if (ctx->bitDepth == 32) {
                memcpy(ctx->transferBuffer, rawData, inputBytes);
            } else if (ctx->bitDepth == 24) {
                packS32LEToS24_3LE(in, ctx->transferBuffer, totalSamples);
            } else if (ctx->bitDepth == 16) {
                packInt32ToInt16(in, ctx->transferBuffer, totalSamples);
            } else routed = false;
            break;
        case USB_FMT_S24_IN_32_LE:
            // Padded 24-in-32 → S32_LE (shift left 8), then down if needed.
            if (ctx->bitDepth == 32) {
                pad24In32ToS32LE(in, ctx->transferBuffer, totalSamples);
            } else if (ctx->bitDepth == 24) {
                uint8_t tmp[USB_AUDIO_URB_BUFFER_SIZE];
                if (totalSamples * 4 <= (int)sizeof(tmp)) {
                    pad24In32ToS32LE(in, tmp, totalSamples);
                    packS32LEToS24_3LE(tmp, ctx->transferBuffer, totalSamples);
                } else routed = false;
            } else if (ctx->bitDepth == 16) {
                uint8_t tmp[USB_AUDIO_URB_BUFFER_SIZE];
                if (totalSamples * 4 <= (int)sizeof(tmp)) {
                    pad24In32ToS32LE(in, tmp, totalSamples);
                    packInt32ToInt16(tmp, ctx->transferBuffer, totalSamples);
                } else routed = false;
            } else routed = false;
            break;
        case USB_FMT_S24_3LE:
            if (ctx->bitDepth == 32) {
                padInt24ToInt32(in, ctx->transferBuffer, totalSamples);
            } else if (ctx->bitDepth == 24) {
                memcpy(ctx->transferBuffer, rawData, inputBytes);
            } else if (ctx->bitDepth == 16) {
                packInt24ToInt16(in, ctx->transferBuffer, totalSamples);
            } else routed = false;
            break;
        case USB_FMT_S16_LE:
            if (ctx->bitDepth == 32) {
                padInt16ToInt32(in, ctx->transferBuffer, totalSamples);
            } else if (ctx->bitDepth == 24) {
                padS16LEToS24_3LE(in, ctx->transferBuffer, totalSamples);
            } else if (ctx->bitDepth == 16) {
                memcpy(ctx->transferBuffer, rawData, inputBytes);
            } else routed = false;
            break;
    }
    if (!routed) {
        LOGE("WriteRawEx: unsupported route fmt=%d → bits=%d — failing closed",
             inputFormat, ctx->bitDepth);
        env->ReleaseByteArrayElements(pcm, rawData, JNI_ABORT);
        return;
    }

    env->ReleaseByteArrayElements(pcm, rawData, JNI_ABORT);

    submitPcmToUrbs(ctx, ctx->transferBuffer, outputBytes);

    ctx->framesWritten += totalFrames;
    ctx->framesConsumed.store(
            ctx->framesConsumed.load(std::memory_order_relaxed),
            std::memory_order_release);
}

} // extern "C"


// ── Debug measurement: wire capture ─────────────────────────────────
extern "C" JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeStartCapture(
        JNIEnv *, jobject, jlong h, jlong limitBytes) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return;
    std::lock_guard<std::mutex> guard(ctx->captureLock);
    ctx->capture.clear();
    ctx->capture.reserve(static_cast<size_t>(limitBytes > 0 ? limitBytes : 0));
    ctx->captureLimit.store(limitBytes, std::memory_order_relaxed);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeTakeCapture(
        JNIEnv *env, jobject, jlong h) {
    auto *ctx = reinterpret_cast<UsbAudioContext *>(h);
    if (!ctx) return env->NewByteArray(0);
    std::lock_guard<std::mutex> guard(ctx->captureLock);
    jbyteArray out = env->NewByteArray(static_cast<jsize>(ctx->capture.size()));
    if (out && !ctx->capture.empty()) {
        env->SetByteArrayRegion(out, 0, static_cast<jsize>(ctx->capture.size()),
                                reinterpret_cast<const jbyte *>(ctx->capture.data()));
    }
    ctx->capture.clear();
    ctx->captureLimit.store(0, std::memory_order_relaxed);
    return out;
}
