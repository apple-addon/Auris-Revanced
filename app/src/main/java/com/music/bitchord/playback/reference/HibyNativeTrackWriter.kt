package com.music.bitchord.playback.reference

import android.media.AudioFormat
import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * Media3 encoding -> OtHiByTrackUtils.createTrack(sampleRate, channels, sampleSize, formatType).
 *
 * formatType=1 is the only PCM formatType verified by an official Roon call
 * path for PCM16, PCM24_PACKED and PCM32
 * (docs/native_audit/discovered_contracts.json, `hiby.createTrackFormats`).
 * PCM_FLOAT has no official float call site, so its formatType stays
 * UNRESOLVED and it is deliberately never mapped here.
 */
internal data class HibyPcmFormat(val sampleBits: Int, val formatType: Int) {
    val bytesPerSample: Int get() = sampleBits / 8

    companion object {
        const val OFFICIAL_PCM_FORMAT_TYPE = 1

        fun fromMedia3Encoding(encoding: Int): HibyPcmFormat? = when (encoding) {
            AudioFormat.ENCODING_PCM_16BIT -> HibyPcmFormat(16, OFFICIAL_PCM_FORMAT_TYPE)
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> HibyPcmFormat(24, OFFICIAL_PCM_FORMAT_TYPE)
            AudioFormat.ENCODING_PCM_32BIT -> HibyPcmFormat(32, OFFICIAL_PCM_FORMAT_TYPE)
            else -> null
        }
    }
}

/** Which volume domain a setVolume call was routed to. */
enum class HibyVolumeDomain { NONE, HARDWARE, DIGITAL }

/** Published volume routing: domain chosen by the USB volume lock, plus the readback. */
data class HibyVolumeState(
    val domain: HibyVolumeDomain = HibyVolumeDomain.NONE,
    val requested: Int = -1,
    val readback: Int = -1,
)

/** Test seam: every native HiBy call funnels through here. */
internal open class HibyNativeOps {
    open fun ensureLoaded() = ReferenceNativeBridge.ensureLoaded()
    open fun prepareBuffer(capacityBytes: Int): Int = ReferenceNativeBridge.nativePrepareHibyBuffer(capacityBytes)
    open fun createTrack(sampleRate: Int, channels: Int, sampleBits: Int, formatType: Int): Int =
        ReferenceNativeBridge.nativeCreateHibyTrack(sampleRate, channels, sampleBits, formatType)
    open fun writePcm(buffer: ByteBuffer, byteCount: Int): Int = ReferenceNativeBridge.nativeWriteHibyPcm(buffer, byteCount)
    open fun streamStart(): Int = ReferenceNativeBridge.nativeHibyStreamStart()
    open fun streamEnd(): Int = ReferenceNativeBridge.nativeHibyStreamEnd()
    open fun release(): Int = ReferenceNativeBridge.nativeHibyRelease()
    open fun destruct(): Int = ReferenceNativeBridge.nativeHibyDestruct()
    open fun nowConsumed(output: LongArray): Long = ReferenceNativeBridge.nativeHibyNowConsumed(output)
    open fun closeHiby() = ReferenceNativeBridge.nativeCloseHiby()
}

/** Single owner of HiBy's process-global OtHiByTrackUtils native output. */
object HibyNativeTrackWriter {
    private const val BUFFER_BYTES = 256 * 1024
    /** Bounded write retry: total ceiling 2000ms, 1ms backoff between attempts. */
    private const val WRITE_RETRY_CEILING_MS = 2000L
    private const val WRITE_RETRY_BACKOFF_MS = 1L
    /** Pause watchdog: a paused stream whose nowConsumed stalls this long is ended. */
    private const val PAUSE_STALL_MS = 250L

    // --- JVM-test seams; production defaults are the real native bridge. ---
    internal var ops: HibyNativeOps = HibyNativeOps()
    internal var nanoClock: () -> Long = { System.nanoTime() }
    internal var sleeper: (Long) -> Unit = { ms -> Thread.sleep(ms) }

    private val defaultVolumeSink: (String, Int) -> Int? = { key, value ->
        val host = ReferenceEngineLoader.hibyHost
        if (host == null) {
            null
        } else {
            // setOutputRule writes the SmartAv int attr and reads it back; a
            // verified readback is the published value, anything else is
            // re-read once through outputRule before giving up.
            when (val writeState = host.setOutputRule(key, value)) {
                is NativeSettingState.Verified -> writeState.readback
                else -> {
                    val readState = host.outputRule(key)
                    if (readState is NativeSettingState.Verified) readState.readback else null
                }
            }
        }
    }
    internal var volumeSink: (String, Int) -> Int? = defaultVolumeSink

    private val bytesWritten = AtomicLong(0)
    private val framesWritten = AtomicLong(0)
    private val framesConsumed = AtomicLong(0)
    private val writeCancelled = AtomicBoolean(false)
    private var sampleRate = 0
    private var channels = 0
    private var sampleBits = 0
    private var formatType = 0
    private var configured = false
    private var failed = false
    private var owner = 0
    private var paused = false
    private var pauseStalled = false
    private var lastConsumedChangeNanos = 0L
    private var frozenPositionUs: Long? = null
    private var storedPendingDeviceId = 0
    private var deviceReconfigurePending = false

    private val mutableVolume = MutableStateFlow(HibyVolumeState())
    /** Live volume routing; NONE means no loaded host accepted the last write. */
    val volumeState: StateFlow<HibyVolumeState> = mutableVolume.asStateFlow()

    private val frameBytes: Int get() = channels * (sampleBits / 8)

    val isConfigured: Boolean get() = configured && !failed
    fun owns(ownerToken: Int): Boolean = configured && owner == ownerToken

    /** The full stored track format, or null when nothing is configured. */
    internal val currentFormat: HibyPcmFormat?
        get() = if (configured && sampleBits > 0) HibyPcmFormat(sampleBits, formatType) else null

    val pendingDeviceId: Int get() = storedPendingDeviceId
    val reconfigurePending: Boolean get() = deviceReconfigurePending

    @Synchronized
    fun configure(sampleRateHz: Int, channelCount: Int, sampleBits: Int, formatType: Int, ownerToken: Int): Boolean {
        if (configured && owner != ownerToken) return false
        close(ownerToken)
        require(sampleRateHz > 0 && channelCount > 0 && sampleBits in 8..64 && formatType >= 0) {
            "Invalid PCM format"
        }
        ops.ensureLoaded()
        check(ops.prepareBuffer(BUFFER_BYTES) == 0) {
            "nativePrepareHibyBuffer failed"
        }
        val result = ops.createTrack(sampleRateHz, channelCount, sampleBits, formatType)
        if (result < 0) {
            failed = true
            ReferenceEngineLoader.markHibyOutput(
                NativeStreamState.FAILED,
                "INIT FAILED: OtHiByTrackUtils.createTrack=$result (${HibyErrorCodes.describe(result)})",
            )
            return false
        }
        // createTrack==0 is NOT success (returnZeroMeansSuccess=false): the track
        // stays OPEN until a monotonic positive nowConsumed proves playback.
        sampleRate = sampleRateHz
        channels = channelCount
        this.sampleBits = sampleBits
        this.formatType = formatType
        owner = ownerToken
        bytesWritten.set(0)
        framesWritten.set(0)
        framesConsumed.set(0)
        writeCancelled.set(false)
        paused = false
        pauseStalled = false
        frozenPositionUs = null
        lastConsumedChangeNanos = nanoClock()
        failed = false
        configured = true
        ReferenceEngineLoader.markHibyOutput(
            NativeStreamState.OPEN,
            "HIBY NATIVE READY · waiting for consumed PCM$sampleBits / $sampleRateHz Hz / $channelCount ch / formatType=$formatType",
            producedFrames = 0,
        )
        return true
    }

    /**
     * Writes PCM with a bounded retry: the loop runs at most [WRITE_RETRY_CEILING_MS]
     * total with [WRITE_RETRY_BACKOFF_MS] backoff, keeps every partially consumed
     * byte, and honours the atomic cancel flag. Returns the native result
     * semantics: zero=all consumed, positive=remaining bytes, negative=failure.
     * A negative result is mapped by [HibyErrorCodes] and only returned (so the
     * caller can throw WriteException) after the retry ceiling.
     */
    @Synchronized
    fun write(buffer: ByteBuffer, ownerToken: Int): Int {
        if (!isConfigured || owner != ownerToken) return HibyErrorCodes.NO_TRACK_FOR_OWNER
        writeCancelled.set(false)
        val deadlineNanos = nanoClock() + WRITE_RETRY_CEILING_MS * 1_000_000L
        while (buffer.hasRemaining()) {
            if (writeCancelled.get()) return buffer.remaining()
            val count = buffer.remaining().coerceAtMost(BUFFER_BYTES)
            val result = ops.writePcm(buffer, count)
            val consumed = HibyPcmContract.consumedBytes(count, result)
            if (consumed > 0) {
                buffer.position(buffer.position() + consumed)
                val totalBytes = bytesWritten.addAndGet(consumed.toLong())
                framesWritten.set(totalBytes / frameBytes.coerceAtLeast(1))
            }
            if (result == 0) return 0
            if (nanoClock() >= deadlineNanos) {
                if (result < 0) {
                    failed = true
                    ReferenceEngineLoader.markHibyOutput(
                        NativeStreamState.FAILED,
                        "PCM FAILED: OtHiByTrackUtils.write=$result (${HibyErrorCodes.describe(result)}) " +
                            "after ${WRITE_RETRY_CEILING_MS}ms retry ceiling",
                        producedFrames = framesConsumed.get(),
                    )
                    return result
                }
                return buffer.remaining()
            }
            sleeper(WRITE_RETRY_BACKOFF_MS)
        }
        return 0
    }

    @Synchronized
    fun start(ownerToken: Int) {
        if (!isConfigured || owner != ownerToken) return
        paused = false
        if (pauseStalled) {
            // Resume after the pause watchdog ended the stream.
            pauseStalled = false
            frozenPositionUs = null
        }
        lastConsumedChangeNanos = nanoClock()
        val result = ops.streamStart()
        if (result != 0) {
            failed = true
            ReferenceEngineLoader.markHibyOutput(
                NativeStreamState.FAILED,
                "PCM FAILED: OtHiByTrackUtils.streamStart=$result (${HibyErrorCodes.describe(result)})",
                producedFrames = framesConsumed.get(),
            )
            error("OtHiByTrackUtils.streamStart=$result")
        }
    }

    @Synchronized
    fun pause(ownerToken: Int) {
        if (!isConfigured || owner != ownerToken) return
        paused = true
        lastConsumedChangeNanos = nanoClock()
    }

    fun stop(ownerToken: Int) {
        writeCancelled.set(true)
        if (configured && owner == ownerToken) ops.streamEnd()
    }

    /**
     * Same-format flush drains, then streamEnd + ring reset + streamStart without
     * configure/createTrack. A different format reconfigures the track.
     */
    @Synchronized
    fun flush(
        ownerToken: Int,
        sampleRateHz: Int,
        channelCount: Int,
        sampleBits: Int,
        formatType: Int,
    ): Boolean {
        if (!isConfigured || owner != ownerToken) return false
        val sameFormat = sampleRate == sampleRateHz && channels == channelCount &&
            this.sampleBits == sampleBits && this.formatType == formatType
        if (!sameFormat) {
            return configure(sampleRateHz, channelCount, sampleBits, formatType, ownerToken)
        }
        // Drain what the ring still holds, bounded like the write retry.
        val deadlineNanos = nanoClock() + WRITE_RETRY_CEILING_MS * 1_000_000L
        while (hasPendingData() && !writeCancelled.get() && nanoClock() < deadlineNanos) {
            sleeper(WRITE_RETRY_BACKOFF_MS)
        }
        runCatching { ops.streamEnd() }
        check(ops.prepareBuffer(BUFFER_BYTES) == 0) {
            "nativePrepareHibyBuffer failed during flush ring reset"
        }
        val result = ops.streamStart()
        bytesWritten.set(0)
        framesWritten.set(0)
        framesConsumed.set(0)
        paused = false
        pauseStalled = false
        frozenPositionUs = null
        lastConsumedChangeNanos = nanoClock()
        if (result != 0) {
            failed = true
            ReferenceEngineLoader.markHibyOutput(
                NativeStreamState.FAILED,
                "PCM FAILED: OtHiByTrackUtils.streamStart=$result after flush (${HibyErrorCodes.describe(result)})",
                producedFrames = 0,
            )
            return false
        }
        ReferenceEngineLoader.markHibyOutput(
            NativeStreamState.OPEN,
            "HIBY NATIVE READY · same-format flush drained, ring reset, streamStart / PCM$sampleBits / $sampleRate Hz / $channels ch",
            producedFrames = 0,
        )
        return true
    }

    /**
     * Routes the Media3 volume to the HiBy hardware or digital volume rule chosen
     * by AppSettings.hibyUsbVolumeLock, reads it back through the loaded host,
     * and publishes the volume domain. Never stacks software gain on the PCM.
     */
    @Synchronized
    fun setVolume(ownerToken: Int, volume: Float) {
        if (!isConfigured || owner != ownerToken) return
        val lock = AppSettings.hibyUsbVolumeLock.value
        val key = if (lock) "set_hardware_vol" else "set_digital_vol"
        val domain = if (lock) HibyVolumeDomain.HARDWARE else HibyVolumeDomain.DIGITAL
        // Media3 volume 0..1 maps to the HiBy integer volume scale 0..100.
        val requested = (volume.coerceIn(0f, 1f) * 100f).roundToInt()
        val readback = runCatching { volumeSink(key, requested) }.getOrNull()
        mutableVolume.value = HibyVolumeState(
            domain = if (readback != null) domain else HibyVolumeDomain.NONE,
            requested = requested,
            readback = readback ?: -1,
        )
    }

    /**
     * Stores the pending device id and schedules a reconfigure only when the id
     * actually changed. Never throws.
     */
    @Synchronized
    fun setPreferredDevice(ownerToken: Int, deviceId: Int): Boolean {
        if (!isConfigured || owner != ownerToken) return false
        if (deviceId == storedPendingDeviceId) return false
        storedPendingDeviceId = deviceId
        deviceReconfigurePending = true
        return true
    }

    /** Consumes the scheduled reconfigure flag (applied by the next configure). */
    @Synchronized
    fun consumeReconfigurePending(): Boolean {
        val pending = deviceReconfigurePending
        deviceReconfigurePending = false
        return pending
    }

    @Synchronized
    fun positionUs(): Long {
        // The pause watchdog froze the clock; resume (start) clears it.
        frozenPositionUs?.let { return it }
        if (!isConfigured || sampleRate <= 0) return 0
        updateConsumedFrames()
        // A failed query retains only the last verified position; it never
        // substitutes the number of frames merely written to the endpoint.
        return HibyPcmContract.framesToUs(framesConsumed.get(), sampleRate)
    }

    @Synchronized
    fun hasPendingData(): Boolean {
        if (!isConfigured) return false
        val consumed = updateConsumedFrames()
        // Unknown consumption cannot be allowed to block end-of-stream forever.
        return HibyConsumptionContract.hasPendingData(consumed, framesWritten.get())
    }

    private fun updateConsumedFrames(): Long? {
        val nativePosition = LongArray(1)
        val nativeResult = runCatching {
            ops.nowConsumed(nativePosition)
        }.getOrElse { error ->
            markConsumptionUnknown(error.message ?: error.javaClass.simpleName)
            return null
        }
        val consumed = HibyConsumptionContract.monotonicFrames(
            nativeResult,
            previousConsumed = framesConsumed.get(),
            framesWritten = framesWritten.get(),
        )
        if (consumed == null) {
            markConsumptionUnknown("nowConsumed=$nativeResult")
            return null
        }
        val now = nanoClock()
        if (consumed != framesConsumed.get()) {
            lastConsumedChangeNanos = now
        } else if (paused && !pauseStalled && sampleRate > 0 &&
            now - lastConsumedChangeNanos >= PAUSE_STALL_MS * 1_000_000L
        ) {
            // Pause watchdog: paused and nowConsumed stalled -> streamEnd and
            // freeze the clock until resume calls streamStart.
            pauseStalled = true
            runCatching { ops.streamEnd() }
            frozenPositionUs = HibyPcmContract.framesToUs(consumed, sampleRate)
            ReferenceEngineLoader.markHibyOutput(
                NativeStreamState.OPEN,
                "HIBY PAUSED · nowConsumed stalled ${PAUSE_STALL_MS}ms · streamEnd, clock frozen",
                producedFrames = consumed,
            )
        }
        framesConsumed.set(consumed)
        if (consumed > 0) {
            ReferenceEngineLoader.markHibyOutput(
                NativeStreamState.ACTIVE,
                "HIBY NATIVE ACTIVE · consumed PCM$sampleBits / $sampleRate Hz / $channels ch",
                producedFrames = consumed,
            )
        } else if (!pauseStalled) {
            ReferenceEngineLoader.markHibyOutput(
                NativeStreamState.OPEN,
                "HIBY NATIVE READY · waiting for consumed PCM$sampleBits / $sampleRate Hz / $channels ch",
                producedFrames = 0,
            )
        }
        return consumed
    }

    private fun markConsumptionUnknown(reason: String) {
        ReferenceEngineLoader.markHibyOutput(
            NativeStreamState.OPEN,
            "HIBY NATIVE READY · consumption UNKNOWN · $reason",
            producedFrames = framesConsumed.get(),
        )
    }

    @Synchronized
    fun close(ownerToken: Int? = null) {
        if (ownerToken != null && configured && owner != ownerToken) return
        writeCancelled.set(true)
        val wasOpen = configured || failed
        if (wasOpen) {
            val failure = ReferenceEngineLoader.status.value.hibyOutput.detail.takeIf { failed }
            runCatching { ops.streamEnd() }
            runCatching { ops.release() }
            runCatching { ops.destruct() }
            runCatching { ops.closeHiby() }
            if (failure == null) {
                ReferenceEngineLoader.markHibyOutput(NativeStreamState.CLOSED, producedFrames = 0)
            } else {
                ReferenceEngineLoader.markHibyOutput(NativeStreamState.FAILED, failure, producedFrames = 0)
            }
        }
        configured = false
        failed = false
        sampleRate = 0
        channels = 0
        sampleBits = 0
        formatType = 0
        owner = 0
        paused = false
        pauseStalled = false
        frozenPositionUs = null
        storedPendingDeviceId = 0
        deviceReconfigurePending = false
        bytesWritten.set(0)
        framesWritten.set(0)
        framesConsumed.set(0)
    }

    /** Test-only: restore production seams and clear all writer state. */
    internal fun resetForTests() {
        close()
        ops = HibyNativeOps()
        nanoClock = { System.nanoTime() }
        sleeper = { ms -> Thread.sleep(ms) }
        volumeSink = defaultVolumeSink
        mutableVolume.value = HibyVolumeState()
    }
}

/** Consumption evidence is valid only for non-negative native return values. */
internal object HibyConsumptionContract {
    fun monotonicFrames(nativeResult: Long, previousConsumed: Long, framesWritten: Long): Long? {
        val written = framesWritten.coerceAtLeast(0)
        // A counter outside this stream's write domain is not safe evidence;
        // clamping it to written would fabricate playout of unverified frames.
        val previous = previousConsumed.coerceIn(0, written)
        if (nativeResult < previous || nativeResult > written) return null
        return nativeResult
    }

    fun hasPendingData(consumedFrames: Long?, framesWritten: Long): Boolean =
        consumedFrames != null && framesWritten > consumedFrames
}
