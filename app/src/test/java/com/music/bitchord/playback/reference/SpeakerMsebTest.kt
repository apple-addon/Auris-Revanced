package com.music.bitchord.playback.reference

import com.music.bitchord.playback.audio.AudioBlock
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampEqState
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MSEB is ten named axes, not ten arbitrary bands. Each test moves one axis to
 * its endpoint and checks the measured region against the others, so a slider
 * cannot silently land in the wrong octave or lose its direction.
 */
class SpeakerMsebTest {

    @Test
    fun bassExtensionMovesSubBassOnly() {
        val low = gainFor(axis = 1, toneHz = 42.0)
        val high = gainFor(axis = 1, toneHz = 8_000.0)
        assertTrue("bass extension 42 Hz gain=$low", low > 4.0)
        assertTrue("bass extension must not tilt 8 kHz, gain=$high", kotlin.math.abs(high) < 0.5)
    }

    @Test
    fun bassTextureMovesMidBass() {
        val target = gainFor(axis = 2, toneHz = 95.0)
        val high = gainFor(axis = 2, toneHz = 8_000.0)
        assertTrue("bass texture 95 Hz gain=$target", target > 3.5)
        assertTrue("bass texture high band gain=$high", kotlin.math.abs(high) < 0.5)
    }

    @Test
    fun thicknessMovesLowerMidrange() {
        val target = gainFor(axis = 3, toneHz = 240.0)
        val sub = gainFor(axis = 3, toneHz = 31.0)
        assertTrue("thickness 240 Hz gain=$target", target > 3.0)
        assertTrue("thickness sub-bass leak=$sub", kotlin.math.abs(sub) < 1.0)
    }

    @Test
    fun voiceMovesPresenceBand() {
        val target = gainFor(axis = 4, toneHz = 1_100.0)
        val low = gainFor(axis = 4, toneHz = 31.0)
        assertTrue("voice 1.1 kHz gain=$target", target > 3.0)
        assertTrue("voice sub-bass leak=$low", kotlin.math.abs(low) < 1.0)
    }

    @Test
    fun femaleOvertonesMoveUpperMidrange() {
        val target = gainFor(axis = 5, toneHz = 3_000.0)
        val low = gainFor(axis = 5, toneHz = 31.0)
        assertTrue("female overtones 3 kHz gain=$target", target > 3.0)
        assertTrue("female overtones sub-bass leak=$low", kotlin.math.abs(low) < 1.0)
    }

    @Test
    fun sibilanceLfAndHfUseDifferentBands() {
        val lf = gainFor(axis = 6, toneHz = 5_600.0)
        val lfAtHf = gainFor(axis = 6, toneHz = 8_600.0)
        val hf = gainFor(axis = 7, toneHz = 8_600.0)
        val hfAtLf = gainFor(axis = 7, toneHz = 5_600.0)
        assertTrue("sibilance LF 5.6 kHz gain=$lf", lf > 2.5)
        assertTrue("sibilance HF 8.6 kHz gain=$hf", hf > 2.5)
        assertTrue("sibilance axes must not be identical: LF@HF=$lfAtHf HF@LF=$hfAtLf", lfAtHf < lf && hfAtLf < hf)
    }

    @Test
    fun airMovesBrillianceBand() {
        val target = gainFor(axis = 9, toneHz = 16_000.0)
        val mid = gainFor(axis = 9, toneHz = 1_000.0)
        assertTrue("air 13 kHz gain=$target", target > 4.0)
        assertTrue("air mid leak=$mid", kotlin.math.abs(mid) < 0.5)
    }

    @Test
    fun temperatureTiltsLowAgainstHigh() {
        val low = gainFor(axis = 0, toneHz = 100.0)
        val high = gainFor(axis = 0, toneHz = 12_000.0)
        assertTrue("temperature low=$low high=$high", low > 3.0 && high < -3.0)
    }

    @Test
    fun msebPreampIsExactWithFlatAxes() {
        val mseb = MsebState(
            enabled = true,
            preampDb = 6f,
            values = List(10) { 0f },
        )
        val eq = PowerampEqState(equEnabled = false, toneEnabled = false)
        val processor = ExactParametricEq()
        processor.configure(SAMPLE_RATE, 2)
        val block = AudioBlock(2, 960)
        var sumIn = 0.0
        var sumOut = 0.0
        var count = 0L
        for (frame in 0 until SAMPLE_RATE) {
            val position = frame % 960
            if (position == 0) block.setFrameCount(960)
            val value = (0.1 * sin(2.0 * PI * 1_000.0 * frame / SAMPLE_RATE)).toFloat()
            block.samples[position * 2] = value
            block.samples[position * 2 + 1] = value
            if (position == 959) {
                val input = FloatArray(960) { block.samples[it * 2] }
                processor.process(block, eq, mseb)
                if (frame > SAMPLE_RATE / 2) {
                    for (i in 0 until 960) {
                        sumIn += input[i].toDouble() * input[i]
                        for (channel in 0..1) {
                            val output = block.samples[i * 2 + channel]
                            sumOut += output.toDouble() * output
                        }
                        count++
                    }
                }
            }
        }
        val inputRms = sqrt(sumIn / count)
        val outputRms = sqrt(sumOut / (count * 2))
        assertEquals(6.0, 20 * log10(outputRms / inputRms), 0.03)
    }

    @Test
    fun impulseResponseChangesCrestFactorNotSteadyTone() {
        val boosted = crestFactor(axis = 8, value = 100f)
        val softened = crestFactor(axis = 8, value = -100f)
        assertTrue("impulse +100 crest=$boosted must exceed -100 crest=$softened", boosted > softened * 1.08)
    }

    private fun gainFor(axis: Int, toneHz: Double): Double {
        val mseb = MsebState(
            enabled = true,
            values = List(10) { if (it == axis) 100f else 0f },
        )
        val eq = PowerampEqState(equEnabled = false, toneEnabled = false)
        val processor = ExactParametricEq()
        processor.configure(SAMPLE_RATE, 2)
        val preamp = processor.effectivePreamp(eq, mseb)
        val block = AudioBlock(2, 960)
        var sumIn = 0.0
        var sumOut = 0.0
        var count = 0L
        for (frame in 0 until SAMPLE_RATE) {
            val position = frame % 960
            if (position == 0) block.setFrameCount(960)
            val value = (0.1 * sin(2.0 * PI * toneHz * frame / SAMPLE_RATE)).toFloat()
            block.samples[position * 2] = value
            block.samples[position * 2 + 1] = value
            if (position == 959) {
                val input = FloatArray(960) { block.samples[it * 2] }
                processor.process(block, eq, mseb)
                if (frame > SAMPLE_RATE / 2) {
                    for (i in 0 until 960) {
                        sumIn += input[i].toDouble() * input[i]
                        for (channel in 0..1) {
                            val output = block.samples[i * 2 + channel]
                            sumOut += output.toDouble() * output
                        }
                        count++
                    }
                }
            }
        }
        val inputRms = sqrt(sumIn / count)
        val outputRms = sqrt(sumOut / (count * 2))
        return 20 * log10(outputRms / (inputRms * preamp))
    }

    private fun crestFactor(axis: Int, value: Float): Double {
        val mseb = MsebState(enabled = true, values = List(10) { if (it == axis) value else 0f })
        val eq = PowerampEqState(equEnabled = false, toneEnabled = false)
        val processor = ExactParametricEq()
        processor.configure(SAMPLE_RATE, 2)
        val block = AudioBlock(2, 960)
        var peak = 0.0
        var sum = 0.0
        var count = 0L
        for (frame in 0 until SAMPLE_RATE * 2) {
            val position = frame % 960
            if (position == 0) block.setFrameCount(960)
            val impulse = frame % 4_800 == 0
            val value = if (impulse) 0.4f else (0.01 * sin(2.0 * PI * 1_000.0 * frame / SAMPLE_RATE)).toFloat()
            block.samples[position * 2] = value
            block.samples[position * 2 + 1] = value
            if (position == 959) {
                processor.process(block, eq, mseb)
                if (frame > SAMPLE_RATE) {
                    for (i in 0 until 960) {
                        val sample = kotlin.math.abs(block.samples[i * 2])
                        if (sample > peak) peak = sample.toDouble()
                        sum += sample.toDouble() * sample
                        count++
                    }
                }
            }
        }
        val rms = sqrt(sum / count)
        return peak / rms
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
    }
}
