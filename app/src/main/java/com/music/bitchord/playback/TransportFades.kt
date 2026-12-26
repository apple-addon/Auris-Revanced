package com.music.bitchord.playback

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Player
import com.music.bitchord.data.settings.AppSettings

/**
 * Short fades on the listener's own commands, so nothing clicks:
 *
 * - A pause or stop ramps the level down over [PLAY_PAUSE_FADE_MS] before it
 *   takes effect; a play starts silent and ramps up over the same length.
 * - A skip fades the song out, changes track, and fades the new one in over
 *   [SKIP_FADE_MS], split between the two halves. On a USB DAC in the app's
 *   exclusive session, which carries one stream and so cannot crossfade,
 *   this is how a skip changes songs; a song ending on its own joins the
 *   next gaplessly.
 * - A seek fades out, jumps, and fades in again over [SEEK_FADE_MS].
 *
 * In Bit Perfect too: a fade is the app's software volume moving, the one
 * stage Bit Perfect keeps, and the pipeline score does not count it. Not on
 * a bit-perfect route through Android ([heard]): there the level is applied
 * as audio is decoded, ahead of the speaker, and a pause would land before
 * its fade is heard. Ramps end on [level], the duck gain, so a fade does not
 * cancel a duck. Main thread only.
 */
internal class TransportFades(
    private val level: () -> Float,
    /** How much already-faded sound the output still has to play, in ms. */
    private val tailMs: () -> Int = { 0 },
) {
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0

    /**
     * The pause or stop waiting at the end of a fade-out, until it runs.
     * Anything else that cancels the fade decides what becomes of it: a play
     * drops it, a skip runs it first, so the wrapper's "paused" is never left
     * standing over a player that kept going.
     */
    private var pendingStop: (() -> Unit)? = null

    /** A pause or stop has been pressed and its fade still runs: the player itself says "playing". */
    val stopping: Boolean get() = pendingStop != null

    private fun off() = !heard()

    /** Cancels any ramp in flight; the next one starts from the current level. */
    private fun cancel() {
        generation++
        main.removeCallbacksAndMessages(null)
    }

    /**
     * [whenPlaying]: the fade-in of a new position or song starts with its
     * sound. Counted from the tap, a song that loads for a second would come
     * in at full level.
     */
    private fun ramp(
        player: Player,
        from: Float,
        to: Float,
        ms: Int,
        whenPlaying: Boolean = false,
        then: (() -> Unit)? = null,
    ) {
        cancel()
        val token = generation
        var start = SystemClock.uptimeMillis()
        val giveUp = start + 15_000
        val tick = object : Runnable {
            override fun run() {
                if (token != generation) return
                if (whenPlaying && !player.isPlaying && player.playWhenReady &&
                    player.playbackState == Player.STATE_BUFFERING && SystemClock.uptimeMillis() < giveUp
                ) {
                    start = SystemClock.uptimeMillis()
                }
                val t = ((SystemClock.uptimeMillis() - start).toFloat() / ms.coerceAtLeast(1)).coerceIn(0f, 1f)
                player.volume = from + (to - from) * t
                if (t >= 1f) {
                    // The DAC still holds the end of the fade: cut after it.
                    val tail = if (then != null && to < from) tailMs() else 0
                    if (tail > 0) {
                        main.postDelayed({ if (token == generation) then?.invoke() }, tail.toLong())
                    } else {
                        then?.invoke()
                    }
                } else {
                    main.postDelayed(this, 8)
                }
            }
        }
        tick.run()
    }

    /** A seek waiting for its fade-out: where to, in which song. */
    private class PendingSeek(val player: Player, val item: Any?, var positionMs: Long)
    private var pendingSeek: PendingSeek? = null

    /** The position the listener has already chosen, while the fade to it runs. */
    fun seekTargetMs(): Long? = pendingSeek?.positionMs

    private fun runPendingSeek() {
        val seek = pendingSeek ?: return
        pendingSeek = null
        if (seek.player.currentMediaItem === seek.item || seek.player.currentMediaItem == seek.item) {
            seek.player.seekTo(seek.positionMs)
        }
    }

    /** A seek in the playing song through Fade on Seek: out, jump, and in again. */
    fun seek(player: Player, positionMs: Long) {
        com.music.bitchord.data.TransitionLog.note { "seek asked: to $positionMs, loaded to ${player.bufferedPosition}" }
        pendingSeek?.let { waiting ->
            if (waiting.player === player) {
                waiting.positionMs = positionMs
                return
            }
        }
        if (off() || !player.isPlaying || pendingStop != null || fadingOutForChange) {
            player.seekTo(positionMs)
            return
        }
        pendingSeek = PendingSeek(player, player.currentMediaItem, positionMs)
        // Out only as far as a click-free cut, as a skip does: the new place
        // cannot be read until the jump, and every millisecond of fading out
        // was one more before the listener heard it. In is the full fade.
        ramp(player, player.volume, 0f, minOf(SEEK_FADE_MS, SKIP_CUT_MS)) {
            runPendingSeek()
            ramp(player, 0f, level(), SEEK_FADE_MS, whenPlaying = true)
        }
    }

    /** Pause/stop through a fade; returns false when the caller should act at once. */
    fun fadeOutThen(player: Player, action: () -> Unit): Boolean {
        runPendingSeek()
        if (off() || !player.isPlaying) {
            cancel()
            return false
        }
        val stop = {
            pendingStop = null
            action()
            // Ready for the next play at the listener's level.
            player.volume = level()
        }
        ramp(player, player.volume, 0f, PLAY_PAUSE_FADE_MS, then = stop)
        pendingStop = stop
        return true
    }

    /** The [generation] of the fade [toSleep] is running, or -1. */
    private var sleepFade = -1

    /**
     * The sleep timer's last seconds: down to silence over [ms], so that the end of the music does
     * not wake anybody. Whatever the listener does meanwhile ends it, as does a crossfade ([alone]).
     */
    fun toSleep(player: Player, ms: Int, alone: () -> Boolean) {
        if (off() || !player.isPlaying || pendingStop != null || pendingSeek != null || fadingOutForChange || !alone()) return
        cancel()
        val token = generation
        sleepFade = token
        val start = SystemClock.uptimeMillis()
        val tick = object : Runnable {
            override fun run() {
                if (token != generation || !alone()) return
                val t = ((SystemClock.uptimeMillis() - start).toFloat() / ms.coerceAtLeast(1)).coerceIn(0f, 1f)
                player.volume = level() * AppleCrossfade.fadeOutLevel(t)
                if (t < 1f) main.postDelayed(this, SLEEP_TICK_MS)
            }
        }
        tick.run()
    }

    /** The timer was moved or turned off while [toSleep] ran: the music comes back. */
    fun stayAwake(player: Player) {
        if (sleepFade != generation) return
        sleepFade = -1
        ramp(player, player.volume, level(), PLAY_PAUSE_FADE_MS)
    }

    /** Called just before play(): starts silent so the play fades in. */
    fun beforePlay(player: Player) {
        pendingStop = null
        runPendingSeek()
        if (off() || player.isPlaying) {
            cancel()
            if (!player.isPlaying) player.volume = level()
            return
        }
        cancel()
        player.volume = 0f
    }

    /** Called just after play(). */
    fun afterPlay(player: Player) {
        if (off()) return
        if (player.volume < level()) ramp(player, player.volume, level(), PLAY_PAUSE_FADE_MS)
    }

    /** Runs a listener's track change through the skip fade. */
    fun manualChange(player: Player, change: () -> Unit) {
        pendingSeek = null
        // Skipping during a pause fade: the pause lands now, and the new
        // track waits paused, as it would have after the fade.
        pendingStop?.let { stop ->
            cancel()
            stop()
        }
        val total = SKIP_FADE_MS
        if (off() || !player.isPlaying) {
            cancel()
            change()
            return
        }
        val half = (total / 2).coerceAtLeast(1)
        // The change itself waits only for a click-free cut, not half the
        // crossfade: waiting 200 ms on every press made a run of skips feel
        // sticky. The new song still fades in over the full half. A press
        // during that short cut changes track at once.
        if (fadingOutForChange) {
            cancel()
            fadingOutForChange = false
            change()
            ramp(player, 0f, level(), half, whenPlaying = true)
            return
        }
        fadingOutForChange = true
        ramp(player, player.volume, 0f, minOf(half, SKIP_CUT_MS)) {
            fadingOutForChange = false
            change()
            ramp(player, 0f, level(), half, whenPlaying = true)
        }
    }

    private var fadingOutForChange = false

    internal companion object {
        /** Long enough that cutting the old song does not click. */
        private const val SKIP_CUT_MS = 30

        /** A skip's fade, out and in (Poweramp's short crossfade). */
        const val SKIP_FADE_MS = 400

        /** A play, pause or stop's fade. */
        const val PLAY_PAUSE_FADE_MS = 150

        /** The sleep timer's way out, and how often its level moves. */
        const val SLEEP_FADE_MS = 10_000
        private const val SLEEP_TICK_MS = 16L

        /** Each half of a seek's fade. */
        const val SEEK_FADE_MS = 100

        /**
         * Whether a fade is heard as it runs: everywhere except a bit-perfect
         * route through Android, where the level is applied ahead of the
         * speaker (see `PrecisionAudioSink.pinnedFadeGain`).
         */
        fun heard(): Boolean =
            !AppSettings.bitPerfect.value || AudioOutputStatus.current.value.exclusiveUsbActive
    }
}
