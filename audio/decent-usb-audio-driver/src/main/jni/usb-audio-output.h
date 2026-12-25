/**
 * @file usb-audio-output.h
 * @brief Direct USB audio output context for bit-perfect playback.
 *
 * Pipeline architecture:
 * - Pre-allocated ring buffer of 64 URB slots
 * - Each URB = 8 ISO packets (1ms of audio at high-speed)
 * - URBs complete in FIFO order (ISO_ASAP guarantees this)
 * - No malloc/free during streaming — avoids MTE pointer tag issues
 */

#pragma once

#include <atomic>
#include <mutex>
#include <vector>
#include <cstdint>
#include <linux/usbdevice_fs.h>

/**
 * Number of isochronous packets per URB submission.
 * At USB high-speed (125us microframes), 8 packets = 1ms of audio.
 */
#define USB_AUDIO_PACKETS_PER_URB 8

/** Keep feedback out of the shared audio submit/reap queue because concurrent
 *  ISO IN feedback URBs on the same usbdevfs fd disrupt ISO OUT timing on Android xHCI. */
#define USB_AUDIO_ENABLE_CONTINUOUS_FEEDBACK 0

/**
 * Number of URBs in the ring buffer.
 * 80 URBs ≈ 80 ms of in-flight audio at 44.1 kHz, which empirically gives
 * the xHCI host controller enough scheduling headroom to maintain
 * continuous isochronous output without underruns on commodity Android
 * SoCs. Smaller pipelines (< ~64 URBs at 44.1 kHz) trigger glitches as
 * the ring drains faster than the URB submit/reap cycle can refill it.
 */
#define USB_AUDIO_NUM_URBS 80

/** Hard floor/ceiling for the ms-derived ring size (see UsbRingGeometry). */
#define USB_AUDIO_MIN_URBS 16
#define USB_AUDIO_MAX_URBS 80

/**
 * Default DAC PLL / reconfiguration settle delay in milliseconds.
 * After a SET_CUR sample-rate write or an alt-setting change the DAC's
 * PLL needs time to lock before isochronous data may flow; 35 ms is the
 * safe default. Configurable via the create-ex JNI entry point.
 */
#define USB_AUDIO_DEFAULT_SETTLE_DELAY_MS 35

/** Zero-consumption stall guard: if the ring stays full and not a single
 *  byte is consumed for this long, the DAC stopped clocking (detach). */
#define USB_AUDIO_STALL_GUARD_MS 250

/** Transport strikes (-EPROTO/-EXDEV/ENODEV) tolerated before the detach
 *  watchdog declares the device gone and runs recovery. */
#define USB_AUDIO_MAX_TRANSPORT_STRIKES 3

/**
 * Max bytes per URB data buffer.
 * Generously sized (16 KB) for 352.8/384/768 kHz 32-bit stereo and bInterval > 1
 * endpoints so residual buffers and URB slots never overflow or drop frames.
 */
#define USB_AUDIO_URB_BUFFER_SIZE 16384

/**
 * One slot in the pre-allocated URB ring buffer.
 * The URB struct and data buffer are allocated once at stream creation
 * and reused for the lifetime of the stream. This avoids all MTE
 * pointer tag issues since we never pass malloc'd pointers through
 * the kernel and back.
 */
struct UrbSlot {
    /**
     * The URB struct, heap-allocated with enough trailing space for
     * USB_AUDIO_PACKETS_PER_URB iso_frame_desc entries.
     */
    struct usbdevfs_urb *urb;

    /** Data buffer for PCM audio. Fixed size, pre-allocated. */
    uint8_t *buffer;

    /** Actual number of bytes written to buffer for current submission. */
    int dataLength;

    /** Handed to the kernel and not seen back yet. */
    bool pending;

    /**
     * Submission generation, stamped from ctx->urbGeneration at submit time.
     * A reaped URB whose slot generation does not match the current ring epoch
     * is a stale completion (left over from a drained/reset ring) and is
     * bailed out instead of being counted as a live completion.
     */
    uint64_t generation;
};

/**
 * Aggregate state for one USB audio output stream.
 */
struct UsbAudioContext {
    int fd;
    int interfaceId;
    int endpointOut;
    int endpointFeedback;
    int32_t sampleRate;
    int32_t channelCount;
    int32_t bitDepth;
    int32_t bytesPerSample;
    int32_t bytesPerFrame;
    int32_t maxPacketSize;
    int32_t dataInterval;
    int32_t feedbackPacketSize;
    int32_t feedbackInterval;
    int32_t usbSpeed;

    std::atomic<bool> running;

    /** Scratch buffer for PCM format conversion (float -> int16/24/32). */
    uint8_t *transferBuffer;
    int32_t transferBufferCapacity;

    int64_t framesWritten;
    bool interfaceClaimed;

    // ── Ring buffer ─────────────────────────────────────────────
    /** Pre-allocated URB slots. Never freed during streaming. */
    UrbSlot ring[USB_AUDIO_NUM_URBS];

    /** Index of next slot to fill and submit (wraps modulo NUM_URBS). */
    int submitIdx;

    /** Index of next slot to reap (wraps modulo NUM_URBS). */
    int reapIdx;

    /** Number of URBs currently submitted and not yet reaped. */
    int urbsInFlight;

    /** Whether ring buffers have been allocated. */
    bool ringAllocated;

    /** Fractional accumulator for sample-rate-to-packet-size conversion. */
    double frameAccumulator;

    /**
     * Frames per microframe, calibrated from the DAC's async feedback endpoint.
     * More accurate than the nominal sampleRate/8000.0 calculation because it
     * reflects the DAC's actual hardware clock frequency.
     * E.g., nominal 44100Hz = 5.5125 fpmf, but DAC may report 5.5127 (44101.6Hz).
     * Without calibration, the drift causes periodic pops as the DAC's internal
     * buffer underflows or overflows.
     */
    double calibratedFpmf;

    /**
     * Residual buffer for bytes that didn't align to a complete frame
     * at the end of a write() call. Prepended to the next call's data
     * to avoid micro-discontinuities (pops) at buffer boundaries.
     * Max size = bytesPerFrame - 1 (e.g., 7 bytes for 32-bit stereo).
     */
    uint8_t residualBuffer[USB_AUDIO_URB_BUFFER_SIZE];
    int residualBytes;

    // ── Continuous feedback ─────────────────────────────────────
    /**
     * Dedicated URB for the async feedback endpoint. Submitted at start
     * and continuously recycled during streaming. When the reap loop
     * gets this URB instead of an audio URB, it updates calibratedFpmf
     * and resubmits — tracking the DAC's actual clock in real-time.
     * Effective polling interval is ~1 ms (the host controller schedules
     * the feedback endpoint once per microframe).
     */
    struct usbdevfs_urb *feedbackUrb;
    uint8_t feedbackBuffer[4];
    bool feedbackInFlight;

    // ── Phase 2 USB core ────────────────────────────────────────────
    /** Effective ring size, ms-derived and clamped to [16, 80]. The ring
     *  array is still allocated at USB_AUDIO_NUM_URBS; only the first
     *  numUrbs slots take part in submit/reap. */
    int numUrbs;
    /** Ring duration in ms that numUrbs was derived from (diagnostics). */
    int ringDurationMs;

    /** DAC PLL/reconfiguration settle delay, default 35 ms. */
    int settleDelayMs;

    /** Runtime switch for continuous async feedback (per-DAC quirk). */
    bool continuousFeedback;

    /** Monotonic URB submission generation counter (atomic uint64_t). */
    std::atomic<uint64_t> urbGeneration;

    /** Ring epoch: bumped on start/drain/reset. Slots stamped with an older
     *  epoch are stale and their completions are bailed out. */
    std::atomic<uint64_t> ringEpoch;

    /**
     * First generation of the current ring epoch: set to
     * urbGeneration+1 at every epoch bump. A reaped slot whose generation is
     * below this belongs to a previous epoch — a stale completion.
     */
    uint64_t epochBaseGeneration;

    /** Transport-error strikes (-EPROTO/-EXDEV/ENODEV/ESHUTDOWN). */
    std::atomic<int> transportStrikes;
    /** Set when the detach watchdog declared the device gone. */
    std::atomic<bool> detached;
    /** True after the 3-strike recovery sequence ran. */
    std::atomic<bool> recoveryAttempted;

    /** Frames actually packed into submitted URBs (last-consumed frame). */
    std::atomic<int64_t> framesConsumed;

    /** Stall guard: monotonic ms timestamp of the last byte consumption. */
    std::atomic<int64_t> lastConsumeMs;
    /** Set when the 250 ms zero-consumption stall guard fired. */
    std::atomic<bool> stallDetected;

    /** Debug/Stage-2 proof: FNV-1a over the exact bytes handed to SUBMITURB. */
    std::atomic<uint64_t> submittedHash{14695981039346656037ULL};
    std::atomic<uint64_t> submittedBytes{0};
    // Debug measurement: a copy of the first captureLimit payload bytes
    // submitted to the DAC (after every conversion/packing). Off when 0.
    std::mutex captureLock;
    std::vector<uint8_t> capture;
    std::atomic<int64_t> captureLimit{0};
    /** Async-feedback clock as reported by the DAC, in Hz. */
    std::atomic<double> feedbackRateHz{0.0};
    std::atomic<int64_t> feedbackCount{0};
    /** Ring-full reap timeouts that had to drain to recover (USB xruns). */
    std::atomic<uint64_t> xrunCount{0};
};

// ── Functions accessible from native-audio-engine ──────────────────

/**
 * Submit PCM data (already in the target bit depth) to the USB pipeline.
 * Blocks when the URB ring is full (natural backpressure from DAC clock).
 */
void submitPcmToUrbs(UsbAudioContext *ctx, const uint8_t *pcmData, int totalBytes);

/** 16-bit → 32-bit: shift left 16. */
void padInt16ToInt32(const uint8_t *src, uint8_t *dst, int numSamples);

/** 24-bit packed (3 bytes/sample) → 32-bit: sign-extend + shift left 8. */
void padInt24ToInt32(const uint8_t *src, uint8_t *dst, int numSamples);

/** int32 (24-bit sign-extended from libFLAC) → 32-bit: shift left 8. */
void shiftInt32From24(const uint8_t *src, uint8_t *dst, int numSamples);

// ── Phase 2 USB core helpers (non-static, shared with the engine) ──

/** Parse an async feedback payload: 4 bytes = Q16.16, 3 bytes = Q10.14.
 *  Returns frames-per-microframe, or 0 when the payload is unusable. */
double parseFeedbackValue(const uint8_t *fb, int packetSize);

/** 24-bit-in-32-bit container (right-aligned, 4 bytes/sample) → S32_LE
 *  padded (left-justified): shift left 8. Lossless. */
void pad24In32ToS32LE(const uint8_t *src, uint8_t *dst, int numSamples);

/** S32_LE → S24_3LE (3-byte packed little-endian): top 3 of 4 bytes. */
void packS32LEToS24_3LE(const uint8_t *src, uint8_t *dst, int numSamples);

/** S16_LE → S24_3LE: zero-fill LSB. */
void padS16LEToS24_3LE(const uint8_t *src, uint8_t *dst, int numSamples);

/** ms-derived ring size: clamp(round(ringDurationMs / msPerUrb), 16, 80). */
int numUrbsForRingMs(int ringDurationMs, int usbSpeed, int dataInterval);
