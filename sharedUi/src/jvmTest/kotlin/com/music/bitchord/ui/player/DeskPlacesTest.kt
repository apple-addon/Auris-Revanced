package com.music.bitchord.ui.player

import kotlin.test.Test
import kotlin.test.assertTrue

/** The wide player: cover at the left, controls at the right, in every window it is used in. */
class DeskPlacesTest {
    private val windows = listOf(760f to 600f, 962f to 601f, 1204f to 700f, 1280f to 740f, 1366f to 720f, 1920f to 1160f, 2560f to 1400f)

    @Test
    fun `the two stand side by side with air round them`() = windows.forEach { (w, h) ->
        val at = deskPlaces(w, h)
        assertTrue(at.cover + at.controls + at.between + at.edge * 2 <= w + 0.5f, "$w x $h: too wide")
        assertTrue(at.cover <= h * 0.9f, "$w x $h: cover too high")
        assertTrue(at.controls >= 320f, "$w x $h: controls too narrow")
    }

    @Test
    fun `the words keep a readable width beside the controls`() = windows.forEach { (w, h) ->
        val at = deskPlaces(w, h)
        assertTrue(w - at.edge * 2 - at.controls - at.between >= 300f, "$w x $h")
    }

    @Test
    fun `on a tablet the cover is the largest thing there`() {
        val at = deskPlaces(1204f, 690f)
        assertTrue(at.cover > at.controls)
        // As large as it was while paused before (2026-12-28, user: too large).
        assertTrue(at.cover in 480f..560f, "${at.cover}")
    }

    /** The way in a window, with the controls as high as they are on the tablet. */
    private fun way(w: Float, h: Float): Pair<DeskWay, DeskPlaces> {
        val at = deskPlaces(w, h)
        return DeskWay(w, h, at.edge, at.between, at.cover, at.controls, main = 252f, row = 62f, restGap = 26f, gap = 14f, rowGap = 8f, least = 160f, lower = 44f) to at
    }

    @Test
    fun `at both ends nothing lies on anything else`() = windows.forEach { (w, h) ->
        val (way, at) = way(w, h)
        assertTrue(way.coverX(0f) + way.coverSize(0f) < way.controlsX(0f), "$w x $h: rest")
        assertTrue(way.coverY(1f) + way.coverSize(1f) <= way.mainY(1f), "$w x $h: beside the words")
        assertTrue(way.rowY(1f) + 62f <= h + 0.5f, "$w x $h: off the foot")
        assertTrue(way.mainY(0f) >= 0f && way.rowY(0f) + 62f <= h, "$w x $h: rest, off the page")
        assertTrue(way.controlsX(1f) + at.controls < w - at.edge - 300f, "$w x $h: no room for the words")
    }

    @Test
    fun `on the way the controls pass under the cover`() = windows.forEach { (w, h) ->
        val (way, _) = way(w, h)
        for (step in 0..100) {
            val p = step / 100f
            val across = way.coverX(p) + way.coverSize(p) - way.controlsX(p)
            val down = way.coverY(p) + way.coverSize(p) - way.mainY(p)
            // Side by side, or one under the other; a corner may brush the other for a moment.
            assertTrue(minOf(across, down) <= 0.08f * way.coverSize(0f), "$w x $h at $p: $across across, $down down")
        }
    }

    @Test
    fun `every step goes on from the last one`() {
        val (way, _) = way(1204f, 690f)
        for (step in 1..200) {
            val (a, b) = (step - 1) / 200f to step / 200f
            listOf(way::coverX, way::coverY, way::coverSize, way::controlsX, way::mainY, way::rowY).forEach {
                assertTrue(kotlin.math.abs(it(b) - it(a)) < 9f, "a jump at $b")
            }
        }
    }
}
