package com.music.bitchord.data.account

import com.music.bitchord.data.account.TurnKeeper.Answer
import com.music.bitchord.data.account.TurnKeeper.Source
import com.music.bitchord.data.account.TurnKeeper.Taken
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phones of one account and a server that keeps the turn as ours does (places.py), in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class TurnKeeperTest {
    private class Server {
        var by = ""
        val lost = mutableSetOf<String>()
        val taken = mutableMapOf<String, Long>()
        var asks = 0
        var way = 80L
        var down = false
        var hasty = false

        suspend fun ask(who: String): Answer {
            asks++
            delay(way)
            if (down) return Answer.FAILED
            if (hasty) return Answer.MINE
            repeat(62) {
                if (by != who && who in lost) { delay(way); return Answer.THEIRS }
                delay(400)
            }
            return Answer.MINE
        }

        suspend fun take(who: String, now: Long): Taken {
            delay(way)
            if (down) return Taken.Failed
            if (by != who) {
                taken[who]?.let { if (now - it < 15_000) return Taken.Wait(((15_000 - (now - it)) / 1000).toInt() + 1) }
                taken[who] = now
                if (by.isNotEmpty()) lost += by
                by = who
            }
            lost -= who
            delay(way)
            return Taken.Done
        }
    }

    private inner class Phone(val test: TestScope, val server: Server, val name: String) {
        var sounds = false
        var stopped = 0
        val turn: TurnKeeper = TurnKeeper(
            scope = test.backgroundScope,
            ask = { server.ask(name) },
            take = { server.take(name, test.currentTime) },
            stop = { stopped++; sound(false) },
            now = { test.currentTime },
        )

        fun press() { turn.pressed(Source.MUSIC); sound(true) }
        fun sound(on: Boolean) { sounds = on; turn.playing(Source.MUSIC, on) }
    }

    private fun TestScope.wait(ms: Long) { advanceTimeBy(ms); runCurrent() }

    @Test
    fun `whoever presses play has it and the other one stops within a second`() = runTest {
        val server = Server(); val a = Phone(this, server, "a"); val b = Phone(this, server, "b")
        a.press(); wait(120_000)
        assertTrue(a.sounds)
        b.press(); wait(1_000)
        assertFalse(a.sounds); assertTrue(a.turn.question.value)
        wait(300_000)
        assertTrue(b.sounds); assertFalse(b.turn.question.value); assertEquals(1, a.stopped)
        // Switch: this one sounds at once, the other one stops and may switch back in turn.
        a.press()
        assertTrue(a.sounds); assertFalse(a.turn.question.value)
        wait(1_000)
        assertFalse(b.sounds); assertTrue(b.turn.question.value)
        wait(300_000)
        assertTrue(a.sounds); assertEquals(0, b.stopped - 1)
    }

    @Test
    fun `play after a pause during which the other one played is no loss, on a slow line too`() = runTest {
        for (way in listOf(20L, 700L, 2_000L)) {
            val server = Server().apply { this.way = way }
            val a = Phone(this, server, "a"); val b = Phone(this, server, "b")
            a.press(); wait(60_000); a.sound(false); wait(60_000)
            b.press(); wait(60_000)
            a.press(); wait(60_000)
            assertTrue("way $way", a.sounds); assertFalse("way $way", a.turn.question.value); assertEquals(0, a.stopped)
            assertFalse("way $way", b.sounds)
        }
    }

    @Test
    fun `switching to and fro quickly ends with one of them, and the wait of the server is kept by itself`() = runTest {
        val server = Server(); val a = Phone(this, server, "a"); val b = Phone(this, server, "b")
        a.press(); wait(2_000); b.press(); wait(2_000); a.press()
        assertTrue("it goes on at once, whatever the server says", a.sounds)
        wait(40_000)
        assertTrue(a.sounds); assertFalse(b.sounds); assertEquals("a", server.by)
    }

    @Test
    fun `paused while the turn is waited for, it is not taken from the other one later`() = runTest {
        val server = Server(); val a = Phone(this, server, "a"); val b = Phone(this, server, "b")
        a.press(); wait(1_000); b.press(); wait(1_000)
        a.press(); wait(500)
        a.sound(false); wait(60_000)
        assertTrue(b.sounds); assertEquals("b", server.by)
    }

    @Test
    fun `nothing is asked while nothing sounds`() = runTest {
        val server = Server(); val a = Phone(this, server, "a")
        a.press(); wait(30_000); a.sound(false); wait(30_000)
        val asks = server.asks
        wait(3_600_000)
        assertEquals(asks, server.asks)
        assertFalse(a.turn.here)
    }

    @Test
    fun `a server that answers at once or not at all is not asked without end`() = runTest {
        val hasty = Server().apply { hasty = true }
        Phone(this, hasty, "a").press(); wait(600_000)
        assertTrue("${hasty.asks} in ten minutes", hasty.asks in 5..12)
        val down = Server().apply { down = true }
        val b = Phone(this, down, "b"); b.press(); wait(600_000)
        assertTrue("${down.asks} in ten minutes", down.asks in 5..16)
        assertTrue("no answer is no reason to stop", b.sounds)
    }

    @Test
    fun `another way to the internet asks anew`() = runTest {
        val server = Server(); val a = Phone(this, server, "a")
        a.press(); wait(5_000)
        val asks = server.asks
        a.turn.networkChanged(); wait(500)
        assertEquals(asks + 1, server.asks)
        a.sound(false); a.turn.networkChanged(); wait(60_000)
        assertEquals("not while paused", asks + 1, server.asks)
    }

    @Test
    fun `a refused song stops it, but not right after a press`() = runTest {
        val server = Server(); val a = Phone(this, server, "a")
        a.press(); wait(1_000); a.turn.refused()
        assertTrue(a.sounds)
        wait(20_000); a.turn.refused()
        assertFalse(a.sounds); assertTrue(a.turn.question.value); assertTrue(a.turn.isLost)
        a.turn.refused(); assertEquals(1, a.stopped)
    }

    @Test
    fun `refused while nothing sounds is nothing to ask about`() = runTest {
        val a = Phone(this, Server(), "a")
        a.turn.refused()
        assertFalse(a.turn.question.value); assertFalse(a.turn.isLost)
    }

    @Test
    fun `put away it stays paused, and the fade of the pause does not count as playing`() = runTest {
        val server = Server(); val a = Phone(this, server, "a"); val b = Phone(this, server, "b")
        a.press(); wait(5_000); b.press(); wait(700)
        a.turn.playing(Source.MUSIC, true)
        assertTrue(a.turn.isLost)
        a.turn.putAway(); wait(600_000)
        assertFalse(a.turn.question.value); assertFalse(a.sounds); assertTrue(b.sounds)
        a.press(); wait(1_000)
        assertTrue(a.sounds); assertFalse(b.sounds)
    }

    @Test
    fun `the question waits for the app to be opened, ten minutes at most`() = runTest {
        for ((after, asked) in listOf(9 * 60_000L to true, 11 * 60_000L to false)) {
            val server = Server(); val a = Phone(this, server, "a"); val b = Phone(this, server, "b")
            a.press(); wait(5_000); b.press(); wait(after)
            a.turn.appOpened()
            assertEquals(asked, a.turn.question.value)
            assertFalse(a.sounds)
            b.sound(false)
        }
    }

    @Test
    fun `next pressed while it plays here changes nothing for this phone`() = runTest {
        val server = Server(); val a = Phone(this, server, "a")
        a.press(); wait(20_000)
        repeat(8) { a.turn.pressed(Source.MUSIC); wait(200) }
        wait(120_000)
        assertTrue(a.sounds); assertFalse(a.turn.question.value); assertEquals(0, a.stopped)
    }

    @Test
    fun `a song that begins by itself asks but does not take`() = runTest {
        val server = Server(); val a = Phone(this, server, "a"); val b = Phone(this, server, "b")
        b.press(); wait(5_000)
        a.sound(true); wait(60_000)
        assertEquals("b", server.by); assertTrue(b.sounds)
    }

    @Test
    fun `what sounded last is what goes on`() = runTest {
        val a = Phone(this, Server(), "a")
        a.turn.pressed(Source.VIDEO); a.turn.playing(Source.VIDEO, true); wait(20_000)
        a.turn.refused()
        assertEquals(Source.VIDEO, a.turn.last)
    }
}
