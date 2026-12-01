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
    private val sinkMode: PawsSinkMode
        get() = ReferenceEngineLoader.pawsHost?.preferredSinkMode() ?: PawsSinkMode.SINK_DIRECT
    private val bytesPerSample: Int get() = PawsPcmConvert.bytesPerSample(pcmFormat)
    /** Cc's pull output is s16 while the WAV pipe input stays float32. */
    private val tapFormat: Int
        get() = if (sinkMode == PawsSinkMode.SINK_TAP) PawsAbi.PCM_S16 else pcmFormat
    private val tapBytesPerSample: Int get() = PawsPcmConvert.bytesPerSample(tapFormat)
    private val input = PawsPcmConvert.directBuffer(FRAME_BYTES)
    private val pending = PawsPcmConvert.directBuffer(FRAME_BYTES)
    private val readBuffer = PawsPcmConvert.directBuffer(FRAME_BYTES)
    private var pendingRead = 0
    private var pendingWrite = 0
    private var channels = 0
    private var sampleRate = 0
    @Volatile
    private var bypassed = false
    private var lastTapLogMs = 0L
    private var configureMs = 0L
    private var blockCount = 0L
    private var tapEmptyBlocks = 0L
    private var silentOutputBlocks = 0L
    private var clippedSamples = 0L
    private var inputPeak = 0f
    private var outputPeak = 0f
    private var inputSumSq = 0.0
    private var outputSumSq = 0.0
    private var statsSamples = 0L
    private var lastStatsMs = 0L
    private var firstOutputMs = 0L
    private var firstOutputLogged = false

    override fun configure(sampleRateHz: Int, channelCount: Int) {
        require(sampleRateHz > 0 && channelCount in 1..8)
        configureMs = SystemClock.elapsedRealtime()
        PawsTrace.event(
            "PAWS.PROCESSOR",
            "configure rate=$sampleRateHz ch=$channelCount fmt=${PawsPcmPipeFormat.name(pcmFormat)} " +
                "sink=$sinkMode enabled=${enabled()} owner=$ownerToken",
        )
        if (!enabled()) {
            PawsTrace.event(
                "PAWS.PROCESSOR",
                "configure skipped: PAWS not enabled mode=${AppSettings.audioEngineMode.value} " +
                    "ref=${AppSettings.referenceEngineMode.value} " +
                    "topology=${AppSettings.unifiedMasterTopology.value}",
            )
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
            PawsTrace.error("PAWS.PROCESSOR", "tap unavailable, bypassing: ${error.message}", error)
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
        resetMetrics()
        PawsTrace.event(
            "PAWS.PROCESSOR",
            "configured in ${SystemClock.elapsedRealtime() - configureMs}ms bypassed=false",
        )
    }

    private fun resetMetrics() {
        blockCount = 0L
        tapEmptyBlocks = 0L
        silentOutputBlocks = 0L
        clippedSamples = 0L
        inputPeak = 0f
        outputPeak = 0f
        inputSumSq = 0.0
        outputSumSq = 0.0
        statsSamples = 0L
        lastStatsMs = 0L
        firstOutputMs = 0L
        firstOutputLogged = false
    }

    override fun process(block: AudioBlock) {
        if (!enabled() || bypassed || block.frameCount == 0) return
        val host = ReferenceEngineLoader.pawsHost ?: error("PAWS native host is not initialized")
        check(channels == block.channelCount) { "PAWS channel configuration changed without configure" }
        try {
            val samples = block.sampleCount
            val byteCount = samples * bytesPerSample
            check(byteCount <= input.capacity()) { "PAWS input block exceeds native ring buffer" }
            accumulateInput(block.samples, samples)
            input.clear()
            PawsPcmConvert.encodeFloats(block.samples, 0, samples, pcmFormat, input)
            writeAll(host, byteCount)
            host.applyDeferredControls(ownerToken)
            if (sinkMode == PawsSinkMode.SINK_DIRECT) {
                // PAWS is the terminal sink and renders the audio itself; the
                // downstream sink gets silence only to keep ExoPlayer's clock.
                block.samples.fill(0f, 0, samples)
            } else {
                drain(host, block.samples, samples)
                accumulateOutput(block.samples, samples)
            }
            blockCount++
            maybeLogStats()
            block.reset(samples / channels)
        } catch (error: Throwable) {
            // Keep ExoPlayer alive: mark PAWS failed with the exact native reason
            // and let the normal sink render the untouched block.
            PawsTrace.error("PAWS.PROCESSOR", "tap failed, bypassing: ${error.message}", error)
            bypassed = true
            host.failPcm(ownerToken, error.message ?: error.javaClass.simpleName)
        }
    }

    private fun accumulateInput(samples: FloatArray, count: Int) {
        var peak = 0f
        var sum = 0.0
        for (index in 0 until count) {
            val value = samples[index]
            val magnitude = if (value < 0f) -value else value
            if (magnitude > peak) peak = magnitude
            sum += value.toDouble() * value
        }
        if (peak > inputPeak) inputPeak = peak
        inputSumSq += sum
        statsSamples += count
    }

    private fun accumulateOutput(samples: FloatArray, count: Int) {
        var peak = 0f
        var sum = 0.0
        var clipped = 0L
        for (index in 0 until count) {
            val value = samples[index]
            val magnitude = if (value < 0f) -value else value
            if (magnitude > peak) peak = magnitude
            if (magnitude > 1f) clipped++
            sum += value.toDouble() * value
        }
        if (peak > outputPeak) outputPeak = peak
        outputSumSq += sum
        clippedSamples += clipped
        if (peak == 0f) {
            silentOutputBlocks++
        } else if (!firstOutputLogged) {
            firstOutputLogged = true
            firstOutputMs = SystemClock.elapsedRealtime()
            PawsTrace.event(
                "PAWS.AUDIO",
                "FIRST non-silent output after configure=${firstOutputMs - configureMs}ms " +
                    "peak=$peak blocks=$blockCount",
            )
        }
    }

    private fun maybeLogStats() {
        val now = SystemClock.elapsedRealtime()
        if (lastStatsMs == 0L) lastStatsMs = now
        if (now - lastStatsMs < 1000L) return
        val divisor = statsSamples.coerceAtLeast(1L)
        val inRms = kotlin.math.sqrt(inputSumSq / divisor)
        val outRms = kotlin.math.sqrt(outputSumSq / divisor)
        PawsTrace.event(
            "PAWS.AUDIO",
            "blocks=$blockCount samples=$statsSamples inPeak=${"%.4f".format(inputPeak)} " +
                "inRms=${"%.4f".format(inRms)} outPeak=${"%.4f".format(outputPeak)} " +
                "outRms=${"%.4f".format(outRms)} clipSamples=$clippedSamples " +
                "silentBlocks=$silentOutputBlocks tapEmpty=$tapEmptyBlocks pending=$pendingWrite",
        )
        lastStatsMs = now
        inputPeak = 0f
        outputPeak = 0f
        inputSumSq = 0.0
        outputSumSq = 0.0
        statsSamples = 0L
        clippedSamples = 0L
        silentOutputBlocks = 0L
        tapEmptyBlocks = 0L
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
            if (PawsTrace.throttled("paws-input-stall", 1000)) {
                PawsTrace.warn(
                    "PAWS.INPUT",
                    "ring full, yielding written=$written/$byteCount " +
                        "elapsed=${SystemClock.elapsedRealtime() - lastProgress}ms",
                )
            }
            checkStall(lastProgress, "PAWS input ring stalled")
            Thread.yield()
        }
    }

    private fun drain(host: PawsHostRuntime, destination: FloatArray, sampleCount: Int) {
        var emitted = 0
        while (emitted < sampleCount) {
            if (pendingRead < pendingWrite) {
                val available = (pendingWrite - pendingRead) / tapBytesPerSample
                val samples = minOf(sampleCount - emitted, available)
                pending.position(pendingRead)
                val decoded = PawsPcmConvert.decodeToFloats(
                    pending, samples * tapBytesPerSample, tapFormat, destination, emitted,
                )
                pendingRead += decoded * tapBytesPerSample
                emitted += decoded
                if (pendingRead == pendingWrite) clearPending()
                continue
            }
            val result = host.readPcm(readBuffer, ownerToken)
            if (result < 0) error("PAWS output.cc read error=$result")
            if (result == 0) {
                // Decoder/DSP warm-up: the graph needs a few input blocks before
                // the first output packet exists. Never stall or stop the graph;
                // emit silence for the remainder of this block and keep feeding
                // input on the next process() call.
                tapEmptyBlocks++
                if (PawsTrace.throttled("paws-tap-empty", 1000)) {
                    PawsTrace.warn(
                        "PAWS.TAP",
                        "empty read, emitting silence emitted=$emitted/$sampleCount " +
                            "pending=${pendingWrite - pendingRead} tapEmpty=$tapEmptyBlocks " +
                            "blocks=$blockCount",
                    )
                }
                java.util.Arrays.fill(destination, emitted, sampleCount, 0f)
                return
            }
            if (SystemClock.elapsedRealtime() - lastTapLogMs >= 1000) {
                lastTapLogMs = SystemClock.elapsedRealtime()
                PawsTrace.event(
                    "PAWS.TAP",
                    "packet bytes=$result format=${PawsPcmPipeFormat.name(tapFormat)} " +
                        "pending=${pendingWrite - pendingRead}",
                )
            }
            check(result % tapBytesPerSample == 0) {
                "PAWS output is not ${PawsPcmPipeFormat.name(tapFormat)} aligned: $result"
            }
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
        PawsTrace.event(
            "PAWS.PROCESSOR",
            "flush rate=$sampleRate ch=$channels pending=${pendingWrite - pendingRead} " +
                "bypassed=$bypassed blocks=$blockCount",
        )
        clearPending()
        resetMetrics()
        if (bypassed || !enabled() || channels <= 0) return
        // A seek/discontinuity must not emit bytes buffered before the seek: a fresh
        // generation is opened, the old one is closed by the host.
        val host = ReferenceEngineLoader.pawsHost ?: error("PAWS native host is not initialized")
        host.openPcm(sampleRate, channels, ownerToken, pcmFormat, sinkMode)
    }

    override fun reset() {
        PawsTrace.event(
            "PAWS.PROCESSOR",
            "reset rate=$sampleRate ch=$channels pending=${pendingWrite - pendingRead} " +
                "blocks=$blockCount",
        )
        ReferenceEngineLoader.pawsHost?.closePcm(ownerToken)
        channels = 0
        sampleRate = 0
        bypassed = false
        clearPending()
        resetMetrics()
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
        private const val STALL_TIMEOUT_MS = 12_000L
    }
}
