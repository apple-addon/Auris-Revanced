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

    private val dock = PlayerDock().apply { sheetTravel = 2000f }

    private fun motion(scope: CoroutineScope): PlayerSheetMotion {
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

    /** Closed as far as the bar, and fading off it: the moment in which it was tapped in the user's film. */
    private suspend fun landed(player: PlayerSheetMotion) {
        dock.sheetOffset = player::position
        dock.attached()
        dock.panelUp()
        player.pullBy(900f)
        player.releasePull(3000f)
        var left = 300
        while (dock.panelFade == 1f && left-- > 0) frames(1)
        assertTrue("fading off the bar: ${dock.panelFade}", shown && dock.panelFade in 0.2f..0.99f)
        assertFalse(dock.panelStands)
    }

    @Test
    fun aTapWhileItFadesOffTheBarBringsItBackToSee() = runBlocking(clock) {
        val player = motion(CoroutineScope(coroutineContext))
        landed(player)
        player.open()
        frames(200)
        assertTrue(shown)
        assertEquals(0f, player.position(), 0f)
        assertTrue("it is drawn", dock.panelStands)
        assertEquals(1f, dock.panelFade, 0f)
        assertTrue(dock.hidesPage)
    }

    @Test
    fun aFingerThatRestsWhileItFadesHoldsIt() = runBlocking(clock) {
        val player = motion(CoroutineScope(coroutineContext))
        landed(player)
        player.touch()
        frames(60)
        assertTrue("it waits for the finger", shown && dock.panelStands)
        player.untouch()
        frames(60)
        assertFalse("and goes when nothing comes of it", shown)
    }

    /** 760 ms after Back in the user's film: down on the last frame of the fade, and the tap came after it. */
    @Test
    fun aFingerDownInTheLastFrameStillHasItsTap() = runBlocking(clock) {
        val player = motion(CoroutineScope(coroutineContext))
        landed(player)
        player.finger(true)
        frames(60)
        assertTrue("it is there as long as the finger is", shown)
        player.open()
        player.finger(false)
        frames(200)
        assertTrue(shown && dock.panelStands)
        assertEquals(0f, player.position(), 0f)
        assertEquals(1f, dock.panelFade, 0f)
    }

    @Test
    fun aFingerThatWantsNothingLetsItGo() = runBlocking(clock) {
        val player = motion(CoroutineScope(coroutineContext))
        landed(player)
        player.finger(true)
        frames(60)
        player.finger(false)
        // The app does this with every frame.
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        frames(20)
        assertFalse(shown)
    }

    @Test
    fun aFingerPullsItUpWhileItFades() = runBlocking(clock) {
        val player = motion(CoroutineScope(coroutineContext))
        landed(player)
        player.drag(-300f)
        assertTrue(dock.panelStands)
        player.release(-3000f)
        frames(200)
        assertTrue(shown && dock.panelStands)
        assertEquals(0f, player.position(), 0f)
    }

    @Test
    fun aPlayerNobodySeesHidesNoPage() {
        dock.sheetOffset = { 0f }
        dock.attached()
        dock.panelUp()
        assertTrue(dock.hidesPage)
        dock.releasePanel()
        assertFalse("the page is drawn whenever the player is not", dock.hidesPage)
    }

    private fun PlayerDock.attached() = PlayerDock::class.java.methods.first { it.name.startsWith("setAttached") }.invoke(this, true)
}
