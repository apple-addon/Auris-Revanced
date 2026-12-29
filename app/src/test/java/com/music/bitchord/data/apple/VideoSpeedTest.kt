package com.music.bitchord.data.apple

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoSpeedTest {
    private val best = 30_000_000L

    @After
    fun forget() = VideoLine.forgetSpeed()

    @Test
    fun `the first film begins at its best`() = assertEquals(best, VideoLine.startsAt(best, now = 0))

    @Test
    fun `after a slow one the next begins with what the line carries, and never above its best`() {
        VideoLine.measured(5_000_000, now = 0)
        assertEquals(5_000_000, VideoLine.startsAt(best, now = 1_000))
        VideoLine.measured(90_000_000, now = 2_000)
        assertEquals(best, VideoLine.startsAt(best, now = 3_000))
        VideoLine.measured(1, now = 4_000)
        assertEquals(1_500_000, VideoLine.startsAt(best, now = 5_000))
    }

    @Test
    fun `old news and another line say nothing`() {
        VideoLine.measured(5_000_000, now = 0)
        assertEquals(best, VideoLine.startsAt(best, now = 10 * 60_000L))
        VideoLine.measured(5_000_000, now = 0)
        VideoLine.forgetSpeed()
        assertEquals(best, VideoLine.startsAt(best, now = 1))
    }
}
