package com.music.bitchord.playback

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Player
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.ui.audiophile.ManualTrackChangeFading

/**
 * Settings › Audio › Crossfade, Fade, and Gapless, for listener commands:
 *
 * - Fade Play/Pause/Stop: a pause or stop ramps the level down over
 *   "Play/Pause/Stop Fade Length" before it takes effect; a play starts
 *   silent and ramps up over the same length.
 * - Manual Track Change Fading: a skip fades the song out, changes track,
 *   and fades the new one in. "Short crossfade" uses the short manual
 *   length, "Crossfade" the crossfade length, each split between the two
 *   halves.
 *
 * Never in Pure Bit Perfect: any gain would change the untouched PCM. Ramps
 * end on [level], the duck gain, so a fade does not cancel a duck.
 * Main thread only.
 */
internal class TransportFades(
    private val level: () -> Float,
    /** A listener's pause/stop: cancels anything waiting to resume (Silence Between Tracks). */
    private val onPauseRequested: () -> Unit = {},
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

    private fun settings() = AppSettings.audiophileAudioState.value.crossfadeFadeGapless
    private fun pure() = AppSettings.audioEngineMode.value == AudioEngineMode.PURE_BIT_PERFECT

    /** Cancels any ramp in flight; the next one starts from the current level. */
    private fun cancel() {
        generation++
        main.removeCallbacksAndMessages(null)
    }

    private fun ramp(player: Player, from: Float, to: Float, ms: Int, then: (() -> Unit)? = null) {
        cancel()
        val token = generation
        val start = SystemClock.uptimeMillis()
        val tick = object : Runnable {
            override fun run() {
                if (token != generation) return
                val t = ((SystemClock.uptimeMillis() - start).toFloat() / ms.coerceAtLeast(1)).coerceIn(0f, 1f)
                player.volume = from + (to - from) * t
                if (t >= 1f) {
                    then?.invoke()
                } else {
                    main.postDelayed(this, 8)
                }
            }
        }
        tick.run()
    }

    /** Pause/stop through a fade; returns false when the caller should act at once. */
    fun fadeOutThen(player: Player, action: () -> Unit): Boolean {
        onPauseRequested()
        val s = settings()
        if (pure() || !s.fadeOnPlayPauseStop || !player.isPlaying) {
            cancel()
            return false
        }
        val stop = {
            pendingStop = null
            action()
            // Ready for the next play at the listener's level.
            player.volume = level()
        }
        ramp(player, player.volume, 0f, s.playPauseStopFadeLengthMs, stop)
        pendingStop = stop
        return true
    }

    /** Called just before play(): starts silent so the play fades in. */
    fun beforePlay(player: Player) {
        pendingStop = null
        val s = settings()
        if (pure() || !s.fadeOnPlayPauseStop || player.isPlaying) {
            cancel()
            if (!player.isPlaying) player.volume = level()
            return
        }
        cancel()
        player.volume = 0f
    }

    /** Called just after play(). */
    fun afterPlay(player: Player) {
        val s = settings()
        if (pure() || !s.fadeOnPlayPauseStop) return
        if (player.volume < level()) ramp(player, player.volume, level(), s.playPauseStopFadeLengthMs)
    }

    /** Runs a listener's track change through Manual Track Change Fading. */
    fun manualChange(player: Player, change: () -> Unit) {
        // Skipping during a pause fade: the pause lands now, and the new
        // track waits paused, as it would have after the fade.
        pendingStop?.let { stop ->
            cancel()
            stop()
        }
        val s = settings()
        val total = when (s.manualTrackChangeFading) {
            ManualTrackChangeFading.NO_FADING -> 0
            ManualTrackChangeFading.SHORT_CROSSFADE -> s.shortManualCrossfadeLengthMs
            ManualTrackChangeFading.CROSSFADE -> s.crossfadeLengthMs
        }
        if (pure() || total <= 0 || !player.isPlaying) {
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
            ramp(player, 0f, level(), half)
            return
        }
        fadingOutForChange = true
        ramp(player, player.volume, 0f, minOf(half, SKIP_CUT_MS)) {
            fadingOutForChange = false
            change()
            ramp(player, 0f, level(), half)
        }
    }

    private var fadingOutForChange = false

    private companion object {
        /** Long enough that cutting the old song does not click. */
        const val SKIP_CUT_MS = 30
    }
}
