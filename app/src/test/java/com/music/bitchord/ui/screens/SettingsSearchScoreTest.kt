package com.music.bitchord.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchScoreTest {
    private val search = SettingsSearch("lyr")

    @Test
    fun aTitleStartingWithTheWordsComesFirst() {
        assertEquals(0, search.score("Now Playing", arrayOf("Lyrics sources", "lrclib")))
        assertEquals(1, search.score("Now Playing", arrayOf("Synced lyrics")))
        assertEquals(2, search.score("Now Playing", arrayOf("Polyrhythm guide")))
        assertEquals(3, search.score("Now Playing", arrayOf("Line under the cover", "lyrics")))
    }

    @Test
    fun aRowFoundOnlyByItsGroupComesLast() {
        val group = SettingsSearch("stream")
        assertEquals(4, group.score("Streaming", arrayOf("On Wi-Fi", "wifi")))
        assertTrue(group.matches("Streaming", "On Wi-Fi"))
    }

    @Test
    fun aWordNothingHasFindsNothing() {
        val none = SettingsSearch("zzqq")
        assertFalse(none.matches("Streaming", "On Wi-Fi", "wifi", "quality"))
        assertTrue(none.foundNothing)
    }
}
