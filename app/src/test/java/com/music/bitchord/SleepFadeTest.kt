package com.music.bitchord

import android.os.Looper
import androidx.media3.common.Player
import com.music.bitchord.playback.SleepTimer
import com.music.bitchord.playback.TransportFades
import java.lang.reflect.Proxy
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The sleep timer's way out: quiet by the end, and the listener's level back whenever it is undone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SleepFadeTest {
    private var volume = 1f
    private var playing = true
    private var alone = true

    private val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { _, method, args ->
        when (method.name) {
            "getVolume" -> volume
            "setVolume" -> { volume = args[0] as Float; null }
            "isPlaying", "getPlayWhenReady" -> playing
            "getPlaybackState" -> Player.STATE_READY
            else -> null
        }
    } as Player

    private val fades = TransportFades(level = { 0.8f })
    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test
    fun `it only ever gets quieter and ends in silence`() {
        fades.toSleep(player, 10_000) { alone }
        var before = volume
        repeat(10) {
            pass(1_000)
            assertTrue("$before to $volume", volume <= before)
            before = volume
        }
        pass(100)
        assertEquals(0f, volume, 0f)
    }

    @Test
    fun `the pause at the end leaves the listener's own level behind`() {
        fades.toSleep(player, 1_000) { alone }
        pass(1_100)
        assertTrue(fades.fadeOutThen(player) { playing = false })
        pass(300)
        assertEquals(false, playing)
        assertEquals(0.8f, volume, 0.001f)
    }

    /** What a party has to know: 120 ms after a press the player still says it plays. */
    @Test
    fun `a pause is known from the press until the player has stopped`() {
        assertEquals(false, fades.stopping)
        assertTrue(fades.fadeOutThen(player) { playing = false })
        pass(120)
        assertEquals(true, playing)
        assertEquals(true, fades.stopping)
        pass(200)
        assertEquals(false, playing)
        assertEquals(false, fades.stopping)
    }

    @Test
    fun `turned off half way the music comes back`() {
        fades.toSleep(player, 1_000) { alone }
        pass(700)
        assertTrue(volume < 0.4f)
        fades.stayAwake(player)
        pass(300)
        assertEquals(0.8f, volume, 0.001f)
    }

    @Test
    fun `a crossfade that begins has the level to itself`() {
        fades.toSleep(player, 1_000) { alone }
        pass(300)
        alone = false
        volume = 0.55f
        pass(1_000)
        assertEquals(0.55f, volume, 0f)
    }

    @Test
    fun `whatever ends the timer is told once and the timer is off`() {
        var told = 0
        SleepTimer.onDue = { told++ }
        SleepTimer.startAfterTrack()
        SleepTimer.due()
        SleepTimer.onDue = null
        assertEquals(1, told)
        assertEquals(false, SleepTimer.isRunning)
        assertNull(SleepTimer.deadline.value)
    }
}
