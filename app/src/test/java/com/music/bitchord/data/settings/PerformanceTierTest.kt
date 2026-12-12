package com.music.bitchord.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class PerformanceTierTest {
    private val gib = 1024L * 1024 * 1024

    @Test
    fun `screen rate picks the tier on capable hardware`() {
        assertEquals(PerformanceTier.LIGHT, PerformanceTier.recommended(60, 8 * gib, false, 33))
        assertEquals(PerformanceTier.BALANCED, PerformanceTier.recommended(90, 8 * gib, false, 33))
        assertEquals(PerformanceTier.FULL, PerformanceTier.recommended(120, 8 * gib, false, 33))
        assertEquals(PerformanceTier.FULL, PerformanceTier.recommended(144, 12 * gib, false, 0))
    }

    @Test
    fun `a budget chip behind a fast screen gets the light tier`() {
        // Snapdragon 680 (2.4 GHz) with a 90 Hz panel and 6 GB, and the same
        // phone as measured (5.4 GiB, where the memory rule also applies).
        assertEquals(PerformanceTier.LIGHT, PerformanceTier.recommended(90, 6 * gib, false, 0, 2_400_000))
        assertEquals(PerformanceTier.LIGHT, PerformanceTier.recommended(90, 5_843_251_200L, false, 0, 2_400_000))
        // Exynos 2400e (3.1 GHz) with 120 Hz.
        assertEquals(PerformanceTier.FULL, PerformanceTier.recommended(120, 8 * gib, false, 0, 3_110_000))
        // A mid-range 2.8 GHz chip at 120 Hz.
        assertEquals(PerformanceTier.BALANCED, PerformanceTier.recommended(120, 8 * gib, false, 0, 2_800_000))
    }

    @Test
    fun `weak hardware caps a fast screen`() {
        assertEquals(PerformanceTier.BALANCED, PerformanceTier.recommended(120, 4 * gib, false, 0))
        assertEquals(PerformanceTier.LIGHT, PerformanceTier.recommended(120, 3 * gib, false, 0))
        assertEquals(PerformanceTier.LIGHT, PerformanceTier.recommended(120, 8 * gib, true, 33))
    }
}
