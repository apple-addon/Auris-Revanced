package com.music.bitchord.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The length in a page's head stands there once it is right, not while its songs are being looked up. */
class PlaytimeTest {
    @Test
    fun `a length is shown when nearly every song has its time`() {
        assertFalse(timesKnown(25, 57))
        assertTrue(timesKnown(57, 57))
        assertTrue(timesKnown(96, 100))
        assertFalse(timesKnown(10, 11))
    }
}
