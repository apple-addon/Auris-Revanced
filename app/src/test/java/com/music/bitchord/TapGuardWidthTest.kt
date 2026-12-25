package com.music.bitchord

import com.music.bitchord.ui.components.tapGuardWidth
import org.junit.Assert.assertEquals
import org.junit.Test

class TapGuardWidthTest {
    @Test
    fun `in portrait the whole foot of the screen is guarded`() = assertEquals(1080, tapGuardWidth(1080, 1300))

    @Test
    fun `sideways only the bars are, and the page beside them can be touched`() = assertEquals(1300, tapGuardWidth(2340, 1300))
}
