package com.music.bitchord.ui.reference

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Normalized RBJ cookbook biquad coefficients: `H(z) = (b0 + b1 z^-1 + b2 z^-2) /
 * (1 + a1 z^-1 + a2 z^-2)`. Display-only maths for the hub graph; the audible filter
 * remains the native PAWS engine.
 */
data class PowerampBiquad(
    val b0: Float,
    val b1: Float,
    val b2: Float,
    val a1: Float,
    val a2: Float,
)

/**
 * Composite magnitude response of the Poweramp-style band set over 20 Hz..20 kHz.
 *
 * The graph evaluates the real biquad cascade (per-band RBJ coefficients, dB-summed in
 * series, plus preamp) instead of connecting raw gain points, so gains, Q and filter
 * shape visibly change the curve. Sample rate is display-only.
 */
object PowerampEqResponse {
    const val DEFAULT_POINTS = 160
    const val SAMPLE_RATE_HZ = 48_000f

    /** Half-height of the response plot in dB; curves clamp to this display range. */
    const val DISPLAY_RANGE_DB = 24f

    /** Log-spaced analysis frequencies across the full 20 Hz..20 kHz audio range. */
    fun frequencies(points: Int = DEFAULT_POINTS): FloatArray {
        val count = points.coerceAtLeast(2)
        return FloatArray(count) { index ->
            val fraction = index.toFloat() / (count - 1)
            (PowerampEqDefaults.MIN_FREQUENCY_HZ *
                (PowerampEqDefaults.MAX_FREQUENCY_HZ / PowerampEqDefaults.MIN_FREQUENCY_HZ)
                    .pow(fraction)).coerceIn(
                PowerampEqDefaults.MIN_FREQUENCY_HZ,
                PowerampEqDefaults.MAX_FREQUENCY_HZ,
            )
        }
    }

    /** RBJ coefficients for one band, normalized so a0 = 1. */
    fun coefficients(
        band: PowerampEqBand,
        sampleRateHz: Float = SAMPLE_RATE_HZ,
    ): PowerampBiquad {
        val frequency = band.frequencyHz.coerceIn(
            PowerampEqDefaults.MIN_FREQUENCY_HZ,
            PowerampEqDefaults.MAX_FREQUENCY_HZ,
        )
        val gainDb = band.gainDb.coerceIn(PowerampEqDefaults.MIN_DB, PowerampEqDefaults.MAX_DB)
        val q = band.q.finiteOr(1f).coerceIn(PowerampEqDefaults.MIN_Q, PowerampEqDefaults.MAX_Q)
        val w0 = (2.0 * PI * frequency / sampleRateHz.toDouble()).coerceIn(0.0, PI)
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q)
        val a = 10.0.pow(gainDb / 40.0)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

        val raw = when (band.shape) {
            PowerampFilterShape.PEAK -> doubleArrayOf(
                1.0 + alpha * a,
                -2.0 * cosW0,
                1.0 - alpha * a,
                1.0 + alpha / a,
                -2.0 * cosW0,
                1.0 - alpha / a,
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
                (1.0 - cosW0) / 2.0,
                1.0 - cosW0,
                (1.0 - cosW0) / 2.0,
                1.0 + alpha,
                -2.0 * cosW0,
                1.0 - alpha,
            )
            PowerampFilterShape.HIGH_PASS -> doubleArrayOf(
                (1.0 + cosW0) / 2.0,
                -(1.0 + cosW0),
                (1.0 + cosW0) / 2.0,
                1.0 + alpha,
                -2.0 * cosW0,
                1.0 - alpha,
            )
            PowerampFilterShape.NOTCH -> doubleArrayOf(
                1.0,
                -2.0 * cosW0,
                1.0,
                1.0 + alpha,
                -2.0 * cosW0,
                1.0 - alpha,
            )
            PowerampFilterShape.BAND_PASS -> doubleArrayOf(
                alpha,
                0.0,
                -alpha,
                1.0 + alpha,
                -2.0 * cosW0,
                1.0 - alpha,
            )
        }

        // Pass/notch shapes carry no intrinsic gain, so their gain control trims output.
        val trim = when (band.shape) {
            PowerampFilterShape.PEAK,
            PowerampFilterShape.LOW_SHELF,
            PowerampFilterShape.HIGH_SHELF,
            -> 1.0
            else -> 10.0.pow(gainDb / 20.0)
        }
        val a0 = raw[3]
        return PowerampBiquad(
            b0 = (raw[0] / a0 * trim).toFloat(),
            b1 = (raw[1] / a0 * trim).toFloat(),
            b2 = (raw[2] / a0 * trim).toFloat(),
            a1 = (raw[4] / a0).toFloat(),
            a2 = (raw[5] / a0).toFloat(),
        )
    }

    /** |H(e^jw)| in dB for one band at one frequency. Disabled bands contribute 0 dB. */
    fun bandMagnitudeDb(
        band: PowerampEqBand,
        frequencyHz: Float,
        sampleRateHz: Float = SAMPLE_RATE_HZ,
    ): Float {
        if (!band.enabled || !frequencyHz.isFinite() || frequencyHz <= 0f) return 0f
        return coefficients(band, sampleRateHz).magnitudeDb(frequencyHz, sampleRateHz)
    }

    /**
     * Composite cascade response in dB at [frequencies]: enabled bands are evaluated as
     * series biquads (magnitudes multiply, so their dB values add) plus [preampDb].
     */
    fun bandsResponseDb(
        bands: List<PowerampEqBand>,
        frequencies: FloatArray,
        preampDb: Float = 0f,
        sampleRateHz: Float = SAMPLE_RATE_HZ,
    ): FloatArray {
        val normalized = bands.map { it.normalized() }
        val filters = normalized.filter { it.enabled }.map { coefficients(it, sampleRateHz) }
        val result = FloatArray(frequencies.size)
        for (index in frequencies.indices) {
            var db = preampDb.finiteOr(0f)
            for (filter in filters) {
                db += filter.magnitudeDb(frequencies[index], sampleRateHz)
            }
            result[index] = db
        }
        return result
    }

    /** Composite response of the hub's current band set plus its preamp. */
    fun stateResponseDb(
        state: PowerampEqState,
        points: Int = DEFAULT_POINTS,
        sampleRateHz: Float = SAMPLE_RATE_HZ,
    ): FloatArray {
        val model = state.normalized()
        return bandsResponseDb(
            bands = model.bands,
            frequencies = frequencies(points),
            preampDb = model.preampDb,
            sampleRateHz = sampleRateHz,
        )
    }

    /** Composite response of arbitrary preview bands (preset thumbnails). */
    fun previewResponseDb(
        bands: List<PowerampEqBand>,
        points: Int = 64,
        sampleRateHz: Float = SAMPLE_RATE_HZ,
    ): FloatArray = bandsResponseDb(bands, frequencies(points), sampleRateHz = sampleRateHz)
}

private fun PowerampBiquad.magnitudeDb(frequencyHz: Float, sampleRateHz: Float): Float {
    val w = 2.0 * PI * frequencyHz / sampleRateHz.toDouble()
    val cosW = cos(w)
    val sinW = sin(w)
    val cos2W = cos(2.0 * w)
    val sin2W = sin(2.0 * w)
    val numeratorRe = b0 + b1 * cosW + b2 * cos2W
    val numeratorIm = -(b1 * sinW + b2 * sin2W)
    val denominatorRe = 1.0 + a1 * cosW + a2 * cos2W
    val denominatorIm = -(a1 * sinW + a2 * sin2W)
    val numerator = sqrt(numeratorRe * numeratorRe + numeratorIm * numeratorIm)
    val denominator = sqrt(denominatorRe * denominatorRe + denominatorIm * denominatorIm)
    if (denominator <= 1e-12 || numerator <= 1e-12) return -120f
    return (20.0 * log10(numerator / denominator)).toFloat()
}
