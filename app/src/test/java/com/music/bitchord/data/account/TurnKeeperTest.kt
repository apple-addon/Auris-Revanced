package com.music.bitchord.data.account

import com.music.bitchord.data.account.TurnKeeper.Answer
import com.music.bitchord.data.account.TurnKeeper.Instead
import com.music.bitchord.data.account.TurnKeeper.Source
import com.music.bitchord.data.account.TurnKeeper.Taken
import org.junit.Assert.assertNull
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

/** The phones of one account and a server that lets three of them play, in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class TurnKeeperTest {
    private class Server(private val test: TestScope) {
        val playing = LinkedHashSet<String>()
        val stoppedBy = mutableMapOf<String, String>()
        val moved = mutableSetOf<String>()
        var at = "home"
        var asks = 0
        var presses = 0
        var way = 80L
        var down = false
        var hasty = false

        fun list() = playing.map { PlayingDevice(it, "Phone $it", "Appix") }

        suspend fun ask(who: String, place: String): Answer {
            asks++
            delay(way)
            if (down) return Answer.Failed
            if (hasty) return Answer.Mine
            var over = false
            try {
                if (who !in playing && who !in stoppedBy && who !in moved) {
                    if (playing.isNotEmpty() && place != at) { over = true; return Answer.Theirs(TurnQuestion.Elsewhere) }
                    if (playing.size >= 3) { over = true; return Answer.Theirs(TurnQuestion.Full(list())) }
                    playing += who
                }
                repeat(250) {
                    stoppedBy.remove(who)?.let { by -> over = true; delay(way); return Answer.Theirs(TurnQuestion.Over("Phone $by")) }
                    if (moved.remove(who)) { over = true; delay(way); return Answer.Theirs(TurnQuestion.Moved) }
                    delay(100)
                }
                over = true
                return Answer.Mine
            } finally {
                // The question was closed: this phone does not play any more.
                if (!over) playing -= who
            }
        }

        suspend fun press(who: String, instead: Instead?, place: String): Taken {
            presses++
            delay(way)
            if (down) return Taken.Failed
            val said = when {
                instead == Instead.OtherPlace -> { moved += playing; playing.clear(); at = place; playing += who; Taken.Done }
                playing.isNotEmpty() && place != at -> Taken.Refused(TurnQuestion.Elsewhere)
                instead is Instead.Device && instead.id !in playing -> Taken.Refused(TurnQuestion.Full(list(), again = true))
                instead is Instead.Device -> { playing -= instead.id; stoppedBy[instead.id] = who; playing += who; Taken.Done }
                who in playing || playing.size < 3 -> { at = place; playing += who; stoppedBy.remove(who); moved.remove(who); Taken.Done }
                else -> Taken.Refused(TurnQuestion.Full(list()))
            }
            delay(way)
            return said
        }
    }

    private inner class Phone(val test: TestScope, val server: Server, val name: String, val place: String = "home") {
        var sounds = false
        var stopped = 0
        val turn: TurnKeeper = TurnKeeper(
            scope = test.backgroundScope,
            ask = { server.ask(name, place) },
            take = { server.press(name, it, place) },
            stop = { _, _ -> stopped++; sound(false) },
            now = { test.currentTime },
        )
        val asked get() = turn.question.value

        fun press() { turn.pressed(Source.MUSIC); sound(true) }
        fun stopInstead(other: String) { turn.pressedInstead(Instead.Device(other)); press() }
        fun switch() { turn.pressedInstead(Instead.OtherPlace); press() }
        fun sound(on: Boolean) { sounds = on; turn.playing(Source.MUSIC, on) }
    }

    private fun TestScope.wait(ms: Long) { advanceTimeBy(ms); runCurrent() }

    private fun TestScope.home(count: Int, way: Long = 80L): Pair<Server, List<Phone>> {
        val server = Server(this).apply { this.way = way }
        return server to ('a' until 'a' + count).map { Phone(this, server, it.toString()) }
    }

    @Test
    fun `three play beside each other and the fourth is shown them`() = runTest {
        val (server, phones) = home(4); val (a, b, c, d) = phones
        listOf(a, b, c).forEach { it.press(); wait(1_000) }
        wait(600_000)
        d.press(); wait(400)
        assertFalse("no room, so it is quiet", d.sounds)
        assertEquals(TurnQuestion.Full(server.list()), d.asked)
        assertEquals(listOf("a", "b", "c"), (d.asked as TurnQuestion.Full).playing.map { it.id })
        wait(600_000)
        assertTrue(listOf(a, b, c).all { it.sounds && it.asked == null && it.stopped == 0 })
    }

    @Test
    fun `stopping one plays here at once, and that one is told who plays now`() = runTest {
        for (way in listOf(20L, 300L, 1_500L)) {
            val (server, phones) = home(4, way); val (a, b, c, d) = phones
            listOf(a, b, c).forEach { it.press(); wait(5_000) }
            d.press(); wait(2 * way + 200)
            d.stopInstead("b")
            assertTrue("in the same moment, way $way", d.sounds); assertNull(d.asked)
            wait(3 * way + 300)
            assertFalse(b.sounds); assertEquals(TurnQuestion.Over("Phone d"), b.asked)
            wait(120_000)
            assertTrue(a.sounds && c.sounds && d.sounds); assertEquals(setOf("a", "c", "d"), server.playing)
            // Its play, next or the same song again: the three are shown there as well.
            b.press(); wait(3 * way + 300)
            assertFalse(b.sounds); assertEquals(setOf("a", "c", "d"), (b.asked as TurnQuestion.Full).playing.map { it.id }.toSet())
        }
    }

    @Test
    fun `on another network play is asked first, and switching stops everything there`() = runTest {
        val (server, phones) = home(3); val (a, b, c) = phones
        listOf(a, b, c).forEach { it.press(); wait(1_000) }
        val far = Phone(this, server, "x", place = "office")
        far.press(); wait(500)
        assertFalse(far.sounds); assertEquals(TurnQuestion.Elsewhere, far.asked)
        assertTrue(a.sounds && b.sounds && c.sounds)
        far.switch()
        assertTrue("in the same moment", far.sounds)
        wait(1_000)
        for (one in listOf(a, b, c)) { assertFalse(one.sounds); assertEquals(TurnQuestion.Moved, one.asked) }
        wait(120_000)
        assertTrue(far.sounds)
        // At home again: the same question there, and the way back.
        a.press(); wait(500)
        assertFalse(a.sounds); assertEquals(TurnQuestion.Elsewhere, a.asked)
        a.switch(); wait(1_000)
        assertTrue(a.sounds); assertFalse(far.sounds); assertEquals(TurnQuestion.Moved, far.asked)
    }

    @Test
    fun `a pause makes room, and a press takes it`() = runTest {
        val (_, phones) = home(4); val (a, b, c, d) = phones
        listOf(a, b, c).forEach { it.press(); wait(1_000) }
        d.press(); wait(1_000); assertFalse(d.sounds)
        a.sound(false); wait(200)
        d.press(); wait(60_000)
        assertTrue(d.sounds); assertNull(d.asked)
        // And the one that paused is the fourth now.
        a.press(); wait(1_000)
        assertFalse(a.sounds); assertTrue(a.asked is TurnQuestion.Full)
        assertTrue(b.sounds && c.sounds)
    }

    @Test
    fun `the chosen one had stopped by itself and somebody else is there now`() = runTest {
        val (_, phones) = home(5); val (a, b, c, d, e) = phones
        listOf(a, b, c).forEach { it.press(); wait(1_000) }
        d.press(); wait(1_000)
        a.sound(false); wait(200); e.press(); wait(1_000)
        d.stopInstead("a"); wait(1_000)
        assertFalse(d.sounds)
        val again = d.asked as TurnQuestion.Full
        assertTrue(again.again); assertEquals(setOf("b", "c", "e"), again.playing.map { it.id }.toSet())
        assertTrue(b.sounds && c.sounds && e.sounds)
    }

    @Test
    fun `goes on by itself after a call while three others play`() = runTest {
        val (_, phones) = home(4); val (a, b, c, d) = phones
        d.press(); wait(5_000); d.sound(false)
        listOf(a, b, c).forEach { it.press(); wait(1_000) }
        d.sound(true); wait(1_000)
        assertFalse(d.sounds); assertTrue(d.asked is TurnQuestion.Full)
    }

    @Test
    fun `the open list follows who plays, and no other question becomes one`() = runTest {
        val (server, phones) = home(4); val (a, b, c, d) = phones
        listOf(a, b, c).forEach { it.press(); wait(1_000) }
        d.press(); wait(1_000)
        c.sound(false); wait(200)
        d.turn.nowPlaying(server.list())
        assertEquals(listOf("a", "b"), (d.asked as TurnQuestion.Full).playing.map { it.id })
        d.turn.putAway(); d.turn.nowPlaying(server.list())
        assertNull(d.asked); assertFalse(d.sounds)
    }

    @Test
    fun `nothing is asked while nothing sounds`() = runTest {
        val (server, phones) = home(1); val a = phones[0]
        a.press(); wait(30_000); a.sound(false); wait(30_000)
        val asks = server.asks
        wait(3_600_000)
        assertEquals(asks, server.asks)
        assertFalse(a.turn.here); assertTrue(server.playing.isEmpty())
    }

    @Test
    fun `a server that answers at once or not at all is not asked without end`() = runTest {
        val hasty = Server(this).apply { hasty = true }
        Phone(this, hasty, "a").press(); wait(600_000)
        assertTrue("${hasty.asks} in ten minutes", hasty.asks in 5..12)
        val down = Server(this).apply { down = true }
        val b = Phone(this, down, "b"); b.press(); wait(600_000)
        assertTrue("${down.asks} in ten minutes", down.asks in 5..16)
        assertTrue("no answer is no reason to stop", b.sounds)
    }

    @Test
    fun `a phone with the link alone is not asked again and again, and a refusal counts at once`() = runTest {
        var asks = 0; var presses = 0; var stopped = 0
        val turn = TurnKeeper(
            scope = backgroundScope,
            ask = { asks++; delay(50); Answer.Stranger },
            take = { presses++; delay(50); Taken.Stranger },
            stop = { _, _ -> stopped++ },
            now = { currentTime },
        )
        turn.pressed(Source.MUSIC); turn.playing(Source.MUSIC, true)
        repeat(100) { wait(6_000); turn.playing(Source.MUSIC, true) }
        assertEquals("one press, not four tries", 1, presses); assertTrue("$asks", asks <= 1)
        assertFalse(turn.isKnown); assertNull(turn.question.value); assertEquals("it plays on", 0, stopped)
        turn.pressed(Source.MUSIC); wait(200)
        turn.refused(TurnQuestion.Elsewhere, sure = true)
        assertEquals(TurnQuestion.Elsewhere, turn.question.value); assertEquals(1, stopped)
    }

    @Test
    fun `another way to the internet asks anew`() = runTest {
        val (server, phones) = home(1); val a = phones[0]
        a.press(); wait(5_000)
        val asks = server.asks
        a.turn.networkChanged(); wait(500)
        assertEquals(asks + 1, server.asks)
        a.sound(false); a.turn.networkChanged(); wait(60_000)
        assertEquals("not while paused", asks + 1, server.asks)
    }

    @Test
    fun `a refused song stops it, but not right after a press`() = runTest {
        val (_, phones) = home(1); val a = phones[0]; val why = TurnQuestion.Elsewhere
        a.press(); wait(1_000); a.turn.refused(why)
        assertTrue(a.sounds)
        wait(20_000); a.turn.refused(why)
        assertFalse(a.sounds); assertEquals(why, a.asked); assertTrue(a.turn.isLost)
        a.turn.refused(why); assertEquals(1, a.stopped)
    }

    @Test
    fun `refused while nothing sounds is nothing to ask about`() = runTest {
        val (_, phones) = home(1); val a = phones[0]
        a.turn.refused(TurnQuestion.Over(""))
        assertNull(a.asked); assertFalse(a.turn.isLost)
    }

    @Test
    fun `put away it stays paused, and the fade of the pause does not count as playing`() = runTest {
        val (_, phones) = home(4); val (a, b, c, d) = phones
        listOf(a, b, c).forEach { it.press(); wait(1_000) }
        d.press(); wait(300)
        d.turn.playing(Source.MUSIC, true)
        assertTrue(d.turn.isLost)
        d.turn.putAway(); wait(600_000)
        assertNull(d.asked); assertFalse(d.sounds); assertTrue(a.sounds && b.sounds && c.sounds)
    }

    @Test
    fun `the question waits for the app to be opened, ten minutes at most`() = runTest {
        for ((after, asked) in listOf(9 * 60_000L to true, 11 * 60_000L to false)) {
            val (_, phones) = home(4); val (a, b, c, d) = phones
            listOf(a, b, c).forEach { it.press(); wait(1_000) }
            d.press(); wait(1_000); d.stopInstead("a"); wait(after)
            a.turn.appOpened()
            assertEquals(asked, a.asked != null)
            assertFalse(a.sounds)
        }
    }

    @Test
    fun `next pressed while it plays here changes nothing`() = runTest {
        val (_, phones) = home(3); val (a, b, c) = phones
        listOf(a, b, c).forEach { it.press(); wait(1_000) }
        repeat(8) { a.turn.pressed(Source.MUSIC); wait(200) }
        wait(120_000)
        assertTrue(a.sounds && b.sounds && c.sounds); assertNull(a.asked); assertEquals(0, a.stopped)
    }

    @Test
    fun `what sounded last is what goes on`() = runTest {
        val (_, phones) = home(1); val a = phones[0]
        a.turn.pressed(Source.VIDEO); a.turn.playing(Source.VIDEO, true); wait(20_000)
        a.turn.refused(TurnQuestion.Over("Phone b"))
        assertEquals(Source.VIDEO, a.turn.last)
        a.turn.pressedInstead(Instead.Device("b"))
        assertEquals(Source.VIDEO, a.turn.last)
    }
}
