package com.music.bitchord.playback

import com.music.bitchord.data.sources.SourceStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenditionHoldTest {
    private var dolby = false
    private val hold = RenditionHold { dolby }

    @Test
    fun aSongKeepsTheVersionItStartedInWhenTheSettingChanges() {
        assertEquals(false, hold.isAtmos("a"))
        dolby = true
        assertEquals(false, hold.isAtmos("a"))
        assertEquals(false, hold.differing("a"))
        assertEquals(true, hold.isAtmos("b"))
        assertNull(hold.differing("b"))
    }

    @Test
    fun releaseFreesOnlySongsThatAreNotOpenAndNoLongerMatch() {
        hold.isAtmos("playing")
        hold.isAtmos("heard")
        dolby = true
        hold.isAtmos("new")
        assertEquals(setOf("heard"), hold.release(setOf("playing")))
        assertEquals(true, hold.isAtmos("heard"))
        assertEquals(false, hold.isAtmos("playing"))
        assertEquals(true, hold.of("new"))
    }

    @Test
    fun pinsOfReleasedSongsGoAndOthersStay() {
        val ids = listOf("hold-1", "hold-2")
        try {
            ids.forEach { assertTrue(StreamChoice.remember(it, SourceStream("https://example.invalid/$it"), true)) }
            StreamChoice.forgetMatching { it == "hold-1" }
            assertNull(StreamChoice.of("hold-1"))
            assertNotNull(StreamChoice.of("hold-2"))
        } finally {
            ids.forEach(StreamChoice::forget)
        }
    }
}
