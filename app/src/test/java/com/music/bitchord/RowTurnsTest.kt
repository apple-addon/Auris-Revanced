package com.music.bitchord

import com.music.bitchord.ui.screens.ROWS_PER_FRAME
import com.music.bitchord.ui.screens.RowTurns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RowTurnsTest {
    @Test
    fun `rows come a few a frame, in order, and none is left out`() {
        val turns = RowTurns()
        val rows = List(11) { turns.next() }
        val shown = mutableListOf(rows.count(turns::has))
        while (turns.advance()) shown += rows.count(turns::has)
        assertEquals(listOf(ROWS_PER_FRAME, 6, 9, 11), shown)
        assertTrue(rows.all(turns::has))
    }

    @Test
    fun `rows of a group that came later are waited for, and later ones come at once`() {
        val turns = RowTurns()
        repeat(4) { turns.next() }
        assertTrue(turns.advance())
        val late = List(6) { turns.next() }
        assertFalse(turns.has(late.last()))
        while (turns.advance()) Unit
        assertTrue(late.all(turns::has))
        assertTrue(turns.has(turns.next()))
    }
}
