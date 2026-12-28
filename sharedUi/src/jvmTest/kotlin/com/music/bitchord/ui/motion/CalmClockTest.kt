package com.music.bitchord.ui.motion

import androidx.compose.runtime.BroadcastFrameClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

class CalmClockTest {
    private val ms = 1_000_000L

    /** What the app is told for pictures shown at [times] (ms), when something moves all the while from the first on. */
    private fun told(vararg times: Double): List<Double> {
        var thread = 0L
        val screen = BroadcastFrameClock()
        val clock = CalmClock(screen) { thread }
        val seen = mutableListOf<Double>()
        runBlocking {
            val job = launch { while (true) clock.withFrameNanos { seen += it / ms.toDouble() } }
            yield()
            for (t in times) {
                thread = (t * ms).toLong()
                screen.sendFrame((t * ms).toLong())
                yield()
            }
            job.cancel()
        }
        return seen
    }

    private fun steps(told: List<Double>) = told.zipWithNext { a, b -> b - a }

    @Test
    fun picturesOnTimeAreToldAsTheyAre() {
        for (step in listOf(8.333, 11.111, 16.667)) {
            val real = DoubleArray(40) { 1_000 + it * step }
            steps(told(*real)).forEach { assertEquals(step, it, 0.01) }
        }
    }

    @Test
    fun aLatePictureIsNoLeap() {
        val real = DoubleArray(20) { 1_000 + it * 8.333 + if (it >= 5) 60.0 else 0.0 }
        val steps = steps(told(*real))
        assertTrue(steps.max() <= 17.01, "a step of ${steps.max()} ms")
        // And everything after it at its own pace again.
        steps.drop(6).forEach { assertEquals(8.333, it, 0.01) }
    }

    @Test
    fun aPhoneThatIsAlwaysSlowIsNotMadeSlower() {
        val steps = steps(told(*DoubleArray(80) { 1_000 + it * 45.0 }))
        assertTrue(steps.sumOf { 45.0 - it } <= 230.0, "held back ${steps.sumOf { 45.0 - it }} ms in all")
        assertEquals(45.0, steps.last(), 6.0)
    }

    @Test
    fun aPauseIsNotALatePicture() {
        var thread = 0L
        val screen = BroadcastFrameClock()
        val clock = CalmClock(screen) { thread }
        val seen = mutableListOf<Long>()
        runBlocking {
            suspend fun picture(at: Long, asked: Long) {
                thread = asked * ms
                launch { clock.withFrameNanos { seen += it / ms } }
                yield()
                thread = at * ms
                screen.sendFrame(at * ms)
                yield()
            }
            picture(at = 1_000, asked = 995)
            picture(at = 6_000, asked = 5_995)
        }
        assertEquals(5_000, seen[1] - seen[0])
    }

    @Test
    fun realTimeCanAlwaysBeWorkedOut() {
        val screen = BroadcastFrameClock()
        val clock = CalmClock(screen) { 0L }
        for (t in listOf(1_000L, 1_008, 1_090, 1_098, 1_160)) assertEquals(t * ms, clock.at(t * ms) + CalmClock.behind)
    }
}
