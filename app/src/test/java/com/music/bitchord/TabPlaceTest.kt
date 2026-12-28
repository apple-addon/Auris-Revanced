package com.music.bitchord

import androidx.compose.runtime.BroadcastFrameClock
import com.music.bitchord.data.settings.MotionMode
import com.music.bitchord.ui.motion.MotionSpec
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tabs tapped faster than a page can settle: nothing may jump. */
class TabPlaceTest {
    private val clock = BroadcastFrameClock()
    private var now = 0L

    private suspend fun frame() {
        repeat(8) { yield() }
        now += 16_666_667L
        clock.sendFrame(now)
        repeat(8) { yield() }
    }

    @Test
    fun aTabComesFromItsSideAndTheOneThatGoesStaysWhereItIs() {
        val coming = TabPlace().apply { come(1f) }
        assertEquals(1000f / 14f, coming.shift(1000f), 0.01f)
        assertEquals(0f, coming.strength(), 0f)
        val leaving = TabPlace().apply { jump(0f) }
        assertEquals(1f, leaving.strength(), 0f)
        assertEquals(-1f, leaving.leave(-1f), 0f)
        // Nothing leaves through the side of the screen (user, 2026-12-29): it only fades.
        leaving.jump(-1f)
        assertEquals(0f, leaving.shift(1000f), 0f)
        assertEquals(0f, leaving.strength(), 0f)
    }

    @Test
    fun aTapInMidChangeOnlyChangesWhereTheTabsAreHeading() = runBlocking(clock) {
        val spec = MotionSpec.tab(MotionMode.FULL)
        val home = TabPlace().apply { jump(0f) }
        val radio = TabPlace().apply { come(1f) }
        val away = home.leave(-1f)
        launch { home.moveTo(away, spec) }
        launch { radio.moveTo(0f, spec) }
        repeat(6) { frame() }
        // Back to Home while Radio is still arriving. The one that goes is gone in the first third of its
        // way, so a slow phone's frame may take a good part of it: the same limit as a page's.
        var lastHome = home.strength() to home.shift(1000f)
        var lastRadio = radio.strength() to radio.shift(1000f)
        home.come(-1f)
        val back = radio.leave(1f)
        assertEquals("it goes back the way it came", 1f, back, 0f)
        launch { home.moveTo(0f, spec) }
        launch { radio.moveTo(back, spec) }
        repeat(80) {
            frame()
            val h = home.strength() to home.shift(1000f)
            val r = radio.strength() to radio.shift(1000f)
            assertTrue("home strength ${lastHome.first} > ${h.first}", abs(h.first - lastHome.first) < 0.45f)
            assertTrue("radio strength ${lastRadio.first} > ${r.first}", abs(r.first - lastRadio.first) < 0.45f)
            assertTrue(abs(h.second - lastHome.second) < 30f && abs(r.second - lastRadio.second) < 30f)
            lastHome = h
            lastRadio = r
        }
        assertEquals(0f, home.value, 0f)
        assertEquals(1f, home.strength(), 0f)
        assertTrue(!radio.visible)
        assertEquals(0f, radio.strength(), 0f)
    }
}
