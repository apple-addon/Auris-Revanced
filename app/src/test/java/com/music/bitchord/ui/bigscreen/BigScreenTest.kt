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

    @Test
    fun `the tabs stand in the middle and the song has the room at one side of them`() {
        // Small tablets, the Tab S9, a Chromebook, Windows' Android, a monitor.
        listOf(960, 1000, 1024, 1152, 1204, 1280, 1366, 1600, 1920, 2560).forEach { w ->
            for (ends in listOf(0.dp, 5.dp)) {
                val at = barPlaces(w.dp, active = true, docks = true, count = 5, ends = ends)
                assertTrue("$w", at.middle)
                assertTrue("$w: a tab of ${at.tab}", at.tab in 56.dp..88.dp)
                assertTrue("$w: a player of ${at.player}", at.player in 303.9.dp..480.dp)
                assertTrue("$w: they do not touch", (w.dp + at.tabs) / 2 + 9.9.dp <= w.dp - 16.dp - at.player)
                assertTrue("$w: clear of the menu", (w.dp - at.tabs) / 2 >= BigScreen.MENU_ROOM + 10.dp)
                assertEquals("$w: the menu changes nothing", at.player, at.playerBeside)
            }
        }
        // The user's own: about as wide as each other, and the words and the queue are in the bar. The song a little wider since
        // its five buttons keep a finger's distance (2026-12-29).
        val tab = barPlaces(1204.dp, active = true, docks = true, count = 5, ends = 0.dp)
        assertTrue(tab.roomy(menu = true) && tab.roomy(menu = false))
        assertEquals(tab.player.value, tab.tabs.value, 50f)
    }

    @Test
    fun `with no room for that, and on a phone's side, the two stand together as before`() {
        listOf(700 to true, 900 to true, 640 to false, 891 to false).forEach { (w, active) ->
            val at = barPlaces(w.dp, active, docks = false, count = 5, ends = 0.dp)
            assertFalse("$w", at.middle)
            assertTrue("$w: ${at.tabs} and ${at.player}", at.tabs + 10.dp + at.player <= w.dp - 31.9.dp)
            assertEquals(null, barsGuard(w.dp, at, song = true))
        }
    }

    @Test
    fun `beside the bars the page keeps its taps`() {
        val at = barPlaces(1204.dp, active = true, docks = true, count = 5, ends = 0.dp)
        val left = (1204.dp - at.tabs) / 2 - 8.dp
        val song = barsGuard(1204.dp, at, song = true)!!
        assertEquals(1204.dp - left, song.width)
        assertEquals(0.dp, song.toEnd)
        val none = barsGuard(1204.dp, at, song = false)!!
        assertEquals(at.tabs + 16.dp, none.width)
        assertEquals(left, none.toEnd)
    }
}
