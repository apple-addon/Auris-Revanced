package com.music.bitchord.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.BroadcastFrameClock
import com.music.bitchord.data.settings.MotionMode
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

/** Pages that open with depth, sheets under a finger, and what a movement does when it is turned round. */
class PageMotionTest {
    private val clock = BroadcastFrameClock()
    private var now = 0L

    private suspend fun frames(count: Int, ms: Float = 1000f / 120f, each: () -> Unit = {}) = repeat(count) {
        repeat(8) { yield() }
        now += (ms * 1_000_000f).toLong()
        clock.sendFrame(now)
        repeat(8) { yield() }
        each()
    }

    @Test
    fun theTierFollowsTheSettingAndWhatTheScreenCanDo() {
        assertEquals(PageTier.FLAGSHIP, resolvePageTier(MotionMode.FULL, 120f))
        assertEquals(PageTier.FLAGSHIP, resolvePageTier(MotionMode.FULL, 90f))
        assertEquals(PageTier.BUDGET, resolvePageTier(MotionMode.FULL, 60f))
        assertEquals(PageTier.BUDGET, resolvePageTier(MotionMode.FULL, 60.000004f))
        assertEquals(PageTier.BUDGET, resolvePageTier(MotionMode.REDUCED, 120f))
    }

    @Test
    fun aPageAtRestIsWholeAndUnmoved() {
        for (tier in PageTier.entries) {
            assertEquals(1f, PageZoom.scale(0f, tier))
            assertEquals(0f, PageZoom.shade(0f, tier, light = false))
        }
        assertEquals(0.92f, PageZoom.scale(1f, PageTier.FLAGSHIP), 1e-4f)
        assertEquals(0.96f, PageZoom.scale(-1f, PageTier.FLAGSHIP), 1e-4f)
        assertEquals(0.96f, PageZoom.scale(1f, PageTier.BUDGET), 1e-4f)
        // The budget tier moves one page only.
        assertEquals(1f, PageZoom.scale(-1f, PageTier.BUDGET))
        assertEquals(0f, PageZoom.shade(-1f, PageTier.BUDGET, light = false))
        assertTrue(PageZoom.shade(-1f, PageTier.FLAGSHIP, light = true) < PageZoom.shade(-1f, PageTier.FLAGSHIP, light = false))
    }

    /** How solid the page that goes and the page that comes are, over a whole change, back or forth. */
    private fun change(back: Boolean): List<Pair<Float, Float>> {
        val goes = PageFade()
        val comes = PageFade()
        return (0..200).map { step ->
            val moved = step / 200f
            goes.strength(if (back) moved else -moved) to comes.strength(if (back) moved - 1f else 1f - moved)
        }
    }

    @Test
    fun twoPagesAreNeverReadThroughEachOther() {
        for (back in listOf(false, true)) {
            val seen = change(back)
            assertEquals(1f to 0f, seen.first())
            assertEquals(0f to 1f, seen.last())
            for ((goes, comes) in seen) {
                assertTrue(minOf(goes, comes) <= 0.3f, "both at once: $goes and $comes")
                // Nor is there a hole between them.
                assertTrue(goes + comes > 0.4f, "nothing there: $goes and $comes")
            }
            // Back answers at once.
            assertTrue(seen[20].first < 0.75f, "still ${seen[20].first} after a tenth of the way")
        }
    }

    @Test
    fun aPageTurnedRoundHalfWayGoesOnFromTheStrengthItHas() {
        for (turn in listOf(0.95f, 0.7f, 0.4f, 0.1f)) {
            val fade = PageFade()
            var at = 1f
            var last = fade.strength(at)
            fun to(end: Float) {
                val step = if (end < at) -0.01f else 0.01f
                while (kotlin.math.abs(at - end) > 0.005f) {
                    at += step
                    val now = fade.strength(at)
                    assertTrue(kotlin.math.abs(now - last) < 0.12f, "from $last to $now at $at, turned at $turn")
                    last = now
                }
            }
            to(turn)
            to(1f)
            assertEquals(0f, fade.strength(1f))
            last = 0f
            to(turn)
            to(0f)
            assertEquals(1f, fade.strength(0f))
        }
    }

    @Test
    fun thePageUnderABackSwipeIsThereWhole() {
        val under = PageFade()
        assertEquals(0f, under.strength(-1f), "behind another page there is nothing to draw")
        assertEquals(1f, under.strength(-1f, held = true))
        assertEquals(1f, under.strength(-0.5f, held = true))
        // Let go of: it does not start again from nothing.
        assertEquals(1f, under.strength(-0.4f))
        assertEquals(1f, under.strength(0f))
    }

    @Test
    fun aPageOverOneThatStaysHidesItBeforeItShowsItself() {
        val fade = PageFade()
        for (step in 0..100) {
            val at = 1f - step / 100f
            assertTrue(fade.floor(at) >= fade.strength(at))
        }
        // And on its way out it is gone before its floor lets the other through.
        for (step in 0..100) {
            val at = step / 100f
            assertTrue(fade.floor(at) >= fade.strength(at))
        }
        assertEquals(0f, fade.floor(1f))
    }

    @Test
    fun backHalfWayKeepsTheSpeed() = runBlocking(clock) {
        val scope = CoroutineScope(coroutineContext)
        val place = PagePlace(scope)
        place.go(open = true, MotionMode.FULL, PageTier.FLAGSHIP)
        val seen = mutableListOf<Float>()
        frames(9) { seen += place.value }
        val before = seen[8] - seen[7]
        var gone = false
        place.go(open = false, MotionMode.FULL, PageTier.FLAGSHIP) { gone = true }
        frames(1)
        frames(1)
        val first = place.value
        // Still on its way in for a moment: turned round, not stopped dead.
        assertTrue(before < -0.02f, "was moving: $before")
        assertTrue(first < seen[8], "went on from ${seen[8]} to $first")
        frames(120)
        assertEquals(1f, place.value)
        assertTrue(gone)
    }

    @Test
    fun aMovementEndsWhereItIsGoingAndNotLongAfter() = runBlocking(clock) {
        val at = Animatable(1f)
        val job = launch { at.landOn(0f, PageZoom.opening(MotionMode.FULL, PageTier.BUDGET), PageZoom.AT_REST) }
        var count = 0
        while (job.isActive && count < 200) {
            frames(1)
            count++
        }
        assertEquals(0f, at.value)
        assertTrue(count < 55, "$count frames at 120 Hz")
    }

    @Test
    fun aCoversPlaceIsWhereItWillBeAtFullSize() {
        val page = androidx.compose.ui.geometry.Size(1000f, 2000f)
        val rest = androidx.compose.ui.geometry.Offset(100f, 300f)
        val seen = androidx.compose.ui.geometry.Offset(500f + (100f - 500f) * 0.92f, 1000f + (300f - 1000f) * 0.92f)
        val found = atRest(seen, page, 0.92f)
        assertEquals(rest.x, found.x, 0.01f)
        assertEquals(rest.y, found.y, 0.01f)
    }

    @Test
    fun aSlowFrameDoesNotMakeAPageJumpIn() = runBlocking(clock) {
        for (tier in PageTier.entries) {
            val frame = if (tier == PageTier.FLAGSHIP) 1000f / 120f else 1000f / 60f
            val place = PagePlace(CoroutineScope(coroutineContext))
            place.go(open = true, MotionMode.FULL, tier)
            val fade = PageFade()
            var last = 0f
            var biggest = 0f
            // The frames in which a page is built, as they were on the S24 and the POCO.
            for (ms in listOf(27f, 20f, 25f, 17f, 25f, 13f) + List(150) { frame }) {
                frames(1, ms)
                val now = fade.strength(place.value)
                biggest = maxOf(biggest, now - last)
                last = now
            }
            assertEquals(1f, last)
            assertEquals(0f, place.value)
            assertTrue(biggest < 0.45f, "$tier: $biggest of the page in one frame")
        }
    }

    @Test
    fun noMotionMeansAtOnce() = runBlocking(clock) {
        val place = PagePlace(CoroutineScope(coroutineContext))
        var there = false
        place.go(open = true, MotionMode.OFF, PageTier.BUDGET) { there = true }
        frames(2)
        assertEquals(0f, place.value)
        assertTrue(there)
    }

    @Test
    fun aSheetComesUpWithoutGoingPastItsPlace() = runBlocking(clock) {
        val at = Animatable(1000f)
        val job = launch { at.animateTo(0f, MotionSpec.sheetPx(MotionMode.FULL, 1f)) }
        var least = 1000f
        var count = 0
        while (job.isActive && count < 200) {
            frames(1) { least = minOf(least, at.value) }
            count++
        }
        assertTrue(least >= -0.5f, "went to $least")
        assertTrue(count < 120, "settled within a second: $count frames")
    }

    @Test
    fun aFingersSpeedIsMadeSafe() {
        assertEquals(0f, MotionSpec.thrown(Float.NaN, 100f))
        assertEquals(0f, MotionSpec.thrown(Float.POSITIVE_INFINITY, 100f))
        assertEquals(100f, MotionSpec.thrown(5_000f, 100f))
        assertEquals(-100f, MotionSpec.thrown(-5_000f, 100f))
        assertEquals(42f, MotionSpec.thrown(42f, 100f))
    }

    @Test
    fun aSheetGoesOnAFlickOrPastAQuarter() {
        val flick = 400f
        assertTrue(drawerCloses(y = 10f, height = 1000f, velocity = 900f, flick))
        assertTrue(drawerCloses(y = 260f, height = 1000f, velocity = 0f, flick))
        assertFalse(drawerCloses(y = 240f, height = 1000f, velocity = 0f, flick))
        // Pulled far down and thrown back up: it stays.
        assertFalse(drawerCloses(y = 700f, height = 1000f, velocity = -900f, flick))
        assertFalse(drawerCloses(y = 0f, height = 0f, velocity = 0f, flick))
    }

    @Test
    fun aSheetIsUnderTheFingerAndCanBeCaughtOnItsWayOut() = runBlocking(clock) {
        val sheet = DrawerMotion(CoroutineScope(coroutineContext)).apply { flick = 400f; fastest = 8_000f }
        assertEquals(0f, sheet.shown(), "no shade before it has been measured")
        sheet.measured(1000)
        frames(140)
        assertEquals(0f, sheet.offset)
        assertEquals(1f, sheet.shown())
        assertEquals(120f, sheet.by(120f))
        assertEquals(120f, sheet.offset)
        assertEquals(-120f, sheet.by(-500f), "never above open")
        sheet.by(100f)
        var dismissed = 0
        sheet.letGo(1_200f) { dismissed++ }
        assertEquals(1, dismissed)
        var caught = 0
        var gone = false
        sheet.onCaught = { caught++ }
        sheet.leave { gone = true }
        frames(12)
        assertTrue(sheet.offset > 100f)
        val held = sheet.offset
        assertEquals(0f, sheet.by(0f))
        assertEquals(1, caught)
        frames(5)
        assertEquals(held, sheet.offset, "stays where the finger has it")
        sheet.letGo(-900f) { dismissed++ }
        frames(200)
        assertEquals(0f, sheet.offset)
        assertEquals(1, dismissed)
        assertFalse(gone)
        sheet.leave { gone = true }
        frames(200)
        assertTrue(gone)
        assertTrue(abs(sheet.offset - 1000f) < 1f)
    }

    @Test
    fun `a page on its way out lets every touch through, and an opening one until it can be seen`() {
        for (at in listOf(0f, 0.01f, 0.5f, 0.99f, -0.01f, -0.5f)) assertTrue(PageZoom.letsThrough(at, leaving = true))
        assertTrue(PageZoom.letsThrough(1f, leaving = false))
        assertTrue(PageZoom.letsThrough(0.5f, leaving = false))
        assertFalse(PageZoom.letsThrough(0.2f, leaving = false))
        assertFalse(PageZoom.letsThrough(0f, leaving = false))
        // The page that Back uncovers is there from the first moment.
        assertFalse(PageZoom.letsThrough(-1f, leaving = false))
        // Gone, it is where it was.
        assertFalse(PageZoom.letsThrough(1f, leaving = true))
    }
}
