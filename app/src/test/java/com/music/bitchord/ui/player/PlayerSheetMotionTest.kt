package com.music.bitchord.ui.player

import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The player going up and down: turned round, caught, and held by a Back swipe. */
class PlayerSheetMotionTest {
    private val clock = BroadcastFrameClock()
    private var now = 0L
    private var shown = true

    private suspend fun frames(count: Int) = repeat(count) {
        repeat(8) { yield() }
        now += 8_333_333L
        clock.sendFrame(now)
        repeat(8) { yield() }
    }

    private fun motion(scope: CoroutineScope): PlayerSheetMotion {
        val dock = PlayerDock().apply { sheetTravel = 2000f }
        return PlayerSheetMotion(scope, dock, { shown }, { shown = it }).apply {
            laidOut = true
            flingVelocity = 1000f
        }
    }

    @Test
    fun aCloseRunsToTheBarAndPutsThePlayerAway() = runBlocking(clock) {
        val player = motion(CoroutineScope(coroutineContext))
        player.close()
        assertTrue(player.isClosing)
        frames(200)
        assertFalse(shown)
    }

    @Test
    fun itSetsOffOnlyAfterAFrameThatCameOnTime() = runBlocking(clock) {
        shown = false
        val player = motion(CoroutineScope(coroutineContext))
        player.open()
        repeat(3) {
            frames(1)
            now += 60_000_000L
        }
        assertEquals("the first frames are long ones: it waits on the bar", 2000f, player.position(), 0f)
        frames(4)
        assertTrue("and goes with the first that is not", player.position() < 2000f)
        frames(200)
        assertEquals(0f, player.position(), 0f)
    }

    @Test
    fun itDoesNotWaitForever() = runBlocking(clock) {
        shown = false
        val player = motion(CoroutineScope(coroutineContext))
        player.open()
        repeat(9) {
            frames(1)
            now += 60_000_000L
        }
        assertTrue(player.position() < 2000f)
        frames(200)
    }

    @Test
    fun aTapOnTheWayDownTurnsItRoundWithItsSpeed() = runBlocking(clock) {
        val player = motion(CoroutineScope(coroutineContext))
        player.close()
        frames(12)
        val at = player.position()
        assertTrue("on its way: $at", at > 100f && at < 1900f)
        player.open()
        frames(2)
        assertTrue("carries on a little: $at > ${player.position()}", player.position() > at)
        frames(200)
        assertTrue(shown)
        assertEquals(0f, player.position(), 0f)
        assertFalse(player.isClosing)
    }

    @Test
    fun aFingerCatchesItOnTheWayDown() = runBlocking(clock) {
        val player = motion(CoroutineScope(coroutineContext))
        player.close()
        frames(12)
        val at = player.position()
        assertEquals(-30f, player.pullBy(-30f), 0.01f)
        assertFalse(player.isClosing)
        frames(10)
        assertEquals("stays under the finger", at - 30f, player.position(), 0.01f)
        player.releasePull(-3000f)
        frames(200)
        assertTrue(shown)
        assertEquals(0f, player.position(), 0f)
    }

    @Test
    fun aBackSwipeLowersItALittleAndLetsItUpAgain() = runBlocking(clock) {
        val player = motion(CoroutineScope(coroutineContext))
        player.previewBack(0.5f)
        assertEquals(100f, player.position(), 0.01f)
        player.previewBack(1f)
        assertEquals(200f, player.position(), 0.01f)
        player.cancelBackPreview()
        frames(200)
        assertEquals(0f, player.position(), 0f)
        assertTrue(shown)
        player.previewBack(1f)
        player.close()
        frames(1)
        assertTrue("goes on from there", player.position() >= 200f)
        frames(200)
        assertFalse(shown)
    }
}
