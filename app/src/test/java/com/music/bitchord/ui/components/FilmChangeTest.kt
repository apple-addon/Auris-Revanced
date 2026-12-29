package com.music.bitchord.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class FilmChangeTest {
    @Test
    fun `it takes over at the frame it waits on`() {
        assertEquals(TakeOver.SOON, TakeOver.of(left = 300, plays = true))
        assertEquals(TakeOver.NOW, TakeOver.of(left = 10, plays = true))
        assertEquals(TakeOver.NOW, TakeOver.of(left = -150, plays = true))
        assertEquals("the film has gone past it", TakeOver.AGAIN, TakeOver.of(left = -400, plays = true))
    }

    @Test
    fun `a film that stands is changed where it stands`() {
        assertEquals(TakeOver.NOW, TakeOver.of(left = 0, plays = false))
        assertEquals("paused only after the tap", TakeOver.AGAIN, TakeOver.of(left = 500, plays = false))
        assertEquals("moved by the viewer meanwhile", TakeOver.AGAIN, TakeOver.of(left = -60_000, plays = false))
        assertEquals(TakeOver.AGAIN, TakeOver.of(left = -60_000, plays = true))
    }

    @Test
    fun `another sound is loaded although the picture has filled the memory`() {
        assertEquals(true, FilmLoad.goesOn(usual = false, bufferedUs = 0, aheadUs = Long.MAX_VALUE))
        assertEquals("the memory is full and nothing is short", false, FilmLoad.goesOn(usual = false, bufferedUs = 20_000_000, aheadUs = Long.MAX_VALUE))
        assertEquals(true, FilmLoad.goesOn(usual = true, bufferedUs = 20_000_000, aheadUs = Long.MAX_VALUE))
        assertEquals("one in waiting stops at its few seconds", false, FilmLoad.goesOn(usual = true, bufferedUs = 9_000_000, aheadUs = FilmLoad.WAITING_US))
    }

    @Test
    fun `a player that stands there already is sent a millisecond beside, or it draws nothing`() {
        assertEquals(5_000L, placeToGo(to = 5_000, there = 4_000))
        assertEquals(4_999L, placeToGo(to = 5_000, there = 5_000))
        assertEquals("the beginning of a film", 1L, placeToGo(to = 0, there = 0))
    }
}
