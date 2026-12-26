package com.music.bitchord

import com.music.bitchord.data.presence.presenceRetryMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresenceRetryTest {
    @Test
    fun `a lost report is sent again soon, then at growing distances, then no more`() {
        val waits = generateSequence(0) { it + 1 }.map(::presenceRetryMs).takeWhile { it != null }.map { it!! }.toList()
        assertEquals(3_000L, waits.first())
        assertEquals(waits.sorted(), waits)
        assertTrue(waits.sum() in 30 * 60_000L..90 * 60_000L)
        assertNull(presenceRetryMs(100))
    }
}
