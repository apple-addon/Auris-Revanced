package com.music.bitchord.playback.reference

import com.music.bitchord.playback.audio.AudioBlock
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampEqBand
import com.music.bitchord.ui.reference.PowerampEqState
import com.music.bitchord.ui.reference.PowerampFilterShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The speaker EQ has to be the audible filter, not a display curve. These
 * tests run a real sine through it and compare the steady-state gain with the
 * RBJ response the editor draws.
 */
class ExactParametricEqTest {

    @Test
    fun peakingGainIsExactAtCenter() {
        val measured = measureGain(
            frequencyHz = 1_000f,
            gainDb = 6f,
            q = 1f,
            shape = PowerampFilterShape.PEAK,
            toneHz = 1_000.0,
        )
        assertEquals(6.0, measured, 0.02)
    }

    @Test
    fun randomPeakingFrequenciesAndQAreExact() {
        val cases = listOf(
            Triple(47f, 8f, 0.3f),
            Triple(123f, -5f, 2f),
            Triple(777f, 3f, 5f),
            Triple(3_210f, -9f, 10f),
            Triple(13_579f, 10f, 0.7f),
            Triple(19_000f, -12f, 1.2f),
        )
        for ((frequency, gain, q) in cases) {
            val measured = measureGain(frequency, gain, q, PowerampFilterShape.PEAK, frequency.toDouble())
            assertEquals("peak f=$frequency g=$gain q=$q", gain.toDouble(), measured, 0.05)
        }
    }

    @Test
    fun shelfGainAtCenterIsHalfTheShelfGain() {
        val low = measureGain(200f, 6f, 0.7f, PowerampFilterShape.LOW_SHELF, 200.0)
        val high = measureGain(8_000f, -6f, 1f, PowerampFilterShape.HIGH_SHELF, 8_000.0)
        assertEquals(3.0, low, 0.08)
        assertEquals(-3.0, high, 0.08)
    }

    @Test
    fun allPassShapesAreRealFilters() {
        val lowPass = measureGain(500f, 0f, 0.707f, PowerampFilterShape.LOW_PASS, 500.0)
        val highPass = measureGain(5_000f, 0f, 0.707f, PowerampFilterShape.HIGH_PASS, 5_000.0)
        val bandPass = measureGain(2_000f, 0f, 2f, PowerampFilterShape.BAND_PASS, 2_000.0)
        val notch = measureGain(1_000f, 0f, 4f, PowerampFilterShape.NOTCH, 1_000.0)
        assertEquals(-3.01, lowPass, 0.08)
        assertEquals(-3.01, highPass, 0.08)
        assertEquals(0.0, bandPass, 0.08)
        assertTrue("notch must reject the centre, measured $notch dB", notch < -50.0)
    }

    @Test
    fun perChannelBandOnlyTouchesItsChannel() {
        val eq = PowerampEqState(
            equEnabled = true,
            toneEnabled = false,
            parametricMode = true,
            bands = List(10) { PowerampEqBand(frequencyHz = 1_000f) },
            rightBands = List(10) { index ->
                PowerampEqBand(
                    frequencyHz = 1_000f,
                    gainDb = if (index == 4) 6f else 0f,
                    q = 1f,
                    shape = PowerampFilterShape.PEAK,
                    enabled = true,
                )
            },
        )
        val processor = ExactParametricEq()
        processor.configure(SAMPLE_RATE, 2)
        val block = AudioBlock(2, 960)
        val gain = FloatArray(2)
        val sum = DoubleArray(2)
        var samples = 0L
        for (frame in 0 until SAMPLE_RATE) {
            val index = frame % 960
            if (index == 0) block.setFrameCount(960)
            val value = (0.1 * sin(2.0 * PI * 1_000.0 * frame / SAMPLE_RATE)).toFloat()
            block.samples[index * 2] = value
            block.samples[index * 2 + 1] = value
            if (index == 959) {
                processor.process(block, eq, MsebState(enabled = false))
                if (frame > SAMPLE_RATE / 3) {
                    for (i in 0 until 960) {
                        for (channel in 0..1) {
                            val output = block.samples[i * 2 + channel]
                            sum[channel] += output.toDouble() * output
                        }
                    }
                    samples += 960
                }
            }
        }
        val rms = DoubleArray(2) { sqrt(sum[it] / samples) }
        val inputRms = 0.1 / sqrt(2.0)
        val preamp = processor.effectivePreamp(eq, MsebState(enabled = false))
        gain[0] = (20 * log10(rms[0] / (inputRms * preamp))).toFloat()
        gain[1] = (20 * log10(rms[1] / (inputRms * preamp))).toFloat()
        assertEquals("left must stay untouched", 0.0, gain[0].toDouble(), 0.05)
        assertTrue("right must receive the boosting band", gain[1] > 3.0)
    }

    @Test
    fun nanAndInfiniteValuesDoNotProduceNanSamples() {
        val eq = PowerampEqState(
            equEnabled = true,
            toneEnabled = false,
            parametricMode = true,
            bands = List(10) { index ->
                PowerampEqBand(
                    frequencyHz = if (index == 0) Float.NaN else 1_000f,
                    gainDb = if (index == 1) Float.POSITIVE_INFINITY else 0f,
                    q = if (index == 2) Float.NEGATIVE_INFINITY else 1f,
                    enabled = true,
                    shape = PowerampFilterShape.PEAK,
                )
            },
        )
        val processor = ExactParametricEq()
        processor.configure(SAMPLE_RATE, 2)
        val block = AudioBlock(2, 960).apply { setFrameCount(960) }
        for (i in 0 until 960) {
            block.samples[i * 2] = 0.1f
            block.samples[i * 2 + 1] = -0.1f
        }
        processor.process(block, eq, MsebState(enabled = false))
        for (sample in block.samples) {
            assertTrue("sample became non-finite", sample.isFinite())
            assertTrue("sample escaped sane range: $sample", abs(sample) < 4f)
        }
    }

    private fun measureGain(
        frequencyHz: Float,
        gainDb: Float,
        q: Float,
        shape: PowerampFilterShape,
        toneHz: Double,
        parametric: Boolean = true,
        sampleRate: Int = SAMPLE_RATE,
    ): Double {
        val eq = PowerampEqState(
            equEnabled = true,
            toneEnabled = false,
            parametricMode = parametric,
            bands = List(10) { index ->
                PowerampEqBand(
                    frequencyHz = if (index == 4) frequencyHz else 1_000f,
                    gainDb = if (index == 4) gainDb else 0f,
                    q = if (index == 4) q else 1f,
                    shape = if (index == 4) shape else PowerampFilterShape.PEAK,
                    enabled = true,
                )
            },
        )
        val processor = ExactParametricEq()
        processor.configure(sampleRate, 2)
        val preamp = processor.effectivePreamp(eq, MsebState(enabled = false))
        val block = AudioBlock(2, 960)
        var sumIn = 0.0
        var sumOut = 0.0
        var counted = 0L
        for (frame in 0 until sampleRate) {
            val position = frame % 960
            if (position == 0) block.setFrameCount(960)
            val value = (0.1 * sin(2.0 * PI * toneHz * frame / sampleRate)).toFloat()
            block.samples[position * 2] = value
            block.samples[position * 2 + 1] = value
            if (position == 959) {
                val input = FloatArray(960) { block.samples[it * 2] }
                processor.process(block, eq, MsebState(enabled = false))
                if (frame > sampleRate / 3) {
                    for (i in 0 until 960) {
                        for (channel in 0..1) {
                            val output = block.samples[i * 2 + channel]
                            sumOut += output.toDouble() * output
                        }
                        sumIn += input[i].toDouble() * input[i]
                        counted++
                    }
                }
            }
        }
        val inputRms = sqrt(sumIn / counted)
        val outputRms = sqrt(sumOut / (counted * 2))
        return 20 * log10(outputRms / (inputRms * preamp))
    }

    @Test
    fun passShapeWorksWithoutParametricMode() {
        val measured = measureGain(
            frequencyHz = 500f,
            gainDb = 0f,
            q = 0.707f,
            shape = PowerampFilterShape.LOW_PASS,
            toneHz = 500.0,
            parametric = false,
        )
        assertEquals(-3.01, measured, 0.08)
    }

    @Test
    fun preampIsExactWithNoBands() {
        val eq = PowerampEqState(
            equEnabled = true,
            toneEnabled = false,
            parametricMode = true,
            preampDb = 6f,
            bands = List(10) { PowerampEqBand(frequencyHz = 1_000f, gainDb = 0f) },
        )
        val measured = measureGain(eq, toneHz = 1_000.0, sampleRate = SAMPLE_RATE, normalizePreamp = false)
        assertEquals(6.0, measured, 0.03)
    }

    @Test
    fun centreFrequencyDoesNotMoveWithSampleRate() {
        for (rate in listOf(44_100, 48_000, 96_000, 192_000)) {
            val measured = measureGain(1_000f, 6f, 1f, PowerampFilterShape.PEAK, 1_000.0, sampleRate = rate)
            assertEquals("rate=$rate", 6.0, measured, 0.05)
        }
    }

    @Test
    fun thirtyTwoBandsCascade() {
        val bands = List(32) { index ->
            PowerampEqBand(
                frequencyHz = (25.0 * Math.pow(800.0, index / 31.0)).toFloat().coerceIn(20f, 20_000f),
                gainDb = if (index % 3 == 0) 1.5f else -0.5f,
                q = 1f,
                enabled = true,
                shape = PowerampFilterShape.PEAK,
            )
        }
        val eq = PowerampEqState(
            equEnabled = true,
            toneEnabled = false,
            parametricMode = true,
            bands = bands,
        )
        val measured = measureGain(eq, toneHz = 1_000.0, sampleRate = SAMPLE_RATE)
        val expected = com.music.bitchord.ui.reference.PowerampEqResponse.stateResponseDb(
            eq,
            points = 2,
            sampleRateHz = SAMPLE_RATE.toFloat(),
        )
        // The two-point preview is not at 1 kHz; use the direct per-band response.
        val expectedAtOneK = bands.filter { it.enabled }.sumOf {
            com.music.bitchord.ui.reference.PowerampEqResponse.bandMagnitudeDb(
                it,
                1_000f,
                SAMPLE_RATE.toFloat(),
            ).toDouble()
        }
        assertEquals("32-band cascade", expectedAtOneK, measured, 0.08)
        assertTrue(expected.isNotEmpty())
    }

    private fun measureGain(
        eq: PowerampEqState,
        toneHz: Double,
        sampleRate: Int,
        normalizePreamp: Boolean = true,
    ): Double {
        val processor = ExactParametricEq()
        processor.configure(sampleRate, 2)
        val preamp = processor.effectivePreamp(eq, MsebState(enabled = false))
        val block = AudioBlock(2, 960)
        var sumIn = 0.0
        var sumOut = 0.0
        var counted = 0L
        for (frame in 0 until sampleRate) {
            val position = frame % 960
            if (position == 0) block.setFrameCount(960)
            val value = (0.1 * sin(2.0 * PI * toneHz * frame / sampleRate)).toFloat()
            block.samples[position * 2] = value
            block.samples[position * 2 + 1] = value
            if (position == 959) {
                val input = FloatArray(960) { block.samples[it * 2] }
                processor.process(block, eq, MsebState(enabled = false))
                if (frame > sampleRate / 3) {
                    for (i in 0 until 960) {
                        for (channel in 0..1) {
                            val output = block.samples[i * 2 + channel]
                            sumOut += output.toDouble() * output
                        }
                        sumIn += input[i].toDouble() * input[i]
                        counted++
                    }
                }
            }
        }
        val inputRms = sqrt(sumIn / counted)
        val outputRms = sqrt(sumOut / (counted * 2))
        return 20 * log10(outputRms / (inputRms * if (normalizePreamp) preamp else 1f))
    }

    @Test
    fun bassAndTrebleToneAreExactAndSeparate() {
        val bassEq = PowerampEqState(
            equEnabled = true,
            toneEnabled = true,
            parametricMode = false,
            bassGain = 1f,
            bands = List(10) { PowerampEqBand(frequencyHz = 1_000f) },
        )
        val trebleEq = bassEq.copy(bassGain = 0f, trebleGain = 1f)
        val bass = measureGain(bassEq, toneHz = 31.0, sampleRate = SAMPLE_RATE)
        val trebleAtBass = measureGain(bassEq, toneHz = 16_000.0, sampleRate = SAMPLE_RATE)
        val treble = measureGain(trebleEq, toneHz = 16_000.0, sampleRate = SAMPLE_RATE)
        val bassAtTreble = measureGain(trebleEq, toneHz = 31.0, sampleRate = SAMPLE_RATE)
        assertTrue("bass 31 Hz gain=$bass", bass > 12.0)
        assertTrue("bass must not lift 16 kHz, gain=$trebleAtBass", kotlin.math.abs(trebleAtBass) < 0.5)
        assertTrue("treble 16 kHz gain=$treble", treble > 12.0)
        assertTrue("treble must not lift 31 Hz, gain=$bassAtTreble", kotlin.math.abs(bassAtTreble) < 0.5)
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
    }
}
