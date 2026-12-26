package com.music.bitchord.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsRetryTest {
    @Test
    fun `asked again soon at first, then once a minute, for about half an hour`() {
        val waits = (0 until LYRICS_ASKED_AGAIN_MAX).map(::lyricsAskedAgainAfterMs)
        assertEquals(2_000L, waits.first())
        assertEquals(waits.sorted(), waits)
        assertEquals(60_000L, waits.last())
        assertTrue("${waits.sum() / 60_000} min", waits.sum() in 25 * 60_000L..35 * 60_000L)
        // "Loading" stands for 17 seconds, not for the whole half hour.
        assertEquals(17_000L, waits.take(LYRICS_TRIES_WAITED_FOR).sum())
    }
}
