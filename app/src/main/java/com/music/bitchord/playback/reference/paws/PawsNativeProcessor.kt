package com.music.bitchord.playback.reference.paws

import android.os.SystemClock
import android.util.Log
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.data.settings.ReferenceEngineMode
import com.music.bitchord.data.settings.UnifiedMasterTopology
import com.music.bitchord.playback.audio.AudioBlock
import com.music.bitchord.playback.audio.FloatAudioProcessor
import com.music.bitchord.playback.reference.ReferenceEngineLoader

/**
 * ExoPlayer PCM → real PAWS DSPI → output.cc, with no silent fallback.
 *
 * The pipe format is [pcmFormat] (PCM_FLOAT32 by default, PCM_S32 supported); anything
 * else — Float64, raw DSD — fails explicitly in [PawsHostRuntime.openPcm]. The sink
 * model is explicit [PawsSinkMode.SINK_TAP]; SINK_DIRECT is unsupported until Phase 2.
 */
class PawsNativeProcessor(private val pcmFormat: Int = PawsAbi.PCM_FLOAT32) : FloatAudioProcessor {
    private val ownerToken = System.identityHashCode(this)
    private val sinkMode = PawsSinkMode.SINK_DIRECT
    private val bytesPerSample: Int get() = PawsPcmConvert.bytesPerSample(pcmFormat)
    private val input = PawsPcmConvert.directBuffer(FRAME_BYTES)
    private val pending = PawsPcmConvert.directBuffer(FRAME_BYTES)
    private val readBuffer = PawsPcmConvert.directBuffer(FRAME_BYTES)
    private var pendingRead = 0
    private var pendingWrite = 0
    private var channels = 0
    private var sampleRate = 0
    @Volatile
    private var bypassed = false

    override fun configure(sampleRateHz: Int, channelCount: Int) {
        require(sampleRateHz > 0 && channelCount in 1..8)
        if (!enabled()) {
            if (channels > 0) ReferenceEngineLoader.pawsHost?.closePcm(ownerToken)
            channels = 0
            sampleRate = 0
            bypassed = false
            clearPending()
            return
        }
        // Fail explicit on formats the WAV pipe cannot carry before touching native.
        PawsPcmPipeFormat.requireWavPipeFormat(pcmFormat)
        val host = ReferenceEngineLoader.pawsHost ?: error("PAWS native host is not initialized")
        try {
            host.openPcm(sampleRateHz, channelCount, ownerToken, pcmFormat, sinkMode)
        } catch (error: Throwable) {
            // The PAWS pull tap is only exposed by the signature-gated Cc output.
            // A real registered output (osl/usbx/aa) has no 0x1001 native ref, so
            // the tap cannot start. Degrade explicitly and let the normal sink
            // keep playing instead of killing ExoPlayer for the whole track.
            Log.e(TAG, "PAWS tap unavailable; standard sink continues: ${error.message}", error)
            bypassed = true
            channels = 0
            sampleRate = 0
            clearPending()
            return
        }
        bypassed = false
        sampleRate = sampleRateHz
        channels = channelCount
        clearPending()
    }

    override fun process(block: AudioBlock) {
        if (!enabled() || bypassed || block.frameCount == 0) return
        val host = ReferenceEngineLoader.pawsHost ?: error("PAWS native host is not initialized")
        check(channels == block.channelCount) { "PAWS channel configuration changed without configure" }
        try {
            val samples = block.sampleCount
            val byteCount = samples * bytesPerSample
            check(byteCount <= input.capacity()) { "PAWS input block exceeds native ring buffer" }
            input.clear()
            PawsPcmConvert.encodeFloats(block.samples, 0, samples, pcmFormat, input)
            writeAll(host, byteCount)
            if (sinkMode == PawsSinkMode.SINK_DIRECT) {
                // PAWS is the terminal sink and renders the audio itself; the
                // downstream sink gets silence only to keep ExoPlayer's clock.
                host.applyDeferredControls(ownerToken)
                block.samples.fill(0f, 0, samples)
            } else {
                drain(host, block.samples, samples)
            }
            block.reset(samples / channels)
        } catch (error: Throwable) {
            host.failPcm(ownerToken, error.message ?: error.javaClass.simpleName)
            throw error
        }
    }

    private fun writeAll(host: PawsHostRuntime, byteCount: Int) {
        var written = 0
        var lastProgress = SystemClock.elapsedRealtime()
        while (written < byteCount) {
            val accepted = host.writePcm(ownerToken, input, written, byteCount - written)
            if (accepted < 0) error("PAWS input ring error=$accepted")
            if (accepted > 0) {
                written += accepted
                lastProgress = SystemClock.elapsedRealtime()
                continue
            }
            checkStall(lastProgress, "PAWS input ring stalled")
            Thread.yield()
        }
    }

    private fun drain(host: PawsHostRuntime, destination: FloatArray, sampleCount: Int) {
        var emitted = 0
        var lastProgress = SystemClock.elapsedRealtime()
        while (emitted < sampleCount) {
            if (pendingRead < pendingWrite) {
                val available = (pendingWrite - pendingRead) / bytesPerSample
                val samples = minOf(sampleCount - emitted, available)
                pending.position(pendingRead)
                val decoded = PawsPcmConvert.decodeToFloats(pending, samples * bytesPerSample, pcmFormat, destination, emitted)
                pendingRead += decoded * bytesPerSample
                emitted += decoded
                lastProgress = SystemClock.elapsedRealtime()
                if (pendingRead == pendingWrite) clearPending()
                continue
            }
            val result = host.readPcm(readBuffer, ownerToken)
            if (result < 0) error("PAWS output.cc read error=$result")
            if (result == 0) {
                checkStall(lastProgress, "PAWS output.cc stalled")
                Thread.yield()
                continue
            }
            lastProgress = SystemClock.elapsedRealtime()
            // The host only returns positive whole-frame bytes of the current generation.
            check(result % bytesPerSample == 0) { "PAWS output is not ${PawsPcmPipeFormat.name(pcmFormat)} aligned: $result" }
            check(result <= pending.capacity() - pendingWrite) { "PAWS output pending buffer overflow" }
            readBuffer.position(0).limit(result)
            pending.position(pendingWrite)
            pending.put(readBuffer)
            pendingWrite += result
        }
    }

    private fun checkStall(lastProgress: Long, message: String) {
        if (SystemClock.elapsedRealtime() - lastProgress >= STALL_TIMEOUT_MS) error(message)
    }

    private fun clearPending() {
        pendingRead = 0
        pendingWrite = 0
        pending.clear()
        readBuffer.clear()
    }

    override fun flush() {
        clearPending()
        if (bypassed || !enabled() || channels <= 0) return
        // A seek/discontinuity must not emit bytes buffered before the seek: a fresh
        // generation is opened, the old one is closed by the host.
        val host = ReferenceEngineLoader.pawsHost ?: error("PAWS native host is not initialized")
        host.openPcm(sampleRate, channels, ownerToken, pcmFormat, sinkMode)
    }

    override fun reset() {
        ReferenceEngineLoader.pawsHost?.closePcm(ownerToken)
        channels = 0
        sampleRate = 0
        bypassed = false
        clearPending()
    }

    /**
     * The PAWS tap runs whenever UNIFIED_MASTER keeps PAWS in the graph. The
     * old Quality Options gate is gone: a PAWS module switch that is ON must
     * process live PCM immediately.
     */
    private fun enabled(): Boolean =
        ReferenceEngineLoader.pawsHost != null &&
            AppSettings.audioEngineMode.value == AudioEngineMode.UNIFIED_MASTER &&
            (AppSettings.referenceEngineMode.value == ReferenceEngineMode.POWERAMP ||
                AppSettings.referenceEngineMode.value == ReferenceEngineMode.HYBRID ||
                AppSettings.unifiedMasterTopology.value != UnifiedMasterTopology.HIBY_ONLY)

    companion object {
        private const val TAG = "PawsNativeProcessor"
        private const val FRAME_BYTES = 256 * 1024
        private const val STALL_TIMEOUT_MS = 2_000L
    }
}
