package com.music.bitchord.ui.components

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator
import com.music.bitchord.data.apple.AppleTvPlayback
import com.music.bitchord.data.apple.FairPlaySession
import com.music.bitchord.data.apple.PictureSizes
import com.music.bitchord.perf.Marks
import com.music.bitchord.playback.CountingBandwidthMeter
import kotlinx.coroutines.delay

/*
 * Another picture without opening the film anew (the user, 2026-12-30: "just change the format, like it happens in OTT
 * platforms", and at once). A second player gets the new picture ready behind the one that plays, up to its first frame at
 * a moment just ahead, drawn where nobody sees it. When the film reaches that moment the second one goes on and the first
 * one goes: no page closes, nothing turns black.
 */

/** The picture the viewer wants: a size (null: Auto), or one picture of it by its [rate]. */
internal data class FilmWish(val size: String?, val rate: Int = 0)

/** What the player in waiting is made for, and what comes with it when it takes over. */
internal class FilmBehind(val wish: FilmWish, val sound: FilmSound?) {
    var meter: CountingBandwidthMeter? = null
    var load: FilmLoad? = null
    var fairPlay: FairPlaySession? = null
}

/**
 * Media3's own loading, starting once half a second is there. In waiting no more than [aheadUs]: two films in full would
 * be more than the memory of a small phone, and would take the line from the one that plays.
 */
internal class FilmLoad : DefaultLoadControl(
    DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE),
    DEFAULT_MIN_BUFFER_MS, DEFAULT_MIN_BUFFER_MS, DEFAULT_MAX_BUFFER_MS, DEFAULT_MAX_BUFFER_MS,
    START_MS, START_MS, AGAIN_MS, AGAIN_MS,
    C.LENGTH_UNSET, false, false, 0, false,
) {
    @Volatile
    var aheadUs = Long.MAX_VALUE

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean =
        goesOn(super.shouldContinueLoading(parameters), parameters.bufferedDurationUs, aheadUs)

    companion object {
        // Start once half a second is buffered rather than Media3's 2.5 s: the picture is the same rung either way, it only
        // stops waiting on more of it. A stall still waits for 2 s before it carries on.
        private const val START_MS = 500
        private const val AGAIN_MS = 2_000
        const val WAITING_US = 8_000_000L
        const val LEAVING_US = 4_000_000L
        private const val LEAST_US = 3_000_000L

        /**
         * [usual]: Media3's answer, which is no as soon as the memory for a film is full. In 4K it is full of picture alone:
         * another sound, chosen then, was never loaded, and the film stood for five seconds until it gave up (2026-12-30).
         * So what is about to run out is always loaded.
         */
        fun goesOn(usual: Boolean, bufferedUs: Long, aheadUs: Long): Boolean =
            bufferedUs < aheadUs && (usual || bufferedUs < LEAST_US)
    }
}

/** When the one in waiting takes over. */
internal enum class TakeOver {
    NOW, SOON, AGAIN;

    companion object {
        /** [left]: how far the film is from the frame that waits, in ms; [plays]: whether it moves at all. */
        fun of(left: Long, plays: Boolean): TakeOver = when {
            !plays -> if (left in -STILL_MS..STILL_MS) NOW else AGAIN
            left > NEAR_MS -> SOON
            left >= -LATE_MS -> NOW
            // Gone past it: a little further ahead, out of what is loaded already.
            else -> AGAIN
        }

        private const val STILL_MS = 45L
        private const val NEAR_MS = 14L
        /** So much of the film may come twice: less than one notices, and it saves another try. */
        private const val LATE_MS = 180L
    }
}

private const val LEAD_MS = 650L
private const val GIVE_UP_MS = 15_000L

/**
 * [to], or a millisecond beside it for a player that stands [there] already: it takes a seek to its own place for done and
 * draws nothing, and the size waited for that frame until it gave up (another sound first, another size after it).
 */
internal fun placeToGo(to: Long, there: Long): Long = if (to != there) to else if (to > 0L) to - 1L else 1L

/** What a film's player is kept under. */
internal fun filmKey(playback: AppleTvPlayback, title: String): String =
    listOf(playback.manifestURL, playback.licenseURL, playback.type, title, playback.drm).joinToString("|")

/**
 * [playback] behind the film that plays, up to a first frame nobody sees. On the main thread. Made when the viewer taps, or
 * already when the menu opens; let go with [release] when it is not wanted.
 */
internal class FilmInWaiting(
    private val context: Context,
    val playback: AppleTvPlayback,
    private val title: String,
    var wish: FilmWish,
) {
    private val old: ExoPlayer = checkNotNull(VideoSession.active.value).player
    private val behind = FilmBehind(wish, old.currentTracks.sounds("").firstOrNull { it.selected })
    private val nowhere = SurfaceTexture(false)
    private val unseen = Surface(nowhere)
    private var at = moment(LEAD_MS)
    private var drawn = false
    /** How long this phone takes from being sent somewhere to the frame there, by the last time. */
    private var takes = 420L
    private var sentAt = 0L
    private var goneAt = SystemClock.elapsedRealtime()
    /** What is in force here: the picture that is wanted, and the sound and the subtitles the film had then. */
    private var chosen: List<Any?>? = null
    private fun asked(): List<Any?> = listOf(
        wish,
        old.currentTracks.sounds("").firstOrNull { it.selected }?.let { it.name to it.format },
        old.currentTracks.words().firstOrNull { (group, i) -> group.isTrackSelected(i) }?.let { (group, i) -> group.getTrackFormat(i).run { label to language } },
        C.TRACK_TYPE_TEXT in old.trackSelectionParameters.disabledTrackTypes,
        old.playbackParameters.speed,
    )
    private var over = false
    var failed: PlaybackException? = null
        private set
    private val watch = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            drawn = true
        }

        override fun onPlayerError(error: PlaybackException) {
            failed = error
        }
    }
    private val next = buildVideoPlayer(context, playback.copy(startPositionMs = at), title, behind).apply {
        addListener(watch)
        volume = old.volume
        playbackParameters = old.playbackParameters
        setVideoSurface(unseen)
    }

    /** Where the film will be in [lead] ms; the beginning of a piece when one comes about then: nothing before it to load. */
    private fun moment(lead: Long): Long {
        val now = old.currentPosition.coerceAtLeast(0L)
        if (!old.isPlaying) return now
        val then = now + (lead * old.playbackParameters.speed).toLong()
        val pieces = (old.currentManifest as? androidx.media3.exoplayer.hls.HlsManifest)?.mediaPlaylist?.segments.orEmpty()
        val at = pieces.binarySearchBy(then * 1_000) { it.relativeStartTimeUs }.let { if (it < 0) -it - 1 else it }
        return pieces.getOrNull(at)?.let { it.relativeStartTimeUs / 1_000 }?.takeIf { it - then <= PIECE_NEAR_MS } ?: then
    }

    private fun go(to: Long) {
        at = placeToGo(to, next.currentPosition)
        drawn = false
        sentAt = SystemClock.elapsedRealtime()
        goneAt = sentAt
        next.seekTo(at)
    }

    private fun lead() = (takes * 5 / 4 + 60).coerceIn(260L, 1_600L)

    private fun ready(): Boolean {
        // The viewer may choose another sound first and another size after it: the one in waiting follows both.
        val asked = asked()
        if (chosen != asked && next.currentTracks.groups.isNotEmpty() && old.currentTracks.groups.isNotEmpty()) {
            val first = chosen == null
            chosen = asked
            next.playbackParameters = old.playbackParameters
            if (next.choose(old, wish)) go(if (first || !old.isPlaying) at else moment(maxOf(lead(), 800L)))
        }
        // Ready, and yet no word of a frame: it is sent again instead of waited for.
        if (!drawn && next.playbackState == Player.STATE_READY && SystemClock.elapsedRealtime() - goneAt > NO_FRAME_MS) go(moment(maxOf(lead(), 800L)))
        if (chosen != asked || !drawn || next.playbackState != Player.STATE_READY) return false
        if (sentAt > 0L) {
            takes = SystemClock.elapsedRealtime() - sentAt
            sentAt = 0L
        }
        // With less than this it would take over and stand (a film changed to 1080p stood for two seconds, 2026-12-30).
        return !old.isPlaying || next.bufferedPosition - next.currentPosition >= ENOUGH_MS ||
            next.duration > 0L && next.bufferedPosition >= next.duration - ENOUGH_MS
    }

    /** While it is not wanted yet: its frame is always one the film comes to next, so that a tap finds it there. */
    fun follow() {
        // The film comes first on the line: nothing more for this one while the film waits or has little left.
        val short = old.playbackState == Player.STATE_BUFFERING ||
            old.isPlaying && old.bufferedPosition - old.currentPosition < FILM_FIRST_MS
        behind.load?.aheadUs = if (short) 0L else FilmLoad.WAITING_US
        if (!ready()) return
        val left = at - old.currentPosition
        if (if (old.isPlaying) left !in 0L..FAR_MS else left !in -45L..45L) go(moment(maxOf(lead(), 800L)))
    }

    /** Takes over as soon as its frame is the film's; false when it cannot. */
    suspend fun take(began: Long): Boolean {
        // The whole line for the new picture: the old one has seconds left and goes anyway.
        val load = VideoSession.load
        load?.aheadUs = FilmLoad.LEAVING_US
        behind.load?.aheadUs = FilmLoad.WAITING_US
        try {
            return takeOver(began)
        } finally {
            if (!over) load?.aheadUs = Long.MAX_VALUE
        }
    }

    private suspend fun takeOver(began: Long): Boolean {
        var tries = 1
        while (failed == null && SystemClock.elapsedRealtime() - began < GIVE_UP_MS) {
            if (!ready()) {
                delay(8)
                continue
            }
            when (TakeOver.of(at - old.currentPosition, old.isPlaying)) {
                TakeOver.SOON -> delay((at - old.currentPosition - 8).coerceIn(1L, 12L))
                TakeOver.AGAIN -> {
                    go(moment(lead() + 120L * (tries - 1)))
                    tries++
                }
                TakeOver.NOW -> {
                    val off = old.currentPosition - at
                    over = true
                    next.removeListener(watch)
                    VideoSession.take(filmKey(playback, title), next, behind)
                    letSurfaceGo()
                    Marks.say("video: changed after ${SystemClock.elapsedRealtime() - began} ms, $tries tries, $off ms off")
                    return true
                }
            }
        }
        Marks.say("video: not changed after ${SystemClock.elapsedRealtime() - began} ms, ${failed?.errorCodeName ?: "drawn $drawn, state ${next.playbackState}, $tries tries"}")
        return false
    }

    fun release() {
        if (over) return
        over = true
        next.release()
        letSurfaceGo()
    }

    // The decoder draws into it until it has the film's own surface.
    private fun letSurfaceGo() {
        Handler(Looper.getMainLooper()).postDelayed({
            unseen.release()
            nowhere.release()
        }, 1_500)
    }

    private companion object {
        const val PIECE_NEAR_MS = 700L
        const val FAR_MS = 3_000L
        const val NO_FRAME_MS = 1_200L
        const val ENOUGH_MS = 1_200L
        const val FILM_FIRST_MS = 5_000L
    }
}

/**
 * [playback] in the place of what plays, showing [wish]; false when it cannot be had, and then nothing has changed.
 * [waiting]: one made ready before. On the main thread; called off, it leaves everything as it is.
 */
internal suspend fun changeFilm(context: Context, playback: AppleTvPlayback, title: String, wish: FilmWish, waiting: FilmInWaiting? = null): Boolean {
    val began = SystemClock.elapsedRealtime()
    val old = VideoSession.active.value?.player ?: return false
    val one = waiting ?: FilmInWaiting(context, playback, title, wish)
    one.wish = wish
    try {
        if (one.take(began)) return true
    } finally {
        one.release()
    }
    if (one.failed == null) return false
    // A phone that cannot decode two films side by side: one after the other, at this place. The last picture stands meanwhile.
    val alone = FilmBehind(wish, old.currentTracks.sounds("").firstOrNull { it.selected })
    val cold = buildVideoPlayer(context, playback.copy(startPositionMs = old.currentPosition.coerceAtLeast(0L)), title, alone)
    cold.volume = old.volume
    cold.playbackParameters = old.playbackParameters
    cold.addListener(object : Player.Listener {
        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
            if (tracks.groups.isEmpty()) return
            cold.removeListener(this)
            cold.choose(old, wish)
        }
    })
    VideoSession.take(filmKey(playback, title), cold, alone)
    Marks.say("video: changed one after the other")
    return true
}

/** [wish], and the sound and the subtitles [old] has; true when that is not what the player chose by itself. */
private fun ExoPlayer.choose(old: ExoPlayer, wish: FilmWish): Boolean {
    val pictures = currentTracks.pictures()
    val picture = pictures.firstOrNull { wish.rate > 0 && it.bitrate == wish.rate }?.override
        ?: wish.size?.let { size -> PictureSizes.nearest(pictures.map { it.size }, size)?.let(pictures::only) }
    val heard = old.currentTracks.sounds("").firstOrNull { it.selected }
    // Left as it is when the player took that sound by itself: a second list of the same is a third of a second.
    val sound = heard?.let { currentTracks.sounds("").take(it.name, it.format) }?.takeIf { !it.selected }?.override
    val words = old.currentTracks.words().firstOrNull { (group, i) -> group.isTrackSelected(i) }?.let { (group, i) ->
        val read = group.getTrackFormat(i)
        currentTracks.words().firstOrNull { (g, at) -> g.getTrackFormat(at).run { label == read.label && language == read.language } }
            ?.let { (g, at) -> TrackSelectionOverride(g.mediaTrackGroup, at) }
    }
    val all = listOfNotNull(picture, sound, words)
    val new = all.any { !plays(it) }
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, C.TRACK_TYPE_TEXT in old.trackSelectionParameters.disabledTrackTypes)
        .apply { all.forEach(::setOverrideForType) }
        .build()
    return new
}

private fun androidx.media3.common.Tracks.words() = groups.filter { it.type == C.TRACK_TYPE_TEXT }
    .flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { g to it } }

/** Whether exactly the tracks of [override] are the ones chosen now. */
internal fun Player.plays(override: TrackSelectionOverride): Boolean =
    currentTracks.groups.firstOrNull { it.mediaTrackGroup == override.mediaTrackGroup }
        ?.let { g -> (0 until g.length).filter(g::isTrackSelected).toSet() == override.trackIndices.toSet() } == true
