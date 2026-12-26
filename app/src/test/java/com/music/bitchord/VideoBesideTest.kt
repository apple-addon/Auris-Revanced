package com.music.bitchord

import com.music.bitchord.ui.components.videoBeside
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoBesideTest {
    @Test
    fun `an upright phone keeps Apple's page`() {
        assertNull(videoBeside(407f, 904f, 16f / 9f, 0f, 0f))
    }

    @Test
    fun `on its side the picture never reaches the words and fits the height`() {
        for ((w, h) in listOf(780f to 360f, 904f to 407f, 640f to 320f, 1280f to 800f)) for (aspect in listOf(0.56f, 1.33f, 16f / 9f, 2.4f)) {
            val b = videoBeside(w, h, aspect, 32f, 0f)!!
            assertTrue(b.pictureLeft >= 32f)
            assertTrue(b.pictureLeft + b.pictureWidth < b.panelLeft)
            assertTrue(b.pictureWidth / aspect.coerceIn(0.5f, 2.4f) <= h)
            // Three buttons of 72 dp and some air.
            assertTrue("$w $h $aspect", w - b.panelLeft - b.panelRight >= 230f)
        }
    }
}
