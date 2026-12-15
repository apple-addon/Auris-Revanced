package com.music.bitchord.playback.audio

import android.util.Log
import com.music.bitchord.BuildConfig
import com.music.bitchord.playback.EqualizerProcessor
import com.music.bitchord.playback.LoudnessProcessor
import com.music.bitchord.playback.SpatialAudioProcessor
import com.music.bitchord.playback.TransitionFilterProcessor
import com.music.bitchord.playback.VocalCutProcessor
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode

/**
 * Composite DSP chain executing BitChord's custom audio processors in their canonical sequence:
 *
 * AudioBlock(Float32) -> VocalCutProcessor -> SpatialAudioProcessor -> EqualizerProcessor
 *   -> TransitionFilterProcessor -> LoudnessProcessor -> AudioBlock(Float32)
 *
 * Sing's vocal cut runs first: it removes the center the other stages would
 * otherwise widen, equalise and level along with everything else.
 *
 * Operates purely on in-place Float32 audio blocks without intermediate fixed-point quantization,
 * preserving full dynamic range and headroom.
 *
 * Loudness normalization is the last stage, and per sink on purpose: each
 * player levels the track *it* is playing, so the two sides of a crossfade are
 * each levelled for their own song — see [LoudnessProcessor]. Last because its
 * limiter has to see the signal every other stage has finished shaping.
 *
 * ## Staying out of the way
 *
 * Every stage here self-bypasses when its own setting is off, returning before
 * it reads a single sample rather than multiplying through by unity. With every
 * stage idle the block leaves this class byte-identical to how it arrived,
 * which is what lets [PcmBoundary]'s power-of-two scaling round-trip 16- and
 * 24-bit integers unchanged — see `PrecisionAudioSink.publishOutputExactness`.
 * [isBypassed] lets the sink skip the decode-and-re-encode around that
 * byte-identical trip entirely.
 */
class DspChain(
    val sing: VocalCutProcessor = VocalCutProcessor(),
    val spatial: SpatialAudioProcessor = SpatialAudioProcessor(),
    val simAtmos: SimulatedAtmosProcessor = SimulatedAtmosProcessor(),
    val equalizer: EqualizerProcessor = EqualizerProcessor(),
    val transition: TransitionFilterProcessor = TransitionFilterProcessor(),
    val loudness: LoudnessProcessor = LoudnessProcessor(),
    private val exactEq: AurisDspProcessor = AurisDspProcessor(),
    /**
     * When true the older built-in stages are disconnected and the app's
     * exact 64-bit DSP ([AurisDspProcessor]) is the only stage that touches
     * audio. The chain PlaybackService builds for the player sets this;
     * direct test constructions keep the older stages reachable.
     */
    private val isolateLegacy: Boolean = false,
) : FloatAudioProcessor {

    private var currentSampleRate: Int = 0
    private var processCounter: Long = 0L
    private var exactTelemetryCounter: Long = 0L

    override fun configure(sampleRate: Int, channelCount: Int) {
        this.currentSampleRate = sampleRate
        if (!isolateLegacy) {
            sing.configure(sampleRate, channelCount)
            spatial.configure(sampleRate, channelCount)
            simAtmos.configure(sampleRate, channelCount)
            equalizer.configure(sampleRate, channelCount)
            transition.configure(sampleRate, channelCount)
            loudness.configure(sampleRate, channelCount)
        }
        // The exact 64-bit DSP is the one EQ/effects engine on every output.
        exactEq.configure(sampleRate, channelCount)
    }

    /** A new track has begun gaplessly on this sink; see [LoudnessProcessor.onStreamBoundary]. */
    fun onStreamBoundary() {
        loudness.onStreamBoundary()
    }


    /**
     * The EQ state as it applies to the device that is playing: with "No
     * Equ/Tone" on that output's profile, the equalizer and tone stages are off
     * there (the saved EQ is untouched and returns on other outputs).
     */
    private fun liveEqState(): com.music.bitchord.ui.reference.PowerampEqState {
        val eq = HubLock.eq(AppSettings.powerampEqState.value)
        if (!com.music.bitchord.playback.ActiveOutputProfile.eqToneDisabled()) return eq
        // One copy per saved state, so the processor sees a stable object and
        // does not rebuild its filters every block.
        val cached = noEqCache
        if (cached != null && cached.first === eq) return cached.second
        val off = eq.copy(equEnabled = false, toneEnabled = false)
        noEqCache = eq to off
        return off
    }

    @Volatile private var noEqCache: Pair<com.music.bitchord.ui.reference.PowerampEqState,
        com.music.bitchord.ui.reference.PowerampEqState>? = null

    /** Whether the exact DSP has anything to apply, so the sink cannot skip it. */
    private fun exactEqActive(): Boolean {
        if (AppSettings.audioEngineMode.value == AudioEngineMode.PURE_BIT_PERFECT) return false
        val eq = liveEqState()
        val mseb = HubLock.mseb(AppSettings.hibyMsebState.value)
        // A pass or notch filter shapes the sound at 0 dB too; only a flat
        // peak or shelf is nothing.
        fun audible(b: com.music.bitchord.ui.reference.PowerampEqBand) = b.enabled && (
            b.gainDb != 0f || b.shape !in FLAT_AT_ZERO
            )
        val poweramp = (eq.equEnabled && (
            eq.preampDb != 0f ||
                eq.bands.any(::audible) ||
                eq.leftBands?.any(::audible) == true ||
                eq.rightBands?.any(::audible) == true
            )) ||
            (eq.toneEnabled && (eq.bassGain != 0f || eq.trebleGain != 0f)) ||
            // These are all processed by AurisDspProcessor too. Leaving them
            // out of this gate let the sink take its byte-identical
            // passthrough whenever EQ/tone/MSEB were flat, so enabling only
            // reverb (or compressor, limiter, width, balance or mono) was
            // silently inaudible.
            eq.reverb.enabled ||
            eq.compressor.enabled ||
            eq.limiterEnabled ||
            eq.stereoWidth != 0f ||
            eq.balance != 0f ||
            eq.monoEnabled
        val hiby = mseb.enabled && (mseb.preampDb != 0f || mseb.values.any { it != 0f })
        return poweramp || hiby
    }

    /** Debug/telemetry only: exact-EQ config application timestamp. */
    fun lastConfigAppliedAtMs(): Long = exactEq.lastConfigAppliedAtMs

    /** Debug/telemetry only: copy the live native engine counters. */
    fun exactEqTelemetry(out: DoubleArray) = exactEq.telemetry(out)

    /**
     * Whether [process] would return the block byte-identical, i.e. every stage
     * is idle. When true and the encodings match, the sink hands the decoder's
     * buffer straight to the output.
     */
    fun isBypassed(): Boolean {
        if (isolateLegacy) {
            // Disconnected older stages are never engaged; the exact DSP is
            // the only stage that can alter the block.
            return currentSampleRate > 0 && !exactEqActive()
        }
        return currentSampleRate > 0 &&
            sing.level <= 0.001f &&
            !spatial.enabled &&
            !simAtmos.enabled &&
            !equalizer.isEnabled &&
            !transition.isEngaged &&
            loudness.isParked()
    }

    override fun process(block: AudioBlock) {
        if (block.frameCount == 0) return

        if (BuildConfig.DEBUG) {
            processCounter++
            if (processCounter == 1L || processCounter % 500L == 0L) {
                try {
                    val count = processCounter
                    val frames = block.frameCount
                    val sr = currentSampleRate
                    val spatialOn = spatial.enabled
                    val eqOn = equalizer.isEnabled
                    val transitionOn = transition.isFiltering
                    Log.d(
                        TAG,
                        "process() #$count frames=$frames sr=$sr " +
                            "sing=${sing.level} spatial=$spatialOn eq=$eqOn transition=$transitionOn",
                    )
                } catch (_: Throwable) {
                }
            }
        }

        if (isolateLegacy) {
            // The older stages are disconnected. The exact 64-bit DSP runs
            // EQ, tone, sound character, reverb, compressor, limiter,
            // balance, stereo and mono on every route.
            if (AppSettings.audioEngineMode.value != AudioEngineMode.PURE_BIT_PERFECT) {
                exactEq.process(
                    block,
                    // Only here, not in exactEqActive: a hold must not make
                    // the chain look idle, or the sink would switch formats.
                    EffectsCompare.eq(liveEqState()),
                    EffectsCompare.mseb(HubLock.mseb(AppSettings.hibyMsebState.value)),
                )
                if (BuildConfig.DEBUG) {
                    exactTelemetryCounter++
                    if (exactTelemetryCounter % 250L == 0L) {
                        val telemetry = DoubleArray(7)
                        exactEq.telemetry(telemetry)
                        Log.d(
                            TAG,
                            "exact peak=${"%.4f".format(telemetry[0])}/${"%.4f".format(telemetry[1])} " +
                                "truePeak=${"%.4f".format(telemetry[5])} " +
                                "clip=${telemetry[6].toLong()} pre=${"%.1f".format(telemetry[4])}dB",
                        )
                    }
                }
            }
            return
        }

        sing.process(block)
        spatial.process(block)
        simAtmos.process(block)
        equalizer.process(block)
        transition.process(block)
        loudness.process(block)
    }

    @Suppress("DEPRECATION")
    override fun flush() {
        sing.flush()
        simAtmos.flush()
        spatial.flush()
        equalizer.flush()
        exactEq.reset()
        transition.flush()
        loudness.flush()
    }

    override fun reset() {
        processCounter = 0L
        sing.reset()
        spatial.reset()
        simAtmos.reset()
        equalizer.reset()
        exactEq.reset()
        transition.reset()
        loudness.reset()
    }

    companion object {
        private const val TAG = "DspChain"
        private val FLAT_AT_ZERO = setOf(
            com.music.bitchord.ui.reference.PowerampFilterShape.PEAK,
            com.music.bitchord.ui.reference.PowerampFilterShape.LOW_SHELF,
            com.music.bitchord.ui.reference.PowerampFilterShape.HIGH_SHELF,
        )
    }
}
