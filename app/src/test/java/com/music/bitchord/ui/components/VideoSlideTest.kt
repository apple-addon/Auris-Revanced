package com.music.bitchord.ui.components

import androidx.compose.runtime.BroadcastFrameClock
import com.music.bitchord.data.settings.MotionMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A video's page comes up out of the bar and goes back into it, as the music player does. */
class VideoSlideTest {
    private val clock = BroadcastFrameClock()
    private var now = 0L
    private var folded = 0

    private suspend fun frames(count: Int) = repeat(count) {
        repeat(8) { yield() }
        now += 8_333_333L
        clock.sendFrame(now)
        repeat(8) { yield() }
    }

    private fun slide(scope: CoroutineScope, fromBar: Boolean, mode: MotionMode = MotionMode.entries.first { it != MotionMode.OFF }) =
        VideoSlide(scope, mode, fromBar) { folded++ }

    @Test
    fun `it rises from the bar without a leap and folds once`() = runBlocking(clock) {
        val slide = slide(CoroutineScope(coroutineContext), fromBar = true)
        assertEquals(1f, slide.down, 0f)
        slide.rise()
        var before = slide.down
        repeat(200) {
            frames(1)
            assertTrue("one way only", slide.down <= before)
            assertTrue("no leap: $before > ${slide.down}", before - slide.down < 0.07f)
            before = slide.down
        }
        assertEquals(0f, slide.down, 0f)
        slide.fold()
        slide.fold()
        frames(200)
        assertEquals(1f, slide.down, 0f)
        assertEquals("told once", 1, folded)
    }

    @Test
    fun `from full screen it is there at once, and a small pull springs back`() = runBlocking(clock) {
        val slide = slide(CoroutineScope(coroutineContext), fromBar = false)
        assertEquals(0f, slide.down, 0f)
        slide.drag(0.1f)
        slide.letGo(0f)
        frames(200)
        assertEquals(0f, slide.down, 0f)
        assertEquals(0, folded)
        slide.drag(0.3f)
        slide.letGo(0f)
        frames(200)
        assertEquals(1, folded)
    }

    @Test
    fun `with movements off it is simply there and gone`() = runBlocking(clock) {
        val slide = slide(CoroutineScope(coroutineContext), fromBar = true, mode = MotionMode.OFF)
        slide.rise()
        frames(2)
        assertEquals(0f, slide.down, 0f)
        slide.fold()
        frames(2)
        assertEquals(1, folded)
    }
}
