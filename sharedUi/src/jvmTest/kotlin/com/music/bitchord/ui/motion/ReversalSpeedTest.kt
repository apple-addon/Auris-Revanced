package com.music.bitchord.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

/** What a page's speed is worth when Back turns it round halfway. */
class ReversalSpeedTest {
    private val clock = BroadcastFrameClock()
    private var now = 0L
    private val spec = spring<Float>(dampingRatio = 1f, stiffness = 223.8f, visibilityThreshold = 0.001f)

    private suspend fun frames(count: Int) = repeat(count) {
        repeat(8) { yield() }
        now += 16_666_667L
        clock.sendFrame(now)
        repeat(8) { yield() }
    }

    private class NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun onClear() = Unit
    }

    @Test
    fun aReKeyedEffectLosesTheSpeed() = runBlocking(clock) {
        val recomposer = Recomposer(coroutineContext)
        val running = launch { recomposer.runRecomposeAndApplyChanges() }
        val open = mutableStateOf(true)
        val slide = Animatable(1f)
        val startedWith = mutableListOf<Float>()
        val composition = Composition(NoNodes(), recomposer)
        composition.setContent {
            val isOpen = open.value
            LaunchedEffect(isOpen) {
                startedWith += slide.velocity
                slide.animateTo(if (isOpen) 0f else 1f, spec)
            }
        }
        frames(8)
        val before = slide.velocity
        open.value = false
        Snapshot.sendApplyNotifications()
        frames(3)
        println("re-keyed effect: speed before Back $before, new animation starts at ${startedWith.last()}")
        assertTrue(abs(before) > 1f)
        assertEquals(2, startedWith.size)
        assertEquals(0f, startedWith[1])
        composition.dispose()
        recomposer.cancel()
        running.cancel()
    }

    @Test
    fun aDirectRetargetKeepsTheSpeed() = runBlocking(clock) {
        val slide = Animatable(1f)
        val first = launch { slide.animateTo(0f, spec) }
        frames(8)
        val before = slide.velocity
        var startedWith = 0f
        val second = launch { startedWith = slide.velocity; slide.animateTo(1f, spec) }
        frames(1)
        println("direct animateTo: speed before Back $before, new animation starts at $startedWith")
        assertEquals(before, startedWith)
        assertTrue(abs(before) > 1f)
        first.cancel()
        second.cancel()
    }
}
