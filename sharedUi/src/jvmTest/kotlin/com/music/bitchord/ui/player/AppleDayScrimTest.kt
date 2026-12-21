package com.music.bitchord.ui.player

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppleDayScrimTest {
    private fun lifted(level: Int, baked: Boolean, day: Boolean): Int {
        val px = intArrayOf((0xFF shl 24) or (level * 0x010101))
        AppleMotionFrames.lift(px, baked, day)
        return px[0] and 0xFF
    }

    @Test
    fun nightIsUnchanged() {
        assertEquals(13, lifted(0, baked = true, day = false))
        assertEquals(134, lifted(255, baked = true, day = false))
    }

    /** Black 30 % then white 10 %: c * 178/255 * 229/255 + 26. */
    @Test
    fun dayIsLighter() {
        assertEquals(26, lifted(0, baked = true, day = true))
        assertEquals(186, lifted(255, baked = true, day = true))
    }

    /** What the ink judges, scrim added afterwards, is what the screen shows. */
    @Test
    fun inkSeesTheDayFrame() {
        for (level in listOf(0, 90, 200)) {
            val bare = lifted(level, baked = false, day = true)
            val seen = fullBlurInkSurface(BandBounds.uniform(IntArray(INK_BANDS) { (0xFF shl 24) or (bare * 0x010101) }), day = true)
            assertTrue(abs((seen.light[0] and 0xFF) - lifted(level, baked = true, day = true)) <= 2)
        }
    }
}
