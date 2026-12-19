package com.music.bitchord.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveBitrateMeterTest {
    private val base = 1_000_000_000_000L

    /** 100 ms packets: 12 500 bytes is 1000 kbps. */
    private fun LiveBitrateMeter.feed(fromMs: Long, toMs: Long, bytes: Int) {
        for (ms in fromMs until toMs step 100) onPacket(base + ms * 1000, bytes)
    }

    private fun LiveBitrateMeter.at(ms: Long): Int? {
        onPlayhead(base + ms * 1000)
        return kbps()
    }

    @Test
    fun `nothing decoded is no figure`() {
        val meter = LiveBitrateMeter()
        assertNull(meter.kbps())
        assertNull(meter.at(0))
    }

    @Test
    fun `follows the second being heard, not what is decoded ahead`() {
        val meter = LiveBitrateMeter()
        meter.feed(0, 3_000, 12_500)
        meter.feed(3_000, 6_000, 25_000)
        assertEquals(1000, meter.at(0))
        assertEquals(1000, meter.at(2_500))
        assertEquals(1500, meter.at(3_500))
        assertEquals(2000, meter.at(4_500))
    }

    @Test
    fun `a seek back starts again`() {
        val meter = LiveBitrateMeter()
        meter.feed(10_000, 12_000, 12_500)
        assertEquals(1000, meter.at(11_500))
        meter.feed(2_000, 4_000, 25_000)
        assertEquals(2000, meter.at(3_500))
    }

    @Test
    fun `a seek forward does not count the gap`() {
        val meter = LiveBitrateMeter()
        meter.feed(0, 2_000, 12_500)
        meter.at(1_500)
        meter.feed(60_000, 62_000, 25_000)
        assertEquals(2000, meter.at(61_500))
    }

    @Test
    fun `long play stays within its memory`() {
        val meter = LiveBitrateMeter()
        for (second in 0L until 2_000L) {
            meter.feed(second * 1_000, (second + 1) * 1_000, 12_500)
            meter.at(second * 1_000)
        }
        assertEquals(1000, meter.kbps())
    }
}
