package com.music.bitchord.ui.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MsebReducerTest {
    @Test
    fun allTenHibyAxesAndEndpointsExactlyMatchRunbook() {
        assertEquals(
            listOf(
                "Overall temperature", "Bass extension", "Bass texture", "Note thickness", "Voice",
                "Female overtones", "Sibilance LF", "Sibilance HF", "Impulse response", "Air",
            ),
            MsebControl.entries.map { it.label },
        )
        assertEquals(
            listOf(
                "Cool/Bright" to "Warm/Dark",
                "Light" to "Deep",
                "Fast" to "Thumpy",
                "Crisp" to "Thick",
                "Recessed/Crisp" to "Forward/Radio Edit",
                "Detoxed" to "Intoxicating",
                "Soft" to "Crisp",
                "Soft" to "Crisp",
                "Slow/Musical" to "Fast/Hard",
                "Soft" to "Crisp",
            ),
            MsebControl.entries.map { it.negativeEndpoint to it.positiveEndpoint },
        )
        assertEquals(10, MsebState().values.size)
    }

    @Test
    fun changingOneAxisPreservesPreampWireRangeAndEveryOtherAxis() {
        val original = MsebState(
            preampDb = -4.5f,
            range = 3,
            values = List(10) { it.toFloat() },
        )
        val changed = MsebReducer.setValue(original, 3, 500f)
        assertFloat(-4.5f, changed.preampDb)
        assertEquals(3, changed.range)
        assertFloat(100f, changed.values[3])
        assertFloat(2f, changed.values[2])
        assertFloat(4f, changed.values[4])
        assertFloat(3f, original.values[3])
    }

    @Test
    fun plusMinusNudgesStopAtTheOriginalRangeEdges() {
        val low = MsebState(values = List(10) { -100f })
        val high = MsebState(values = List(10) { 99.5f })
        assertFloat(-100f, MsebReducer.nudge(low, 0, -1f).values[0])
        assertFloat(100f, MsebReducer.nudge(high, 9, 1f).values[9])
        assertFloat(-100f, MsebReducer.MIN_VALUE)
        assertFloat(100f, MsebReducer.MAX_VALUE)
    }

    @Test
    fun preampUsesNativeMinusFortyFiveToPlusFortyFiveNotPeqRange() {
        val state = MsebState(range = 9)
        assertFloat(-45f, MsebReducer.setPreamp(state, -100f).preampDb)
        assertFloat(45f, MsebReducer.setPreamp(state, 100f).preampDb)
        assertFloat(30f, MsebReducer.setPreamp(state, 30f).preampDb)
        assertFloat(45f, MsebState(preampDb = 90f).normalized().preampDb)
        assertEquals(9, MsebReducer.setPreamp(state, 30f).range)
    }

    @Test
    fun resetZerosSoundWithoutTogglingProcessorOrChoosingAnotherPreset() {
        val reset = MsebReducer.reset(
            MsebState(
                enabled = false,
                presetName = "Mine",
                preampDb = 40f,
                range = 7,
                values = List(10) { 80f },
            ),
        )
        assertFalse(reset.enabled)
        assertEquals("Mine", reset.presetName)
        assertEquals(7, reset.range)
        assertFloat(0f, reset.preampDb)
        assertTrue(reset.values.all { it == 0f })
    }

    @Test
    fun normalizationDoesNotNarrowAxisRange() {
        val state = MsebState(values = listOf(-1000f, 1000f)).normalized()
        assertEquals(10, state.values.size)
        assertFloat(-100f, state.values[0])
        assertFloat(100f, state.values[1])
    }

    @Test
    fun nativeKeysAreTheTenUnprefixedDspUtilKeysNeverSmartAvPrefixed() {
        assertEquals(
            listOf(
                "master_temp", "bass0", "bass1", "thickness", "vocal",
                "female", "male_vocal", "female_vocal", "instruments", "air",
            ),
            MsebControl.entries.map { it.nativeKey },
        )
        assertTrue(MsebControl.entries.none { it.nativeKey.startsWith("mseb_") })
        assertEquals("MSEB", HiByNativeKeys.MSEB_MODULE)
        assertEquals("preamp", HiByNativeKeys.MSEB_PREAMP_KEY)
    }

    @Test
    fun slideRangeMapsPreferenceValuesToHundredTwentyFortyClamps() {
        assertFloat(100f, MsebReducer.rangeLimit(0))
        assertFloat(20f, MsebReducer.rangeLimit(1))
        assertFloat(40f, MsebReducer.rangeLimit(2))
        assertFloat(100f, MsebReducer.rangeLimit(3))
    }

    @Test
    fun changingSlideRangeIsNonDestructiveAndPreservesNativeValues() {
        val wide = MsebState(range = 0, values = List(10) { 100f })
        val narrow = MsebReducer.setRange(wide, 1)
        assertEquals(1, narrow.range)
        assertTrue("stored values must keep native ±100", narrow.values.all { it == 100f })
        val backToWide = MsebReducer.setRange(narrow, 0)
        assertEquals(0, backToWide.range)
        assertTrue("range changes never rewrite a preset", backToWide.values.all { it == 100f })
        // Only the active drag thumb is clamped for display.
        assertFloat(20f, narrow.valueInRange(0))
        assertTrue(narrow.isValueOutsideRange(0))
        assertFalse(wide.isValueOutsideRange(0))
    }

    @Test
    fun slideRangeOptionsAreOrderedTwentyFortyHundred() {
        assertEquals(listOf("±20", "±40", "±100"), MsebReducer.SLIDE_RANGES.map { it.label })
        assertEquals(listOf(1, 2, 0), MsebReducer.SLIDE_RANGES.map { it.preference })
        assertEquals(listOf(20f, 40f, 100f), MsebReducer.SLIDE_RANGES.map { it.limit })
        assertEquals(0, MsebReducer.preferenceFor(MsebReducer.SLIDE_RANGES[2]))
    }

    @Test
    fun setValueAndNudgeClampToTheActiveSlideRange() {
        val state = MsebState(range = 1, values = List(10) { 0f })
        assertFloat(20f, MsebReducer.setValue(state, 4, 500f).values[4])
        assertFloat(-20f, MsebReducer.setValue(state, 4, -500f).values[4])
        assertFloat(40f, MsebReducer.nudge(MsebState(range = 2, values = List(10) { 40f }), 0, 1f).values[0])
        assertFloat(100f, MsebReducer.setValue(MsebState(range = 3), 0, 500f).values[0])
        // A nudge never drags a stored value that is outside the UI range down
        // to the clamp: no plus press can fire while the thumb sits at the edge.
        assertFloat(100f, MsebReducer.nudge(MsebState(range = 1, values = List(10) { 100f }), 0, 1f).values[0])
    }

    @Test
    fun positivePreampWarnsAboutClippingAndZeroOrNegativeDoesNot() {
        assertTrue(preampHeadroomWarning(-6f) == null)
        assertTrue(preampHeadroomWarning(0f) == null)
        val warning = preampHeadroomWarning(6f) ?: error("positive preamp must warn")
        assertTrue(warning.contains("clip", ignoreCase = true))
        assertTrue(warning.contains("headroom", ignoreCase = true))
    }

    private fun assertFloat(expected: Float, actual: Float) = assertEquals(expected, actual, 0.0001f)
}
