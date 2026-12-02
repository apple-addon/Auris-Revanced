package com.music.bitchord.playback.reference

import com.music.bitchord.playback.audio.AudioBlock
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampEqBand
import com.music.bitchord.ui.reference.PowerampEqState
import com.music.bitchord.ui.reference.PowerampFilterShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val COEFF_GLIDE_FRAMES = 32
private const val COEFF_GLIDE_FRACTION = 0.25f
private const val STRUCTURE_FADE_FRAMES = 240

/**
 * The phone speaker's EQ, implemented once in the app instead of being folded
 * through PAWS' three-shape native graph.
 *
 * PAWS' DSPI only understands low shelf, high shelf and peaking bands. The
 * Poweramp editor exposes seven RBJ shapes, per-channel bands, Q up to 12,
 * 32 graphic bands and arbitrary frequencies; HiBy PEQ adds Q 20 and its own
 * shelves. Folding those into ten PAWS bands both lost controls and changed
 * the requested gain (a +6 dB band arrived as +5 dB). This runs the exact RBJ
 * cascade on the speaker before the PAWS graph, so every shape, frequency, Q
 * and channel is executable and measurable. USB/HiBy output never uses it.
 *
 * Parameter changes glide rather than stepping coefficients, which keeps a
 * pass/notch filter stable while a slider moves. A shape/enable change is a
 * short dry fade around the reset.
 */
class ExactParametricEq {

    private var sampleRate = 0
    private var channelCount = 0
    private var left = Chain()
    private var right = Chain()
    private var lastStructure: Structure? = null
    private var structureFade = 0
    private var structureFadeTotal = 1
    private var shaperAmount = 0f
    private var fastEnvelope = 0f
    private var slowEnvelope = 0f
    private var fastAttack = 0.0208f
    private var slowRelease = 0.000173f
    private var cachedConfig: Config? = null
    private var cachedEq: PowerampEqState? = null
    private var cachedMseb: MsebState? = null

    /** Effective input gain (user preamp + one-way EQ headroom), for telemetry/tests. */
    fun effectivePreamp(eq: PowerampEqState, mseb: MsebState): Float =
        buildConfig(eq, mseb).preamp

    fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        reset()
        fastAttack = (1.0 - exp(-1.0 / (sampleRate * 0.001))).toFloat()
        slowRelease = (1.0 - exp(-1.0 / (sampleRate * 0.120))).toFloat()
    }

    /** Drops filter memory on seek/flush; the next sample starts a clean graph. */
    fun reset() {
        left = Chain()
        right = Chain()
        lastStructure = null
        structureFade = 0
        shaperAmount = 0f
        fastEnvelope = 0f
        slowEnvelope = 0f
        cachedConfig = null
        cachedEq = null
        cachedMseb = null
    }

    /** Called from the audio thread with the current settings snapshots. */
    fun process(block: AudioBlock, eq: PowerampEqState, mseb: MsebState) {
        if (sampleRate <= 0 || block.frameCount == 0) return
        val config = buildConfig(eq, mseb)

        val structure = Structure(
            left = config.left.map { it.shape to it.enabled },
            right = config.right.map { it.shape to it.enabled },
        )
        if (structure != lastStructure) {
            if (lastStructure != null &&
                (structure.left.size != lastStructure?.left?.size ||
                    structure.right.size != lastStructure?.right?.size)
            ) {
                left.reset(config.left.size)
                right.reset(config.right.size)
            }
            structureFade = STRUCTURE_FADE_FRAMES
            structureFadeTotal = STRUCTURE_FADE_FRAMES
            lastStructure = structure
        }
        left.prepare(config.left, sampleRate, config.preamp)
        right.prepare(config.right, sampleRate, config.preamp)
        val targetShaper = if (mseb.enabled) {
            (mseb.values.getOrElse(8) { 0f } / 100f).coerceIn(-1f, 1f)
        } else {
            0f
        }
        shaperAmount += (targetShaper - shaperAmount) * 0.05f
        if (abs(shaperAmount) < 1e-4f) shaperAmount = 0f

        val frames = block.frameCount
        val channels = block.channelCount.coerceAtLeast(1)
        var frame = 0
        while (frame < frames) {
            val count = minOf(COEFF_GLIDE_FRAMES, frames - frame)
            left.glide()
            right.glide()
            for (index in 0 until count) {
                val base = (frame + index) * channels
                val leftSample = block.samples[base]
                val rightSample = if (channels > 1) block.samples[base + 1] else leftSample
                var l = left.process(leftSample)
                var r = right.process(rightSample)
                if (shaperAmount != 0f) {
                    val envelope = maxOf(abs(l), abs(r))
                    fastEnvelope += (envelope - fastEnvelope) * fastAttack
                    slowEnvelope += (envelope - slowEnvelope) * slowRelease
                    val transient = (fastEnvelope - slowEnvelope).coerceIn(0f, 1f)
                    val gain = (1f + shaperAmount * transient * 30f).coerceIn(0.2f, 4f)
                    l *= gain
                    r *= gain
                }
                if (structureFade > 0) {
                    val progress = 1f - structureFade.toFloat() / structureFadeTotal
                    l *= progress
                    r *= progress
                    structureFade--
                }
                block.samples[base] = l
                if (channels > 1) block.samples[base + 1] = r
            }
            frame += count
        }
    }

    private data class Config(
        val left: List<Band>,
        val right: List<Band>,
        val preamp: Float,
    ) {
        fun isEmpty(): Boolean = preamp >= 0.999f && left.isEmpty() && right.isEmpty()
    }

    private data class Band(
        val frequencyHz: Float,
        val gainDb: Float,
        val q: Float,
        val shape: PowerampFilterShape,
        val enabled: Boolean,
    )

    private data class Structure(
        val left: List<Pair<PowerampFilterShape, Boolean>>,
        val right: List<Pair<PowerampFilterShape, Boolean>>,
    )

    private inner class Chain {
        private var bands: List<Band> = emptyList()
        private var stages: Array<Stage> = emptyArray()
        private var sampleRate = 0
        private var preamp = 1f
        private var targetPreamp = 1f

        fun reset(count: Int) {
            stages = Array(count) { Stage() }
            bands = emptyList()
        }

        fun prepare(newBands: List<Band>, rate: Int, target: Float) {
            if (sampleRate != rate) {
                sampleRate = rate
                stages = Array(newBands.size) { Stage() }
                bands = emptyList()
            }
            if (stages.size != newBands.size) {
                stages = Array(newBands.size) { Stage() }
                bands = emptyList()
            }
            if (bands != newBands) {
                newBands.forEachIndexed { index, band ->
                    stages[index].setTarget(band, rate)
                }
                bands = newBands
            }
            targetPreamp = target
        }

        fun glide() {
            stages.forEach { it.glide(sampleRate) }
            preamp += (targetPreamp - preamp) * COEFF_GLIDE_FRACTION
        }

        fun process(input: Float): Float {
            var value = input
            for (index in stages.indices) {
                if (bands.getOrNull(index)?.enabled == true) {
                    value = stages[index].process(value)
                }
            }
            return value * preamp
        }
    }

    private class Stage {
        private var shape: PowerampFilterShape? = null
        private var enabled = false
        private var currentFrequency = 1_000f
        private var currentGain = 0f
        private var currentQ = 1f
        private var targetFrequency = 1_000f
        private var targetGain = 0f
        private var targetQ = 1f
        private var coefficients = Coefficients.IDENTITY
        private var z1 = 0f
        private var z2 = 0f
        private var gliding = false

        fun setTarget(band: Band, sampleRate: Int) {
            if (shape != band.shape || enabled != band.enabled) {
                shape = band.shape
                enabled = band.enabled
                currentFrequency = band.frequencyHz
                currentGain = band.gainDb
                currentQ = band.q
                targetFrequency = currentFrequency
                targetGain = currentGain
                targetQ = currentQ
                coefficients = Rbq.coefficients(currentFrequency, currentGain, currentQ, band.shape, sampleRate)
                z1 = 0f
                z2 = 0f
                gliding = false
            } else {
                targetFrequency = band.frequencyHz
                targetGain = band.gainDb
                targetQ = band.q
                gliding = true
            }
        }

        fun glide(sampleRate: Int) {
            if (!gliding) return
            currentFrequency += (targetFrequency - currentFrequency) * COEFF_GLIDE_FRACTION
            currentGain += (targetGain - currentGain) * COEFF_GLIDE_FRACTION
            currentQ += (targetQ - currentQ) * COEFF_GLIDE_FRACTION
            coefficients = Rbq.coefficients(
                currentFrequency,
                currentGain,
                currentQ,
                shape ?: PowerampFilterShape.PEAK,
                sampleRate,
            )
            if (abs(currentFrequency - targetFrequency) < 0.05f &&
                abs(currentGain - targetGain) < 0.005f &&
                abs(currentQ - targetQ) < 0.005f
            ) {
                currentFrequency = targetFrequency
                currentGain = targetGain
                currentQ = targetQ
                coefficients = Rbq.coefficients(
                    currentFrequency,
                    currentGain,
                    currentQ,
                    shape ?: PowerampFilterShape.PEAK,
                    sampleRate,
                )
                gliding = false
            }
        }

        fun process(input: Float): Float {
            val c = coefficients
            val output = c.b0 * input + z1
            z1 = c.b1 * input - c.a1 * output + z2
            z2 = c.b2 * input - c.a2 * output
            return output
        }
    }

    private data class Coefficients(
        val b0: Float,
        val b1: Float,
        val b2: Float,
        val a1: Float,
        val a2: Float,
    ) {
        companion object {
            val IDENTITY = Coefficients(1f, 0f, 0f, 0f, 0f)
        }
    }

    private object Rbq {
        /** One RBJ biquad, normalized to a0 = 1. */
        fun coefficients(
            frequencyHz: Float,
            gainDb: Float,
            qValue: Float,
            shape: PowerampFilterShape,
            sampleRate: Int,
        ): Coefficients {
            if (sampleRate <= 0) return Coefficients.IDENTITY
            val frequency = (if (frequencyHz.isFinite()) frequencyHz else 1_000f)
                .coerceIn(20f, sampleRate / 2f - 1f)
            val gain = (if (gainDb.isFinite()) gainDb else 0f).coerceIn(-24f, 24f)
            val q = (if (qValue.isFinite()) qValue else 1f).coerceIn(0.05f, 20f)
            if (abs(gain) < 0.0001f && shape == PowerampFilterShape.PEAK) {
                return Coefficients.IDENTITY
            }
            val w0 = (2.0 * PI * frequency / sampleRate).coerceIn(0.0, PI - 1e-6)
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * q)
            val a = 10.0.pow(gain / 40.0)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

            val raw = when (shape) {
                PowerampFilterShape.PEAK -> doubleArrayOf(
                    1.0 + alpha * a, -2.0 * cosW0, 1.0 - alpha * a,
                    1.0 + alpha / a, -2.0 * cosW0, 1.0 - alpha / a,
                )
                PowerampFilterShape.LOW_SHELF -> doubleArrayOf(
                    a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha),
                    2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0),
                    a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha),
                    (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha,
                    -2.0 * ((a - 1.0) + (a + 1.0) * cosW0),
                    (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha,
                )
                PowerampFilterShape.HIGH_SHELF -> doubleArrayOf(
                    a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha),
                    -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0),
                    a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha),
                    (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha,
                    2.0 * ((a - 1.0) - (a + 1.0) * cosW0),
                    (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha,
                )
                PowerampFilterShape.LOW_PASS -> doubleArrayOf(
                    (1.0 - cosW0) / 2.0, 1.0 - cosW0, (1.0 - cosW0) / 2.0,
                    1.0 + alpha, -2.0 * cosW0, 1.0 - alpha,
                )
                PowerampFilterShape.HIGH_PASS -> doubleArrayOf(
                    (1.0 + cosW0) / 2.0, -(1.0 + cosW0), (1.0 + cosW0) / 2.0,
                    1.0 + alpha, -2.0 * cosW0, 1.0 - alpha,
                )
                PowerampFilterShape.NOTCH -> doubleArrayOf(
                    1.0, -2.0 * cosW0, 1.0,
                    1.0 + alpha, -2.0 * cosW0, 1.0 - alpha,
                )
                PowerampFilterShape.BAND_PASS -> doubleArrayOf(
                    alpha, 0.0, -alpha,
                    1.0 + alpha, -2.0 * cosW0, 1.0 - alpha,
                )
            }
            val trim = when (shape) {
                PowerampFilterShape.PEAK,
                PowerampFilterShape.LOW_SHELF,
                PowerampFilterShape.HIGH_SHELF,
                -> 1.0
                else -> 10.0.pow(gain / 20.0)
            }
            val a0 = raw[3]
            return Coefficients(
                b0 = (raw[0] / a0 * trim).toFloat(),
                b1 = (raw[1] / a0 * trim).toFloat(),
                b2 = (raw[2] / a0 * trim).toFloat(),
                a1 = (raw[4] / a0).toFloat(),
                a2 = (raw[5] / a0).toFloat(),
            )
        }
    }

    private fun buildConfig(eq: PowerampEqState, mseb: MsebState): Config {
        val hiby = ArrayList<Band>()
        if (mseb.enabled) hiby += msebBands(mseb)

        val powerampLeft = if (eq.equEnabled) {
            (eq.leftBands ?: eq.bands).map(::toBand)
        } else {
            emptyList()
        }
        val powerampRight = if (eq.equEnabled) {
            (eq.rightBands ?: eq.bands).map(::toBand)
        } else {
            emptyList()
        }
        val tone = ArrayList<Band>(2)
        if (eq.toneEnabled) {
            val bass = eq.bassGain.coerceIn(0f, 1f)
            val treble = eq.trebleGain.coerceIn(0f, 1f)
            if (bass > 0.001f) {
                tone += Band(90f, bass * 15f, 0.7f, PowerampFilterShape.LOW_SHELF, true)
            }
            if (treble > 0.001f) {
                tone += Band(10_000f, treble * 15f, 0.7f, PowerampFilterShape.HIGH_SHELF, true)
            }
        }
        val maximumBoost = (powerampLeft + powerampRight + hiby + tone)
            .filter { it.enabled }
            .maxOfOrNull { it.gainDb.coerceAtLeast(0f) } ?: 0f
        val userPreamp = (if (eq.equEnabled) eq.preampDb.finiteOrZero() else 0f) +
            (if (mseb.enabled) mseb.preampDb.finiteOrZero() else 0f)
        // One-way headroom, so a +9 dB band cannot clip before the limiter.
        // Flat EQ stays exactly unity; the safety margin exists only when a
        // band actually boosts. A positive user preamp adds gain on top.
        val headroomDb = if (maximumBoost > 0.001f) -(maximumBoost + 1.5f) else 0f
        val rawPreamp = 10.0.pow((userPreamp + headroomDb) / 20.0).toFloat()
        val preamp = (if (rawPreamp.isFinite()) rawPreamp else 1f).coerceIn(0f, 16f)
        return Config(powerampLeft + hiby + tone, powerampRight + hiby + tone, preamp)
    }

    /**
     * Ten authentic MSEB axes on dedicated RBJ sections. The impulse-response
     * axis is not an EQ band: it drives the transient shaper below instead.
     */
    private fun Float.finiteOrZero(): Float = if (isFinite()) this else 0f

    private fun msebBands(mseb: MsebState): List<Band> {
        fun value(index: Int): Float {
            val raw = mseb.values.getOrElse(index) { 0f }
            return (if (raw.isFinite()) raw else 0f) / 100f
        }
        val result = ArrayList<Band>(10)
        fun add(frequency: Float, gain: Float, q: Float, shape: PowerampFilterShape) {
            if (abs(gain) > 0.001f) {
                result += Band(frequency, gain, q, shape, enabled = true)
            }
        }
        val temperature = value(0) * 6f
        add(220f, temperature, 0.7f, PowerampFilterShape.LOW_SHELF)
        add(3_500f, -temperature, 0.7f, PowerampFilterShape.HIGH_SHELF)
        add(42f, value(1) * 6f, 0.7f, PowerampFilterShape.PEAK)
        add(95f, value(2) * 5f, 0.9f, PowerampFilterShape.PEAK)
        add(240f, value(3) * 4.5f, 0.9f, PowerampFilterShape.PEAK)
        add(1_100f, value(4) * 4f, 1.1f, PowerampFilterShape.PEAK)
        add(3_000f, value(5) * 4f, 1.1f, PowerampFilterShape.PEAK)
        add(5_600f, value(6) * 3.5f, 1.4f, PowerampFilterShape.PEAK)
        add(8_600f, value(7) * 3.5f, 1.4f, PowerampFilterShape.PEAK)
        add(13_000f, value(9) * 6f, 0.7f, PowerampFilterShape.HIGH_SHELF)
        return result
    }

    private fun toBand(band: PowerampEqBand): Band = Band(
        frequencyHz = if (band.frequencyHz.isFinite()) band.frequencyHz else 1_000f,
        gainDb = band.gainDb.finiteOrZero(),
        q = if (band.q.isFinite()) band.q else 1f,
        shape = band.shape,
        enabled = band.enabled,
    )
}
