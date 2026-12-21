package com.music.bitchord.ui.player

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
}
