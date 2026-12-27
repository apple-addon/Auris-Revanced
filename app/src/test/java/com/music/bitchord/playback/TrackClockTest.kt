package com.music.bitchord.playback

import com.music.bitchord.playback.audio.TrackClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackClockTest {
    @Test
    fun `the first sample after a seek counts, not the ones after it`() {
        val clock = TrackClock()
        assertNull(clock.firstMs)
        clock.wrote(TrackClock.RENDERER_START_US + 61_440_000L)
        clock.wrote(TrackClock.RENDERER_START_US + 61_472_000L)
        assertEquals(61_440.0, clock.firstMs!!, 0.001)
        val seeks = clock.flushes
        clock.flushed()
        assertNull(clock.firstMs)
        assertNotEquals(seeks, clock.flushes)
        clock.wrote(TrackClock.RENDERER_START_US + 5_000_000L)
        assertEquals(5_000.0, clock.firstMs!!, 0.001)
    }

    @Test
    fun `what is heard is counted from the track's own stamp`() {
        // Frame 4410 of a 44.1 kHz track was heard at 2.0 s; 30 ms later it is 130 ms into what was handed over.
        assertEquals(10_130.0, TrackClock.at(10_000.0, 4_410, 2_000_000_000L, 2_030_000_000L, 44_100), 0.001)
        // Stamps may lie a little ahead: that frame is about to be heard.
        assertEquals(10_090.0, TrackClock.at(10_000.0, 4_410, 2_000_000_000L, 1_990_000_000L, 44_100), 0.001)
    }

    @Test
    fun `without a track nothing is claimed`() {
        val clock = TrackClock()
        clock.wrote(TrackClock.RENDERER_START_US)
        assertNull(clock.heardMs())
    }
}
