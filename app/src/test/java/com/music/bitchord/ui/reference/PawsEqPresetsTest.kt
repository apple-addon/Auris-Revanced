package com.music.bitchord.ui.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10

class PawsEqPresetsTest {
    private fun near(expected: Float, actual: Float) = assertEquals(expected, actual, 1e-3f)

    @Test
    fun builtInsAreTheSixteenPawsPresets() {
        assertEquals(16, PawsBuiltInPresets.ALL.size)
        assertEquals(PawsBuiltInPresets.ALL.size, PawsBuiltInPresets.ALL.map { it.name }.toSet().size)
    }

    @Test
    fun bandFractionsAreFifteenDbAndPreampIsLinear() {
        val bass = PawsBuiltInPresets.byId("builtin:Bass Extreme")!!
        near(0.4f * 15f, bass.gainsDb[0])
        near(0.33f * 15f, bass.gainsDb[2])
        near(-0.1f * 15f, bass.gainsDb[4])
        near((20 * log10(0.8)).toFloat(), bass.preampDb)
        near(0.6f, bass.bass)
        near(0f, bass.treble)
        val loud = PawsBuiltInPresets.byId("builtin:Speaker (Loud)")!!
        near((20 * log10(1.6)).toFloat(), loud.preampDb)
    }

    @Test
    fun applyingABuiltInGivesTheTenGraphicBandsUnclipped() {
        val soft = PawsBuiltInPresets.byId("builtin:Soft")!!
        val state = soft.applyTo(PowerampEqState(parametricMode = true, tempo = 1.2f))
        assertFalse(state.parametricMode)
        assertEquals(PowerampEqDefaults.frequenciesHz, state.bands.map { it.frequencyHz })
        // −0.889 × 15 = −13.3 dB: inside Poweramp's ±15 dB, so nothing is clipped.
        near(-0.8890234f * 15f, state.bands[7].gainDb)
        near(1.2f, state.tempo)
    }

    @Test
    fun addingAParametricBandKeepsTheOthersWhereTheyAre() {
        val start = PowerampEqState(
            parametricMode = true,
            bands = listOf(100f, 300f, 900f, 2700f, 5000f).map { PowerampEqBand(it, 2f, q = 3f) },
        )
        val grown = pawsAddParametricBand(start)
        assertEquals(6, grown.bands.size)
        assertEquals(start.bands, grown.bands.take(5))
        near(10_000f, grown.bands[5].frequencyHz)
        near(0f, grown.bands[5].gainDb)
    }

    @Test
    fun statusLineSaysWhatIsRunning() {
        val state = PowerampEqState(equEnabled = true, toneEnabled = true, limiterEnabled = true)
        assertEquals("10-band EQ · Tone · Limiter", pawsStatusLine(state, PowerampProcessingState.LIVE, locked = false))
        assertTrue(pawsStatusLine(state, PowerampProcessingState.SAVED_ONLY, false).contains("bypassed"))
        assertEquals("Effects off", pawsStatusLine(PowerampEqState(equEnabled = false, toneEnabled = false), PowerampProcessingState.LIVE, false))
    }
}
