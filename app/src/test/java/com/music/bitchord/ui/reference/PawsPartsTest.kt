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
}
