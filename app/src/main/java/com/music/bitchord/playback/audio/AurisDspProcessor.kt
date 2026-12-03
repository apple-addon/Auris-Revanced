package com.music.bitchord.playback.audio

import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PeqFilterType
import com.music.bitchord.ui.reference.PowerampEqState
import com.music.bitchord.ui.reference.PowerampFilterShape
import kotlin.math.abs
import kotlin.math.pow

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
        lastConfig = null
    }

    fun process(block: AudioBlock, eq: PowerampEqState, mseb: MsebState) {
        if (!AurisDspNative.available) {
            fallback.process(block, eq, mseb)
            return
        }
        if (handle == 0L || block.frameCount == 0) return
        if (eq !== lastEq || mseb !== lastMseb || lastConfig == null) {
            val config = buildConfig(eq, mseb, sampleRate, channels)
            lastConfig = config
            lastEq = eq
            lastMseb = mseb
            AurisDspNative.nativeSetConfig(handle, config)
            lastConfigAppliedAtMs = android.os.SystemClock.elapsedRealtime()
        }
        AurisDspNative.nativeProcess(handle, block.samples, block.frameCount)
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

    private fun buildConfig(
        eq: PowerampEqState,
        mseb: MsebState,
        sampleRate: Int,
        channels: Int,
    ): DoubleArray {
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

        if (eq.equEnabled) {
            val left = eq.leftBands ?: eq.bands
            val right = eq.rightBands ?: eq.bands
            left.forEach { b ->
                if (b.enabled) band(b.frequencyHz.toDouble(), b.gainDb.toDouble(), b.q.toDouble(), b.shape.engineShape(), 1)
            }
            right.forEach { b ->
                if (b.enabled) band(b.frequencyHz.toDouble(), b.gainDb.toDouble(), b.q.toDouble(), b.shape.engineShape(), 2)
            }
        }
        if (eq.toneEnabled) {
            band(90.0, (eq.bassGain.coerceIn(0f, 1f) * 15f).toDouble(), 0.7, 1)
            band(10_000.0, (eq.trebleGain.coerceIn(0f, 1f) * 15f).toDouble(), 0.7, 2)
        }
        if (mseb.enabled) {
            fun v(index: Int): Double {
                val raw = mseb.values.getOrElse(index) { 0f }
                return (if (raw.isFinite()) raw else 0f).toDouble() / 100.0
            }
            val temperature = v(0) * 6.0
            band(220.0, temperature, 0.7, 1)
            band(3_500.0, -temperature, 0.7, 2)
            band(42.0, v(1) * 6.0, 0.7, 0)
            band(95.0, v(2) * 5.0, 0.9, 0)
            band(240.0, v(3) * 4.5, 0.9, 0)
            band(1_100.0, v(4) * 4.0, 1.1, 0)
            band(3_000.0, v(5) * 4.0, 1.1, 0)
            band(5_600.0, v(6) * 3.5, 1.4, 0)
            band(8_600.0, v(7) * 3.5, 1.4, 0)
            band(13_000.0, v(9) * 6.0, 0.7, 2)
        }

        val maxBoost = bands.maxOfOrNull { it[1] }?.coerceAtLeast(0.0) ?: 0.0
        val headroomDb = if (maxBoost > 0.001) {
            if (eq.extendedRange) {
                (-(maxBoost * 0.88 + 1.5)).coerceAtLeast(-54.0)
            } else {
                -(maxBoost + 1.5)
            }
        } else {
            0.0
        }
        val userPreamp = (if (eq.equEnabled) eq.preampDb.toDouble() else 0.0) +
            (if (mseb.enabled) mseb.preampDb.toDouble() else 0.0)

        val out = ArrayList<Double>(27 + bands.size * 6)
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
        out += if (eq.limiterEnabled) 1.0 else 0.0
        out += if (eq.truePeakLimiterEnabled) -0.3 else 0.0
        out += if (eq.truePeakLimiterEnabled) 1.0 else 0.0
        out += if (mseb.enabled) {
            (mseb.values.getOrElse(8) { 0f }.toDouble() / 100.0).coerceIn(-1.0, 1.0)
        } else {
            0.0
        }
        out += bands.size.toDouble()
        bands.forEach { out.addAll(it.toList()) }
        return out.toDoubleArray()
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
