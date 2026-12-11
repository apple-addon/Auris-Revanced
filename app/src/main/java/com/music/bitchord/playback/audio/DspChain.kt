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
import com.music.bitchord.data.settings.ReferenceEngineMode
import com.music.bitchord.data.settings.UnifiedMasterTopology
import com.music.bitchord.playback.reference.ReferenceEngineLoader
import com.music.bitchord.playback.reference.paws.PawsNativeProcessor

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
    val paws: PawsNativeProcessor = PawsNativeProcessor(),
    private val exactEq: AurisDspProcessor = AurisDspProcessor(),
    /**
     * Stage-1 legacy isolation: when true the legacy built-in EQ, the custom
     * DSP processors are hard-disconnected from the active
     * chain — only the unified graph's PAWS/HiBy/S32_LE cascade (via
     * UnifiedAudioGraphRouter) may touch audio. The chain PlaybackService
     * builds for the player sets this; direct test constructions keep the
     * legacy stages reachable.
     */
    private val isolateLegacy: Boolean = false,
    /**
     * True only for the sink the listener can hear. PAWS owns one native graph,
     * so the idle half of a gapless handoff must not open a competing session.
     */
    private val audible: () -> Boolean = { true },
    /**
     * True while the live output is the phone speaker / Bluetooth AudioTrack
     * path. HiBy's native renderer is USB-only, so on this route PAWS is the
     * only DSP that can make MSEB/PEQ audible.
     */
    private val speakerOutput: () -> Boolean = { false },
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
        // The exact RBJ EQ is the single Poweramp/MSEB EQ on every PCM route
        // (speaker, Bluetooth, USB PAWS, HiBy), not just the phone speaker.
        exactEq.configure(sampleRate, channelCount)
        if (pawsRequested()) {
            paws.configure(sampleRate, channelCount)
        }
    }

    /** A new track has begun gaplessly on this sink; see [LoudnessProcessor.onStreamBoundary]. */
    fun onStreamBoundary() {
        loudness.onStreamBoundary()
    }

    /** True while the first tap packet is still being primed. */
    fun isPawsSkippingOutput(): Boolean = pawsRequested() && paws.isSkippingOutput()

    /**
     * Whether [process] would return the block byte-identical, i.e. every stage
     * is idle. Read on the audio thread once per decoder buffer; when true and
     * the input and output encodings already match, the sink hands the decoder's
     * buffer straight to the delegate instead of decoding it to float and
     * encoding it back.
     */
    /**
     * The PAWS tap runs whenever UNIFIED_MASTER keeps PAWS in the graph. No
     * Quality Options gate: a PAWS module switch that is ON processes live PCM.
     */
    private fun pawsRequested(): Boolean =
        audible() &&
            // The exact 64-bit libaurisdsp path now owns processed playback on
            // the phone speaker/Bluetooth route. PAWS remains available only on
            // the USB/reference routes for legacy comparison.
            !speakerOutput() &&
            AppSettings.audioEngineMode.value == AudioEngineMode.UNIFIED_MASTER &&
            // A loaded host is the precondition: without it the tap fails
            // closed (bypass) and telemetry carries the INIT FAILED detail.
            ReferenceEngineLoader.pawsHost != null &&
            // On the speaker the native HiBy renderer is not in the path; PAWS
            // carries the software MSEB/PEQ curve instead of going silent.
            (speakerOutput() ||
                AppSettings.referenceEngineMode.value == ReferenceEngineMode.POWERAMP ||
                AppSettings.referenceEngineMode.value == ReferenceEngineMode.HYBRID ||
                // 2-mode schema: UNIFIED_MASTER with PAWS in the graph (PAWS_ONLY
                // or the S32_LE cascade) runs the PAWS tap.
                AppSettings.unifiedMasterTopology.value != UnifiedMasterTopology.HIBY_ONLY) &&
            // Safety net for any route still on PAWS: its tap hands back 16-bit
            // PCM at a fixed 48 kHz, so it only joins the graph where that is
            // the stream's own rate. Every other rate stays on the exact
            // 64-bit path at its native rate, never resampled.
            pawsCarriesRate()

    /**
     * The EQ state as it applies to the device that is playing: with "No
     * Equ/Tone" on that output's profile, the equalizer and tone stages are off
     * there (the saved EQ is untouched and returns on other outputs).
     */
    private fun liveEqState(): com.music.bitchord.ui.reference.PowerampEqState {
        val eq = AppSettings.powerampEqState.value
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
        val mseb = AppSettings.hibyMsebState.value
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

    @Volatile private var pawsRateNoticeHz = 0

    private fun pawsCarriesRate(): Boolean {
        val rate = currentSampleRate
        if (rate <= 0 || rate == PAWS_TAP_RATE_HZ) return true
        if (pawsRateNoticeHz != rate && audible()) {
            pawsRateNoticeHz = rate
            runCatching {
                com.music.bitchord.playback.reference.ReferenceEngineLoader.markPawsOutput(
                    com.music.bitchord.playback.reference.NativeStreamState.CLOSED,
                    "PAWS bypassed: its output is fixed at 48 kHz/16-bit; this ${rate} Hz stream uses the " +
                        "64-bit Auris DSP at its own rate",
                    producedFrames = 0,
                )
            }
            Log.i(TAG, "PAWS bypassed at $rate Hz (tap is fixed 48 kHz)")
        }
        return false
    }

    /** Opens the graph on the audible side of a handoff, once it is audible. */
    private fun ensurePawsConfigured(block: AudioBlock) {
        if (paws.isConfigured) return
        if (currentSampleRate <= 0) return
        paws.configure(currentSampleRate, block.channelCount)
    }

    /** Debug/telemetry only: exact-EQ config application timestamp. */
    fun lastConfigAppliedAtMs(): Long = exactEq.lastConfigAppliedAtMs

    /** Debug/telemetry only: copy the live native engine counters. */
    fun exactEqTelemetry(out: DoubleArray) = exactEq.telemetry(out)

    fun isBypassed(): Boolean {
        if (isolateLegacy) {
            // Hard-disconnected legacy stages are never engaged; the exact EQ
            // and the PAWS tap are the only stages that can alter the block.
            return currentSampleRate > 0 && !pawsRequested() && !exactEqActive()
        }
        return currentSampleRate > 0 &&
            sing.level <= 0.001f &&
            !spatial.enabled &&
            !simAtmos.enabled &&
            !equalizer.isEnabled &&
            !pawsRequested() &&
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
            // Stage-1: legacy EQ and custom DSP are hard-disconnected
            // from the active chain. The exact RBJ cascade is the single EQ on
            // every route; PAWS keeps tone/limiter/stereo/reverb, and its
            // three-shape DSPI EQ is kept flat.
            if (AppSettings.audioEngineMode.value != AudioEngineMode.PURE_BIT_PERFECT) {
                exactEq.process(
                    block,
                    liveEqState(),
                    AppSettings.hibyMsebState.value,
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
            if (pawsRequested()) {
                ensurePawsConfigured(block)
                paws.process(block)
            } else if (paws.isConfigured) {
                // The other half of a handoff owns the single PAWS graph now.
                paws.reset()
            }
            return
        }

        sing.process(block)
        spatial.process(block)
        simAtmos.process(block)
        equalizer.process(block)
        if (pawsRequested()) {
            ensurePawsConfigured(block)
            paws.process(block)
        } else if (paws.isConfigured) {
            paws.reset()
        }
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
        if (pawsRequested()) {
            paws.flush()
        } else if (paws.isConfigured) {
            // The idle side of a handoff must never reopen the single graph.
            paws.reset()
        }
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
        paws.reset()
        transition.reset()
        loudness.reset()
    }

    companion object {
        /** The only rate the PAWS tap returns (measured). */
        const val PAWS_TAP_RATE_HZ = 48_000

        private const val TAG = "DspChain"
        private val FLAT_AT_ZERO = setOf(
            com.music.bitchord.ui.reference.PowerampFilterShape.PEAK,
            com.music.bitchord.ui.reference.PowerampFilterShape.LOW_SHELF,
            com.music.bitchord.ui.reference.PowerampFilterShape.HIGH_SHELF,
        )
    }
}
