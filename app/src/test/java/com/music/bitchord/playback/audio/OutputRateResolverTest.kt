package com.music.bitchord.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class OutputRateResolverTest {
    private val all = listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000)
    private fun r(track: Int, choice: Int = OutputRateResolver.FOLLOW_TRACK, allowed: List<Int> = all,
                  supported: List<Int>? = null, base: Boolean = false, auto: Int = 0, forced: Boolean = false) =
        OutputRateResolver.resolve(track, choice, forced, allowed, supported, base, auto)

    @Test fun followKeepsAllowedRate() = assertEquals(96_000, r(96_000))
    @Test fun followUpsamplesToNextAllowed() = assertEquals(48_000, r(44_100, allowed = listOf(48_000, 96_000)))
    @Test fun baseRatePrefersFamilyMultiple() =
        assertEquals(88_200, r(44_100, allowed = listOf(48_000, 88_200, 96_000), base = true))
    @Test fun respectsDeviceSupport() = assertEquals(96_000, r(88_200, supported = listOf(48_000, 96_000, 192_000)))
    @Test fun aboveAllDownsamplesToHighest() = assertEquals(192_000, r(384_000))
    @Test fun aSongIsNeverTurnedDownToTheListWhenTheWholeAppFollows() {
        assertEquals(96_000, r(96_000, choice = 0, allowed = listOf(44_100, 48_000), forced = true))
        assertEquals(192_000, r(192_000, allowed = listOf(44_100, 48_000), forced = true))
        // A DAC says itself what it takes.
        assertEquals(96_000, r(192_000, supported = listOf(48_000, 96_000), forced = true))
    }
    @Test fun fixedAndAuto() {
        assertEquals(48_000, r(44_100, choice = 48_000))
        assertEquals(44_100, r(44_100, choice = 0))
        assertEquals(96_000, r(44_100, choice = 0, auto = 96_000))
        assertEquals(44_100, r(44_100, choice = 48_000, forced = true))
    }
}
