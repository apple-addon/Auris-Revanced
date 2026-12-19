package com.music.bitchord.ui.reference

import com.music.bitchord.data.settings.decodePowerampEqSnapshot
import com.music.bitchord.data.settings.encodePowerampEqSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PawsBandEditingTest {
    private fun eq(vararg hz: Float) =
        PowerampEqState(parametricMode = true, bands = hz.map { PowerampEqBand(it, gainDb = 3f) })

    @Test
    fun aShortParametricEqIsKeptAsItIs() {
        assertEquals(listOf(100f, 900f, 5_000f), eq(100f, 900f, 5_000f).normalized().bands.map { it.frequencyHz })
    }

    @Test
    fun movedBandsKeepTheColourTheyShowed() {
        val before = eq(100f, 900f, 5_000f).copy(leftBands = eq(50f, 60f, 70f).bands)
        val after = PowerampEqReducer.reorderBands(before, listOf(2, 0, 1))
        assertEquals(listOf(5_000f, 100f, 900f), after.bands.map { it.frequencyHz })
        assertEquals(listOf(70f, 50f, 60f), after.leftBands!!.map { it.frequencyHz })
        assertEquals(listOf(2, 0, 1).map(PawsBandColours::automatic), after.bands.map { it.colour })
        assertEquals(before.normalized(), PowerampEqReducer.reorderBands(before, listOf(0, 0, 1)))
    }

    @Test
    fun severalBandsAreDeletedButNeverAll() {
        val state = eq(100f, 900f, 5_000f)
        assertEquals(listOf(900f), PowerampEqReducer.removeBands(state, setOf(0, 2)).bands.map { it.frequencyHz })
        assertEquals(3, PowerampEqReducer.removeBands(state, setOf(0, 1, 2)).bands.size)
    }

    @Test
    fun colourAndLockAreSavedAlsoPastTenBands() {
        var state = PowerampEqReducer.setBandCount(PowerampEqState(parametricMode = true), 14)
        state = PowerampEqReducer.setBandsColour(state, setOf(1, 12), PawsBandColours.VIVID[4])
        state = PowerampEqReducer.setBandsLocked(state, setOf(12), true)
        val back = decodePowerampEqSnapshot(encodePowerampEqSnapshot(state))
        assertEquals(state.bands, back.bands)
        assertTrue(back.bands[12].locked)
    }

    @Test
    fun aNewBandDiffersFromItsNeighbour() {
        val grown = pawsAddParametricBand(eq(100f, 900f))
        assertNotEquals(PawsBandColours.of(grown.bands[1], 1), PawsBandColours.of(grown.bands[2], 2))
    }

    @Test
    fun selectionFollowsTheBandsThroughAMove() {
        val tools = PawsBandTools().apply { adopt(5) }
        val (a, b, _, d, _) = tools.ids
        tools.startSelecting(b)
        tools.toggleRange()
        assertEquals(setOf(b), tools.selected)
        tools.toggle(d)
        tools.toggleRange()
        assertEquals(setOf(1, 2, 3), tools.places(tools.selected!!))
        tools.toggleRange()
        assertEquals(setOf(1, 3), tools.places(tools.selected!!))
        assertEquals(setOf(0), tools.targets(a))
        assertEquals(setOf(1, 3), tools.targets(b))
        tools.willRemove(setOf(0, 1))
        tools.adopt(3)
        assertEquals(setOf(d), tools.selected)
        assertEquals(setOf(1), tools.places(tools.selected!!))
        assertNull(tools.drop())
    }

    @Test
    fun separateChannelCurvesComeBackAfterARestart() {
        val both = PowerampEqReducer.setChannelMode(eq(100f, 900f), PowerampChannelMode.LEFT)
        val state = PowerampEqReducer.updateChannelBand(both, PowerampChannelMode.LEFT, 1) { it.copy(gainDb = -7f) }
        val back = decodePowerampEqSnapshot(encodePowerampEqSnapshot(state))
        assertEquals(state.normalized(), back)
        assertEquals(-7f, back.leftBands!![1].gainDb, 0f)
    }
}
