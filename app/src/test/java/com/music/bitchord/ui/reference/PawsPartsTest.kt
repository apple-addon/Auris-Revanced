package com.music.bitchord.ui.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PawsPartsTest {
    @Test
    fun `a page comes a part a frame and then stops`() {
        val parts = PawsParts(whole = false)
        assertEquals(0, parts.built)
        var frames = 1
        while (parts.advance()) frames++
        assertEquals(PawsParts.ALL, frames)
        assertEquals(PawsParts.ALL, parts.built)
        assertFalse(parts.advance())
    }

    @Test
    fun `without a slide the page is whole at once`() = assertEquals(PawsParts.ALL, PawsParts(whole = true).built)

    /** Every one of 64 bands and of the MSEB rows must have a turn that comes. */
    @Test
    fun `no control waits for a part that never comes`() {
        val lastBand = (0 until PowerampEqDefaults.MAX_BAND_COUNT).maxOf(::pawsBandPart)
        val lastRow = 3 + (MsebControl.entries.size - 1) / 2
        assert(lastBand <= PawsParts.ALL) { "band turn $lastBand" }
        assert(lastRow <= PawsParts.ALL) { "row turn $lastRow" }
    }

    @Test
    fun `the page one is on stays until the other is whole`() {
        val pages = PawsPageKeeper(PowerampEqPage.REVERB, whole = false)
        assertEquals("the first is seen as it comes", PowerampEqPage.REVERB, pages.shown(PowerampEqPage.REVERB))
        pages.begun += PowerampEqPage.EQUALIZER
        val parts = pages.partsOf(PowerampEqPage.EQUALIZER)
        while (!parts.whole) {
            assertEquals("part ${parts.built}", PowerampEqPage.REVERB, pages.shown(PowerampEqPage.EQUALIZER))
            parts.advance()
        }
        assertEquals(PowerampEqPage.EQUALIZER, pages.shown(PowerampEqPage.EQUALIZER))
        val first = pages.partsOf(PowerampEqPage.REVERB)
        while (!first.whole) first.advance()
        assertEquals("and back at once", PowerampEqPage.REVERB, pages.shown(PowerampEqPage.REVERB))
    }

    @Test
    fun `whole means that every band and row is there`() {
        val lastBand = (0 until PowerampEqDefaults.MAX_BAND_COUNT).maxOf(::pawsBandPart)
        assert(PawsParts.NEEDED > lastBand && PawsParts.NEEDED <= PawsParts.ALL)
        assert(PawsParts.NEEDED > 3 + MsebControl.entries.size / 2)
    }
}
