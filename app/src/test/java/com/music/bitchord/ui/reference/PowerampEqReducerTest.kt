package com.music.bitchord.ui.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerampEqReducerTest {
    @Test
    fun defaultsHaveTenIndependentBands() {
        val state = PowerampEqState()
        assertEquals(10, state.bands.size)
        assertFloat(31f, state.bands.first().frequencyHz)
        assertFloat(16_000f, state.bands.last().frequencyHz)
    }

    @Test
    fun bandUpdateIsAtomicAndDoesNotMutateOldSnapshot() {
        val original = PowerampEqState(preampDb = -3f, tempo = 1.25f)
        val changed = PowerampEqReducer.updateBand(original, 4) {
            it.copy(gainDb = 99f, frequencyHz = 1f, q = Float.NaN)
        }

        assertNotSame(original, changed)
        assertFloat(0f, original.bands[4].gainDb)
        assertFloat(PowerampEqDefaults.MAX_DB, changed.bands[4].gainDb)
        assertFloat(20f, changed.bands[4].frequencyHz)
        assertFloat(1f, changed.bands[4].q)
        assertFloat(-3f, changed.preampDb)
        assertFloat(1.25f, changed.tempo)
        assertEquals(original.bands[3], changed.bands[3])
    }

    @Test
    fun playbackUpdatesRetainTheirPublishedRanges() {
        val state = PowerampEqState()
        assertFloat(-1f, PowerampEqReducer.setBalance(state, -5f).balance)
        assertFloat(1f, PowerampEqReducer.setStereoWidth(state, 5f).stereoWidth)
        assertFloat(0.5f, PowerampEqReducer.setTempo(state, 0.1f).tempo)
        assertFloat(3f, PowerampEqReducer.setTempo(state, 8f).tempo)
        assertFloat(1f, PowerampEqReducer.setVolume(state, Float.POSITIVE_INFINITY).volume)
    }

    @Test
    fun toneControlsUseNativeZeroToOneGain() {
        val state = PowerampEqState()
        assertFloat(0f, PowerampEqReducer.setBass(state, -1f).bassGain)
        assertFloat(1f, PowerampEqReducer.setBass(state, 2f).bassGain)
        assertFloat(0f, PowerampEqReducer.setTreble(state, -1f).trebleGain)
        assertFloat(1f, PowerampEqReducer.setTreble(state, 2f).trebleGain)
    }

    @Test
    fun reverbDefaultsAreExactlySixZeroKnobsAndZeroMix() {
        val reverb = PowerampReverbState()
        assertFalse(reverb.enabled)
        assertTrue(reverbValues(reverb).all { it == 0f })
        assertEquals(7, reverbValues(reverb).size)
    }

    @Test
    fun enablingNeutralReverbStartsWithAnAudibleRoom() {
        val enabled = PowerampEqReducer.setReverbEnabled(PowerampEqState(), true)
        assertTrue(enabled.reverb.enabled)
        assertTrue(enabled.reverb.mix > 0f)
        assertTrue(enabled.reverb.filter > 0f || enabled.reverb.fade > 0f)
        val disabled = PowerampEqReducer.setReverbEnabled(enabled, false)
        assertFalse(disabled.reverb.enabled)
        assertEquals(enabled.reverb.copy(enabled = false), disabled.reverb)
    }

    @Test
    fun everyReverbControlUsesAnImmutableAtomicSnapshot() {
        val original = PowerampEqState()
        val changed = PowerampEqReducer.updateReverb(original) {
            it.copy(
                enabled = true,
                damp = 0.1f,
                filter = 0.2f,
                fade = 0.3f,
                preDelay = 0.4f,
                preDelayMix = 0.5f,
                size = 0.6f,
                mix = 0.7f,
            )
        }
        assertNotSame(original, changed)
        assertEquals(PowerampReverbState(), original.reverb)
        assertEquals(
            listOf(0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f),
            reverbValues(changed.reverb),
        )
    }

    @Test
    fun reverbResetKeepsEnableChoiceAndZerosAllSixControlsAndMix() {
        val changed = PowerampEqState(
            reverb = PowerampReverbState(
                enabled = true,
                damp = 1f,
                filter = 1f,
                fade = 1f,
                preDelay = 1f,
                preDelayMix = 1f,
                size = 1f,
                mix = 1f,
            ),
        )
        val reset = PowerampEqReducer.resetReverb(changed)
        assertTrue(reset.reverb.enabled)
        assertEquals(PowerampReverbState(enabled = true), reset.reverb)
        assertTrue(reverbValues(reset.reverb).all { it == 0f })
        assertFalse(PowerampEqReducer.resetReverb(PowerampEqState()).reverb.enabled)
    }

    @Test
    fun malformedBandListIsPaddedIntoTheFiveToThirtyTwoContract() {
        val state = PowerampEqState(bands = listOf(PowerampEqBand(100f, gainDb = 2f)))
        val normalized = state.normalized()
        assertEquals(PowerampEqDefaults.MIN_BAND_COUNT, normalized.bands.size)
        // The single 100 Hz band is interpolated onto the 5-band log grid.
        assertFloat(2f, normalized.bands[0].gainDb)
        assertFloat(PowerampEqDefaults.MIN_FREQUENCY_HZ, normalized.bands.first().frequencyHz)
        assertFloat(PowerampEqDefaults.MAX_FREQUENCY_HZ, normalized.bands.last().frequencyHz)
        assertDistinctLogSpaced(normalized.bands)
    }

    @Test
    fun bandCountResizesBetweenFiveAndThirtyTwoWithLogSpacedIsoCenters() {
        val state = PowerampEqState()
        val wide = PowerampEqReducer.setBandCount(state, 64)
        assertEquals(64, wide.bands.size)
        // Regenerated log-spaced across 20 Hz..20 kHz, never padded with 20 kHz.
        assertFloat(PowerampEqDefaults.MIN_FREQUENCY_HZ, wide.bands.first().frequencyHz)
        assertFloat(PowerampEqDefaults.MAX_FREQUENCY_HZ, wide.bands.last().frequencyHz)
        assertDistinctLogSpaced(wide.bands)
        for (index in 0 until 64) {
            assertFloat(PowerampEqDefaults.bandFrequency(index, 64), wide.bands[index].frequencyHz)
        }
        val narrow = PowerampEqReducer.setBandCount(state, 5)
        assertEquals(5, narrow.bands.size)
        assertFloat(PowerampEqDefaults.MIN_FREQUENCY_HZ, narrow.bands.first().frequencyHz)
        assertFloat(PowerampEqDefaults.MAX_FREQUENCY_HZ, narrow.bands.last().frequencyHz)
        assertDistinctLogSpaced(narrow.bands)
        assertEquals(64, PowerampEqReducer.setBandCount(state, 100).bands.size)
        assertEquals(5, PowerampEqReducer.setBandCount(state, 1).bands.size)
    }

    @Test
    fun resizingInterpolatesExistingGainCurveAndPreservesPeaks() {
        val boosted = PowerampEqReducer.updateBand(
            PowerampEqState(),
            5, // 1 kHz in the default 10-band table
        ) { it.copy(gainDb = 6f) }
        val wide = PowerampEqReducer.setBandCount(boosted, 32)
        val peak = wide.bands.maxOf { it.gainDb }
        // The 1 kHz peak survives as an interpolated plateau, not a dropped or doubled gain.
        assertTrue("peak was $peak", peak in 4.5f..6f)
        val near1k = wide.bands.minByOrNull { kotlin.math.abs(it.frequencyHz - 1_000f) }!!
        assertTrue(near1k.gainDb in 4.5f..6f)
        for (band in wide.bands) {
            assertTrue(band.frequencyHz in PowerampEqDefaults.MIN_FREQUENCY_HZ..PowerampEqDefaults.MAX_FREQUENCY_HZ)
        }
    }

    @Test
    fun parametricAddFromFiveThroughSixtyFourProducesUniqueLogCenters() {
        var state = PowerampEqState(bands = PowerampEqDefaults.bandsOf(5))
        repeat(59) { state = PowerampEqReducer.addBand(state) }
        assertEquals(64, state.bands.size)
        assertFloat(PowerampEqDefaults.MIN_FREQUENCY_HZ, state.bands.first().frequencyHz)
        assertFloat(PowerampEqDefaults.MAX_FREQUENCY_HZ, state.bands.last().frequencyHz)
        assertDistinctLogSpaced(state.bands)
        val extraBandFromTen = PowerampEqReducer.addBand(PowerampEqState())
        assertEquals(11, extraBandFromTen.bands.size)
        assertDistinctLogSpaced(extraBandFromTen.bands)
        assertEquals(20_000f, extraBandFromTen.bands.last().frequencyHz)
    }

    @Test
    fun addAndRemoveBandsRespectTheFiveToSixtyFourBounds() {
        var state = PowerampEqState()
        state = PowerampEqReducer.addBand(state)
        assertEquals(11, state.bands.size)
        state = PowerampEqReducer.setBandCount(state, 64)
        assertEquals(state.bands.size, PowerampEqReducer.addBand(state).bands.size)
        repeat(59) { state = PowerampEqReducer.removeBand(state, 0) }
        assertEquals(PowerampEqDefaults.MIN_BAND_COUNT, state.bands.size)
        val six = PowerampEqDefaults.bandsOf(6)
        val removed = PowerampEqReducer.removeBand(PowerampEqState(bands = six), 2)
        assertEquals(5, removed.bands.size)
        assertFloat(six[0].frequencyHz, removed.bands[0].frequencyHz)
        assertFloat(six[1].frequencyHz, removed.bands[1].frequencyHz)
        assertFloat(six[3].frequencyHz, removed.bands[2].frequencyHz)
    }

    @Test
    fun qIsClampedToThePublishedPointOneToTwelveRange() {
        val state = PowerampEqState()
        assertFloat(0.10f, PowerampEqReducer.updateBand(state, 0) { it.copy(q = 0.01f) }.bands[0].q)
        assertFloat(12f, PowerampEqReducer.updateBand(state, 0) { it.copy(q = 99f) }.bands[0].q)
        assertFloat(1f, PowerampEqReducer.updateBand(state, 0) { it.copy(q = Float.NaN) }.bands[0].q)
    }

    @Test
    fun filterShapeIsStoredPerBandAndDefaultsToPeak() {
        val state = PowerampEqState()
        assertEquals(PowerampFilterShape.PEAK, state.bands[0].shape)
        val shaped = PowerampEqReducer.updateBand(state, 3) {
            it.copy(shape = PowerampFilterShape.HIGH_SHELF)
        }
        assertEquals(PowerampFilterShape.HIGH_SHELF, shaped.bands[3].shape)
        assertEquals(PowerampFilterShape.PEAK, shaped.bands[2].shape)
    }

    @Test
    fun channelModeEditsOnlyTheSelectedChannelList() {
        val base = PowerampEqState()
        val left = PowerampEqReducer.setChannelMode(base, PowerampChannelMode.LEFT)
        assertEquals(PowerampChannelMode.LEFT, left.channelMode)
        val edited = PowerampEqReducer.updateChannelBand(left, PowerampChannelMode.LEFT, 2) {
            it.copy(gainDb = 6f)
        }
        assertFloat(0f, edited.bands[2].gainDb)
        assertFloat(6f, edited.leftBands!![2].gainDb)
        assertFloat(6f, edited.effectiveBands(PowerampChannelMode.LEFT)[2].gainDb)
        assertFloat(0f, edited.effectiveBands(PowerampChannelMode.RIGHT)[2].gainDb)
        val linked = PowerampEqReducer.updateChannelBand(edited, PowerampChannelMode.L_PLUS_R, 2) {
            it.copy(gainDb = -4f)
        }
        assertFloat(-4f, linked.bands[2].gainDb)
        assertFloat(6f, linked.leftBands!![2].gainDb)
    }

    @Test
    fun reverbKnobsRouteThroughTheirNativeParameterIds() {
        assertEquals(listOf(7, 2, 3, 4, 6, 1, 5), PowerampReverbKnob.VISUAL_ORDER_IDS)
        val state = PowerampEqState()
        val changed = PowerampEqReducer.setReverbKnob(state, PowerampReverbKnob.SIZE, 0.8f)
        assertFloat(0.8f, changed.reverb.size)
        assertFloat(0f, changed.reverb.damp)
        assertFloat(0.8f, changed.reverb.knobValue(PowerampReverbKnob.SIZE))
        val viaMix = PowerampEqReducer.setReverbKnob(changed, PowerampReverbKnob.MIX, 0.3f)
        assertFloat(0.3f, viaMix.reverb.mix)
        assertFloat(0.8f, viaMix.reverb.size)
    }

    @Test
    fun reverbBuiltInsApplyExactContractValuesAndEnable() {
        val state = PowerampEqState()
        val auditorium = PowerampEqReducer.applyReverbBuiltIn(state, PowerampReverbBuiltIns.byId(1000)!!)
        assertTrue(auditorium.reverb.enabled)
        assertFloat(0.99273175f, auditorium.reverb.size)
        assertFloat(0.6207867f, auditorium.reverb.filter)
        assertFloat(0.8282098f, auditorium.reverb.fade)
        assertFloat(0.44543958f, auditorium.reverb.preDelay)
        assertFloat(0.3755351f, auditorium.reverb.mix)
        assertFloat(0.7394479f, auditorium.reverb.preDelayMix)
        assertFloat(0.8401153f, auditorium.reverb.damp)
    }

    private fun reverbValues(reverb: PowerampReverbState): List<Float> = listOf(
        reverb.damp,
        reverb.filter,
        reverb.fade,
        reverb.preDelay,
        reverb.preDelayMix,
        reverb.size,
        reverb.mix,
    )

    /** Every center is unique and the ratio between neighbours is constant (log spacing). */
    private fun assertDistinctLogSpaced(bands: List<PowerampEqBand>) {
        val frequencies = bands.map { it.frequencyHz }
        assertEquals("duplicate centers in $frequencies", frequencies.size, frequencies.toSet().size)
        for (index in 1 until frequencies.size) {
            assertTrue("centers must increase", frequencies[index] > frequencies[index - 1])
        }
        if (frequencies.size < 2) return
        val ratio = frequencies[1] / frequencies[0]
        for (index in 2 until frequencies.size) {
            assertFloat(ratio, frequencies[index] / frequencies[index - 1], 0.01f)
        }
    }

    private fun assertFloat(expected: Float, actual: Float, delta: Float = 0.0001f) =
        assertEquals(expected, actual, delta)
}
