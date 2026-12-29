package com.music.bitchord.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class ButtonStartTest {
    private var now = 0L
    private val due = mutableListOf<Pair<Long, () -> Unit>>()
    private val seen = mutableListOf<String>()
    private var media3 = false
    private var plays = false
    private var allowed = true
    private var ours = false

    private val start = ButtonStart(
        inFront = { media3 || ours },
        plays = { plays },
        show = { allowed.also { if (it) { ours = true; seen += "show $now" } } },
        hide = { ours = false; seen += "hide $now" },
        later = { ms, what -> due += (now + ms) to what },
    )

    private fun until(end: Long, each: () -> Unit = {}) {
        while (true) {
            val next = due.minByOrNull { it.first }?.takeIf { it.first <= end } ?: break
            due.remove(next)
            now = next.first
            each()
            next.second()
        }
        now = end
    }

    @Test
    fun `pause with nothing playing is shown and gone at once`() {
        start.pressed(play = false)
        start.pressed(play = false) // the way up of the same press
        until(10_000)
        assertEquals(listOf("show 300", "hide 300"), seen)
    }

    @Test
    fun `play that starts by itself shows nothing extra`() {
        start.pressed(play = true)
        media3 = true
        plays = true
        until(30_000)
        assertEquals(emptyList<String>(), seen)
    }

    @Test
    fun `play that takes long is held until the music is there, and then left to Media3`() {
        start.pressed(play = true)
        until(30_000) { if (now >= 12_000) { plays = true } }
        assertEquals(listOf("show 300"), seen)
    }

    @Test
    fun `play that finds nothing ends`() {
        start.pressed(play = true)
        until(60_000)
        assertEquals(listOf("show 300", "hide 20300"), seen)
    }

    @Test
    fun `pause while play is still looking ends it`() {
        start.pressed(play = true)
        until(5_000)
        start.pressed(play = false)
        until(60_000)
        assertEquals(listOf("show 300", "hide 5300"), seen)
    }

    @Test
    fun `nothing is asked of a service in the foreground, or of one that is gone`() {
        media3 = true
        start.pressed(play = true)
        media3 = false // it was playing and pauses now
        until(30_000)
        start.pressed(play = false)
        start.gone()
        until(60_000)
        assertEquals(emptyList<String>(), seen)
    }

    @Test
    fun `not allowed now is no crash`() {
        allowed = false
        start.pressed(play = true)
        until(60_000)
        assertEquals(emptyList<String>(), seen)
    }
}
