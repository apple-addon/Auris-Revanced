package com.music.bitchord.data.stats

import com.music.bitchord.ui.replay.MilestoneKind
import com.music.bitchord.ui.replay.milestone
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplayBarsTest {
    private val today = LocalDate.of(2026, 12, 28)
    private val days = mapOf("2025-11-30" to 5L, "2026-02-01" to 7L, "2026-12-01" to 10L, "2026-12-28" to 20L)

    @Test
    fun `a month has all its days`() {
        val bars = replayBars(ReplayPeriod.THIS_MONTH, days, today)
        assertEquals(31, bars.size)
        assertEquals(listOf(10L, 20L), bars.map { it.ms }.filter { it > 0 })
        assertEquals("2026-12-28", bars[27].key)
    }

    @Test
    fun `a year has its twelve months, and nothing of the year before`() {
        val bars = replayBars(ReplayPeriod.THIS_YEAR, days, today)
        assertEquals(12, bars.size)
        assertEquals(37L, bars.sumOf { it.ms })
        assertEquals(30L, bars.last().ms)
    }

    @Test
    fun `all time begins with the first month, is never one lonely bar and never longer than two years`() {
        assertEquals("2025-11", replayBars(ReplayPeriod.ALL_TIME, days, today).first().key)
        assertEquals(6, replayBars(ReplayPeriod.ALL_TIME, mapOf("2026-11-01" to 1L, "2026-12-01" to 1L), today).size)
        assertEquals(6, replayBars(ReplayPeriod.ALL_TIME, emptyMap(), today).size)
        assertEquals(24, replayBars(ReplayPeriod.ALL_TIME, mapOf("2019-01-01" to 1L, "2026-12-01" to 1L), today).size)
    }

    @Test
    fun `music in one month only is shown day by day`() {
        val year = replayBars(ReplayPeriod.THIS_YEAR, mapOf("2025-12-31" to 9L, "2026-02-03" to 4L, "2026-02-04" to 0L), today)
        assertEquals(28, year.size)
        assertEquals("2026-02-03", year.single { it.ms > 0 }.key)
        assertEquals(31, replayBars(ReplayPeriod.ALL_TIME, mapOf("2026-12-02" to 4L), today).size)
    }

    @Test
    fun `the longest run of days, over the end of a month too`() {
        assertEquals(0, longestRun(emptyList()))
        assertEquals(3, longestRun(listOf("2026-12-01", "2026-11-30", "2026-12-02", "2026-12-05", "not a day")))
    }

    @Test
    fun `milestones count from the last one reached to the next`() {
        milestone(MilestoneKind.MINUTES, 121).let { assertEquals(100L, it.reached); assertEquals(500L, it.next); assertEquals(0.0525f, it.progress, 0.0001f) }
        milestone(MilestoneKind.SONGS, 3).let { assertNull(it.reached); assertEquals(25L, it.next); assertEquals(0.12f, it.progress, 0.0001f) }
        milestone(MilestoneKind.ARTISTS, 5_000).let { assertNull(it.next); assertEquals(1f, it.progress, 0f) }
    }
}
