package com.music.bitchord.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.listentogether.ListenTogether
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.CrossfadeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Apple Music's crossfade, played on two peer players.
 *
 * The timing, curves and rules are Apple's, from [AppleCrossfade]: the
 * outgoing song fades out on Apple's exponential curve and the incoming one
 * fades in on its logarithmic curve, both timed on the outgoing song's clock.
 * Manual mode crossfades the set length at the end of every song; Automatic
 * plans each pair from Apple's audio analysis ([analysisFor]) and falls back
 * to the set length when there is none. Nothing else touches the sound: no
 * filters, no tempo changes, no gain beyond the two faders.
 *
 * ## Two players
 *
 * The session player plays the outgoing song. A few seconds before the
 * crossfade the standby player loads the same queue on the next song and
 * buffers it silently ([begin]); at the planned point it starts from the
 * song's beginning under the outgoing one ([startFade]).
 *
 * ## The handoff
 *
 * Because both players own the queue, moving on is a **role swap** rather
 * than a seek: nothing is re-buffered and no audio is rendered twice.
 * [onHandoff] performs it: the service moves the MediaSession, audio focus,
 * its listeners and its bookkeeping onto the incoming player. It happens
 * where Apple's player moves on to the next song ([AppleCrossfade.Plan.crossed]):
 * where the fade-in passes the fade-out, about a third of the way through a
 * Manual crossfade, or at the planned crossing point in Automatic.
 */
@UnstableApi
class CrossfadeController(
    private val scope: CoroutineScope,
    /** The session player: the one the MediaSession, queue and UI follow. */
    private val active: () -> ExoPlayer,
    /** The other player, idle between crossfades. */
    private val standby: () -> ExoPlayer,
    /** Swaps the roles: [incoming] becomes the session player. */
    private val onHandoff: (outgoing: ExoPlayer, incoming: ExoPlayer) -> Unit,
    /** Apple's analysis of a queue item, once it has arrived; null for anything else. */
    private val analysisFor: (MediaItem) -> AppleAudioAnalysis? = { null },
    /** Asks for the analysis of these queue items. Cheap to repeat. */
    private val requestAnalysis: (List<MediaItem>) -> Unit = {},
    /** How far ahead of the speaker the session player's sink writes, ms; 0 when unknown. */
    private val sinkLeadMs: () -> Long = { 0L },
    /**
     * How far ahead of the speaker a player's level takes effect: 0 where the
     * level is applied at the output, the sink's lead where it is applied as
     * the audio is decoded (a bit-perfect route through Android). Each level
     * is set for the moment its audio will be heard.
     */
    private val gainLeadMs: (Player) -> Long = { 0L },
    /**
     * True while the service is using the standby player for a version swap
     * or a quality upgrade. Nothing is armed then.
     */
    private val versionSwapActive: () -> Boolean = { false },
    /**
     * True while two songs must not sound at once: Bit Perfect, or a USB DAC
     * on the app's exclusive session. Nothing is armed then and songs join
     * gaplessly; the setting is kept and applies again afterwards.
     */
    private val blendBlocked: () -> Boolean = { AppSettings.bitPerfect.value },
) {
    private enum class Phase {
        /** Nothing in flight. */
        IDLE,

        /** The standby is buffering the next song, waiting for the crossfade to start. */
        ARMING,

        /** Both songs are playing. */
        FADING,

        /** The sleep timer is due at the end of this song: fading it out to silence. */
        SLEEP_FADE,

        /** Taking away a crossfade that was interrupted, without a click. */
        BAILING,
    }

    private var phase = Phase.IDLE

    /** The song on its way out, and the player it is on. */
    private var outgoing: ExoPlayer? = null

    /** The song on its way in, and the player it is on. */
    private var incoming: ExoPlayer? = null

    /** Whether the session has moved to [incoming] yet. */
    private var handedOff = false

    /** The plan in flight. */
    private var plan: AppleCrossfade.Plan? = null

    /** How long the queue was when the standby was loaded with it; see [reconcileQueue]. */
    private var queuedItemCount = 0

    /** The player [holdAtEnd] set to pause at the end of its song, if any. */
    private var heldAtEnd: ExoPlayer? = null

    private var listeningTo: ExoPlayer? = null
    private var tickerJob: Job? = null
    private var bailStartedAt = 0L
    private var bailFromGain = 0f
    private var settledAt = 0L
    private var sleepFadeMs = 0L
    private var sleepFadeStartPositionMs = 0L
    private var sleepFadeStartGain = 1f

    /** The current and next songs the analysis was last asked for. */
    private var requestedFor: String? = null

    private val outClock = PositionClock()

    /**
     * A player's position between the moments it reports one.
     *
     * Media3 only moves [ExoPlayer.getCurrentPosition] when its playback loop
     * wakes, about every 280 ms while the output buffer is full, so a fade
     * timed straight off it would move in steps. Each new report is taken as
     * having landed halfway through the tick it was seen in and moved on at the
     * player's own speed until the next one. Only while the player has no
     * [exactPlayheadMs], in its first moments.
     */
    private class PositionClock {
        private var player: ExoPlayer? = null
        private var reported = 0L
        private var seenAt = 0L

        fun reset() {
            player = null
        }

        /** [p]'s position now, in ms. */
        fun read(p: ExoPlayer): Double {
            p.exactPlayheadMs()?.let { return it }
            val now = System.nanoTime()
            val position = p.currentPosition
            if (p !== player || position != reported) {
                seenAt = if (p === player) now - HALF_TICK_NANOS else now
                player = p
                reported = position
            }
            if (!p.isPlaying) return position.toDouble()
            val since = (now - seenAt).coerceIn(0L, MAX_EXTRAPOLATION_NANOS)
            return position + since / 1e6 * p.playbackParameters.speed
        }
    }

    fun isTransitioning(): Boolean = phase != Phase.IDLE

    /** Applies the listener's speed to both players, between crossfades. */
    fun applyPlaybackSpeed(speed: Float) {
        if (isTransitioning()) return
        for (player in listOf(active(), standby()).distinct()) {
            player.setPlaybackSpeed(speed)
        }
    }

    /**
     * How long since the last crossfade finished, or null while none has.
     * For a caller that wants a crossfade to have been over for a while, not
     * merely ended; [isTransitioning] stays the first question to ask.
     */
    fun msSinceTransition(): Long? =
        settledAt.takeIf { it != 0L }?.let { SystemClock.elapsedRealtime() - it }

    private val listener = object : Player.Listener {
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            // The listener moving the playhead ends any crossfade in flight.
            if (reason == Player.DISCONTINUITY_REASON_SEEK) bail()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            when (reason) {
                // The queue was replaced, or the listener jumped: the song still
                // fading out belongs to a queue that no longer exists. AutoPlay
                // appending to the queue does not fire this.
                Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> bail()
                Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> bail()
            }
        }

        override fun onPlayerError(error: PlaybackException) = bail()

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            // A crossfade in flight still needs ticks after a pause, to carry
            // the pause over to the other player.
            if (isPlaying || phase != Phase.IDLE) ensureTicker() else stopTicker()
        }

        // The session reached the end of a song [holdAtEnd] is holding before
        // the handoff took it off that song: a late handoff, or a crossfade
        // that never started. Either way the listener must not be left paused.
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady || reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) return
            val held = heldAtEnd ?: return
            if (held !== listeningTo) return
            val into = incoming
            if (phase == Phase.FADING && !handedOff && into != null) {
                handOff(held, into)
                return
            }
            releaseHold()
            if (phase == Phase.ARMING) bail()
            held.play()
        }
    }

    /** Keeps [listener] on whichever player is the session. */
    private fun listenTo(target: ExoPlayer) {
        if (listeningTo === target) return
        listeningTo?.removeListener(listener)
        target.addListener(listener)
        listeningTo = target
    }

    fun start() {
        listenTo(active())
        if (active().isPlaying || phase != Phase.IDLE) ensureTicker()
    }

    /** Re-points the controller at the session player after the service swapped the roles itself. */
    fun rebind() {
        listenTo(active())
        if (active().isPlaying || phase != Phase.IDLE) ensureTicker()
    }

    private fun ensureTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                tick()
                if (phase == Phase.IDLE && !active().isPlaying) break
                delay(
                    when (phase) {
                        Phase.IDLE -> IDLE_STEP_MS
                        Phase.ARMING -> ARM_STEP_MS
                        Phase.FADING, Phase.SLEEP_FADE -> FADE_STEP_MS
                        Phase.BAILING -> BAIL_STEP_MS
                    },
                )
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun release() {
        listeningTo?.removeListener(listener)
        listeningTo = null
        tickerJob?.cancel()
        tickerJob = null
        releaseHold()
        active().volume = 1f
    }

    /**
     * A skip the listener asked for drops any crossfade in flight. Apple
     * crossfades songs that run out, not songs that are skipped.
     */
    fun onSkipRequested() {
        if (phase != Phase.IDLE) bail()
    }

    // ---- Ticker -------------------------------------------------------------

    private fun tick() {
        // A pause takes the other player with it. Before the handoff the
        // incoming song follows the session; after it the outgoing tail does.
        if (phase == Phase.FADING || phase == Phase.BAILING) {
            if (handedOff) {
                outgoing?.playWhenReady = incoming?.playWhenReady ?: true
            } else {
                outgoing?.playWhenReady?.let { incoming?.playWhenReady = it }
            }
        }
        when (phase) {
            Phase.IDLE -> considerCrossfade()
            Phase.ARMING -> driveArming()
            Phase.FADING -> driveFade()
            Phase.SLEEP_FADE -> driveSleepFade()
            Phase.BAILING -> driveBail()
        }
    }

    /** Arms a crossfade as the playing song nears its planned start. */
    private fun considerCrossfade() {
        val player = active()
        if (!player.isPlaying) return
        val mode = AppSettings.crossfadeMode.value
        if (mode == CrossfadeMode.OFF) return
        // The standby is the service's during a version swap.
        if (versionSwapActive()) return
        // In a party every member must change songs at the same moment.
        if (ListenTogether.state.value.inParty) return

        val duration = playbackDurationMs(
            player.duration,
            player.currentMediaItem?.claimedDurationMs() ?: 0L,
        )
        if (duration <= 0L) return
        val fadeMs = crossfadeMs()
        val remaining = duration - player.currentPosition

        // The sleep timer is due when this song ends: fade it out to silence
        // over the set length instead of into the next song. Allowed in Bit
        // Perfect too, since it is how the session ends, not a blend.
        if (SleepTimer.afterTrack.value) {
            val fade = minOf(fadeMs, duration / 2)
            if (remaining > fade) return
            beginSleepFadeOut(fade)
            return
        }
        if (blendBlocked()) return
        if (!player.hasNextMediaItem()) return
        val current = player.currentMediaItem ?: return
        val next = player.nextItemOrNull() ?: return

        // Asked for as soon as the pair is known, so it has arrived long
        // before it is needed: the album position decides Apple's gapless rule
        // in both modes, and the analysis plans Automatic.
        val pair = "${current.mediaId}|${next.mediaId}"
        if (pair != requestedFor) {
            requestedFor = pair
            requestAnalysis(listOf(current, next))
        }
        if (remaining > PLAN_WINDOW_MS) return

        val outAnalysis = analysisFor(current)
        val inAnalysis = analysisFor(next)
        val allowed = AppleCrossfade.canCrossfade(
            outgoingIsVideo = current.isVideo,
            incomingIsVideo = next.isVideo,
            repeatOne = player.repeatMode == Player.REPEAT_MODE_ONE,
            sameItem = player.nextMediaItemIndex == player.currentMediaItemIndex,
            outgoingAlbum = outAnalysis?.albumPosition,
            incomingAlbum = inAnalysis?.albumPosition,
        )
        if (!allowed) return

        val composed = mode == CrossfadeMode.AUTOMATIC &&
            outAnalysis?.hasFeatures == true && inAnalysis?.hasFeatures == true
        if (!AppleCrossfade.longEnough(duration, fadeMs, composed)) return
        val incomingDuration = nextItemDurationMs(next)
        if (incomingDuration > 0L && !AppleCrossfade.longEnough(incomingDuration, fadeMs, composed)) return

        val planned = if (mode == CrossfadeMode.AUTOMATIC) {
            AppleCrossfade.automaticPlan(outAnalysis, inAnalysis, duration, fadeMs, incomingDuration)
        } else {
            AppleCrossfade.manualPlan(duration, fadeMs)
        }
        if (planned.incomingStartMs <= 0L) return
        val position = player.currentPosition
        // Too late to start it as planned (the listener seeked into the
        // crossfade): Apple lets the song end on its own then.
        if (position > planned.incomingStartMs + LATE_START_MS) return
        // Armed early enough for the standby to buffer the next song, and
        // before this player starts reading into it; see [holdAtEnd].
        if (position < planned.incomingStartMs - ARM_LEAD_MS && remaining > armBeforeReadAheadMs()) return

        begin(planned)
    }

    private fun ExoPlayer.nextItemOrNull(): MediaItem? {
        val index = nextMediaItemIndex
        if (index == C.INDEX_UNSET || index < 0 || index >= mediaItemCount) return null
        return runCatching { getMediaItemAt(index) }.getOrNull()
    }

    /**
     * The next queue item's length: the timeline's once the item is prepared,
     * otherwise the runtime the row was queued with.
     */
    private fun nextItemDurationMs(item: MediaItem): Long {
        val timeline = active().currentTimeline
        if (!timeline.isEmpty) {
            val index = active().nextMediaItemIndex
            if (index != C.INDEX_UNSET && index in 0 until timeline.windowCount) {
                timeline.getWindow(index, Timeline.Window()).durationMs
                    .takeIf { it != C.TIME_UNSET && it > 0 }
                    ?.let { return it }
            }
        }
        return item.claimedDurationMs()
    }

    /**
     * Loads the standby with the queue, on the next song at its beginning, and
     * leaves it buffering silently. Nothing is committed: a skip, a queue edit
     * or a pause during arming costs nothing but the decoder it was holding.
     */
    private fun begin(planned: AppleCrossfade.Plan) {
        val out = active()
        val into = standby()
        if (out === into) return
        val nextIndex = out.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET || nextIndex < 0 || nextIndex >= out.mediaItemCount) return
        // Copied whole, index for index, so the standby's queue is the same queue.
        val items = runCatching {
            (0 until out.mediaItemCount).map { out.getMediaItemAt(it) }
        }.getOrNull() ?: return
        if (nextIndex >= items.size) return

        plan = planned
        queuedItemCount = items.size
        handedOff = false
        outgoing = out
        incoming = into
        outClock.reset()

        TrackLog.d(
            TAG,
            "arm ${if (planned.automatic) "automatic" else "manual"} start=${planned.incomingStartMs}ms " +
                "out=${planned.fadeOut.startMs}+${planned.fadeOut.durationMs}ms " +
                "in=${planned.fadeIn.startMs}+${planned.fadeIn.durationMs}ms " +
                "cross=${planned.crossingMs ?: "levels"} at=${out.currentPosition}ms",
            out.currentMediaItem?.mediaId,
        )

        holdAtEnd(out)

        // The incoming song inherits the listener's settings, not whatever the
        // standby was left on last time.
        into.skipSilenceEnabled = out.skipSilenceEnabled
        into.repeatMode = out.repeatMode
        into.shuffleModeEnabled = out.shuffleModeEnabled
        into.setPlaybackSpeed(AppSettings.playbackSpeed.value)
        into.volume = 0f
        into.setMediaItems(items, nextIndex, 0L)
        into.playWhenReady = false
        into.prepare()

        phase = Phase.ARMING
    }

    /**
     * Stops [out] reading on into the next song, so the handoff can cut its
     * queue without a break in its sound.
     *
     * A player reads ahead of what it plays by everything its sink holds, so
     * it starts reading the next item that far before its own song ends.
     * [handOff] then removes that item, and Media3, finding the period its
     * renderers are reading gone, flushes the sink: the song still fading out
     * drops out for a moment. Pausing at the end of the item keeps the
     * renderers on this song. It has to be set before the read-ahead reaches
     * the next song, or setting it flushes too, so it is skipped when that is
     * already too late; arming early enough makes that rare.
     */
    private fun holdAtEnd(out: ExoPlayer) {
        val duration = out.duration
        if (duration == C.TIME_UNSET || duration <= 0L) return
        if (duration - out.currentPosition <= readAheadMs()) {
            TrackLog.d(
                TAG,
                "end not held: ${duration - out.currentPosition}ms left, read-ahead ${readAheadMs()}ms",
                out.currentMediaItem?.mediaId,
            )
            return
        }
        out.pauseAtEndOfMediaItems = true
        heldAtEnd = out
    }

    /** Undoes [holdAtEnd]. Idempotent; never flushes. */
    private fun releaseHold() {
        heldAtEnd?.pauseAtEndOfMediaItems = false
        heldAtEnd = null
    }

    /** How far before its song's end the session player starts reading the next one, with room to spare. */
    private fun readAheadMs(): Long {
        val lead = sinkLeadMs().takeIf { it > 0L } ?: FALLBACK_SINK_LEAD_MS
        return lead + READ_AHEAD_MARGIN_MS
    }

    /** The latest arming may happen and still leave [holdAtEnd] room. */
    private fun armBeforeReadAheadMs(): Long = readAheadMs() + 2 * IDLE_STEP_MS

    /** Waits for the standby to be ready and the outgoing song to reach the planned start. */
    private fun driveArming() {
        val out = outgoing ?: return bail()
        val into = incoming ?: return bail()
        val planned = plan ?: return bail()
        if (!stillWorthFading()) return bail()
        // Paused while armed: the crossfade is no longer imminent.
        if (!out.playWhenReady) return bail()
        if (into.playbackState == Player.STATE_IDLE && into.playerError != null) return bail()
        val position = outClock.read(out)
        if (position < planned.incomingStartMs) return
        if (into.playbackState != Player.STATE_READY) {
            // The next song never got ready in time: let the queue move on
            // plainly rather than starting it halfway up its fade.
            if (position > planned.incomingStartMs + LATE_START_MS) bail()
            return
        }
        startFade(out, into, planned, position)
    }

    /** Starts the incoming song from its beginning under the outgoing one. */
    private fun startFade(out: ExoPlayer, into: ExoPlayer, planned: AppleCrossfade.Plan, position: Double) {
        into.volume = planned.inLevel(position)
        into.playWhenReady = true
        TrackLog.d(
            TAG,
            "crossfade start at out=${out.currentPosition}ms",
            out.currentMediaItem?.mediaId,
        )
        phase = Phase.FADING
    }

    /**
     * Moves the session onto the incoming player: queue index, metadata, the
     * notification, the UI and audio focus all follow. From here [outgoing]
     * is the idle player, still audible, fading out.
     */
    private fun handOff(out: ExoPlayer, into: ExoPlayer) {
        if (handedOff) return
        // AutoPlay may have appended to the queue since the standby copied it.
        reconcileQueue(out, into)
        TrackLog.d(
            TAG,
            "handoff at in=${into.currentPosition}ms out=${out.currentPosition}ms",
            out.currentMediaItem?.mediaId,
        )
        listenTo(into)
        handedOff = true
        onHandoff(out, into)
        // The outgoing player still holds the whole queue, and at its song's
        // end would start the next item (the song fading in) a second time.
        // Truncating its queue turns that into STATE_ENDED instead. Seamless
        // only because [holdAtEnd] kept it from reading into these items.
        if (out.mediaItemCount > out.currentMediaItemIndex + 1) {
            out.removeMediaItems(out.currentMediaItemIndex + 1, out.mediaItemCount)
        }
    }

    /** Copies onto the standby anything appended to the queue while it was arming or fading. */
    private fun reconcileQueue(out: ExoPlayer, into: ExoPlayer) {
        val appended = runCatching {
            (queuedItemCount until out.mediaItemCount).map { out.getMediaItemAt(it) }
        }.getOrNull().orEmpty()
        if (appended.isEmpty()) return
        into.addMediaItems(appended)
        queuedItemCount = out.mediaItemCount
        TrackLog.d(
            TAG,
            "reconciled ${appended.size} appended item(s) onto the incoming player",
            out.currentMediaItem?.mediaId,
        )
    }

    /**
     * The crossfade proper, on the outgoing song's clock as Apple times it: a
     * pause stops that clock, so the crossfade waits where it stands.
     */
    private fun driveFade() {
        val out = outgoing ?: return bail()
        val into = incoming ?: return bail()
        val planned = plan ?: return bail()
        // Before the handoff a failure on the incoming player would go unheard:
        // its fade would stall and the outgoing song would run out under it.
        if (!handedOff && into.playbackState == Player.STATE_IDLE) return bail()

        val outEnded = out.playbackState == Player.STATE_ENDED
        val position = outClock.read(out)
        out.volume = planned.outLevel(position + gainLeadMs(out))
        into.volume = planned.inLevel(position + gainLeadMs(into))

        // Where Apple moves on to the next song, or sooner if the outgoing song
        // is about to run out: until the handoff its queue runs on past it.
        val outRemaining = out.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?.minus(out.currentPosition)
        if (!handedOff && (planned.crossed(position) || (outRemaining != null && outRemaining <= HANDOFF_GUARD_MS))) {
            handOff(out, into)
        }

        if (planned.done(position) || outEnded) {
            handOff(out, into)
            finish()
        }
    }

    // ---- Sleep timer --------------------------------------------------------

    /** Fades the last song out to silence instead of into the next one; see [SleepTimer.afterTrack]. */
    private fun beginSleepFadeOut(fade: Long) {
        val out = active()
        sleepFadeMs = fade.coerceAtLeast(1L)
        sleepFadeStartPositionMs = out.currentPosition
        sleepFadeStartGain = out.volume
        outgoing = out
        incoming = null
        handedOff = false
        TrackLog.d(TAG, "sleep timer due: fading out over ${fade}ms", out.currentMediaItem?.mediaId)
        phase = Phase.SLEEP_FADE
    }

    /** The sleep fade-out, on Apple's fade-out curve. */
    private fun driveSleepFade() {
        val out = outgoing ?: return finishSleepFade()
        // The timer was turned off mid-fade: give the song back at full volume.
        if (!SleepTimer.afterTrack.value) {
            out.volume = 1f
            outgoing = null
            phase = Phase.IDLE
            return
        }
        val elapsed = (out.currentPosition + gainLeadMs(out) - sleepFadeStartPositionMs).coerceAtLeast(0L)
        val progress = (elapsed.toFloat() / sleepFadeMs).coerceIn(0f, 1f)
        out.volume = sleepFadeStartGain * AppleCrossfade.fadeOutLevel(progress)
        val done = progress >= 1f ||
            out.playbackState == Player.STATE_ENDED ||
            out.playbackState == Player.STATE_IDLE
        if (done) finishSleepFade()
    }

    /** Pauses the song the fade-out ran on and retires the timer that asked for it. */
    private fun finishSleepFade() {
        outgoing?.pause()
        outgoing?.volume = 1f
        SleepTimer.due()
        outgoing = null
        phase = Phase.IDLE
    }

    // ---- Ending a crossfade -------------------------------------------------

    /** Ramps the song being dropped away rather than cutting it, so an interruption has no click. */
    private fun driveBail() {
        val leaving = leavingOnBail()
        if (leaving == null) {
            finish()
            return
        }
        val progress = (SystemClock.elapsedRealtime() - bailStartedAt).toFloat() / BAIL_MS
        if (progress < 1f) {
            leaving.volume = bailFromGain * (1f - progress)
            return
        }
        finish()
    }

    /**
     * Abandons whatever is in flight. Before the crossfade is audible there is
     * nothing to unwind; once it is, whichever song is not the session's is
     * ramped away: the incoming song before the handoff, the outgoing tail after.
     */
    private fun bail() {
        if (phase == Phase.IDLE || phase == Phase.BAILING) return
        TrackLog.d(
            TAG,
            "bail from $phase",
            outgoing?.currentMediaItem?.mediaId ?: incoming?.currentMediaItem?.mediaId,
        )
        if (!handedOff && phase != Phase.FADING) {
            finish()
            return
        }
        if (handedOff) incoming?.volume = 1f else outgoing?.volume = 1f
        bailFromGain = leavingOnBail()?.volume ?: 0f
        bailStartedAt = SystemClock.elapsedRealtime()
        phase = Phase.BAILING
    }

    private fun leavingOnBail(): ExoPlayer? = if (handedOff) outgoing else incoming

    private fun finish() {
        if (phase != Phase.IDLE) {
            TrackLog.d(
                TAG,
                "finish from $phase",
                outgoing?.currentMediaItem?.mediaId ?: incoming?.currentMediaItem?.mediaId,
            )
            settledAt = SystemClock.elapsedRealtime()
        }
        // First: a crossfade that never handed off leaves the outgoing player as
        // the session, and it must not pause at the end of its song.
        releaseHold()
        if (handedOff) {
            incoming?.volume = 1f
            outgoing?.let(::retire)
        } else {
            outgoing?.volume = 1f
            incoming?.let(::retire)
        }
        outgoing = null
        incoming = null
        handedOff = false
        plan = null
        queuedItemCount = 0
        outClock.reset()
        phase = Phase.IDLE
    }

    /** Still a next song, still switched on. */
    private fun stillWorthFading(): Boolean =
        AppSettings.crossfadeMode.value != CrossfadeMode.OFF && (outgoing ?: active()).hasNextMediaItem()

    /** Empties a player and puts it back at full volume and the listener's speed. */
    private fun retire(player: ExoPlayer) {
        player.stop()
        player.clearMediaItems()
        player.pauseAtEndOfMediaItems = false
        player.volume = 1f
        player.setPlaybackSpeed(AppSettings.playbackSpeed.value)
    }

    /** The set length: Apple's fallback in Automatic, the length in Manual. */
    private fun crossfadeMs(): Long =
        AppSettings.crossfadeSeconds.value
            .coerceIn(AppleCrossfade.MIN_SECONDS, AppleCrossfade.MAX_SECONDS) * 1_000L

    private companion object {
        const val TAG = "BitChordCrossfade"

        /** A crossfade is planned once the song is this close to its end. */
        const val PLAN_WINDOW_MS = 60_000L

        /** How long before the crossfade the standby starts buffering the next song. */
        const val ARM_LEAD_MS = 4_000L

        /** How late a crossfade may still start as planned. */
        const val LATE_START_MS = 500L

        /** Read-ahead beyond the sink's own lead: the decoder and a late tick or two. */
        const val READ_AHEAD_MARGIN_MS = 1_500L

        /** The sink's lead when it has not said: about four seconds on a float route. */
        const val FALLBACK_SINK_LEAD_MS = 6_000L

        /** Hand off this close to the outgoing song's end at the latest. */
        const val HANDOFF_GUARD_MS = 400L

        /** How long an interrupted crossfade takes to ramp away. */
        const val BAIL_MS = 120L

        const val IDLE_STEP_MS = 250L
        const val ARM_STEP_MS = 40L
        const val FADE_STEP_MS = 30L
        const val BAIL_STEP_MS = 15L

        /** Half a fade tick, ns: where a new position report is taken to have landed. */
        const val HALF_TICK_NANOS = FADE_STEP_MS * 500_000L

        /** The furthest a position is moved on past its last report. */
        const val MAX_EXTRAPOLATION_NANOS = 600_000_000L
    }
}
