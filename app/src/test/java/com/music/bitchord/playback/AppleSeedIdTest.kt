package com.music.bitchord.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only a catalogue song's number may seed Apple's AutoPlay; the addon refuses anything else. */
class AppleSeedIdTest {
    @Test
    fun `a catalogue song is a seed`() = assertTrue(isAppleSongId("1786210101"))

    @Test
    fun `stations, library songs and blanks are not`() {
        assertFalse(isAppleSongId("ra.6841593943"))
        assertFalse(isAppleSongId("i.AbC123"))
        assertFalse(isAppleSongId(""))
    }
}
