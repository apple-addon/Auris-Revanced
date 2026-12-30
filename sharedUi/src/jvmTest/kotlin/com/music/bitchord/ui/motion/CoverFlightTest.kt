package com.music.bitchord.ui.motion

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Which cover a finger means, and when one may fly back. */
class CoverFlightTest {
    private fun box(x: Float, y: Float, w: Float, h: Float = w) = Rect(x, y, x + w, y + h)
    private val near = 76f

    @Test
    fun `the cover under the finger, and the one its words stand under`() {
        val shelf = listOf("one" to box(20f, 100f, 168f), "two" to box(202f, 100f, 168f))
        assertEquals("two", coverFor(Offset(250f, 180f), shelf, near)?.first)
        assertEquals("one", coverFor(Offset(60f, 290f), shelf, near)?.first, "the title under it")
        assertNull(coverFor(Offset(195f, 180f), shelf, near), "between two cards")
        assertNull(coverFor(Offset(60f, 380f), shelf, near), "the next heading")
        assertNull(coverFor(Offset(60f, 60f), shelf, near), "the heading above")
    }

    @Test
    fun `the small cover of a row belongs to all of its words`() {
        val rows = (0..3).map { "row $it" to box(20f, 100f + 64f * it, 48f) }
        assertEquals("row 2", coverFor(Offset(330f, 250f), rows, near)?.first)
        // Two columns: the words of the left one end close to the right one's cover.
        val columns = listOf("left" to box(20f, 100f, 48f), "right" to box(420f, 100f, 48f))
        assertEquals("left", coverFor(Offset(410f, 124f), columns, near)?.first)
        assertEquals("right", coverFor(Offset(600f, 124f), columns, near)?.first)
        // Read from the right the words are at the other side.
        assertEquals("right", coverFor(Offset(100f, 124f), columns, near, fromRight = true)?.first)
    }

    @Test
    fun `a badge on a cover is not the cover`() {
        val spots = listOf("cover" to box(20f, 100f, 300f), "small" to box(40f, 300f, 60f))
        assertEquals("small", coverFor(Offset(60f, 320f), spots, near)?.first)
        assertEquals("cover", coverFor(Offset(200f, 200f), spots, near)?.first)
    }

    @Test
    fun `a cover scrolled off the screen does not fly back`() {
        val screen = Rect(0f, 0f, 1000f, 2000f)
        assertTrue(mostlyIn(box(100f, 200f, 700f), screen))
        assertTrue(mostlyIn(box(100f, -300f, 700f), screen), "a little more than half is seen")
        assertFalse(mostlyIn(box(100f, -500f, 700f), screen))
        assertFalse(mostlyIn(box(100f, -900f, 700f), screen))
    }

    @Test
    fun `the card is found again where it was`() {
        val then = box(202f, 640f, 420f)
        assertTrue(sameSpot(box(203f, 641f, 420f), then))
        assertFalse(sameSpot(box(202f, 700f, 420f), then), "the list has moved")
        assertFalse(sameSpot(box(202f, 640f, 300f), then), "another size")
    }

    @Test
    fun `a picture opens out into one as wide as the page only where it is not torn wide`() {
        val card = Rect(20f, 300f, 188f, 468f)
        val row = Rect(16f, 300f, 64f, 348f)
        val phone = Rect(0f, 0f, 390f, 430f)
        assertTrue(opensOut(card, phone))
        assertFalse(opensOut(row, phone), "a row's thumbnail")
        assertFalse(opensOut(card, Rect(0f, 0f, 1204f, 400f)), "a tablet on its side")
    }

    @Test
    fun `the songs never stand under the head while it flies, and are in their place with it`() {
        val head = Rect(100f, 200f, 660f, 760f)
        val end = 1180f
        for (card in listOf(Rect(520f, 1500f, 900f, 1880f), Rect(40f, 900f, 420f, 1280f), Rect(40f, 60f, 420f, 440f))) {
            assertEquals(0f, drop(head, head, end), 0.01f)
            for (step in 0..100) {
                val now = lerp(card, head, step / 100f)
                val headEnds = now.top + (end - head.top) * (now.width / head.width)
                assertTrue(end + drop(now, head, end) >= headEnds - 0.01f, "$card at $step")
            }
        }
    }

    @Test
    fun `the page's picture takes over near the card and stands alone where the page is, there and back`() {
        for (wide in listOf(true, false)) {
            assertEquals(0f, pictureShows(wide, 0f), "the card's own on the card")
            assertEquals(1f, pictureShows(wide, 1f), "the page's own on the page")
            var last = 0f
            for (step in 0..100) pictureShows(wide, step / 100f).let { assertTrue(it >= last); last = it }
        }
        // A tall page's picture is another one than the card's: nothing of the card's may be left at half the way.
        assertEquals(1f, pictureShows(true, 0.5f))
    }

    @Test
    fun `a card of another shape than the page's cover is another picture`() {
        val head = box(100f, 200f, 560f)
        assertTrue(sameShape(box(20f, 900f, 380f), head))
        assertTrue(sameShape(box(20f, 900f, 380f, 384f), head), "a line's width more")
        assertFalse(sameShape(box(20f, 900f, 640f, 850f), head), "a tall card on Home")
        assertFalse(sameShape(box(20f, 900f, 640f, 360f), head), "a wide one")
    }

    @Test
    fun onTheWayBackThePagesWordsAreGoneBeforeTheOneBehindCanBeRead() {
        val behind = PageFade()
        for (step in 0..100) {
            val moved = step / 100f
            val seen = behind.strength(moved - 1f)
            val words = smooth(WORDS_GO, 0.98f, 1f - moved)
            assertTrue(minOf(seen, words) <= 0.16f, "both at $moved: $seen and $words")
        }
    }

    @Test
    fun `the cover is ahead of its page there and back, and turns round where it is`() {
        for (returning in listOf(false, true)) {
            assertEquals(0f, coverShare(1f, returning), 0.001f)
            assertEquals(1f, coverShare(0f, returning), 0.001f)
            val way = (0..100).map { coverShare(it / 100f, returning) }
            assertTrue(way.zipWithNext().all { (a, b) -> b <= a })
        }
        assertTrue(coverShare(0.1f, false) > 0.96f, "no strip beside it while the page's spring creeps")
        assertTrue(coverShare(0.9f, true) < 0.04f)
    }

    @Test
    fun `between two rows the nearer one is meant`() {
        val near = 200f
        val rows = listOf("first" to Rect(20f, 100f, 180f, 260f), "second" to Rect(20f, 300f, 180f, 460f))
        assertEquals("second", coverFor(Offset(400f, 290f), rows, near)?.first, "just above the second row, beside the covers")
        assertEquals("first", coverFor(Offset(400f, 268f), rows, near)?.first)
        assertEquals("second", coverFor(Offset(100f, 290f), rows, near)?.first, "and on the covers' own side")
        assertEquals("first", coverFor(Offset(100f, 268f), rows, near)?.first)
        val cards = listOf("above" to Rect(20f, 100f, 420f, 500f), "below" to Rect(20f, 640f, 420f, 1040f))
        assertEquals("above", coverFor(Offset(100f, 600f), cards, near)?.first, "a card's words are its own, however near the next one is")
    }

    @Test
    fun `a cover flies only while one of its two pages is in front`() {
        assertTrue(flightHolds("album", "album", "home"), "it opens")
        assertTrue(flightHolds("home", "album", "home"), "it goes back")
        assertFalse(flightHolds("library", "album", "home"), "another tab was tapped meanwhile")
        assertFalse(flightHolds("other album", "album", "home"), "another cover was tapped meanwhile")
        assertTrue(flightHolds(null, "album", null), "nobody says what is in front")
    }
}
