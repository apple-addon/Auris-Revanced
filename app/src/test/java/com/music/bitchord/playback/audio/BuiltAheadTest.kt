package com.music.bitchord.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BuiltAheadTest {
    private val waiting = ArrayDeque<Runnable>()
    private val built = mutableListOf<Int>()
    private val ahead = BuiltAhead<Int, String>({ waiting += it }) { built += it; "config $it" }
    private fun work() { while (waiting.isNotEmpty()) waiting.removeFirst().run() }

    @Test
    fun `a drag builds only the newest value`() {
        (1..20).forEach { ahead.ask(it) }
        assertNull(ahead.take())
        work()
        assertEquals(listOf(20), built)
        assertEquals("config 20", ahead.take()?.value)
    }

    @Test
    fun `values finished during a drag are used as they come`() {
        ahead.ask(1); work()
        ahead.ask(2)
        val first = ahead.take()!!
        assertEquals("config 1", first.value)
        ahead.done(first)
        assertNull(ahead.take())
        work()
        assertEquals("config 2", ahead.take()?.value)
    }

    @Test
    fun `a refused value is offered again and not rebuilt`() {
        ahead.ask(1); work()
        repeat(3) { ahead.ask(1); work(); assertEquals("config 1", ahead.take()?.value) }
        assertEquals(listOf(1), built)
    }

    @Test
    fun `going back to an earlier value builds it again`() {
        listOf(1, 2, 1).forEach { ahead.ask(it); work(); ahead.done(ahead.take()!!) }
        assertEquals(listOf(1, 2, 1), built)
    }

    @Test
    fun `nothing from before a reset comes through`() {
        ahead.ask(1); work(); ahead.ask(2)
        ahead.forget()
        work()
        assertNull(ahead.take())
    }
}
