package com.music.bitchord.playback.audio

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampEqBand
import com.music.bitchord.ui.reference.PowerampEqState
import com.music.bitchord.ui.reference.PowerampFilterShape
import com.music.bitchord.ui.reference.PowerampReverbState
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

/**
 * The exact EQ must run through the production chain, not only when called
 * directly, and it must run without a PAWS host so USB/HiBy/Bluetooth share the
 * same response as the speaker.
 */
class ExactEqDspChainTest {

    private lateinit var previousEq: PowerampEqState
    private lateinit var previousMseb: MsebState
    private lateinit var previousMode: AudioEngineMode

    @Before
    fun save() {
        previousEq = AppSettings.powerampEqState.value
        previousMseb = AppSettings.hibyMsebState.value
        previousMode = AppSettings.audioEngineMode.value
        AppSettings.audioEngineMode.value = AudioEngineMode.UNIFIED_MASTER
        AppSettings.hibyMsebState.value = MsebState(enabled = false)
    }

    @After
    fun restore() {
        AppSettings.powerampEqState.value = previousEq
        AppSettings.hibyMsebState.value = previousMseb
        AppSettings.audioEngineMode.value = previousMode
    }

    @Test
    fun isolateChainAppliesExactEqWithoutPawsHost() {
        AppSettings.powerampEqState.value = PowerampEqState(
            equEnabled = true,
            toneEnabled = false,
            parametricMode = true,
            bands = List(10) { index ->
                PowerampEqBand(
                    frequencyHz = 1_000f,
                    gainDb = if (index == 4) 6f else 0f,
                    q = 1f,
                    shape = PowerampFilterShape.PEAK,
                    enabled = true,
                )
            },
        )
        val chain = DspChain(isolateLegacy = true)
        chain.configure(SAMPLE_RATE, 2)
        assertFalse("active exact EQ must not be skipped as bypassed", chain.isBypassed())
        val preamp = 0.4216965f // one-way -7.5 dB headroom for the +6 dB band
        val block = AudioBlock(2, 960)
        var sumIn = 0.0
        var sumOut = 0.0
        var counted = 0L
        for (frame in 0 until SAMPLE_RATE) {
            val position = frame % 960
            if (position == 0) block.setFrameCount(960)
            val value = (0.1 * sin(2.0 * PI * 1_000.0 * frame / SAMPLE_RATE)).toFloat()
            block.samples[position * 2] = value
            block.samples[position * 2 + 1] = value
            if (position == 959) {
                val input = FloatArray(960) { block.samples[it * 2] }
                chain.process(block)
                if (frame > SAMPLE_RATE / 3) {
                    for (i in 0 until 960) {
                        sumOut += block.samples[i * 2].toDouble() * block.samples[i * 2]
                        sumIn += input[i].toDouble() * input[i]
                        counted++
                    }
                }
            }
        }
        val measured = 20 * log10(sqrt(sumOut / counted) / (sqrt(sumIn / counted) * preamp))
        assertEquals(6.0, measured, 0.08)
    }

    @Test
    fun reverbOnlyIsNotSkippedAsBypassed() {
        AppSettings.powerampEqState.value = PowerampEqState(
            equEnabled = false,
            toneEnabled = false,
            bands = List(10) { PowerampEqBand(frequencyHz = 1_000f) },
            reverb = PowerampReverbState(enabled = true, mix = 0.5f),
        )
        val chain = DspChain(isolateLegacy = true)
        chain.configure(SAMPLE_RATE, 2)
        assertFalse("reverb-only exact DSP must not be skipped as bypassed", chain.isBypassed())
    }

    @Test
    fun compareDropsTheEffectsButKeepsTheChainActive() {
        AppSettings.powerampEqState.value = PowerampEqState(
            equEnabled = true,
            toneEnabled = true,
            bassGain = 0.5f,
            preampDb = -6f,
            bands = List(10) { PowerampEqBand(frequencyHz = 1_000f, gainDb = 6f) },
        )
        val saved = AppSettings.powerampEqState.value
        val chain = DspChain(isolateLegacy = true)
        chain.configure(SAMPLE_RATE, 2)
        fun lastPeak(): Float {
            val block = AudioBlock(2, 960)
            var peak = 0f
            repeat(60) { round ->
                block.setFrameCount(960)
                for (i in 0 until 960) {
                    val v = (0.1 * sin(2.0 * PI * 1_000.0 * i / SAMPLE_RATE)).toFloat()
                    block.samples[i * 2] = v
                    block.samples[i * 2 + 1] = v
                }
                chain.process(block)
                if (round == 59) for (i in 0 until 1920) peak = maxOf(peak, kotlin.math.abs(block.samples[i]))
            }
            return peak
        }
        val shaped = lastPeak()
        try {
            EffectsCompare.bypassed.value = true
            assertEquals(0.1f, lastPeak(), 0.001f)
            // A hold must not make the sink switch to its passthrough format.
            assertFalse(chain.isBypassed())
            assertEquals(saved, AppSettings.powerampEqState.value)
        } finally {
            EffectsCompare.bypassed.value = false
        }
        assertEquals(shaped, lastPeak(), 0.001f)
        org.junit.Assert.assertTrue(kotlin.math.abs(shaped - 0.1f) > 0.01f)
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
    }
}
