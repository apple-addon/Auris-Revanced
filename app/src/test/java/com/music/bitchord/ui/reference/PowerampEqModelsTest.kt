package com.music.bitchord.ui.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerampEqModelsTest {

    @Test
    fun reverbKnobVisualOrderIdsAreExactlySevenTwoThreeFourSixOneFive() {
        assertEquals(
            listOf(7, 2, 3, 4, 6, 1, 5),
            PowerampReverbKnob.VISUAL_ORDER.map { it.parameterId },
        )
        assertEquals(
            listOf("Damp", "Filter", "Fade", "Pre-Delay", "Pre-Delay Mix", "Size", "Mix"),
            PowerampReverbKnob.VISUAL_ORDER.map { it.label },
        )
    }

    @Test
    fun reverbBuiltInsAreTheExactEightFromTheDocsContract() {
        assertEquals(8, PowerampReverbBuiltIns.ALL.size)
        assertEquals(
            listOf("Auditorium", "Great Hall", "Small Room", "Echo", "Light Reverb", "Scene", "Stadium", "Studio"),
            PowerampReverbBuiltIns.ALL.map { it.name },
        )
        assertEquals(listOf(1000, 999, 998, 997, 996, 995, 994, 993), PowerampReverbBuiltIns.ALL.map { it.id })
        // valuesByParameterId is indexed by parameter id - 1: 0=Size(1) .. 6=Damp(7).
        val expected = mapOf(
            1000 to floatArrayOf(0.99273175f, 0.6207867f, 0.8282098f, 0.44543958f, 0.3755351f, 0.7394479f, 0.8401153f),
            999 to floatArrayOf(0.02965866f, 0.109779954f, 1.0f, 0.03626263f, 0.47f, 0.43655583f, 0.98939615f),
            998 to floatArrayOf(0.0f, 0.6970213f, 0.81444156f, 0.0f, 0.5f, 0.0f, 0.89834315f),
            997 to floatArrayOf(0.51898223f, 0.7093144f, 0.0f, 0.94572f, 0.44f, 0.5255431f, 0.2586396f),
            996 to floatArrayOf(0.0f, 1.0f, 1.0f, 0.0f, 0.32f, 0.62293524f, 0.5294075f),
            995 to floatArrayOf(0.7267943f, 0.905343f, 0.27195704f, 0.54128265f, 0.37f, 0.5830082f, 0.36289334f),
            994 to floatArrayOf(0.6020329f, 0.801616f, 0.3168983f, 0.25056827f, 0.3750593f, 0.34842435f, 0.44140986f),
            993 to floatArrayOf(0.24476308f, 0.7045222f, 0.5030038f, 0.12124112f, 0.45f, 0.42505726f, 0.41231552f),
        )
        PowerampReverbBuiltIns.ALL.forEach { builtIn ->
            val values = expected.getValue(builtIn.id)
            assertTrue("built-in ${builtIn.id} values", builtIn.valuesByParameterId.contentEquals(values))
            val state = builtIn.toState()
            assertTrue(state.enabled)
            assertFloat(values[0], state.size)       // id 1
            assertFloat(values[1], state.filter)     // id 2
            assertFloat(values[2], state.fade)       // id 3
            assertFloat(values[3], state.preDelay)   // id 4
            assertFloat(values[4], state.mix)        // id 5
            assertFloat(values[5], state.preDelayMix) // id 6
            assertFloat(values[6], state.damp)       // id 7
        }
        assertNull(PowerampReverbBuiltIns.byId(0))
        assertEquals("Studio", PowerampReverbBuiltIns.byName("studio")?.name)
    }

    @Test
    fun bandCountContractIsFiveToThirtyTwoWithLogSpacedDefaults() {
        assertEquals(5, PowerampEqDefaults.MIN_BAND_COUNT)
        assertEquals(32, PowerampEqDefaults.MAX_BAND_COUNT)
        assertEquals(10, PowerampEqDefaults.BAND_COUNT)
        val bands32 = PowerampEqDefaults.bandsOf(32)
        assertEquals(32, bands32.size)
        assertFloat(PowerampEqDefaults.MIN_FREQUENCY_HZ, bands32.first().frequencyHz)
        assertFloat(PowerampEqDefaults.MAX_FREQUENCY_HZ, bands32.last().frequencyHz)
        for (index in 1 until bands32.size) {
            assertTrue(bands32[index].frequencyHz > bands32[index - 1].frequencyHz)
        }
        assertEquals(5, PowerampEqDefaults.bandsOf(1).size)
        assertEquals(32, PowerampEqDefaults.bandsOf(99).size)
    }

    @Test
    fun qContractIsPointOneToTwelveAndFrequencyIsTwentyHertzToTwentyKilohertz() {
        assertFloat(0.10f, PowerampEqDefaults.MIN_Q)
        assertFloat(12f, PowerampEqDefaults.MAX_Q)
        assertFloat(20f, PowerampEqDefaults.MIN_FREQUENCY_HZ)
        assertFloat(20_000f, PowerampEqDefaults.MAX_FREQUENCY_HZ)
        assertFloat(0f, powerampFrequencyToFraction(20f))
        assertFloat(1f, powerampFrequencyToFraction(20_000f))
        assertFloat(20f, powerampFractionToFrequency(0f))
        assertFloat(20_000f, powerampFractionToFrequency(1f))
        val mid = powerampFractionToFrequency(powerampFrequencyToFraction(1_000f))
        assertFloat(1_000f, mid, 1f)
    }

    @Test
    fun presetSearchMatchesNameOrAutoEqMeta() {
        // The packaged 17,703-row auto_eq.db rows reach the browser with meta as subtitle.
        val presets = listOf(
            AudioPreset(
                "autoeq:42",
                "Sennheiser HD650",
                setOf(AudioPresetTag.AUTO_EQ, AudioPresetTag.PARAMETRIC, AudioPresetTag.DEVICE),
                "AutoEq over-ear headphones",
                deviceName = "Sennheiser HD650",
                previewGainsDb = listOf(-2f, 1f, 3f),
            ),
            AudioPreset("flat", "Flat", setOf(AudioPresetTag.BUILT_IN, AudioPresetTag.GRAPHIC)),
        )
        val byName = filterAudioPresets(presets, "hd650", PowerampPresetFilter.AUTO_EQ)
        assertEquals(1, byName.size)
        val byMeta = filterAudioPresets(presets, "over-ear", PowerampPresetFilter.AUTO_EQ)
        assertEquals(listOf("autoeq:42"), byMeta.map { it.id })
        val byDevice = filterAudioPresets(presets, "sennheiser", PowerampPresetFilter.DEVICE)
        assertEquals(listOf("autoeq:42"), byDevice.map { it.id })
        val builtIns = filterAudioPresets(presets, "", PowerampPresetFilter.BUILT_IN)
        assertEquals(listOf("flat"), builtIns.map { it.id })
    }

    @Test
    fun resetIdentityIsFlatAndClearsUserPresetMetadata() {
        assertEquals("flat", PowerampPresetIdentity.FLAT_ID)
        assertEquals("Flat", PowerampPresetIdentity.FLAT_NAME)
        // Reset state is the neutral hub default; metadata identity is Flat, not "user".
        val reset = PowerampEqState()
        assertEquals(PowerampEqDefaults.bands, reset.bands)
        assertEquals(0f, reset.preampDb, 0.0001f)
        assertEquals(0f, reset.bassGain, 0.0001f)
        assertEquals(0f, reset.trebleGain, 0.0001f)
        assertEquals(PowerampReverbState(), reset.reverb)
        assertTrue(PowerampPresetIdentity.FLAT_ID != "user")
    }

    @Test
    fun processingStateNeverClaimsSavedValuesAreLive() {
        assertTrue(PowerampProcessingState.LIVE.live)
        assertTrue(!PowerampProcessingState.ARMED.live)
        assertTrue(!PowerampProcessingState.SAVED_ONLY.live)
        assertTrue(!PowerampProcessingState.UNAVAILABLE.live)
        assertEquals("Live", PowerampProcessingState.LIVE.label)
        assertEquals("Saved only", PowerampProcessingState.SAVED_ONLY.label)
        assertEquals("Saved only", PowerampProcessingState.UNAVAILABLE.label)
    }

    @Test
    fun previewGridAndQMatchTheBandCount() {
        assertEquals(PowerampEqDefaults.frequenciesHz, PowerampEqDefaults.previewFrequencies(10))
        val grid32 = PowerampEqDefaults.previewFrequencies(32)
        assertEquals(32, grid32.size)
        assertFloat(20f, grid32.first())
        assertFloat(20_000f, grid32.last())
        assertTrue(PowerampEqDefaults.previewQ(32) > PowerampEqDefaults.previewQ(10))
        assertTrue(PowerampEqDefaults.previewQ(10) in PowerampEqDefaults.MIN_Q..PowerampEqDefaults.MAX_Q)
        assertTrue(PowerampEqDefaults.previewBands(List(3) { 0f }).isEmpty())
        assertTrue(PowerampEqDefaults.previewBands(emptyList()).isEmpty())
    }

    private fun assertFloat(expected: Float, actual: Float, delta: Float = 0.0001f) =
        assertEquals(expected, actual, delta)
}
