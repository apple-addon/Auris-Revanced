package com.music.bitchord.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class OpeningShelvesTest {
    @Test
    fun shelvesComeOneAFrameThenAllTheRest() {
        val opening = OpeningShelves(whole = false)
        val seen = mutableListOf(opening.given)
        while (opening.advance()) seen += opening.given
        assertEquals((1..OpeningShelves.ON_SCREEN).toList(), seen)
        assertEquals(Int.MAX_VALUE, opening.given)
        assertFalse(opening.advance())
    }

    @Test
    fun aPageDrawnWholeHoldsNothingBack() {
        assertEquals(Int.MAX_VALUE, OpeningShelves(whole = true).given)
    }
}
