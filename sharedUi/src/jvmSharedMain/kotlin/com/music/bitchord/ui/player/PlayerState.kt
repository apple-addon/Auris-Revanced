package com.music.bitchord.ui.player

import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import com.music.bitchord.playback.PlaybackPosition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import coil3.PlatformContext
import coil3.compose.LocalPlatformContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.size.Precision
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.MINI_ART_PX
import com.music.bitchord.data.model.artworkAt
import coil3.request.crossfade
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The looping clip some releases publish alongside their cover, for [song], or
 * null — a miss is the normal answer.
 */
@Composable
fun rememberCanvasArtwork(song: Song, isPlaying: Boolean = true): CanvasArtwork? {
    val playing = androidx.compose.runtime.rememberUpdatedState(isPlaying)
    val canvasEnabled by PlayerSettings.animatedCanvas.collectAsStateWithLifecycle()
    val canvasOverCellular by PlayerSettings.canvasOverCellular.collectAsStateWithLifecycle()
    val prioritizeSpotifyCanvas by PlayerSettings.prioritizeSpotifyCanvas.collectAsStateWithLifecycle()
    val spotifyCanvasEnabled by PlayerSettings.spotifyCanvasEnabled.collectAsStateWithLifecycle()
    val meteredConnection by PlayerSettings.meteredConnection.collectAsStateWithLifecycle()
    // The switch turns the feature off outright; this is the narrower "not
    // over cellular" case — see [PlayerSettings.canvasOverCellular] for why a
    // clip's own loop makes that worth guarding separately from a still image.
    val canvasAllowedNow = canvasEnabled && (meteredConnection != true || canvasOverCellular)
    // Keyed on the song's identity rather than its videoId: a version switch
    // swaps the videoId for another cut of the *same* song, and a canvas is
    // searched for by title and artist — resetting here threw the clip out
    // mid-loop, blanked the player down to the still sleeve and restarted it,
    // which is the flicker. A different song keys differently and starts
    // clean; the same-titled-impostor case is guarded where the clip is
    // adopted, by [CanvasArtwork.matches].
    // Seeded from the cache on the first frame, not one frame later in the
    // effect: the player opening from the bar was built without its clip for
    // that frame (and longer on a slow phone), so it could not take the
    // bar's paused frame and showed the still cover first (2026-12-13, user).
    var canvas by remember(song.title, song.artist) {
        mutableStateOf(if (canvasAllowedNow) PlayerPlatform.host.cachedCanvas(song) else null)
    }
    LaunchedEffect(song.videoId, song.albumName, canvasAllowedNow, prioritizeSpotifyCanvas, spotifyCanvasEnabled) {
        if (!canvasAllowedNow) {
            canvas = null
            return@LaunchedEffect
        }
        // Anything already settled for this track paints immediately: a
        // reopened player, or a track coming round again in the queue.
        //
        // Across a version switch the clip found for the last cut is carried
        // over rather than dropped — same title and artist, so the same
        // search, so the same clip — and only while it still *answers* to
        // what is playing: [CanvasArtwork.matches] is what stops a preserved
        // clip from being a different song's that happens to share a title.
        canvas = PlayerPlatform.host.cachedCanvas(song)
            ?: canvas?.takeIf { it.matches(song.title, song.artist, song.albumName) }

        // The album name is looked up separately and lands a moment after the
        // player opens, and it is the field that makes the catalogue searches
        // match. Give it that moment: if it arrives, this effect restarts and
        // all that was spent waiting is the wait. If it never does — a track
        // with no album, or a lookup that failed — the search still goes out,
        // just a beat later, which is imperceptible for decoration.
        // A song whose clip is asked for by its catalogue id needs neither:
        // the id is all the question, and the answer is a few hundred bytes.
        // It goes out alongside the song's own audio, and the clip is in
        // hand by the time the sound starts (it waited 0.7 s for the album
        // and then for the sound before asking, ~4 s on a first song).
        val byId = canvas == null && PlayerPlatform.host.canvasById(song)
        val asked = System.nanoTime()
        val unknown = canvas == null
        com.music.bitchord.data.TransitionLog.note { "clip " + if (!unknown) "already known" else if (byId) "asked for by id" else "to be searched for" }
        val early = if (byId) async { PlayerPlatform.host.canvasFor(song) } else null
        if (canvas == null && !byId && song.albumName == null) delay(ALBUM_SETTLE_MS)
        // A new clip is a catalogue search and then a video download, and a
        // track that has just been tapped or skipped to is still fetching its
        // own first audio over the same link. Decoration waits for the sound
        // (or 8 s), and a track skipped past before then never searches.
        // An answer asked for by id is already on its way and is taken as it
        // lands: opened on a paused song, the player stood on the still
        // cover's colours for those 8 s and then changed.
        if (canvas == null && early == null) {
            withTimeoutOrNull(CANVAS_AFTER_AUDIO_MAX_MS) {
                androidx.compose.runtime.snapshotFlow { playing.value }.first { it }
            }
        }
        // Keep what an earlier pass found if this one comes back empty, rather
        // than pulling a playing clip out from under itself.
        canvas = (early?.await() ?: PlayerPlatform.host.canvasFor(song)) ?: canvas
        if (unknown) com.music.bitchord.data.TransitionLog.note {
            (if (canvas == null) "no clip" else "clip found") + " after ${(System.nanoTime() - asked) / 1_000_000} ms"
        }
    }

    return canvas
}

/**
 * The player's cover: the one request every surface draws it from, whether it
 * has loaded, and the bounded retries after a failure.
 *
 * Everything here is keyed on the cover's [url] — see [rememberPlayerArtwork].
 */
@Stable
internal class PlayerArtwork(
    val url: String?,
    private val context: PlatformContext,
    /**
     * The size of the copy to decode, in pixels — the width of the window the
     * player is drawn in, capped at the largest rung on the ladder.
     *
     * Kept here rather than read from a constant because it is the size the
     * screen can actually show: asking for the largest rung on every screen
     * decodes a cover several times the size of the window it is drawn on, and
     * it is that bitmap — not the picture — that costs the frame.
     */
    private val artPx: Int,
    /** The same cover at the mini player's size — see [smallRequest]. */
    private val smallUrl: String? = null,
) {
    /**
     * The mini player's copy of this cover, shown under the sharp one until
     * that has loaded. The player opens out of the bar with the bar's cover
     * in hand: without it the sleeve opened empty and the sharp cover popped
     * in partway up, and with it the sharp one fades in over the same picture.
     */
    val smallRequest: ImageRequest? by derivedStateOf {
        smallUrl?.let { miniCoverRequest(context, it) }
    }

    /**
     * Whether the cover is on screen. Keyed on the artwork rather than on the
     * track, because that is what it actually describes and because only Coil
     * can set it back to true.
     */
    var loaded by mutableStateOf(false)
        private set

    /**
     * The decoded cover's width over its height, once Coil has one.
     *
     * The player's banner is a shape the cover is not, so whether "the whole
     * image" fits inside it is a question only the image's own aspect can
     * answer — see the artwork's uncrop transform in `NowPlayingScreen`.
     */
    var aspect by mutableStateOf<Float?>(null)
        private set

    /**
     * Which go at this cover we are on, and the reason there is more than one.
     *
     * Coil does not retry: a request that fails is over, and the state it leaves
     * behind is the state this screen keeps until the model changes — which,
     * keyed on the cover, means until the next track. One dropped connection at
     * the wrong moment and the player showed its placeholder tile for a song it
     * would have drawn perfectly a second later, with the widget and the
     * notification both showing the cover from cache the whole time.
     *
     * Bounded and spaced, because the usual reason a cover fails is that there
     * is no network at all, and a retry per recomposition — which is what an
     * unremembered request effectively gave — is a spin, not a recovery.
     */
    var attempt by mutableIntStateOf(0)
        private set

    /** Latched on an error, and only upwards — cleared by the retry itself. */
    internal var failed by mutableStateOf(false)

    /**
     * The one request for this cover, built once.
     *
     * Built once rather than inline at the sleeve, because Coil compares models
     * to decide whether to start a new load, and two separately built requests
     * are never equal — `ImageRequest` has no `equals`, and neither does the
     * size resolver `.size()` hands it. Inline, *every recomposition* was a new
     * load. The player recomposes at least twice a second off the position
     * tick, and each pass pushed the painter back through Loading before it
     * settled on Success again, which is exactly the [loaded] this screen hangs
     * the full-bleed banner, the sleeve's shadow and its placeholder icon on.
     *
     * Remembered on the cover and the attempt, so it changes when the picture
     * changes and when a retry is deliberately asked for, and at no other time.
     */
    val request: ImageRequest by derivedStateOf {
        val attempt = attempt
        ImageRequest.Builder(context)
            .data(url)
            .size(artPx)
            // The cover is decoded at the size the screen can show, and a
            // source smaller than that is left at its own size rather than
            // blown up to fill the request: an upscaled copy is more pixels to
            // hold and no more picture to look at. Coil's painter asks for the
            // same thing by default; said here so the request means it on its
            // own.
            .precision(Precision.INEXACT)
            // Said here rather than left to the sleeve's ContentScale.Crop, so
            // the copy the playback service decodes ahead for the next songs
            // (PlaybackService.warmUpcomingArt) asks for the same thing and is
            // taken from memory instead of decoded again on the skip.
            .scale(coil3.size.Scale.FILL)
            // What makes a retry a new request as far as Coil's model comparison
            // is concerned. Only from the second go onwards, so the ordinary
            // request stays byte-identical to the one the mesh and the palette
            // make of the same cover and goes on sharing their memory-cache
            // entry. The disk key is unaffected either way.
            .apply { if (attempt > 0) memoryCacheKeyExtra("attempt", attempt.toString()) }
            // Over the small copy, not in one frame. A cover already in memory
            // is drawn at once, with no fade.
            .crossfade(ART_SHARPEN_MS)
            // Named, and not only shown: over a copy Coil knows to be there the sharp one fades in alone. Else the copy fades
            // out meanwhile, and half way the cover was a fifth darker (2026-12-29).
            .apply { smallUrl?.let { placeholderMemoryCacheKey(it) } }
            .build()
    }

    /** Fed from each painter drawing [request]. */
    fun onState(state: AsyncImagePainter.State) {
        if (state is AsyncImagePainter.State.Success && !loaded) {
            com.music.bitchord.data.TransitionLog.note { "player cover in, from ${state.result.dataSource}" }
            com.music.bitchord.data.TrackLog.d(
                "BitChord",
                "TIMING cover shown from ${state.result.dataSource} ${url?.takeLast(28)}",
            )
        }
        loaded = state is AsyncImagePainter.State.Success
        if (state is AsyncImagePainter.State.Success) {
            val image = state.result.image
            if (image.height > 0 && image.width > 0) {
                aspect = image.width.toFloat() / image.height.toFloat()
            }
        }
        // Only the failure is latched, and only upwards: the retry that clears
        // it is [failed]'s own effect, and clearing it from a Loading state here
        // would cancel that effect's wait every time the painter passed back
        // through Loading.
        if (state is AsyncImagePainter.State.Success) failed = false
        if (state is AsyncImagePainter.State.Error) failed = true
    }

    internal fun retry() {
        failed = false
        attempt++
    }
}

/**
 * The bar's cover, for the bar and for the player that opens out of it: one request, one picture in memory. The bar asked at
 * the size it draws, and a cover without sizes of its own (a file on the phone) was decoded once more for the player, which
 * opened with a dark sleeve that lit up on the way (2026-12-29).
 */
fun miniCoverRequest(context: PlatformContext, url: String): ImageRequest =
    ImageRequest.Builder(context)
        .data(url)
        .size(MINI_ART_PX)
        .precision(Precision.INEXACT)
        .build()

@Composable
internal fun rememberPlayerArtwork(remoteArt: String?, artPx: Int): PlayerArtwork {
    val context = LocalPlatformContext.current
    val artUrl = remoteArt?.artworkAt(artPx)
    // Keyed on the size as well as the cover: a source without a size hint in
    // its URL keeps the same address at every size, and the copy to decode
    // still changes with the window.
    val art = remember(artUrl, artPx) {
        com.music.bitchord.data.TrackLog.d("BitChord", "TIMING cover requested ${artUrl?.takeLast(28)}")
        PlayerArtwork(artUrl, context, artPx, remoteArt?.artworkAt(MINI_ART_PX))
    }
    LaunchedEffect(artUrl, art.failed) {
        // A track with no artwork at all fails immediately and would fail
        // identically three more times: there is no request to make, so there is
        // nothing a second go could do differently.
        if (artUrl == null || !art.failed) return@LaunchedEffect
        // Quickly at first, then now and then for as long as the cover is
        // wanted: giving up left it empty for the rest of a song, or of a live
        // station, after one bad moment on the network.
        delay(if (art.attempt < ART_RETRIES) ART_RETRY_DELAY_MS else ART_LATE_RETRY_MS)
        art.retry()
    }
    return art
}

/**
 * Has the covers and backgrounds of the songs either side of this one ready while the player is open, so
 * that a skip has them at once. The new cover used to be asked for only when its song had started, and the
 * background followed the skip two seconds behind it (2026-12-24). After this song's own cover, one at a
 * time and at the size the player draws: a few hundred KB each, once.
 */
@Composable
internal fun NeighbourCovers(next: Song?, previous: Song?, artPx: Int, own: PlayerArtwork, atRest: () -> Boolean) {
    val context = LocalPlatformContext.current
    val day = appleBackdropIsDay()
    val urls = listOf(rememberRemoteArtworkUrl(next), rememberRemoteArtworkUrl(previous)).filterNotNull()
        .filter { it.artworkAt(artPx) != own.url }.distinct()
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(urls, artPx, own, day) {
        if (urls.isEmpty()) return@LaunchedEffect
        snapshotFlow { own.loaded && atRest() }.first { it }
        delay(NEIGHBOUR_COVERS_AFTER_MS)
        // Nobody sees a skip on a dark screen: then they wait for it to come back.
        lifecycle.currentStateFlow.first { it.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) }
        urls.forEach { url ->
            fullArtworkBlur(context, url, MINI_ART_PX, day)
            coil3.SingletonImageLoader.get(context).execute(PlayerArtwork(url.artworkAt(artPx), context, artPx).request)
        }
    }
}

private const val NEIGHBOUR_COVERS_AFTER_MS = 900L

/**
 * The seek bar's own state: a drag in progress, and where the handle was
 * dropped until the player's position catches up with it.
 */
@Stable
internal class PlayerScrub {
    var scrubbing by mutableStateOf(false)
        private set
    var value by mutableFloatStateOf(0f)
        private set

    /**
     * After releasing the scrubber the player needs to buffer before it
     * reports the new position. Kept showing where the user dropped it so the
     * handle doesn't snap back and then jump forward once loading finishes.
     */
    internal var pendingSeek by mutableStateOf<Float?>(null)

    /** Where the handle is drawn. */
    fun shown(positionMs: Long, durationMs: Long): Float {
        val fraction = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f
        return when {
            scrubbing -> value
            pendingSeek != null -> pendingSeek!!
            else -> fraction.coerceIn(0f, 1f)
        }
    }

    fun drag(to: Float) {
        scrubbing = true
        value = to
    }

    fun release(seekTo: (Float) -> Unit) {
        pendingSeek = value
        seekTo(value)
        scrubbing = false
    }
}

@Composable
internal fun rememberPlayerScrub(trackId: String, position: PlaybackPosition, durationMs: Long): PlayerScrub {
    val scrub = remember { PlayerScrub() }
    var pendingSeek by scrub::pendingSeek

    // Released as soon as the player's own position agrees with where the handle
    // was dropped — and unconditionally a few seconds later whether it agrees or
    // not.
    //
    // The agreement test alone is not enough, because it is the only thing that
    // ever cleared the override: if the position never passes close to the
    // target — a clamped or rejected seek, a rendition swapped underneath, a
    // progress sample that steps straight over the window — nothing releases it
    // and the handle sits frozen at the drop point for the rest of the track.
    // Audio and lyrics follow the real position perfectly throughout, so the
    // failure looks like a stuck seek bar on a track that is playing fine.
    //
    // Tolerance is absolute rather than a share of the duration: two percent is
    // a quarter-second on a jingle and twelve seconds on a long mix, and it is
    // the wall-clock gap that decides whether the handle appears to jump.
    //
    // Watched from inside the effect rather than keyed on the position, so the
    // screen that owns this does not have to read the playhead to drive it.
    LaunchedEffect(durationMs, pendingSeek) {
        val target = pendingSeek ?: return@LaunchedEffect
        if (durationMs <= 0) return@LaunchedEffect
        snapshotFlow { position.positionMs }.first { positionMs ->
            abs(positionMs - (target * durationMs).toLong()) < SEEK_SETTLE_TOLERANCE_MS
        }
        pendingSeek = null
    }
    LaunchedEffect(pendingSeek) {
        if (pendingSeek == null) return@LaunchedEffect
        delay(SEEK_SETTLE_TIMEOUT_MS)
        pendingSeek = null
    }
    LaunchedEffect(trackId) { pendingSeek = null }

    return scrub
}

/**
 * The volume bar's state: the system output level, tweened to whatever the
 * system reports, and followed exactly under a finger.
 */
@Stable
internal class PlayerVolume(
    private val system: SystemVolume,
    private val scope: CoroutineScope,
) {
    /**
     * Animatable rather than plain state: a hardware volume step is a jump of
     * 1/15th of the bar, which reads as a stutter unless it's tweened.
     */
    val level = Animatable(system.level.value)
    var dragging by mutableStateOf(false)
        private set

    private data class Change(val level: Float, val released: Boolean)

    private val changes = MutableStateFlow<Change?>(null)
    private val writeLock = Any()
    private var lastWrittenChange: Change? = null
    private var worker: Job? = null

    @Volatile
    private var closed = false

    init {
        startWorker()
    }

    fun drag(to: Float) {
        dragging = true
        changes.value = Change(to, released = false)
    }

    fun release() {
        dragging = false
        changes.updateAndGet { it?.copy(released = true) } ?: return
        // The exact final value is not left to a timer or a coroutine that
        // composition disposal could cancel. writeLatest also serializes this
        // with any trailing write already in flight.
        writeLatest(force = true)
    }

    private fun writeLatest(force: Boolean = false) {
        synchronized(writeLock) {
            if (closed) return@synchronized
            val latest = changes.value ?: return@synchronized
            if (!force && latest == lastWrittenChange) return@synchronized
            system.set(latest.level)
            lastWrittenChange = latest
        }
    }

    private fun startWorker() {
        synchronized(writeLock) {
            if (closed || !scope.isActive) return
            worker = scope.launch { drainChanges() }
        }
    }

    fun close() {
        val running = synchronized(writeLock) {
            if (closed) return
            closed = true
            worker
        }
        running?.cancel()
    }

    private suspend fun nextChange(previous: Change?): Change =
        changes.first { it != null && it !== previous }!!

    private suspend fun drainChanges() {
        try {
            var change = nextChange(previous = null)
            while (true) {
                // Visuals are never sampled: every value the worker receives
                // follows the finger at once; only platform writes are windowed.
                level.snapTo(change.level)
                if (!change.released) {
                    withTimeoutOrNull(VOLUME_SET_INTERVAL_MS) {
                        while (!change.released) {
                            change = nextChange(change)
                            level.snapTo(change.level)
                        }
                    }
                    // A held finger still gets the latest level, while a burst
                    // costs at most one set per window.
                    if (!change.released) writeLatest()
                }
                change = nextChange(change)
            }
        } catch (cancelled: CancellationException) {
            if (closed || !scope.isActive) throw cancelled
            // A newer hardware tween can cancel Animatable's calling job rather
            // than just snapTo. StateFlow retains the newest request for the
            // replacement worker, including a release caught in that race.
            startWorker()
        }
    }
}

private const val VOLUME_SET_INTERVAL_MS = 40L

@Composable
internal fun rememberPlayerVolume(): PlayerVolume {
    val system = PlayerPlatform.host.volume
    val scope = rememberCoroutineScope()
    val volume = remember(system) { PlayerVolume(system, scope) }
    DisposableEffect(volume) { onDispose(volume::close) }
    // Hardware volume keys and the system panel change the level behind our
    // back; the host follows them, and so does the bar.
    val systemVolume by system.level.collectAsStateWithLifecycle()

    // Glide to the level the system reports, but never fight the finger — a
    // drag writes the level, which calls straight back through here.
    LaunchedEffect(systemVolume) {
        if (!volume.dragging) {
            volume.level.animateTo(systemVolume, tween(durationMillis = 220, easing = FastOutSlowInEasing))
        }
    }

    return volume
}

/** Longest a new canvas search waits for the landed track to be audible. */
private const val CANVAS_AFTER_AUDIO_MAX_MS = 8_000L

/** How long the sharp cover takes to fade in over the mini player's copy. */
private const val ART_SHARPEN_MS = 250
