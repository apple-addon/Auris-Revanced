package com.music.bitchord.ui.bigscreen

import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.components.WideGrid
import com.music.bitchord.ui.components.isBigScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BigScreenTest {
    @Test
    fun `no phone is a big screen, upright or on its side`() {
        // Small, ordinary, the S24 FE, the largest phones, a folded and an opened flip.
        listOf(320 to 568, 360 to 640, 360 to 780, 393 to 851, 412 to 915, 448 to 998, 480 to 1040).forEach { (short, long) ->
            assertFalse("$short x $long", isBigScreen(short.dp, long.dp))
            assertFalse("$long x $short", isBigScreen(long.dp, minOf(short, 479).dp))
        }
    }

    @Test
    fun `tablets on their side and desktop windows are`() {
        listOf(1204 to 753, 1280 to 800, 1920 to 1200, 962 to 601).forEach { (w, h) ->
            assertTrue("$w x $h", isBigScreen(w.dp, h.dp))
        }
    }

    @Test
    fun `a tablet held upright is a large phone`() {
        listOf(753 to 1204, 800 to 1280, 1200 to 1920).forEach { (w, h) -> assertFalse("$w x $h", isBigScreen(w.dp, h.dp)) }
    }

    @Test
    fun `the songs of an artist stand in one, two and three columns`() {
        assertEquals(1, WideGrid.songs(412.dp))
        assertEquals(1, WideGrid.songs(599.dp))
        assertEquals(2, WideGrid.songs(753.dp))
        assertEquals(3, WideGrid.songs(920.dp))
    }

    @Test
    fun `beside the menu a page keeps a standing tablet's width`() {
        val big = BigScreen().apply {
            active = true
            docks = true
            wanted = true
        }
        assertTrue(big.stands)
        assertTrue(big.pageWidth(BigScreen.DOCKS_FROM) >= 676.dp)
        big.wanted = false
        assertFalse(big.stands)
        assertEquals(1204.dp, big.pageWidth(1204.dp))
    }

    @Test
    fun `with no room beside the page the menu lies over it and takes nothing`() {
        val big = BigScreen().apply {
            active = true
            docks = false
            wanted = true
        }
        assertFalse(big.open)
        big.show(true)
        assertTrue(big.open)
        assertFalse(big.stands)
        assertEquals(753.dp, big.pageWidth(753.dp))
    }
}
