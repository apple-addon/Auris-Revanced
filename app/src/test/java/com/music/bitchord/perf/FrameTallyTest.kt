package com.music.bitchord.perf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameTallyTest {
    private val ms = 1_000_000L

    @Test
    fun onlyTheMovementsOwnFramesCountAndTheWorstIsNamed() {
        val tally = FrameTally("player opens", 1000 * ms)
        tally.add(900 * ms, 50 * ms, 16 * ms, 40 * ms, 5 * ms)
        tally.add(1010 * ms, 9 * ms, 16 * ms, 4 * ms, 3 * ms)
        tally.add(1100 * ms, 41 * ms, 16 * ms, 30 * ms, 6 * ms)
        tally.add(2100 * ms, 80 * ms, 16 * ms, 70 * ms, 5 * ms)
        assertEquals("frames of 'player opens': 2, late 1, worst 41 ms at 100 ms (app 30, graphics 6)", tally.summary())
    }

    @Test
    fun aMovementWithoutFramesSaysNothing() = assertNull(FrameTally("x", 0).summary())
}
