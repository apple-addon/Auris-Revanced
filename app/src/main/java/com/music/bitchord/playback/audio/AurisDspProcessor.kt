package com.music.bitchord.playback.audio

import com.music.bitchord.data.settings.AppSettings
import android.util.Log
import com.music.bitchord.BuildConfig
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampEqState
import com.music.bitchord.ui.reference.PowerampFilterShape
import kotlin.math.abs

/**
 * Kotlin façade over libaurisdsp.so. The audio thread only calls nativeProcess;
 * a changed settings snapshot is serialized into one double[] and queued to the
 * native SPSC control ring. No biquad, reverb, limiter or resampler math runs in
 * Kotlin on the processed path.
 */
class AurisDspProcessor {
    private var handle = 0L
    private var sampleRate = 0
    private var channels = 0
    private var lastEq: PowerampEqState? = null
    private var lastMseb: MsebState? = null
    private var lastConfig: DoubleArray? = null
    private val fallback = com.music.bitchord.playback.reference.ExactParametricEq()

    /** Debug/telemetry only: when the last settings snapshot reached native. */
    @Volatile
    var lastConfigAppliedAtMs: Long = 0L
        private set

    val isConfigured: Boolean get() = if (AurisDspNative.available) handle != 0L else sampleRate > 0

    fun configure(sampleRateHz: Int, channelCount: Int) {
        if (sampleRateHz <= 0 || channelCount !in 1..2) return
        if (!AurisDspNative.available) {
            fallback.configure(sampleRateHz, channelCount)
            sampleRate = sampleRateHz
            channels = channelCount
            return
        }
        if (handle == 0L) {
            handle = AurisDspNative.nativeCreate(sampleRateHz, channelCount)
        } else {
            AurisDspNative.nativeConfigure(handle, sampleRateHz, channelCount)
        }
        sampleRate = sampleRateHz
        channels = channelCount
        lastEq = null
        lastMseb = null
        lastTone = null
        lastConfig = null
        ahead.forget()
    }

    /** Settings › Equalizer › Tone (shelf frequencies and Q) last sent to native. */
    private var lastTone: com.music.bitchord.ui.audiophile.EqualizerSettingsState? = null

    private var lastOptions: EngineOptions? = null

    /** Everything one config is made from. The states are immutable, so identity says changed. */
    private class Wanted(
        val eq: PowerampEqState,
        val mseb: MsebState,
        val tone: com.music.bitchord.ui.audiophile.EqualizerSettingsState,
        val options: EngineOptions,
        val sampleRate: Int,
        val channels: Int,
    ) {
        override fun equals(other: Any?) = other is Wanted && eq === other.eq && mseb === other.mseb &&
            tone === other.tone && options == other.options && sampleRate == other.sampleRate && channels == other.channels

        override fun hashCode() = System.identityHashCode(eq)
    }

    // Up to 128 filters and the loudness sum: not work for the audio thread.
    private val ahead = BuiltAhead<Wanted, DoubleArray>(CONFIG_BUILDER) {
        buildConfig(it.eq, it.mseb, it.sampleRate, it.channels, it.options)
    }

    fun process(block: AudioBlock, eq: PowerampEqState, mseb: MsebState) {
        if (!AurisDspNative.available) {
            fallback.process(block, eq, mseb)
            return
        }
        if (handle == 0L || block.frameCount == 0) return
        val tone = AppSettings.audiophileAudioState.value.equalizer
        val options = EngineOptions.current()
        if (lastConfig == null) {
            // The first block has to be right already, so this one is built here.
            val config = buildConfig(eq, mseb, sampleRate, channels, options)
            if (AurisDspNative.nativeSetConfig(handle, config)) applied(config, eq, mseb, tone, options)
        } else {
            // The native side owns a four-entry SPSC control queue, which a
            // fast knob drag can fill. A config it refuses is offered again
            // with the next block, so the last value of a drag is never lost.
            ahead.take()?.let { built ->
                val from = built.key
                if (AurisDspNative.nativeSetConfig(handle, built.value)) {
                    ahead.done(built)
                    applied(built.value, from.eq, from.mseb, from.tone, from.options)
                }
            }
            if (eq !== lastEq || mseb !== lastMseb || tone !== lastTone || options != lastOptions) {
                ahead.ask(Wanted(eq, mseb, tone, options, sampleRate, channels))
            }
        }
        AurisDspNative.nativeProcess(handle, block.samples, block.frameCount)
    }

    private fun applied(
        config: DoubleArray,
        eq: PowerampEqState,
        mseb: MsebState,
        tone: com.music.bitchord.ui.audiophile.EqualizerSettingsState,
        options: EngineOptions,
    ) {
        lastConfig = config
        lastEq = eq
        lastMseb = mseb
        lastTone = tone
        lastOptions = options
        lastConfigAppliedAtMs = android.os.SystemClock.elapsedRealtime()
        if (BuildConfig.DEBUG) {
            Log.d(
                "AurisDsp",
                "config equ=${eq.equEnabled} tone=${eq.toneEnabled} " +
                    "bass=${eq.bassGain} treble=${eq.trebleGain} " +
                    "reverb=${eq.reverb.enabled}/${eq.reverb.mix} " +
                    "comp=${eq.compressor.enabled} limiter=${eq.limiterEnabled} " +
                    "width=${eq.stereoWidth} balance=${eq.balance} mono=${eq.monoEnabled} " +
                    "bands=${eq.bands.count { it.enabled && it.gainDb != 0f }} " +
                    "mseb=${mseb.enabled}/${mseb.values.joinToString(",")}",
            )
        }
    }

    fun reset() {
        if (!AurisDspNative.available) {
            fallback.reset()
            return
        }
        if (handle != 0L) AurisDspNative.nativeReset(handle)
    }

    fun telemetry(out: DoubleArray) {
        if (handle != 0L) AurisDspNative.nativeTelemetry(handle, out)
    }

    fun release() {
        if (handle != 0L) {
            AurisDspNative.nativeDestroy(handle)
            handle = 0L
        }
    }

    internal fun buildConfig(
        eq: PowerampEqState,
        mseb: MsebState,
        sampleRate: Int,
        channels: Int,
        options: EngineOptions,
    ): DoubleArray {
        // Smooth gains: boosts only, a cut never overloads anything.
        fun smooth(gainDb: Double) = if (gainDb > 0.0) gainDb * options.boostScale else gainDb
        val bands = ArrayList<DoubleArray>(128)
        fun band(f: Double, g: Double, q: Double, shape: Int, channel: Int = 0) {
            if (!g.isFinite()) return
            // A pass/notch filter at 0 dB is still a real filter; only drop
            // zero-gain peaking/shelf bands (the flat graphic EQ slots).
            if (shape < 3 && abs(g) < 0.00001) return
            if (bands.size >= 128) return
            bands += doubleArrayOf(
                f.coerceIn(20.0, sampleRate / 2.0 - 1.0),
                g.coerceIn(-60.0, 60.0),
                q.coerceIn(0.05, 20.0),
                shape.toDouble(),
                channel.toDouble(),
                1.0,
            )
        }

        if (eq.toneEnabled) {
            // First in the list and kept at 0 dB too, so an EQ band coming or
            // going never moves them to another slot and turning a knob up
            // from zero glides.
            // PAWS's tone (libpowerampcore, equ5): the signal plus a low-pass
            // (90 Hz, Q 0.80) or high-pass (10 kHz, Q 0.60) of itself. A full
            // turn is +22.5 dB of bass and +15 dB of treble.
            // Frequency and Q come from Settings › Equalizer › Tone.
            val tone = AppSettings.audiophileAudioState.value.equalizer
            band(tone.toneBassHz.toDouble(), smooth((eq.bassGain.coerceIn(0f, 1f) * TONE_BASS_MAX_DB).toDouble()), tone.toneBassQ.toDouble(), SHAPE_TONE_BASS)
            band(tone.toneTrebleHz.toDouble(), smooth((eq.trebleGain.coerceIn(0f, 1f) * TONE_TREBLE_MAX_DB).toDouble()), tone.toneTrebleQ.toDouble(), SHAPE_TONE_TREBLE)
        }
        if (eq.equEnabled) {
            val left = eq.leftBands ?: eq.bands
            val right = eq.rightBands ?: eq.bands
            left.forEach { b ->
                if (b.enabled) band(b.frequencyHz.toDouble(), smooth(b.gainDb.toDouble()), b.q.toDouble(), b.shape.engineShape(), 1)
            }
            right.forEach { b ->
                if (b.enabled) band(b.frequencyHz.toDouble(), smooth(b.gainDb.toDouble()), b.q.toDouble(), b.shape.engineShape(), 2)
            }
        }
        if (mseb.enabled) {
            fun v(index: Int): Double {
                val raw = mseb.values.getOrElse(index) { 0f }
                return (if (raw.isFinite()) raw else 0f).toDouble() / 100.0
            }
            val temperature = v(0) * 6.0
            // MSEB is a stereo tone control. The temperature tilt and air
            // shelf must reach both channels; the old 1/2 channel ids split
            // the tilt across the ears.
            band(220.0, temperature, 0.7, 1, 0)
            band(3_500.0, -temperature, 0.7, 2, 0)
            band(42.0, v(1) * 6.0, 0.7, 0)
            band(95.0, v(2) * 5.0, 0.9, 0)
            band(240.0, v(3) * 4.5, 0.9, 0)
            band(1_100.0, v(4) * 4.0, 1.1, 0)
            band(3_000.0, v(5) * 4.0, 1.1, 0)
            band(5_600.0, v(6) * 3.5, 1.4, 0)
            band(8_600.0, v(7) * 3.5, 1.4, 0)
            band(13_000.0, v(9) * 6.0, 0.7, 2, 0)
        }

        // No automatic headroom by default. Lowering the whole track by the largest
        // boost made every EQ/tone/PEQ move sound like a volume drop. The
        // native true-peak limiter is engaged whenever anything can boost, so
        // peaks are caught without a permanent gain cut.
        val cumulativeBoost = run {
            var left = 0.0
            var right = 0.0
            bands.forEach { band ->
                val gain = band[1].coerceAtLeast(0.0)
                when (band[4].toInt()) {
                    1 -> left += gain
                    2 -> right += gain
                    else -> {
                        left += gain
                        right += gain
                    }
                }
            }
            maxOf(left, right)
        }
        val userPreamp = (if (eq.equEnabled) eq.preampDb.toDouble() else 0.0) +
            (if (mseb.enabled) mseb.preampDb.toDouble() else 0.0)
        val safetyLimiter = cumulativeBoost > 0.001 || userPreamp > 0.001 ||
            eq.reverb.enabled || eq.compressor.enabled || eq.stereoWidth > 0f
        // Level made free for the boosts, where the settings ask for it.
        val headroomDb = options.headroomDb(cumulativeBoost, userPreamp) { loudnessRiseDb(bands, sampleRate) }

        val out = ArrayList<Double>(28 + bands.size * 6)
        out += sampleRate.toDouble()
        out += channels.toDouble()
        out += userPreamp
        out += headroomDb
        // UI 0 = identity, 1 = full expansion. The native engine's width
        // parameter is 1 = identity, so 0 must not collapse stereo to mono.
        out += engineStereoWidth(eq.stereoWidth)
        out += eq.balance.toDouble()
        out += if (eq.monoEnabled) 1.0 else 0.0
        out += if (eq.reverb.enabled) 1.0 else 0.0
        out += eq.reverb.size.toDouble()
        out += eq.reverb.damp.toDouble()
        out += eq.reverb.filter.toDouble()
        out += eq.reverb.fade.toDouble()
        out += eq.reverb.preDelay.toDouble()
        out += eq.reverb.preDelayMix.toDouble()
        out += eq.reverb.mix.toDouble()
        out += if (eq.compressor.enabled) 1.0 else 0.0
        out += eq.compressor.thresholdDb.toDouble()
        out += eq.compressor.ratio.toDouble()
        out += eq.compressor.attackMs.toDouble()
        out += eq.compressor.releaseMs.toDouble()
        out += eq.compressor.kneeDb.toDouble()
        out += eq.compressor.makeupDb.toDouble()
        out += if (eq.limiterEnabled || safetyLimiter) 1.0 else 0.0
        out += if (eq.truePeakLimiterEnabled) -0.3 else 0.0
        out += if (eq.truePeakLimiterEnabled) 1.0 else 0.0
        out += if (mseb.enabled) {
            (mseb.values.getOrElse(8) { 0f }.toDouble() / 100.0).coerceIn(-1.0, 1.0)
        } else {
            0.0
        }
        out += if (options.precision64) 1.0 else 0.0
        out += bands.size.toDouble()
        bands.forEach { out.addAll(it.toList()) }
        return out.toDoubleArray()
    }

    private companion object {
        val CONFIG_BUILDER: java.util.concurrent.Executor by lazy {
            java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "AurisDspConfig").apply { isDaemon = true } }
        }

        const val TONE_BASS_MAX_DB = 22.5f
        const val TONE_TREBLE_MAX_DB = 15f

        // kToneBass and kToneTreble in aurisdsp_core.h.
        const val SHAPE_TONE_BASS = 7
        const val SHAPE_TONE_TREBLE = 8
    }

    private fun PowerampFilterShape.engineShape(): Int = when (this) {
        PowerampFilterShape.PEAK -> 0
        PowerampFilterShape.LOW_SHELF -> 1
        PowerampFilterShape.HIGH_SHELF -> 2
        PowerampFilterShape.LOW_PASS -> 3
        PowerampFilterShape.HIGH_PASS -> 4
        PowerampFilterShape.BAND_PASS -> 5
        PowerampFilterShape.NOTCH -> 6
    }
}


/**
 * UI stereo-expand 0..1 maps to the native width parameter 1..2. Zero is
 * identity, not mono; the previous raw mapping collapsed every default
 * stereo track to mono.
 */
internal fun engineStereoWidth(uiValue: Float): Double =
    1.0 + uiValue.coerceIn(0f, 1f).toDouble()
