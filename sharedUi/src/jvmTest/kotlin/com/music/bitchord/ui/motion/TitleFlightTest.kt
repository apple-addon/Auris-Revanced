package com.music.bitchord.ui.motion

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Which words a finger means, and how a name travels. */
class TitleFlightTest {
    private fun line(x: Float, base: Float, wide: Float = 120f) = TitleLine(x, x + wide, base, base - 16f)

    @Test
    fun `the words at the finger's height, or nearest to it`() {
        val rows = (0..4).map { "row $it" to line(60f, 100f + 52f * it) }
        assertEquals("row 2", nearestLine(Offset(350f, 200f), rows, 160f)?.first, "a tap at the end of the row")
        // Two tiles beside each other of the same height.
        val tiles = listOf("left" to line(20f, 300f), "right" to line(210f, 300f))
        assertEquals("right", nearestLine(Offset(300f, 240f), tiles, 160f)?.first, "a tap on the drawing over the words")
        assertEquals("left", nearestLine(Offset(40f, 240f), tiles, 160f)?.first)
        assertNull(nearestLine(Offset(40f, 700f), tiles, 160f), "far from any")
    }

    @Test
    fun `the same words are the same however they are written`() {
        assertEquals(sameWords("Recently Played\u00a0\u00a0"), sameWords("recently played"))
        assertEquals(sameWords("Made for You \u203a"), sameWords("Made For You"))
        assertFalse(sameWords("Equalizer") == sameWords("Equalizer Settings"))
    }

    @Test
    fun `it leaves the row and arrives at the head`() {
        val row = line(60f, 400f, 80f)
        val head = line(20f, 120f, 170f)
        assertEquals(row, lerp(row, head, titleShare(1f)))
        assertEquals(head, lerp(row, head, titleShare(0f)))
        val half = lerp(row, head, titleShare(0.5f))
        assertTrue(half.width in row.width..head.width && half.base in head.base..row.base)
        assertTrue(titleShare(0.5f) > 0.5f, "ahead of its page")
    }

    @Test
    fun `the page's letters are whole well before it lands, and never seen at the row`() {
        assertEquals(0f, headLetters(0f))
        assertEquals(1f, headLetters(0.5f))
        assertTrue((0..20).map { headLetters(it / 20f) }.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun `words out of sight do not fly`() {
        val screen = Rect(0f, 0f, 400f, 800f)
        assertTrue(line(20f, 100f).isIn(screen))
        assertFalse(line(20f, 10f).isIn(screen), "half under the top")
        assertFalse(line(20f, 830f).isIn(screen))
        assertFalse(line(380f, 100f).isIn(screen))
    }
}
