package com.music.bitchord.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** The figures of Apple's artist header on a 1080 px, 2.8125 density phone. */
class HeaderReflectionTest {
    @Test
    fun blurStartsWhereApplesCircleMeetsTheSides() {
        assertEquals(820.9f, HeaderReflectionGeometry.top(1080f, 1080f), 0.5f)
    }

    @Test
    fun strengthFollowsApplesStops() {
        assertEquals(0f, HeaderReflectionGeometry.strength(0.4f), 1e-4f)
        assertEquals(0.0625f, HeaderReflectionGeometry.strength(0.5f), 1e-4f)
        assertEquals(0.4f, HeaderReflectionGeometry.strength(0.75f), 1e-4f)
        assertEquals(0.625f, HeaderReflectionGeometry.strength(2f), 1e-4f)
    }

    @Test
    fun theWidestBlurStaysWithinTheShadersLimit() {
        val s = HeaderReflectionGeometry.inputScale(1080f, 1080f, 2.8125f)
        val widest = HeaderReflectionGeometry.strength(kotlin.math.hypot(270f, 1404f) / 2160f) * 339.2f * 2.8125f
        assertEquals(150f, widest * s, 0.5f)
        assertEquals(0.5f, HeaderReflectionGeometry.inputScale(1440f, 1440f, 4f), 1e-3f)
    }
}
