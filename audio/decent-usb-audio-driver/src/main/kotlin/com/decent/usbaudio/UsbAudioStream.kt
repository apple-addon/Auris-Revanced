package com.decent.usbaudio

import android.util.Log

/**
 * JNI handle for a direct USB audio output stream.
 *
 * This class is the Kotlin counterpart of the native [UsbAudioContext] defined
 * in [usb-audio-output.cpp]. It sends PCM data directly to a USB Audio Class 2.0
 * DAC via Linux usbdevfs isochronous transfers, bypassing the entire Android
 * audio stack (AudioFlinger, AudioTrack, AAudio).
 *
 * Pipeline: 80 URBs in flight, each carrying 8 ISO packets (1 ms of audio).
 * Total pipeline buffer: ~80 ms.
 *
 * Rate transition lifecycle (per USB Audio Class 2.0 spec, verified via xHCI ftrace):
 * ```
 * stream.stop()           // stop accepting writes
 * stream.drainUrbs()      // block until ALL in-flight URBs complete
 * stream.release()        // free native context
 * // Kotlin layer does: setAlt(0) -> SET_CUR rate -> setAlt(N)
 * newStream = UsbAudioStream(fd, ...)
 * newStream.start()
 * newStream.write(pcm)    // pipeline fills naturally
 * ```
 *
 * @param fd               File descriptor from [android.hardware.usb.UsbDeviceConnection.getFileDescriptor]
 * @param interfaceId      Audio streaming interface number (typically 1)
 * @param endpointOut      Isochronous OUT endpoint address (e.g. 0x01)
 * @param endpointFeedback Feedback IN endpoint address (e.g. 0x81), or 0 if unused
 * @param sampleRate       Initial sample rate in Hz
 * @param channelCount     Number of channels (1=mono, 2=stereo)
 * @param bitDepth         Bits per sample (16, 24, or 32)
 * @param maxPacketSize    Max packet size from endpoint descriptor
 */
class UsbAudioStream(
        fd: Int,
        interfaceId: Int,
        endpointOut: Int,
        endpointFeedback: Int,
        sampleRate: Int,
        channelCount: Int,
        bitDepth: Int,
        maxPacketSize: Int,
        dataInterval: Int,
        feedbackPacketSize: Int,
        feedbackInterval: Int,
        /** Ring duration in ms; converted to a URB count clamped to 16–80. */
        ringDurationMs: Int = UsbRingGeometry.DEFAULT_RING_MS,
        /** DAC PLL/reconfiguration settle delay in ms (default 35). */
        settleDelayMs: Int = DacQuirkProfile.DEFAULT_SETTLE_DELAY_MS,
        /** Per-DAC quirk: keep the async feedback endpoint polled continuously. */
        continuousFeedback: Boolean = false,
) {

    /** Native UsbAudioContext pointer. Exposed for NativeAudioEngine which
     *  shares the same USB context for direct submitPcmToUrbs calls. */
    var nativeHandle: Long = 0L
        private set

    init {
        nativeHandle = nativeUsbAudioCreateEx(
                fd, interfaceId, endpointOut, endpointFeedback,
                sampleRate, channelCount, bitDepth, maxPacketSize,
                dataInterval, feedbackPacketSize, feedbackInterval,
                ringDurationMs, settleDelayMs, continuousFeedback
        )
        if (nativeHandle == 0L) {
            Log.e(TAG, "nativeUsbAudioCreateEx returned 0 — check logcat for native errors")
        }
    }

    /** True when the native context was created successfully. */
    val isReady: Boolean
        get() = nativeHandle != 0L

    /** True when the stream is actively running (after start, before stop/error). */
    val isAlive: Boolean
        get() = nativeHandle != 0L && nativeIsRunning(nativeHandle)

    /** Total frames written to USB since last start(). Used for position tracking. */
    val framesWritten: Long
        get() = if (nativeHandle != 0L) nativeGetFramesWritten(nativeHandle) else 0L

    /**
     * Select alternate setting on the USB streaming interface.
     * This determines the active format (bit depth) of the endpoint.
     *
     * @param altSetting Alternate setting number (1-4 typically)
     * @return True on success
     */
    fun setAltSetting(altSetting: Int): Boolean {
        if (nativeHandle == 0L) return false
        return nativeUsbAudioSetAltSetting(nativeHandle, altSetting)
    }

    /**
     * Configure the DAC's sample rate via UAC2 SET_CUR control request.
     *
     * @param sampleRateHz  Target sample rate (e.g. 44100, 96000)
     * @param clockSourceId UAC2 Clock Source entity ID. Pass 0 to skip
     *                      (some DACs auto-detect from the data stream).
     * @return True on success
     */
    fun setSampleRate(sampleRateHz: Int, clockSourceId: Int = 0): Boolean {
        if (nativeHandle == 0L) return false
        return nativeUsbAudioSetSampleRate(nativeHandle, sampleRateHz, clockSourceId)
    }

    /**
     * Start the USB audio stream. The pipeline fills naturally with
     * data from subsequent [write] calls.
     */
    fun start(): Boolean {
        if (nativeHandle == 0L) return false
        return nativeUsbAudioStart(nativeHandle)
    }

    /**
     * Write interleaved float32 PCM to the USB DAC.
     *
     * The native layer converts to the target bit depth, splits into
     * 1ms URBs (8 ISO packets each), and manages the 64-URB pipeline.
     * This call blocks when the pipeline is full (natural backpressure
     * matching the DAC's clock rate).
     *
     * @param pcmBuffer Interleaved float PCM; length = frameCount * channelCount
     */
    fun write(pcmBuffer: FloatArray) {
        if (nativeHandle == 0L) return
        nativeUsbAudioWrite(nativeHandle, pcmBuffer)
    }

    /**
     * Write raw integer PCM bytes directly to the USB DAC (no float conversion).
     *
     * The native layer pads the input bit depth to the DAC's bit depth using
     * lossless integer operations (shift left, zero-fill LSBs). This is the
     * true bit-perfect path — zero float math in the entire pipeline.
     *
     * @param pcmBuffer Raw PCM bytes (interleaved, little-endian)
     * @param encoding  Media3 PCM encoding constant (C.ENCODING_PCM_16BIT, etc.)
     */
    fun writeRaw(pcmBuffer: ByteArray, encoding: Int) {
        if (nativeHandle == 0L) return
        val inputBitDepth = when (encoding) {
            2 -> 16   // C.ENCODING_PCM_16BIT
            0x15 -> 24 // C.ENCODING_PCM_24BIT
            0x16 -> 32 // C.ENCODING_PCM_32BIT
            else -> return
        }
        nativeUsbAudioWriteRaw(nativeHandle, pcmBuffer, inputBitDepth)
    }

    /** Writes already packed DoP24 or native raw-DSD32 without PCM conversion. */
    fun writeDsd(dsdBuffer: ByteArray, wireBits: Int) {
        require(wireBits == 24 || wireBits == 32) { "DSD wire format must be DoP24 or raw-DSD32" }
        if (nativeHandle == 0L) return
        nativeUsbAudioWriteRaw(nativeHandle, dsdBuffer, wireBits)
    }

    /**
     * Write raw PCM in an explicit wire format. Padded 24-in-32 S32_LE is
     * supported alongside S24_3LE and S16_LE; routes the DAC cannot carry
     * fail closed in native code (nothing is submitted).
     */
    fun writeRawFormat(pcmBuffer: ByteArray, wireFormat: Int) {
        if (nativeHandle == 0L) return
        nativeUsbAudioWriteRawEx(nativeHandle, pcmBuffer, wireFormat)
    }

    /** Re-size the ring at runtime; returns the effective URB count (16–80). */
    fun setRingDurationMs(ringDurationMs: Int): Int =
        if (nativeHandle == 0L) 0 else nativeSetRingDurationMs(nativeHandle, ringDurationMs)

    /** Configure the DAC PLL/reconfiguration settle delay (default 35 ms). */
    fun setSettleDelayMs(settleDelayMs: Int) {
        if (nativeHandle == 0L) return
        nativeSetSettleDelayMs(nativeHandle, settleDelayMs)
    }

    fun setContinuousFeedback(enabled: Boolean) {
        if (nativeHandle == 0L) return
        nativeSetContinuousFeedback(nativeHandle, enabled)
    }

    /** Transport strikes (-EPROTO/-EXDEV family) seen since creation. */
    val transportStrikes: Int
        get() = if (nativeHandle != 0L) nativeGetTransportStrikes(nativeHandle) else 0

    /** True after the detach watchdog declared the device gone (3 strikes). */
    val isDetached: Boolean
        get() = nativeHandle != 0L && nativeIsDetached(nativeHandle)

    /** FNV-1a over the exact bytes handed to USBDEVFS_SUBMITURB. */
    val submittedHash: Long
        get() = if (nativeHandle != 0L) nativeGetSubmittedHash(nativeHandle) else 0L

    /**
     * Debug measurement: copy the next [limitBytes] payload bytes submitted to
     * the DAC (after conversion and DoP/raw packing). [takeCapture] returns
     * them and stops capturing.
     */
    fun startCapture(limitBytes: Long) {
        if (nativeHandle != 0L) nativeStartCapture(nativeHandle, limitBytes)
    }

    fun takeCapture(): ByteArray = if (nativeHandle != 0L) nativeTakeCapture(nativeHandle) else ByteArray(0)

    /** Payload bytes covered by [submittedHash]. */
    val submittedBytes: Long
        get() = if (nativeHandle != 0L) nativeGetSubmittedBytes(nativeHandle) else 0L

    /** DAC async-feedback clock in Hz (0 until feedback is seen). */
    val feedbackRateHz: Double
        get() = if (nativeHandle != 0L) nativeGetFeedbackRateHz(nativeHandle) else 0.0

    /** Completed async-feedback packets since start. */
    val feedbackCount: Long
        get() = if (nativeHandle != 0L) nativeGetFeedbackCount(nativeHandle) else 0L

    /** Ring-full reap timeouts that had to drain to recover. */
    val xrunCount: Long
        get() = if (nativeHandle != 0L) nativeGetXrunCount(nativeHandle) else 0L

    /** Frames actually packed into submitted URBs — the last-consumed frame. */
    val framesConsumed: Long
        get() = if (nativeHandle != 0L) nativeGetFramesConsumed(nativeHandle) else 0L

    /**
     * Resume after a recovery at the exact last-consumed frame: position
     * tracking and the packet accumulator continue from [frame], so there is
     * no gap and no repeated audio.
     */
    fun resumeFromFrame(frame: Long) {
        if (nativeHandle == 0L) return
        nativeResumeFromFrame(nativeHandle, frame)
    }

    /**
     * Same-format flush: resets the packet accumulator and residual buffer
     * only. The interface claim, alt setting and clock are deliberately kept
     * — this is the cheap flush used on seek within the same format.
     */
    fun flushSameFormat() = flush()

    /** Best-effort audio-thread priority: SCHED_FIFO 80 → nice -19 → mlock. */
    fun configureAudioThread(): String = nativeConfigureAudioThread()

    /**
     * Stop accepting new writes. Does NOT drain the pipeline.
     * Call [drainUrbs] after this to wait for all in-flight URBs to complete.
     */
    fun stop() {
        if (nativeHandle == 0L) return
        nativeUsbAudioStop(nativeHandle)
    }

    /**
     * Reset the frame accumulator and residual buffer. Called on seek/flush
     * to prevent packet size jitter and boundary pops after a discontinuity.
     */
    fun flush() {
        if (nativeHandle == 0L) return
        nativeFlush(nativeHandle)
    }

    /** Reap finished transfers while the player is loading the next audio. */
    fun pump() {
        if (nativeHandle == 0L) return
        nativePump(nativeHandle)
    }

    /**
     * Drain all in-flight URBs. Blocks until every URB is reaped.
     *
     * This MUST be called after [stop] and BEFORE the Kotlin layer calls
     * setAlt(0) on the USB device. The xHCI Configure Endpoint Command
     * triggered by setAlt(0) frees the isochronous ring — if any URBs
     * are still in the ring, the host controller state becomes corrupted.
     *
     * @return Number of URBs successfully drained
     */
    fun drainUrbs(): Int {
        if (nativeHandle == 0L) return 0
        return nativeDrainUrbs(nativeHandle)
    }

    /**
     * Release all native resources. The instance must not be used after this.
     */
    fun release() {
        if (nativeHandle == 0L) return
        nativeUsbAudioDestroy(nativeHandle)
        nativeHandle = 0L
        Log.i(TAG, "UsbAudioStream released")
    }

    // JNI declarations

    private external fun nativeUsbAudioCreateEx(
            fd: Int, interfaceId: Int, endpointOut: Int, endpointFeedback: Int,
            sampleRate: Int, channelCount: Int, bitDepth: Int, maxPacketSize: Int,
            dataInterval: Int, feedbackPacketSize: Int, feedbackInterval: Int,
            ringDurationMs: Int, settleDelayMs: Int, continuousFeedback: Boolean
    ): Long

    private external fun nativeUsbAudioSetAltSetting(handle: Long, altSetting: Int): Boolean
    private external fun nativeUsbAudioSetSampleRate(handle: Long, sampleRateHz: Int, clockSourceId: Int): Boolean
    private external fun nativeUsbAudioStart(handle: Long): Boolean
    private external fun nativeUsbAudioWrite(handle: Long, pcmBuffer: FloatArray)
    private external fun nativeUsbAudioWriteRaw(handle: Long, pcmBuffer: ByteArray, inputBitDepth: Int)
    private external fun nativeUsbAudioWriteRawEx(handle: Long, pcmBuffer: ByteArray, inputFormat: Int)
    private external fun nativeSetRingDurationMs(handle: Long, ringDurationMs: Int): Int
    private external fun nativeSetSettleDelayMs(handle: Long, settleDelayMs: Int)
    private external fun nativeSetContinuousFeedback(handle: Long, enabled: Boolean)
    private external fun nativeGetTransportStrikes(handle: Long): Int
    private external fun nativeIsDetached(handle: Long): Boolean
    private external fun nativeGetFramesConsumed(handle: Long): Long
    private external fun nativeResumeFromFrame(handle: Long, frame: Long)
    private external fun nativeConfigureAudioThread(): String
    private external fun nativeUsbAudioStop(handle: Long)
    private external fun nativeFlush(handle: Long)
    private external fun nativePump(handle: Long)
    private external fun nativeDrainUrbs(handle: Long): Int
    private external fun nativeUsbAudioDestroy(handle: Long)
    private external fun nativeIsRunning(handle: Long): Boolean
    private external fun nativeGetFramesWritten(handle: Long): Long
    private external fun nativeGetSubmittedHash(handle: Long): Long
    private external fun nativeStartCapture(handle: Long, limitBytes: Long)
    private external fun nativeTakeCapture(handle: Long): ByteArray
    private external fun nativeGetSubmittedBytes(handle: Long): Long
    private external fun nativeGetFeedbackRateHz(handle: Long): Double
    private external fun nativeGetFeedbackCount(handle: Long): Long
    private external fun nativeGetXrunCount(handle: Long): Long

    companion object {
        private const val TAG = "UsbAudioStream"

        // Wire format codes for writeRawFormat / nativeUsbAudioWriteRawEx.
        const val FMT_S16_LE = 16
        const val FMT_S24_3LE = 24
        /** 24-bit right-aligned in a 32-bit container, padded to S32_LE on wire. */
        const val FMT_S24_IN_32_LE = 25
        const val FMT_S32_LE = 32

        init {
            System.loadLibrary("decent_usb_audio")
        }

        /**
         * Perform a USB port reset on the device. Resets the DAC's clock state.
         * The fd remains valid but all interface claims are released.
         * @return 0 on success, negative on error
         */
        @JvmStatic
        external fun nativeUsbReset(fd: Int): Int

        @JvmStatic
        external fun nativeUsbSpeed(fd: Int): Int

        /** "full" (USB 1.1, 1 ms frames), "high" (USB 2.0, 125 µs microframes)… */
        fun usbSpeedName(fd: Int): String = when (runCatching { nativeUsbSpeed(fd) }.getOrDefault(-1)) {
            1 -> "low"
            2 -> "full"
            3 -> "high"
            4 -> "wireless"
            5 -> "super"
            6 -> "super+"
            else -> "unknown"
        }
    }
}
