package com.music.bitchord.ui.reference

import org.junit.Assert.assertEquals
import org.junit.Test

class PawsGraphicBandsTest {
    @Test fun tenBandsMatchPoweramp() {
        assertEquals(
            listOf(31f, 62f, 124f, 249f, 498f, 996f, 1995f, 3993f, 7993f, 16000f),
            PawsGraphicBands.frequencies(10),
        )
        assertEquals(1.5f, PawsGraphicBands.q(10), 0.01f)
    }

    @Test fun rangesFollowCount() {
        assertEquals(60f to 14_000f, PawsGraphicBands.range(5))
        assertEquals(25f to 20_000f, PawsGraphicBands.range(24))
        assertEquals(20_000f, PawsGraphicBands.frequencies(31).last())
        assertEquals(3.33f, PawsGraphicBands.q(32), 0.001f)
    }

    @Test fun customRangeIsClamped() {
        val f = PawsGraphicBands.frequencies(12, customFirstHz = 1, customLastHz = 30_000)
        assertEquals(5f, f.first())
        assertEquals(24_000f, f.last())
    }

    @Test fun sameLayoutKeepsGains() {
        val src = PawsGraphicBands.frequencies(10).mapIndexed { i, f -> PowerampEqBand(f, i.toFloat()) }
        val out = PawsGraphicBands.conform(src, 10)
        assertEquals(src.map { it.gainDb }, out.map { it.gainDb })
    }

    @Test fun resizeInterpolatesGains() {
        val src = PawsGraphicBands.frequencies(10).map { PowerampEqBand(it, 6f) }
        val out = PawsGraphicBands.conform(src, 31)
        assertEquals(31, out.size)
        out.forEach { assertEquals(6f, it.gainDb, 0.001f) }
    }
}

class PawsFrequencyLabelTest {
    @Test fun labelsMatchPoweramp() {
        assertEquals(
            listOf("31", "62", "125", "250", "500", "1K", "2K", "4K", "8K", "16K"),
            PawsGraphicBands.frequencies(10).map { pawsFrequencyLabel(it) },
        )
        assertEquals("1.5K", pawsFrequencyLabel(1480f))
        assertEquals("12.5K", pawsFrequencyLabel(12_600f))
        assertEquals("16", pawsFrequencyLabel(15.874f))
    }
}
