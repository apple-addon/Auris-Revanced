package com.music.bitchord

import com.music.bitchord.ui.theme.AppDensity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Every phone lays its pages out at the same width; see [AppDensity]. */
class AppDensityTest {
    private fun width(panel: Int, dpi: Int?) = panel * 160f / dpi!!

    @Test
    fun `phones of any density come out equally wide`() {
        // POCO, S24 FE, a 360 dp phone and a 411 dp one.
        for ((panel, stock) in listOf(1220 to 480, 1080 to 450, 1080 to 480, 1080 to 420)) {
            assertEquals(406.7f, width(panel, AppDensity.dpi(stock, stock, panel)), 0.6f)
        }
        assertEquals(480, AppDensity.dpi(480, 480, 1220))
    }

    @Test
    fun `a lower screen resolution does not shrink the pages twice`() {
        // A 1440 px panel (stock 600) running at 1080 px, its density scaled to 450.
        assertEquals(406.7f, width(1080, AppDensity.dpi(450, 600, 1440)), 0.6f)
    }

    @Test
    fun `the phone's own display size still counts`() {
        val usual = AppDensity.dpi(450, 450, 1080)!!
        val larger = AppDensity.dpi(510, 450, 1080)!!
        assertEquals(510f / 450f, larger / usual.toFloat(), 0.01f)
    }

    @Test
    fun `tablets and unknown screens are left alone`() {
        assertNull(AppDensity.dpi(320, 320, 1600))
        assertNull(AppDensity.dpi(450, 0, 1080))
        assertNull(AppDensity.dpi(450, 450, 0))
    }

    @Test
    fun `text keeps the size it has on a 384 dp phone`() {
        val dpi = AppDensity.dpi(450, 450, 1080)!!
        assertEquals(450f, dpi * AppDensity.fontScale(1f), 0.6f)
        assertEquals(0.9f, AppDensity.fontScale(0.9f) / AppDensity.fontScale(1f), 0.001f)
    }

    @Test
    fun `a wider phone shows the page larger`() {
        val poco = width(1220, AppDensity.dpi(480, 480, 1220, 1220 / 445.6f))
        val s22 = width(1080, AppDensity.dpi(450, 450, 1080, 1080 / 403.4f))
        val s24 = width(1080, AppDensity.dpi(450, 450, 1080, 1080 / 386.4f))
        assertEquals(406.7f, poco, 0.6f)
        assertEquals("not smaller on a narrower phone", 406.7f, s22, 0.6f)
        assertEquals("a little larger on the S24 FE", 394f, s24, 1.5f)
        // The widest phones stop at a page 360 dp across.
        assertEquals(360f, width(1440, AppDensity.dpi(600, 600, 1440, 3.1f)), 0.6f)
    }

    @Test
    fun `a made-up panel size changes nothing`() {
        for (inches in listOf(0f, 1f, 2.25f, 6.75f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertEquals(1f, AppDensity.growth(inches), 0f)
        }
    }
}
