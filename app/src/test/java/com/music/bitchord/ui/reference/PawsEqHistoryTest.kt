package com.music.bitchord.ui.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PawsEqHistoryTest {
    private fun snap(bass: Float, mseb: Float = 0f, name: String = "Flat") = PawsHubSnapshot(
        PowerampEqState(bassGain = bass), MsebState(preampDb = mseb), name, name,
    )

    @Test fun `a drag is one step`() {
        val h = PawsEqHistory()
        h.record(snap(0f), 0)
        listOf(0.1f, 0.2f, 0.3f).forEachIndexed { i, v -> h.record(snap(v), 1000L + i * 16) }
        assertTrue(h.canUndo)
        assertEquals(snap(0f), h.undo(3000))
        assertFalse(h.canUndo)
        assertNull(h.undo(3000))
    }

    @Test fun `undo brings back the preset and its halves are not edits`() {
        val h = PawsEqHistory()
        val a = snap(0f, 0f, "A")
        val b = snap(0.5f, 2f, "B")
        h.record(a, 0)
        h.record(b, 1000)
        assertEquals(a, h.undo(3000))
        h.record(a.copy(mseb = b.mseb), 3010)
        h.record(a, 3020)
        assertFalse(h.canUndo)
        h.record(snap(0.7f), 3030)
        assertEquals(a, h.undo(4000))
    }
}
