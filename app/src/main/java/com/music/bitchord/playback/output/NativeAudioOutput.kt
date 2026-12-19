package com.music.bitchord.playback.output

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Media3 1.11-compatible PCM-float output backed by one native driver instance.
 * Construction opens the real stream; an open error throws and no output is
 * returned. Runtime driver errors fail subsequent writes instead of silently
 * switching to AudioTrack or another native driver.
 *
 * Dynamic device routing, offload/tunneling and aux-effect send control are not
 * implemented by these native APIs. Aux-effect attachment/send control is also
 * unsupported. Playback parameters are retained for the Media3 contract;
 * sample-rate conversion remains Media3's responsibility.
 */
@OptIn(UnstableApi::class)
class NativeAudioOutput internal constructor(
    val driver: NativeOutputDriver,
    private val spec: NativeOutputSpec,
    private val backend: NativeOutputBackend,
    @Volatile
    private var nativeHandle: Long,
    private val nanoTime: () -> Long = System::nanoTime,
    private val closeExecutor: java.util.concurrent.Executor = RELEASE_EXECUTOR,
    private val releaseLock: Any = Any(),
) : AudioOutput {
    private val listeners = CopyOnWriteArrayList<AudioOutput.Listener>()
    private var playbackParameters = PlaybackParameters.DEFAULT
    @Volatile
    private var released = false
    private var playing = false
    private var writePending = false
    private var lastWriteProgressNs = nanoTime()
    private var lastXrunCount = 0L
    private var lastPositionUs = 0L
    // Zero is Media3's unset ID; never return a requested ID that native did
    // not actually allocate/attach (notably OpenSL and AAudio on API 26/27).
    private var lastAudioSessionId = 0
    private var lastBufferSizeFrames = 0L
    private var heapStaging: ByteBuffer? = null
    private var lastTelemetry = RawNativeSnapshot(
        sampleRateHz = spec.sampleRateHz.toLong(),
        channelCount = spec.channelCount.toLong(),
        bitsPerSample = Float.SIZE_BITS.toLong(),
        bufferSizeFrames = NATIVE_VALUE_UNKNOWN,
        audioSessionId = NATIVE_VALUE_UNKNOWN,
    ).toTelemetry(driver, released = false)

    @Synchronized
    override fun play() {
        val handle = activeHandle()
        checkResult("Native output start", backend.play(handle))
        playing = true
        lastWriteProgressNs = nanoTime()
    }

    @Synchronized
    override fun pause() {
        val handle = activeHandle()
        checkResult("Native output pause", backend.pause(handle))
        playing = false
        writePending = false
    }

    @Synchronized
    @Throws(AudioOutput.WriteException::class)
    override fun write(buffer: ByteBuffer, bytes: Int, presentationTimeUs: Long): Boolean {
        // A live switch detaches the handle on the main thread before the
        // playback thread has swapped providers. Treat the pending buffer as
        // not consumed instead of failing the whole renderer; the sink flush
        // that follows discards it and the next write goes to the new output.
        if (released || nativeHandle == 0L) {
            writePending = true
            return false
        }
        val handle = activeHandleForWrite()
        // Media3's integer is an encoded access-unit count, not a PCM byte
        // count. Like AudioTrackAudioOutput, PCM consumes buffer.remaining().
        val byteCount = buffer.remaining()
        if (byteCount == 0) {
            writePending = false
            return true
        }
        if (byteCount % spec.frameBytes != 0) {
            throw AudioOutput.WriteException(NativeFailure.INVALID_ARGUMENT, false)
        }

        reportUnderruns(handle)
        val initialPosition = buffer.position()
        val consumedFrames = if (buffer.isDirect) {
            backend.write(handle, buffer, initialPosition, byteCount)
        } else {
            writeHeapBuffer(handle, buffer, initialPosition, byteCount)
        }
        if (consumedFrames < 0) {
            writePending = true
            throw AudioOutput.WriteException(
                consumedFrames,
                NativeFailure.isRecoverable(consumedFrames),
            )
        }
        val requestedFrames = byteCount / spec.frameBytes
        if (consumedFrames > requestedFrames) {
            throw AudioOutput.WriteException(NativeFailure.BACKEND_PROTOCOL, false)
        }
        val consumedBytes = consumedFrames * spec.frameBytes
        buffer.position(initialPosition + consumedBytes)
        if (consumedFrames > 0) lastWriteProgressNs = nanoTime()
        writePending = consumedFrames != requestedFrames
        return !writePending
    }

    private fun writeHeapBuffer(handle: Long, buffer: ByteBuffer, offset: Int, bytes: Int): Int {
        val staging = heapStaging ?: ByteBuffer.allocateDirect(HEAP_STAGING_BYTES).also {
            heapStaging = it
        }
        val chunkBytes = minOf(bytes, staging.capacity() / spec.frameBytes * spec.frameBytes)
        val source = buffer.duplicate().apply { limit(offset + chunkBytes) }
        staging.clear()
        staging.put(source)
        // Native consumes from the direct buffer's base address. The caller's
        // position advances only by the frame count that native actually took.
        return backend.write(handle, staging, 0, chunkBytes)
    }

    @Synchronized
    override fun flush() {
        val handle = nativeHandle.takeIf { !released && it != 0L } ?: return
        checkResult("Native output flush", backend.flush(handle))
        playing = false
        writePending = false
        lastPositionUs = 0L
    }

    @Synchronized
    override fun stop() {
        val handle = nativeHandle.takeIf { !released && it != 0L } ?: return
        checkResult("Native output stop", backend.stop(handle))
        playing = false
        writePending = false
    }

    /**
     * Stops the endpoint before a live driver swap opens its replacement.
     *
     * [release] deliberately lets the old stream drain its already-queued
     * buffer; that is fine when the player is being torn down, but during a
     * switch the replacement starts immediately and the old stream would still
     * be heard underneath it. This call is made on the playback thread at the
     * front of its queue, so requestStop is not racing a write.
     */
    fun releaseForSwitch() {
        val handle = synchronized(releaseLock) {
            if (released) return
            val held = nativeHandle
            if (held != 0L) {
                // Discard the endpoint's queued audio before stopping it.
                // requestStop alone lets the HAL play out what it already
                // holds, which on AAudio was heard for seconds after the UI
                // switch. flush pauses and clears that queue first.
                runCatching { backend.flush(held) }
                runCatching { backend.stop(held) }
            }
            released = true
            nativeHandle = 0L
            held
        }
        lastTelemetry = lastTelemetry.copy(released = true)
        listeners.forEach { it.onReleased() }
        if (handle != 0L) {
            closeExecutor.execute { runCatching { backend.release(handle) } }
        }
    }

    override fun release() {
        val handle = synchronized(releaseLock) {
            if (released) return
            released = true
            val held = nativeHandle
            nativeHandle = 0L
            held
        }
        // No final snapshot here, and no synchronous stop. A live driver
        // switch calls this from the playback thread: a snapshot can block in
        // AAudio's HAL, and requestStop waits for the renderer's current
        // buffer. Detach first, close on the daemon, and let the old stream
        // finish only the buffer already queued. This was measured smooth on
        // AAudio -> AudioTrack/OpenSL ES; stopping inline brought the lag back.
        lastTelemetry = lastTelemetry.copy(released = true)
        listeners.forEach { it.onReleased() }
        if (handle != 0L) {
            closeExecutor.execute { runCatching { backend.release(handle) } }
        }
    }

    @Synchronized
    override fun setVolume(volume: Float) {
        require(volume.isFinite() && volume in 0.0f..1.0f) { "Volume must be in 0..1" }
        val handle = activeHandle()
        checkResult("Native output volume", backend.setVolume(handle, volume))
    }

    override fun isOffloadedPlayback(): Boolean = false

    @Synchronized
    override fun getAudioSessionId(): Int {
        refreshSessionAndBufferFacts()
        return lastAudioSessionId
    }

    override fun getSampleRate(): Int = spec.sampleRateHz

    @Synchronized
    override fun getBufferSizeInFrames(): Long {
        refreshSessionAndBufferFacts()
        return lastBufferSizeFrames.coerceAtLeast(0L)
    }

    @Synchronized
    override fun getPositionUs(): Long {
        val handle = nativeHandle.takeIf { !released && it != 0L } ?: return lastPositionUs
        val snapshot = backend.snapshot(handle)
        snapshot.positionUs.takeIf { it >= 0 }?.let { lastPositionUs = it }
        lastTelemetry = snapshot.toTelemetry(driver, released = false)
        return lastPositionUs
    }

    override fun getPlaybackParameters(): PlaybackParameters = playbackParameters

    @Synchronized
    override fun isStalled(): Boolean = !released && playing && writePending &&
        nanoTime() - lastWriteProgressNs >= STALL_AFTER_NS

    override fun addListener(listener: AudioOutput.Listener) {
        listeners += listener
    }

    override fun removeListener(listener: AudioOutput.Listener) {
        listeners -= listener
    }

    override fun setPlaybackParameters(parameters: PlaybackParameters) {
        playbackParameters = parameters
    }

    override fun setOffloadDelayPadding(delayFrames: Int, paddingFrames: Int) = Unit

    override fun setOffloadEndOfStream() = stop()

    /** AAudio effects use the exposed session ID; aux send is not implemented. */
    override fun attachAuxEffect(effectId: Int) = Unit

    override fun setAuxEffectSendLevel(level: Float) = Unit

    /** Ignored: neither backend supports dynamic post-open route changes. */
    override fun setPreferredDevice(device: AudioDeviceInfo?) = Unit

    override fun canReuseAudioOutput(
        outputConfig: AudioOutputProvider.OutputConfig,
        formatConfig: AudioOutputProvider.FormatConfig,
        otherOutputConfig: AudioOutputProvider.OutputConfig,
    ): Boolean = !released &&
        otherOutputConfig.encoding == AudioFormat.ENCODING_PCM_FLOAT &&
        otherOutputConfig.sampleRate == spec.sampleRateHz &&
        Integer.bitCount(otherOutputConfig.channelMask) == spec.channelCount &&
        !otherOutputConfig.isOffload &&
        !otherOutputConfig.isTunneling &&
        (!otherOutputConfig.usePlaybackParameters || playbackParameters.speed == 1f)

    /**
     * A fresh native snapshot; unknown facts remain null.
     *
     * Deliberately not synchronized on the output: the settings page polls
     * this while the renderer writes, and holding the same monitor made a
     * driver switch wait behind an AAudio timestamp query.
     */
    fun telemetry(): NativeOutputTelemetry {
        if (!released) refreshTelemetry()
        return lastTelemetry
    }

    private fun refreshTelemetry() {
        val handle = nativeHandle.takeIf { !released && it != 0L } ?: return
        val snapshot = backend.snapshot(handle)
        snapshot.positionUs.takeIf { it >= 0 }?.let { lastPositionUs = it }
        snapshot.audioSessionId.takeIf { it > 0 && it <= Int.MAX_VALUE }?.let {
            lastAudioSessionId = it.toInt()
        }
        snapshot.bufferSizeFrames.takeIf { it > 0 }?.let { lastBufferSizeFrames = it }
        lastTelemetry = snapshot.toTelemetry(driver, released = false)
    }

    private fun refreshSessionAndBufferFacts() {
        if (!released) refreshTelemetry()
    }

    private fun reportUnderruns(handle: Long) {
        val current = backend.xrunCount(handle)
        if (current < 0) return
        if (current > lastXrunCount) listeners.forEach { it.onUnderrun() }
        lastXrunCount = current
    }

    private fun activeHandle(): Long {
        check(!released && nativeHandle != 0L) { "Native output is released" }
        return nativeHandle
    }

    @Throws(AudioOutput.WriteException::class)
    private fun activeHandleForWrite(): Long {
        if (released || nativeHandle == 0L) {
            throw AudioOutput.WriteException(NativeFailure.RELEASED, false)
        }
        return nativeHandle
    }

    private fun checkResult(action: String, result: Int) {
        if (result >= 0) return
        val detail = runCatching { backend.snapshot(nativeHandle).failure }.getOrNull()
        throw NativeOutputException("$action failed ($result)${detail?.let { ": $it" }.orEmpty()}")
    }

    companion object {
        private const val HEAP_STAGING_BYTES = 64 * 1024
        private const val STALL_AFTER_NS = 200_000_000L

        /** Serial daemon for closing handles a live switch has detached. */
        private val RELEASE_EXECUTOR = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "auris-native-release").apply { isDaemon = true }
        }

        /**
         * Requests exclusive + low-latency AAudio first. Only an open failure
         * retries as shared + low-latency; there is no fallback after streaming.
         */
        @JvmStatic
        @JvmOverloads
        fun openAAudio(
            spec: NativeOutputSpec,
            requestExclusive: Boolean = true,
        ): NativeAudioOutput = NativeAudioOutput(
            NativeOutputDriver.AAUDIO,
            spec,
            NativeOutputBridge,
            NativeOutputBridge.openAAudio(spec, requestExclusive),
        )

        /** Opens the shared OpenSL ES float buffer-queue backend. */
        @JvmStatic
        fun openOpenSlEs(spec: NativeOutputSpec): NativeAudioOutput = NativeAudioOutput(
            NativeOutputDriver.OPENSL_ES,
            spec,
            NativeOutputBridge,
            NativeOutputBridge.openOpenSlEs(spec),
        )

        @JvmStatic
        @JvmOverloads
        fun openAAudio(
            config: AudioOutputProvider.OutputConfig,
            requestExclusive: Boolean = true,
        ): NativeAudioOutput = openAAudio(NativeOutputSpec.fromMedia3(config), requestExclusive)

        @JvmStatic
        fun openOpenSlEs(config: AudioOutputProvider.OutputConfig): NativeAudioOutput =
            openOpenSlEs(NativeOutputSpec.fromMedia3(config))

        internal fun createForTesting(
            driver: NativeOutputDriver,
            spec: NativeOutputSpec,
            backend: NativeOutputBackend,
            handle: Long = 1L,
            nanoTime: () -> Long = System::nanoTime,
            closeExecutor: java.util.concurrent.Executor = RELEASE_EXECUTOR,
        ) = NativeAudioOutput(driver, spec, backend, handle, nanoTime, closeExecutor)
    }
}
