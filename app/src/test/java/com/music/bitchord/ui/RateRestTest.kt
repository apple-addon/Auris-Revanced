package com.music.bitchord.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RateRestTest {
    private var waiting: Pair<Long, Runnable>? = null
    private var scrolling = false
    private val asked = mutableListOf<Boolean>()
    private val rest = RateRest(later = { ms, then -> waiting = then?.let { ms to it } }, busy = { scrolling })
        .also { it.apply = { fast -> asked += fast } }

    private fun timeUp() = waiting!!.also { waiting = null }.second.run()

    @Test
    fun letsGoThreeSecondsAfterTheLastTouchAndAsksAgainOnTheNext() {
        rest.start(wanted = true)
        rest.finger(true)
        assertEquals(null, waiting)
        rest.finger(false)
        assertEquals(3_000L, waiting!!.first)
        timeUp()
        assertTrue(rest.resting)
        rest.finger(true)
        assertFalse(rest.resting)
        assertEquals(listOf(true, false, true), asked)
    }

    @Test
    fun theWindowIsLeftAloneUntilNothingMoves() {
        var woken = 0
        rest.wake = { woken++; true }
        rest.start(wanted = true)
        timeUp()
        rest.finger(true)
        assertEquals("only the light request under the finger", listOf(true, false) to 1, asked to woken)
        rest.finger(false)
        assertEquals(700L, waiting!!.first)
        scrolling = true
        timeUp()
        assertEquals(listOf(true, false), asked)
        scrolling = false
        timeUp()
        assertEquals(listOf(true, false, true), asked)
        assertEquals("three seconds in all", 2_300L, waiting!!.first)
        timeUp()
        assertTrue(rest.resting)
        assertEquals(listOf(true, false, true, false), asked)
    }

    @Test
    fun anotherWindowGetsTheFullRequestAtOnce() {
        rest.wake = { true }
        rest.start(wanted = true)
        timeUp()
        rest.elsewhere(true)
        assertEquals(listOf(true, false, true), asked)
        assertEquals(null, waiting)
    }

    @Test
    fun staysUpWhileAListStillRuns() {
        rest.start(wanted = true)
        scrolling = true
        timeUp()
        assertFalse(rest.resting)
        scrolling = false
        timeUp()
        assertTrue(rest.resting)
    }

    @Test
    fun staysUpWhileAnotherWindowHasTheTouches() {
        rest.start(wanted = true)
        rest.elsewhere(true)
        assertEquals(null, waiting)
        rest.elsewhere(false)
        timeUp()
        assertTrue(rest.resting)
    }

    @Test
    fun doesNothingWhereTheModeIsOff() {
        rest.start(wanted = false)
        rest.finger(true)
        rest.finger(false)
        assertEquals(null, waiting)
        assertFalse(rest.resting)
    }
}
