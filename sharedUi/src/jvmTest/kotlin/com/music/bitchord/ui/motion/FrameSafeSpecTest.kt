package com.music.bitchord.ui.motion

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FrameSafeSpecTest {
    private val ms = 1_000_000L
    private val start = AnimationVector1D(0f)
    private val end = AnimationVector1D(1000f)
    private val still = AnimationVector1D(0f)
    private val plain = spring<Float>(dampingRatio = 1f, stiffness = MotionSpec.PageStiffness)
        .vectorize(Float.VectorConverter)

    private fun plainAt(t: Long) = plain.getValueFromNanos(t, start, end, still).value

    @Test
    fun onTimeFramesRunExactlyAsTheSpring() {
        val safe = frameSafe(spring<Float>(dampingRatio = 1f, stiffness = MotionSpec.PageStiffness))
            .vectorize(Float.VectorConverter)
        // 90 Hz frames.
        for (frame in 0..30) {
            val t = frame * 11 * ms
            assertEquals(plainAt(t), safe.getValueFromNanos(t, start, end, still).value, 0.001f)
        }
    }

    @Test
    fun aLongFrameDoesNotLeapTheSlide() {
        val safe = frameSafe(spring<Float>(dampingRatio = 1f, stiffness = MotionSpec.PageStiffness))
            .vectorize(Float.VectorConverter)
        // The trace's page open: two quick frames, then a 113 ms build frame.
        safe.getValueFromNanos(0, start, end, still)
        safe.getValueFromNanos(11 * ms, start, end, still)
        val afterLong = safe.getValueFromNanos(124 * ms, start, end, still).value
        // Only one capped step on from 11 ms, not the 113 ms the frame took.
        assertEquals(plainAt(45 * ms), afterLong, 0.001f)
        assertTrue(afterLong < plainAt(124 * ms) / 2f)
        // And on from there, a frame at a time.
        assertEquals(plainAt(56 * ms), safe.getValueFromNanos(135 * ms, start, end, still).value, 0.001f)
    }

    @Test
    fun theSlideStillLandsOnItsTarget() {
        val safe = frameSafe(spring<Float>(dampingRatio = 1f, stiffness = MotionSpec.PageStiffness))
            .vectorize(Float.VectorConverter)
        val duration = safe.getDurationNanos(start, end, still)
        assertTrue(duration > plain.getDurationNanos(start, end, still))
        assertEquals(1000f, safe.getValueFromNanos(duration, start, end, still).value, 0.5f)
    }
}
