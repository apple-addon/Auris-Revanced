package com.music.bitchord.ui.player

import kotlin.test.Test
import kotlin.test.assertTrue

/** The cover on its way between the player and the bar never leaves the panel it lies on, at its foot or at its head. */
class CoverRideTest {
    private class Screen(val name: String, val height: Float, val pillTop: Float, val pillBottom: Float, val openTop: Float, val openSide: Float)

    @Test
    fun `it stays on the panel all the way`() {
        listOf(
            Screen("Tab S9 lying", 753f, 681f, 737f, 160f, 455f),
            Screen("Tab S9, beside the words", 753f, 681f, 737f, 76f, 306f),
            Screen("a phone on its side", 411f, 334f, 390f, 60f, 230f),
            Screen("a phone, card", 915f, 770f, 826f, 110f, 360f),
            Screen("a phone, full width", 915f, 770f, 826f, 0f, 412f),
            Screen("a small phone", 640f, 500f, 556f, 60f, 290f),
        ).forEach { s ->
            val side = 40f
            val miniTop = (s.pillTop + s.pillBottom - side) / 2
            val ride = coverRide(miniTop + side, s.openTop + s.openSide, s.height)
            for (step in 0..100) {
                val t = step / 100f
                val offset = (1f - t) * s.pillTop
                val top = miniTop * (1f - t) + (s.openTop + offset * ride) * t
                val bottom = top + side + (s.openSide - side) * t
                val panelBottom = s.pillBottom + (s.height - s.pillBottom) * t
                assertTrue(bottom <= panelBottom + 0.01f, "${s.name} at $step: foot $bottom under the panel's $panelBottom")
                assertTrue(top >= offset - 0.01f, "${s.name} at $step: head $top over the panel's $offset")
            }
        }
    }
}
