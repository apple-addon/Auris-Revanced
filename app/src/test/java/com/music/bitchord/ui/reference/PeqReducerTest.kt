package com.music.bitchord.ui.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class PeqReducerTest {
    @Test
    fun logarithmicAxisUsesNativeThirtyToTwentyThousandNotLinearPixels() {
        assertFloat(30f, PeqDefaults.MIN_FREQUENCY_HZ)
        assertFloat(0f, peqFrequencyToFraction(30f))
        assertFloat(1f, peqFrequencyToFraction(20_000f))
        assertFloat(0.5f, peqFrequencyToFraction(sqrt(30f * 20_000f)))
        assertFloat(30f, peqFractionToFrequency(0f))
        assertFloat(20_000f, peqFractionToFrequency(1f))
        assertEquals(sqrt(30f * 20_000f), peqFractionToFrequency(0.5f), 0.01f)
        assertTrue(peqFractionToFrequency(0.5f) < 1_000f)
        assertFloat(30f, PeqBand(10f).normalized().frequencyHz)
        assertFloat(20_000f, PeqBand(50_000f).normalized().frequencyHz)
    }

    @Test
    fun gainAxisIsExactlyNativeMinusNineToPlusNine() {
        assertFloat(0f, peqGainToFraction(9f))
        assertFloat(0.5f, peqGainToFraction(0f))
        assertFloat(1f, peqGainToFraction(-9f))
        assertFloat(9f, peqFractionToGain(0f))
        assertFloat(-9f, peqFractionToGain(1f))
        assertFloat(-9f, PeqDefaults.MIN_GAIN_DB)
        assertFloat(9f, PeqDefaults.MAX_GAIN_DB)
    }

    @Test
    fun qRangeIsNativePointTwoToTwenty() {
        assertFloat(0.2f, PeqDefaults.MIN_Q)
        assertFloat(20f, PeqDefaults.MAX_Q)
        assertFloat(0.2f, PeqBand(1_000f).q)
        assertFloat(0.2f, PeqBand(1_000f, q = 0f).normalized().q)
        assertFloat(0.2f, PeqBand(1_000f, q = Float.NaN).normalized().q)
        assertFloat(20f, PeqBand(1_000f, q = 50f).normalized().q)
    }

    @Test
    fun editorOffersOnlyNativeFilterTypesZeroOneTwo() {
        assertEquals(
            listOf(PeqFilterType.LOW_SHELF, PeqFilterType.PEAK, PeqFilterType.HIGH_SHELF),
            PeqFilterType.nativeVerifiedTypes,
        )
        assertEquals(listOf(0, 1, 2), PeqFilterType.nativeVerifiedTypes.map { it.nativeValue })
        assertEquals(
            listOf("Low Shelf", "Peaking", "High Shelf"),
            PeqFilterType.nativeVerifiedTypes.map { it.label },
        )
        // Legacy wire values 3..6 stay mapped for preset import but are never offered.
        assertEquals(
            listOf(false, false, false, false),
            PeqFilterType.entries.drop(3).map { it.nativeVerified },
        )
    }

    @Test
    fun preampMasterUsesNativeMinusNineToPlusTwoViaPeqGlobalParamPeq() {
        assertFloat(-9f, PeqDefaults.MIN_PREAMP_DB)
        assertFloat(2f, PeqDefaults.MAX_PREAMP_DB)
        val state = PeqState()
        assertFloat(2f, PeqReducer.setPreamp(state, 100f).preampDb)
        assertFloat(-9f, PeqReducer.setPreamp(state, -100f).preampDb)
        assertFloat(-5f, PeqReducer.setPreamp(state, -5f).preampDb)
        assertFloat(2f, PeqState(preampDb = 90f).normalized().preampDb)
        assertFloat(-9f, PeqState(preampDb = -90f).normalized().preampDb)
        assertEquals("peq_global_param_peq", HiByNativeKeys.PEQ_GLOBAL_KEY)
        assertFalse(HiByNativeKeys.PEQ_GLOBAL_KEY == "peq_global_param")
    }

    @Test
    fun graphDragChangesOnlyChosenBandAndClampsToGraph() {
        val original = PeqState(preampDb = -2f)
        val changed = PeqReducer.graphDrag(original, 2, 2f, -1f)
        assertFloat(20_000f, changed.bands[2].frequencyHz)
        assertFloat(9f, changed.bands[2].gainDb)
        assertEquals(original.bands[1], changed.bands[1])
        assertFloat(0f, original.bands[2].gainDb)
        assertFloat(-2f, changed.preampDb)
    }

    @Test
    fun completeBandEditorRetainsTypeAndEnableState() {
        val changed = PeqReducer.updateBand(PeqState(), 0) {
            it.copy(type = PeqFilterType.LOW_SHELF, enabled = false, q = 50f)
        }
        assertEquals(PeqFilterType.LOW_SHELF, changed.bands[0].type)
        assertFalse(changed.bands[0].enabled)
        assertFloat(20f, changed.bands[0].q)
    }

    @Test
    fun peqResponseIsTwoContiguousPlanesOfEqualWidth() {
        val planes = PeqResponsePlanes(grid = listOf(30f, 1_000f, 20_000f), gains = listOf(0f, 3f, -1f))
        assertEquals(3, planes.planeWidth)
        assertEquals(listOf(0f, 3f, -1f), planes.gains)
        assertEquals("peq_response", HiByNativeKeys.PEQ_RESPONSE_KEY)
    }

    @Test
    fun peqResetRestoresTenBandsAndKeepsEnableAndPresetMetadata() {
        val reset = PeqReducer.reset(
            PeqState(
                enabled = false,
                presetName = "Imported",
                preampDb = 10f,
                bands = List(10) { PeqBand(100f + it, gainDb = 5f) },
            ),
        )
        assertFalse(reset.enabled)
        assertEquals("Imported", reset.presetName)
        assertFloat(0f, reset.preampDb)
        assertEquals(PeqDefaults.bands, reset.bands)
        assertTrue(reset.bands.all { it.q == 0.2f && it.type == PeqFilterType.PEAK })
    }

    @Test
    fun previewBiquadPeakingMatchesNativeGainAtCenter() {
        val band = PeqBand(1_000f, gainDb = 6f, q = 2f, type = PeqFilterType.PEAK)
        assertEquals(6f, PeqPreview.bandGainDb(band, 1_000f), 0.3f)
        assertFloat(0f, PeqPreview.bandGainDb(PeqBand(1_000f), 1_000f))
    }

    @Test
    fun previewShapeChangesWithQFrequencyGainAndType() {
        val base = PeqBand(1_000f, gainDb = 6f, q = 1f)
        val baseAt600 = PeqPreview.bandGainDb(base, 600f)
        val highQ = PeqPreview.bandGainDb(base.copy(q = 8f), 600f)
        assertTrue("Q must change the shape", abs(baseAt600 - highQ) > 1f)
        val moved = PeqPreview.bandGainDb(base.copy(frequencyHz = 2_000f), 600f)
        assertTrue("frequency must change the shape", abs(baseAt600 - moved) > 1f)
        val inverted = PeqPreview.bandGainDb(base.copy(gainDb = -6f), 600f)
        assertTrue("gain must change the shape", abs(baseAt600 - inverted) > 1f)
        val lowShelf = PeqPreview.bandGainDb(base.copy(type = PeqFilterType.LOW_SHELF), 80f)
        val peakAt80 = PeqPreview.bandGainDb(base, 80f)
        assertTrue("type must change the shape", abs(lowShelf - peakAt80) > 2f)
        assertTrue("a +6 dB low shelf lifts the low end", lowShelf > 3f)
    }

    @Test
    fun previewCompositeSumsEnabledBandsAndSkipsDisabled() {
        val bands = listOf(
            PeqBand(200f, gainDb = 6f, q = 1f),
            PeqBand(5_000f, gainDb = 6f, q = 1f),
        )
        assertTrue(PeqPreview.compositeGainDb(bands, 200f) > 5f)
        assertTrue(PeqPreview.compositeGainDb(bands, 5_000f) > 5f)
        assertTrue(abs(PeqPreview.compositeGainDb(bands, 1_000f)) < 1.5f)
        assertFloat(0f, PeqPreview.compositeGainDb(bands.map { it.copy(enabled = false) }, 200f))
    }

    @Test
    fun previewTreatsLegacyUnverifiedTypesAsPeakingLikeNativeFallback() {
        val legacy = PeqBand(1_000f, gainDb = 6f, q = 2f, type = PeqFilterType.NOTCH)
        val peak = PeqBand(1_000f, gainDb = 6f, q = 2f, type = PeqFilterType.PEAK)
        assertEquals(PeqPreview.bandGainDb(peak, 700f), PeqPreview.bandGainDb(legacy, 700f), 0.0001f)
    }

    @Test
    fun bandsSortByFrequencyForDisplayWithoutMutatingIndices() {
        val bands = listOf(PeqBand(1_000f), PeqBand(100f), PeqBand(10_000f), PeqBand(100f))
        assertEquals(listOf(1, 3, 0, 2), peqBandsByFrequency(bands))
        assertEquals(listOf(1_000f, 100f, 10_000f, 100f), bands.map { it.frequencyHz })
    }

    @Test
    fun gainRangeRationaleHonestAboutNativeNineAndRejectedTwelve() {
        val text = peqGainRangeRationale()
        assertTrue(text.contains("±9"))
        assertTrue(text.contains("+12"))
        assertTrue(text.contains("does not apply", ignoreCase = true))
    }

    @Test
    fun responseCurvePointsKeepBothNativePlanesAligned() {
        val planes = PeqResponsePlanes(grid = listOf(30f, 1_000f, 20_000f), gains = listOf(0f, 3f, -1f))
        assertEquals(listOf(30f to 0f, 1_000f to 3f, 20_000f to -1f), peqResponseCurvePoints(planes))
    }

    private fun assertFloat(expected: Float, actual: Float) = assertEquals(expected, actual, 0.0001f)
}
