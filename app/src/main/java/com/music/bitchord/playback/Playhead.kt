package com.music.bitchord.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import java.util.Collections
import java.util.WeakHashMap

/**
 * When a player last wrote down where it is.
 *
 * Media3's playback loop sleeps while the output buffer is full and moves
 * [Player.getCurrentPosition] only when it wakes, about every 280 ms. Read in between, the position
 * is anything up to that much old (measured on the S24, 2026-12-26: 0 to 270 ms, while the sound
 * and Android's own timestamps were exact): lyrics came late by a different amount each time, two
 * phones in a party never agreed, and a better copy of a song was lined up on a stale mark.
 *
 * Written by the audio renderer as it reports, on the playback thread; read by [playheadMs].
 */
class PlayheadStamp {
    /** [System.nanoTime] of the last report, or 0 while the sound is not running. */
    @Volatile
    var atNanos: Long = 0L
        private set

    private var lastPositionUs = 0L
    private var lastNanos = 0L
    private var moving = false

    /** The renderer reports [positionUs]; [started] while it plays. */
    fun report(positionUs: Long, started: Boolean, nowNanos: Long = System.nanoTime()) {
        if (!started) return stop()
        val passedUs = (nowNanos - lastNanos) / 1_000
        // One wake asks several times over; only the time between two wakes says anything.
        if (lastNanos == 0L || passedUs >= SAME_WAKE_US) {
            // An output that is still starting up holds its place: nothing to carry on from then.
            moving = lastNanos != 0L && (positionUs - lastPositionUs) * 4 >= passedUs
            lastPositionUs = positionUs
            lastNanos = nowNanos
        }
        atNanos = if (moving) nowNanos else 0L
    }

    fun stop() {
        atNanos = 0L
        lastNanos = 0L
        moving = false
    }

    private companion object {
        const val SAME_WAKE_US = 2_000L
    }
}

private val stamps: MutableMap<Player, PlayheadStamp> = Collections.synchronizedMap(WeakHashMap())

/** From now on [Player.playheadMs] of this player goes by [stamp]. */
internal fun Player.goBy(stamp: PlayheadStamp) {
    stamps[this] = stamp
}

/** Longer than any sleep of the playback loop; past it the report says nothing about now. */
private const val PLAYHEAD_REPORT_MAX_MS = 1_200.0

/** Where the player is at this very moment, or null when it has nothing newer than its own word. */
internal fun Player.exactPlayheadMs(): Double? {
    val stamp = stamps[this] ?: return null
    // The loop may wake between the two reads; the pair counts only when it did not.
    repeat(3) {
        val at = stamp.atNanos
        val position = currentPosition
        if (at == stamp.atNanos) {
            if (at == 0L || !isPlaying) return null
            val passed = (System.nanoTime() - at) / 1e6
            if (passed < 0.0 || passed > PLAYHEAD_REPORT_MAX_MS) return null
            val now = position + passed * playbackParameters.speed
            val end = duration
            return if (end == C.TIME_UNSET) now else minOf(now, maxOf(end, position).toDouble())
        }
    }
    return null
}

/** [Player.getCurrentPosition] at this very moment rather than at the playback loop's last wake. */
internal val Player.playheadMs: Long
    get() = exactPlayheadMs()?.toLong() ?: currentPosition
