package com.music.bitchord

import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import com.music.bitchord.playback.PlayheadStamp
import com.music.bitchord.playback.exactPlayheadMs
import com.music.bitchord.playback.goBy
import com.music.bitchord.playback.playheadMs
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The place in the song now, not at the playback loop's last wake. */
class PlayheadTest {
    private var position = 0L
    private var playing = true
    private var length = 200_000L
    private var speed = 1f

    private val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { self, method, args ->
        when (method.name) {
            "getCurrentPosition" -> position
            "isPlaying" -> playing
            "getDuration" -> length
            "getPlaybackParameters" -> PlaybackParameters(speed)
            "hashCode" -> System.identityHashCode(self)
            "equals" -> self === args[0]
            else -> null
        }
    } as Player

    private val stamp = PlayheadStamp().also { player.goBy(it) }
    private val now get() = System.nanoTime()
    private fun ago(ms: Long) = now - ms * 1_000_000

    /** The loop woke 480 and 200 ms ago, and the song moved in between. */
    private fun playingSince() {
        stamp.report(9_720_000, started = true, nowNanos = ago(480))
        stamp.report(10_000_000, started = true, nowNanos = ago(200))
        position = 10_000
    }

    @Test
    fun `between two wakes the song has moved on`() {
        playingSince()
        val at = player.exactPlayheadMs()!!
        assertTrue("$at", at in 10_199.0..10_290.0)
    }

    @Test
    fun `at double speed it has moved twice as far`() {
        speed = 2f
        playingSince()
        val at = player.exactPlayheadMs()!!
        assertTrue("$at", at in 10_399.0..10_580.0)
    }

    @Test
    fun `an output that is still starting up is taken at its word`() {
        stamp.report(10_000_000, started = true, nowNanos = ago(480))
        stamp.report(10_000_000, started = true, nowNanos = ago(200))
        position = 10_000
        assertNull(player.exactPlayheadMs())
        assertEquals(10_000L, player.playheadMs)
    }

    @Test
    fun `paused, stopped or long silent it is taken at its word`() {
        playingSince()
        playing = false
        assertEquals(10_000L, player.playheadMs)
        playing = true
        stamp.report(10_000_000, started = false)
        assertEquals(10_000L, player.playheadMs)
        stamp.report(9_720_000, started = true, nowNanos = ago(5_280))
        stamp.report(10_000_000, started = true, nowNanos = ago(5_000))
        assertEquals(10_000L, player.playheadMs)
    }

    @Test
    fun `it never runs past the end of the song`() {
        length = 10_100
        playingSince()
        assertEquals(10_100L, player.playheadMs)
        length = C.TIME_UNSET
        assertTrue(player.playheadMs > 10_190)
    }

    @Test
    fun `several questions in one wake are one report`() {
        stamp.report(9_720_000, started = true, nowNanos = ago(480))
        val wake = ago(200)
        stamp.report(10_000_000, started = true, nowNanos = wake)
        stamp.report(10_000_000, started = true, nowNanos = wake + 300_000)
        position = 10_000
        assertTrue(player.playheadMs in 10_199L..10_290L)
    }
}
