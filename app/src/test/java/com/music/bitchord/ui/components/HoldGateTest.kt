package com.music.bitchord.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldGateTest {
    @Test
    fun aFreshPageWaitsForTheFingerAndThenShows() {
        val gate = HoldGate("old")
        assertEquals(HoldGate.Change.HELD, gate.offer("new", busy = true))
        assertEquals("old", gate.shown)
        assertTrue(gate.holding)
        // Still on the list: still the old page, held once.
        assertEquals(HoldGate.Change.NONE, gate.offer("newer", busy = true))
        assertEquals("old", gate.shown)
        assertEquals(HoldGate.Change.RELEASED, gate.offer("newer", busy = false))
        assertEquals("newer", gate.shown)
        assertFalse(gate.holding)
    }

    @Test
    fun withNoFingerAPageShowsAtOnce() {
        val gate = HoldGate("old")
        assertEquals(HoldGate.Change.NONE, gate.offer("new", busy = false))
        assertEquals("new", gate.shown)
    }

    @Test
    fun anUnchangedPageIsNeverHeld() {
        val gate = HoldGate(listOf(1, 2))
        assertEquals(HoldGate.Change.NONE, gate.offer(listOf(1, 2), busy = true))
        assertFalse(gate.holding)
    }
}
