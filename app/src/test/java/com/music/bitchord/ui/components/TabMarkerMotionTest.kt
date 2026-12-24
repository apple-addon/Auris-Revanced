package com.music.bitchord.ui.components.foldingtabbar

import com.music.bitchord.data.settings.BottomBarLook
import com.music.bitchord.data.settings.MotionMode
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The glass round the open tab, on its way to another one. */
class TabMarkerMotionTest {
    private val tick = 1f / 60f

    /** Left and right end of everything that is drawn. */
    private fun ends(m: TabMarkerMotion): Pair<Float, Float> {
        val l = m.x - m.halfWidth
        val r = m.x + m.halfWidth
        return if (m.tail > 0.03f) minOf(l, m.tailX - m.tail / 2f) to maxOf(r, m.tailX + m.tail / 2f) else l to r
    }

    private fun TabMarkerMotion.run(limit: Int = 400): Int {
        var n = 0
        while (!settled && n < limit) { step(tick); n++ }
        return n
    }

    @Test
    fun atRestItIsOneTabWideAndTheLightStandsStill() {
        for (liquid in listOf(false, true)) {
            val m = TabMarkerMotion(4f, liquid)
            m.aim(1f, held = false)
            val frames = m.run()
            assertTrue("at rest after $frames frames", frames in 20..180)
            assertEquals(1f, m.x, 0f)
            assertEquals(0.5f, m.halfWidth, 0.0001f)
            assertEquals(1f, m.height, 0f)
            assertEquals(0f, m.tail, 0f)
            assertEquals(0f, m.lightAngle, 0f)
            assertEquals(1f, m.covered(1), 0f)
            for (other in listOf(0, 2, 3, 4)) assertEquals(0f, m.covered(other), 0f)
        }
    }

    @Test
    fun slidingItsFrontRunsAheadAndItGetsThereSoon() {
        val m = TabMarkerMotion(4f, liquid = false)
        m.aim(2f, held = false)
        var widest = 0f
        var there = -1
        for (n in 1..60) {
            m.step(tick)
            widest = maxOf(widest, m.halfWidth)
            if (there < 0 && abs(m.x - 2f) < 0.05f) there = n
            assertEquals("no tail", 0f, m.tail, 0f)
            assertTrue("inside the bar", m.x - m.halfWidth > -0.55f && m.x + m.halfWidth < 4.55f && m.height <= 1f)
        }
        assertTrue("stretched to $widest", widest in 0.6f..1.2f)
        assertTrue("there after $there frames", there in 5..27)
    }

    @Test
    fun aLiquidDropLeavesATailThatLetsGo() {
        val m = TabMarkerMotion(4f, liquid = true)
        m.aim(2f, held = false)
        m.step(tick)
        assertTrue("the old place is still full: ${m.tail}", m.tail > 0.9f)
        assertTrue("the drop is small: ${m.height}", m.height < 0.6f)
        assertTrue("joined by a neck", m.neck > 0.9f)
        var released = -1
        for (n in 2..60) {
            m.step(tick)
            if (released < 0 && m.tail == 0f) released = n
        }
        assertTrue("let go after $released frames", released in 5..30)
        assertEquals(1f, m.height, 0.02f)
    }

    @Test
    fun theLightSwingsAndComesToRest() {
        val m = TabMarkerMotion(0f, liquid = false)
        m.aim(3f, held = false)
        var left = 0f
        var right = 0f
        while (!m.settled) { m.step(tick); left = minOf(left, m.lightAngle); right = maxOf(right, m.lightAngle) }
        assertTrue("both ways: $left..$right", left < -0.1f && right > 0.1f && left >= -1.25f && right <= 1.25f)
    }

    @Test
    fun aTapInMidCrossingNeverMakesItJump() {
        for (liquid in listOf(false, true)) for (after in 1..40) for (next in listOf(0f, 3f, 4f)) {
            val m = TabMarkerMotion(4f, liquid)
            m.aim(1f, held = false)
            repeat(after) { m.step(tick) }
            val before = ends(m)
            val light = m.lightAngle
            m.aim(next, held = false)
            // A moment later: whatever is different now did not move there, it jumped.
            m.step(0.0005f)
            val now = ends(m)
            assertTrue(
                "liquid $liquid, tap $next after $after frames: $before > $now",
                abs(before.first - now.first) < 0.05f && abs(before.second - now.second) < 0.05f,
            )
            assertTrue(abs(light - m.lightAngle) < 0.05f)
            m.run()
            assertEquals(next, m.x, 0f)
        }
    }

    @Test
    fun underAFingerItStaysWithTheFinger() {
        for (liquid in listOf(false, true)) {
            val m = TabMarkerMotion(4f, liquid)
            var finger = 4f
            m.aim(finger, held = true)
            repeat(60) {
                finger -= 0.05f
                m.aim(finger, held = true)
                m.step(tick)
                assertTrue("liquid $liquid: ${m.x} against $finger", abs(m.x - finger) < 0.35f)
            }
            m.aim(1f, held = false)
            m.run()
            assertEquals(1f, m.x, 0f)
            assertEquals(1, m.boldTab)
        }
    }

    @Test
    fun oneNameIsBoldAndOnlyTheOneItStandsOn() {
        val m = TabMarkerMotion(4f, liquid = false)
        assertEquals(4, m.boldTab)
        m.aim(1f, held = false)
        val seen = mutableListOf(4)
        while (!m.settled) { m.step(tick); if (seen.last() != m.boldTab) seen += m.boldTab }
        assertEquals("not the tabs it passes", listOf(4, -1, 1), seen)
    }

    /** On the phone the big icon stayed behind on the old tab: its size was read from what no drawing waits for. */
    @Test
    fun everythingDrawnByItIsDrawnAgainWhenItMoves() {
        val m = TabMarkerMotion(4f, liquid = true)
        fun readsState(read: () -> Unit): Boolean {
            var seen = false
            androidx.compose.runtime.snapshots.Snapshot.observe(readObserver = { seen = true }, block = read)
            return seen
        }
        assertTrue("a tab's size", readsState { m.covered(4) })
        assertTrue("the glass", readsState { m.frame })
        assertTrue("the bold name", readsState { m.boldTab })
    }

    @Test
    fun withoutAnimationsItIsSimplyThere() {
        val off = TabMarkerMotion(4f, liquid = true)
        off.aim(0f, held = false, motion = MotionMode.OFF)
        assertTrue(off.settled)
        assertEquals(0f, off.x, 0f)
        assertEquals(0, off.boldTab)
        val plain = TabMarkerMotion(4f, liquid = true)
        plain.aim(0f, held = false, motion = MotionMode.REDUCED)
        while (!plain.settled) {
            plain.step(tick)
            assertEquals(0f, plain.lightAngle, 0f)
            assertEquals(0f, plain.tail, 0f)
            assertEquals(0.5f, plain.halfWidth, 0.01f)
        }
        assertFalse(plain.x != 0f)
    }

    @Test
    fun theOldGlassSettingBecomesCrystal() {
        assertEquals(BottomBarLook.MATTE, BottomBarLook.of(null, wasMatte = true))
        assertEquals(BottomBarLook.CRYSTAL, BottomBarLook.of(null, wasMatte = false))
        assertEquals(BottomBarLook.LIQUID, BottomBarLook.of("LIQUID", wasMatte = true))
        assertEquals(BottomBarLook.MATTE, BottomBarLook.of("SOMETHING", wasMatte = true))
    }
}
