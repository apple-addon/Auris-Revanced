package com.music.bitchord.ui.components

import com.music.bitchord.data.account.TurnKeeper
import com.music.bitchord.data.account.Turn
import androidx.media3.common.Player
import android.os.Looper
import android.os.Handler
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The video that is playing, held outside any one screen so it outlives them.
 *
 * Apple Music's video is one playback in three sizes: full screen, the player
 * (the video where the artwork goes, with the usual controls), and the mini
 * bar. Back steps down a size and never stops the video; only playing
 * something else ends it. The player is built once per title here, and each
 * size only attaches its own surface to it.
 */
object VideoSession {
    enum class Stage { FULL, PLAYER, MINI }

    class Active(
        val key: String,
        val player: ExoPlayer,
        val title: String,
        val artist: String,
        val artworkUrl: String?,
        val durationMs: Long,
    )

    private val _active = MutableStateFlow<Active?>(null)
    val active: StateFlow<Active?> = _active.asStateFlow()

    private val _stage = MutableStateFlow(Stage.FULL)
    val stage: StateFlow<Stage> = _stage.asStateFlow()

    /**
     * The stream a music video was opened with, by catalogue id: going full
     * screen again must re-attach to the same player, not ask the addon for
     * a new session (a new manifest would restart the video).
     */
    private var loaded: Pair<String, com.music.bitchord.data.apple.AppleTvPlayback>? = null

    fun loadedPlayback(id: String) = loaded?.takeIf { it.first == id && _active.value != null }?.second

    fun rememberLoaded(id: String, playback: com.music.bitchord.data.apple.AppleTvPlayback) {
        loaded = id to playback
    }


    /** Clears the screen state that opened the video, once it really ends. */
    private var onClosed: (() -> Unit)? = null

    private var buttons: VideoButtons? = null

    /** A key of the headphones, a watch or the car; false when no video is open or it is none of a player's. */
    fun pressed(key: Int): Boolean = buttons?.pressed(key) == true

    private fun letGo() {
        buttons?.release()
        buttons = null
        _active.value?.player?.release()
    }

    /** The player for [key], built by [build] the first time it is asked for. */
    /** Counts what the video that is open reads. */
    @Volatile
    internal var meter: com.music.bitchord.playback.CountingBandwidthMeter? = null

    fun obtain(
        key: String,
        title: String,
        artist: String,
        artworkUrl: String?,
        durationMs: Long,
        build: () -> ExoPlayer,
    ): ExoPlayer {
        _active.value?.let { if (it.key == key) return it.player }
        letGo()
        val player = build()
        buttons = VideoButtons(player)
        player.addListener(turns)
        Turn.stopWith(TurnKeeper.Source.VIDEO) { _ -> Handler(Looper.getMainLooper()).post(::fallAsleep) }
        _active.value = Active(key, player, title, artist, artworkUrl, durationMs)
        reportTurn()
        _stage.value = Stage.FULL
        return player
    }

    /** How much the film that plays loads ahead. */
    internal var load: FilmLoad? = null

    /** The keys and lists of the film that plays. */
    @Volatile
    internal var fairPlay: com.music.bitchord.data.apple.FairPlaySession? = null

    /** [next] goes on where the film is now, in the place of the player there was; see [changeFilm]. */
    internal fun take(key: String, next: ExoPlayer, behind: FilmBehind) {
        val was = _active.value ?: return next.release()
        val old = was.player
        old.removeListener(turns)
        behind.load?.let {
            it.aheadUs = Long.MAX_VALUE
            load = it
        }
        behind.meter?.let { meter = it }
        behind.fairPlay?.let { fairPlay = it }
        if (old.playWhenReady) next.play()
        old.pause()
        // One decoder at a time may draw on the film's surface.
        old.clearVideoSurface()
        buttons?.release()
        buttons = VideoButtons(next)
        next.addListener(turns)
        _active.value = Active(key, next, was.title, was.artist, was.artworkUrl, was.durationMs)
        Handler(Looper.getMainLooper()).postDelayed(old::release, 200)
    }

    /** The account plays on one device at a time, videos too: see [Turn]. */
    private val turns = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) Turn.pressed(TurnKeeper.Source.VIDEO)
            reportTurn()
        }

        override fun onPlaybackStateChanged(playbackState: Int) = reportTurn()

        override fun onPlaybackSuppressionReasonChanged(reason: Int) = reportTurn()
    }

    private fun reportTurn() {
        val player = _active.value?.player
        Turn.playing(
            TurnKeeper.Source.VIDEO,
            on = player != null && player.playWhenReady &&
                player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
                (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING),
        )
    }

    /** Switched back to this device: the video goes on where it stopped; false when it is closed by now. */
    fun goOn(): Boolean {
        val player = _active.value?.player ?: return false
        player.play()
        return true
    }

    /** What to call when the video is closed for good (the opener's dismiss). */
    fun bindDismiss(dismiss: () -> Unit) {
        onClosed = dismiss
    }

    /**
     * A new title is being opened: the old player goes, without dismissing
     * the opener, which is already showing the new one.
     */
    fun replacing() {
        loaded = null
        fairPlay = null
        letGo()
        _active.value = null
        _stage.value = Stage.FULL
        reportTurn()
    }

    /** Whether the session is already playing this manifest. */
    fun plays(manifestUrl: String) = _active.value?.key?.startsWith(manifestUrl + "|") == true

    fun toFull() = VideoHandOver.away { if (_active.value != null) _stage.value = Stage.FULL }

    /** Off the full screen, its picture going on to its place on the page. */
    fun toPlayerFromFull() = VideoHandOver.away(::toPlayer)

    /** Whether its page was opened from the bar, and comes up from there; from full screen it is there already. */
    var cameFromBar = false
        private set

    fun toPlayer() {
        if (_active.value == null) return
        cameFromBar = _stage.value == Stage.MINI
        if (cameFromBar) VideoHandOver.still = null
        _stage.value = Stage.PLAYER
    }
    fun toMini() { if (_active.value != null) _stage.value = Stage.MINI }

    /** The sleep timer ran out: the video stops where it is, whatever size it has. */
    fun fallAsleep() {
        _active.value?.player?.pause()
    }

    /** The video ends: its player is released and its opener dismissed. */
    fun close() {
        val dismiss = onClosed
        onClosed = null
        loaded = null
        fairPlay = null
        letGo()
        _active.value = null
        _stage.value = Stage.FULL
        reportTurn()
        dismiss?.invoke()
    }
}
