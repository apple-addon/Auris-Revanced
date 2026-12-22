package com.music.bitchord.ui.player

import com.music.bitchord.data.canvas.CanvasArtwork
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppleClipStripTest {
    /** Apple's 35 % black, then 4 % white. */
    @Test
    fun scrimIsApples() {
        assertEquals(10, AppleClipStrip.scrim(0))
        // The flat colour in the user's recording of Apple's player on "Antidote".
        assertEquals(16, AppleClipStrip.scrim(10))
        assertEquals(169, AppleClipStrip.scrim(255), "white")
    }

    @Test
    fun greyStaysGreyWhenSaturated() {
        assertEquals(0xFF404040.toInt(), AppleClipStrip.saturate(0xFF404040.toInt()))
    }

    /** An orange picture that ends dark stands on dark, not on orange. */
    @Test
    fun onlyTheBottomOfThePictureCounts() {
        val size = 64
        val pixels = IntArray(size * size) { if (it / size < 52) 0xFFC07040.toInt() else 0xFF0A0A0A.toInt() }
        val strip = AppleClipStrip.pixels(pixels, size, size, 1080f, 1440f, 1440f)
        assertEquals(140, strip.width)
        assertEquals(11, strip.height)
        for (shift in listOf(16, 8, 0)) assertTrue((strip.mean shr shift and 0xFF) in 15..18)
    }

    @Test
    fun bottomIsThreeByFourUnlessTheBannerIsShorter() {
        assertEquals(1440f, appleClipBottom(1080f, 1570f))
        assertEquals(1200f, appleClipBottom(1080f, 1200f))
    }

    /** The flat colour is the average of the four quarter points, not of every pixel. */
    @Test
    fun flatColourIsReadAtFourPoints() {
        val w = 140
        val h = 11
        assertEquals(0xFF336699.toInt(), AppleClipStrip.flat(IntArray(w * h) { 0xFF336699.toInt() }, w, h))
        // A bright column between the points counts for nothing.
        val striped = IntArray(w * h) { if (it % w in 60..80) 0xFFFFFFFF.toInt() else 0xFF101010.toInt() }
        assertEquals(0xFF101010.toInt(), AppleClipStrip.flat(striped, w, h))
    }

    /** The square card stands on the clip only while the listener wants the full-screen colours there. */
    @Test
    fun theSwitchDecidesTheSquareCardsColours() {
        for (clip in listOf(CanvasArtwork(url = "tall", squareUrl = "square"), CanvasArtwork(url = "square"))) {
            assertTrue(clipOwnsBackdrop(clip, banner = false, cardFollows = true))
            assertTrue(!clipOwnsBackdrop(clip, banner = false, cardFollows = false))
            assertTrue(clipOwnsBackdrop(clip, banner = true, cardFollows = true))
            assertTrue(clipOwnsBackdrop(clip, banner = true, cardFollows = false))
        }
        assertTrue(!clipOwnsBackdrop(null, banner = true, cardFollows = true))
    }

    @Test
    fun aClipsColoursAreRememberedAndTheLeastUsedLetGo() {
        val memory = LastUsed<String>(2)
        memory.put("a", "1")
        memory.put("b", "2")
        assertEquals("1", memory.get("a"))
        memory.put("c", "3")
        assertEquals("1", memory.get("a"))
        assertEquals(null, memory.get("b"))
        assertEquals(null, memory.get(null))
    }
}
