package com.music.bitchord.ui.components

import androidx.compose.runtime.BroadcastFrameClock
import com.music.bitchord.ui.components.backdrop.catalog.utils.DampedDragAnimation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The glass under the tabs is in its new slot, and flat again, by the time the page has changed. */
@OptIn(ExperimentalCoroutinesApi::class)
class TabGlassTimingTest {
    private val clock = BroadcastFrameClock()
    private var at = 0L

    private fun TestScope.glass(scope: CoroutineScope, classic: Boolean = false) = DampedDragAnimation(
        animationScope = scope,
        initialValue = 0f,
        valueRange = 0f..4f,
        visibilityThreshold = 0.001f,
        initialScale = 1f,
        pressedScale = 78f / 56f,
        classic = classic,
        onDragStarted = {},
        onDragStopped = {},
        onDrag = { _, _ -> },
    )

    private fun TestScope.play(ms: Int, each: () -> Unit = {}) = repeat((ms / 8.33f).toInt()) {
        runCurrent()
        at += 8_333_333L
        clock.sendFrame(at)
        runCurrent()
        each()
    }

    @Test
    fun aTapFourTabsAwayIsOverInAQuarterOfASecond() = runTest {
        val scope = CoroutineScope(coroutineContext + clock + Job())
        val glass = glass(scope)
        var peak = 0f
        glass.animateToValue(4f)
        play(250) { peak = maxOf(peak, glass.pressProgress) }
        assertTrue("it still comes out as glass, $peak", peak > 0.5f)
        assertEquals(4f, glass.value, 0.02f)
        assertEquals("flat", 0f, glass.pressProgress, 0.05f)
        assertEquals("its own size", 1f, glass.scaleX, 0.02f)
        scope.cancel()
    }

    @Test
    fun aSecondTapOnTheWayLeavesNothingSwollen() = runTest {
        val scope = CoroutineScope(coroutineContext + clock + Job())
        val glass = glass(scope)
        glass.animateToValue(3f)
        play(50)
        glass.animateToValue(1f)
        play(300)
        assertEquals(1f, glass.value, 0.02f)
        assertEquals(0f, glass.pressProgress, 0.05f)
        assertEquals(1f, glass.scaleY, 0.02f)
        scope.cancel()
    }

    /** The Classic bar has the pace it had before 24 December (user, 2026-12-26). */
    @Test
    fun theClassicOvalIsStillOutWhenTheQuickOneIsFlat() = runTest {
        val scope = CoroutineScope(coroutineContext + clock + Job())
        val glass = glass(scope, classic = true)
        glass.animateToValue(4f)
        play(250)
        assertTrue("still raised, ${glass.pressProgress}", glass.pressProgress > 0.5f)
        play(900)
        assertEquals(4f, glass.value, 0.01f)
        assertEquals("flat", 0f, glass.pressProgress, 0.02f)
        assertEquals("its own size", 1f, glass.scaleX, 0.02f)
        scope.cancel()
    }
}
