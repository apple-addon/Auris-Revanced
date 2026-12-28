package com.music.bitchord.ui.player

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.round
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The panel between the bar and the whole window: nothing on it may tremble (2026-12-28, user). */
class PanelRectTest {
    private val bars = listOf(
        "Tab S9, beside the menu" to (Rect(1610.5f, 1466.25f, 2514.5f, 1571.25f) to Size(2560f, 1600f)),
        "a phone, whole bar" to (Rect(55.0f, 2060.4f, 1025.0f, 2196.4f) to Size(1080f, 2400f)),
        "a phone, folded bar" to (Rect(231.7f, 2202.6f, 848.3f, 2325.6f) to Size(1080f, 2400f)),
        "PC" to (Rect(612.33f, 640.66f, 1190.33f, 696.66f) to Size(1200f, 720f)),
    )

    /** The slide's own spring from the window down to the bar, 120 times a second. */
    private fun down(travel: Float) = (0..140).map { i ->
        val t = i / 120f
        val w = 13.964f
        (travel * (1f - (1f + w * t) * exp(-w * t))).coerceIn(0f, travel)
    } + travel

    @Test
    fun `every edge goes one way and never back`() = bars.forEach { (name, bar) ->
        val (pill, window) = bar
        val seen = down(pill.top).map { panelRect(pill, window, it, 1f - it / pill.top) }
        // One step of the grid lies half way, where the panel goes thirty pixels a frame.
        seen.zipWithNext { a, b ->
            assertTrue(b.top >= a.top && b.left >= a.left, "$name: head or start went back, $a > $b")
            assertTrue(b.right <= a.right && b.bottom <= a.bottom, "$name: end or foot went back, $a > $b")
        }
    }

    @Test
    fun `the bar's names stand still while the panel closes round them`() = bars.forEach { (name, bar) ->
        val (pill, window) = bar
        down(pill.top).filter { 1f - it / pill.top < PLAYER_NAMES_GONE }.forEach { offset ->
            val panel = panelRect(pill, window, offset, 1f - offset / pill.top)
            // Placed on the panel in whole pixels, as PlayerPanel does.
            assertEquals(pill.left, panel.left + round(pill.left - panel.left), 0.001f, name)
            assertEquals(pill.top, panel.top + round(pill.top - panel.top), 0.001f, name)
            assertEquals(round(panel.width), panel.width, 0.001f, name)
            assertEquals(round(panel.height), panel.height, 0.001f, name)
        }
    }

    @Test
    fun `it ends on the bar and on the window exactly`() = bars.forEach { (name, bar) ->
        val (pill, window) = bar
        val shut = panelRect(pill, window, pill.top, 0f)
        assertEquals(pill.left, shut.left, 0.001f, name)
        assertEquals(pill.top, shut.top, 0.001f, name)
        assertTrue(abs(pill.right - shut.right) <= 0.5f && abs(pill.bottom - shut.bottom) <= 0.5f, name)
        assertEquals(Rect(0f, 0f, window.width, window.height), panelRect(pill, window, 0f, 1f), name)
    }

    @Test
    fun `the song is never named twice`() {
        for (step in 0..100) if (step / 100f <= PLAYER_NAMES_GONE) assertEquals(0f, namesStay(step / 100f), "at $step")
        assertEquals(1f, namesStay(1f))
        assertTrue(namesStay(0.7f) in 0.3f..0.9f)
    }
}
