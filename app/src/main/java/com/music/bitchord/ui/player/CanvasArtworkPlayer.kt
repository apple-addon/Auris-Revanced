package com.music.bitchord.ui.player

import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.annotation.RequiresApi
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import com.music.bitchord.ui.rememberIsForeground
import com.music.bitchord.ui.LocalPageAnimationActive
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.music.bitchord.data.Http
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.data.canvas.CanvasCache
import com.music.bitchord.data.canvas.ClipWeight
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.math.roundToInt
import java.util.Locale

private const val TAG = "CanvasArtworkPlayer"

/**
 * How long a clip gets to paint itself onto a surface it was just handed back
 * before the still art is brought in behind it instead. Long enough to cover a
 * decoder being re-created from cold, short enough that a clip which is never
 * coming back does not sit there as a hole for the length of a glance.
 */
private const val REPAINT_TIMEOUT_MS = 700L

/** How often a clip is looked at that may be standing still. */
private const val STANDS_STEP_MS = 100L

/**
 * The least size of the frame a held copy leaves for the flying cover. The
 * capture is as big as the cover is drawn on screen when that is larger (the
 * player's cover is ~1000 px wide), so the flight is as sharp as the live
 * video; it is never bigger than the video itself.
 */
private const val HOLD_FRAME_PX = 720

/**
 * How far ahead a motion cover may buffer.
 *
 * ExoPlayer's default for a video track is 50 s and 131 MB *per player*, and
 * at the forced highest rendition each cover actually filled about 60 MB.
 * Home, the player and the detail pages hold several covers at once (six in
 * the heap dump that found this), and together they ran the app out of its
 * 512 MB heap within half a minute of playback.
 *
 * A cover is a short loop that [CanvasCache] keeps on disk, so a few seconds
 * ahead is all a smooth loop needs. Only the buffer is capped, not the
 * rendition.
 */
private const val CANVAS_MIN_BUFFER_MS = 2_000
private const val CANVAS_MAX_BUFFER_MS = 6_000
private const val CANVAS_START_BUFFER_MS = 500
private const val CANVAS_RESUME_BUFFER_MS = 1_000
private const val CANVAS_TARGET_BUFFER_BYTES = 8 * 1024 * 1024

/**
 * How long after a clip leaves the screen its player is released.
 *
 * Not released at once: `ExoPlayer.release()` blocks the thread it is called
 * on until the decoder has been torn down — 40–50 ms — and the thread it is
 * called on here is the one that draws the screen. Released as the player
 * closes, that block lands on the last frame of the movement.
 *
 * `stop()` hands the decoder back on the player's own thread and returns at
 * once; the release that follows is a thread quitting, and it runs a second
 * later, when the close is long over.
 */
private const val DEFERRED_RELEASE_MS = 1_000L

/** Where a pixel copy's result comes back on — see [captureLiveFrame]. */
private val mainHandler = Handler(Looper.getMainLooper())

/**
 * The thread a clip's frame copies report back on.
 *
 * Its own thread, and not the app's main one.
 *
 * A copy is a read of the clip's frame off the GPU: it finishes when the GPU
 * finishes with it. It used to be told to report back to the main thread,
 * where it waited behind whatever the main thread was doing — and on a busy
 * phone the main thread is busy. The live blur's frames then arrived at the
 * rate the main thread got round to them: two a second, sometimes none, and
 * the wash behind an animated cover trailed it by seconds.
 *
 * The copy now reports to a thread of its own, so it finishes when the copy
 * finishes. One thread, alive only while a clip is on screen.
 */
/**
 * Keeps every copy of one motion cover on the same frame.
 *
 * The mini player's thumbnail and the full player each play the clip on a
 * decoder of their own, so the cover handed between them on an open or close
 * jumped to a different moment of the loop (2026-12-13). A copy that becomes
 * ready or resumes takes the position of a copy already playing. Keyed on the
 * clip rather than the rendition: Apple's square and tall cuts share one
 * timeline. Main thread only, like the players themselves.
 */
private object ClipSync {
    private val live = HashMap<String, MutableList<ExoPlayer>>()

    /**
     * Where the last copy of each clip was when it went away. The bar's copy
     * and the player's are swapped for new ones as the player opens and
     * closes, so the new copy often has no live copy to take a frame from:
     * it started on the clip's first frame, which for most covers is the
     * still itself, and held it for seconds before jumping (2026-12-13,
     * user's recording, "Lover").
     */
    private val lastPosition = HashMap<String, Long>()

    /**
     * The playing clip's last frame, kept across launches: the first open
     * after a restart started the bar and the player on the clip's first
     * frame wherever it had been (2026-12-13). One entry, the latest clip.
     */
    private var saved: android.content.SharedPreferences? = null

    fun attach(context: android.content.Context) {
        if (saved == null) saved = context.applicationContext.getSharedPreferences("clip_positions", 0)
    }

    private fun keep(key: String, position: Long) {
        lastPosition[key] = position
        saved?.edit()?.putString("key", key)?.putLong("position", position)?.apply()
    }

    private fun savedPosition(key: String): Long? {
        val prefs = saved ?: return null
        return prefs.getLong("position", -1L).takeIf { it >= 0L && prefs.getString("key", null) == key }
    }

    /** The frame a new copy should open on: a live copy's, else the last one's. */
    fun startPosition(key: String): Long? {
        val ready = live[key]?.filter { it.playbackState == Player.STATE_READY }.orEmpty()
        val lead = ready.firstOrNull { it.isPlaying } ?: ready.firstOrNull()
        return lead?.currentPosition ?: lastPosition[key] ?: savedPosition(key)
    }

    fun join(key: String, player: ExoPlayer) {
        live.getOrPut(key) { mutableListOf() }.add(player)
    }

    fun leave(key: String, player: ExoPlayer) {
        if (player.playbackState == Player.STATE_READY) keep(key, player.currentPosition)
        val players = live[key] ?: return
        players.remove(player)
        if (players.isEmpty()) live.remove(key)
    }

    fun align(key: String, player: ExoPlayer) {
        // A playing copy first; else one held on a frame (the mini player's,
        // while the player's cover is in flight), so a copy that opens
        // starts on the frame the other is showing.
        val others = live[key]?.filter { it !== player && it.playbackState == Player.STATE_READY }.orEmpty()
        val lead = others.firstOrNull { it.isPlaying } ?: others.firstOrNull() ?: return
        val duration = lead.duration
        if (duration <= 0L || duration == C.TIME_UNSET) return
        // A seek lands a few frames after it is asked for; aim where a playing
        // lead will be by then.
        val ahead = if (lead.isPlaying) SYNC_LEAD_MS else 0L
        val target = (lead.currentPosition + ahead) % duration
        if (kotlin.math.abs(player.currentPosition - target) > SYNC_TOLERANCE_MS) player.seekTo(target)
    }

    /** [player] was just held on a frame: every other held copy takes that frame. */
    fun settle(key: String, player: ExoPlayer) {
        if (player.playbackState != Player.STATE_READY) return
        val position = player.currentPosition
        keep(key, position)
        live[key]?.forEach { other ->
            if (other !== player && !other.isPlaying && other.playbackState == Player.STATE_READY &&
                kotlin.math.abs(other.currentPosition - position) > SETTLE_TOLERANCE_MS
            ) {
                other.seekTo(position)
            }
        }
    }

    private const val SETTLE_TOLERANCE_MS = 15L
    private const val SYNC_LEAD_MS = 50L
    private const val SYNC_TOLERANCE_MS = 80L
}

private class FrameCopyThread {
    private val thread = HandlerThread("AurisFrameCopy").apply { start() }
    val handler = Handler(thread.looper)

    fun stop() {
        thread.quitSafely()
    }
}
/**
 * What a clip's player needs to leave the screen without blocking it.
 *
 * A surface taken away while the player was closing or collapsing is kept
 * alive rather than handed back to ExoPlayer. Told the surface is gone,
 * ExoPlayer blocks the main thread until the decoder has stopped writing to
 * it — which is the decoder being torn down, on the thread that is drawing
 * the screen. Left holding a surface that still exists, the decoder can be
 * stopped and released at leisure, or move onto the next surface it is
 * given; this one is released after either.
 */
private class Teardown {
    var disposed = false

    /** The surface kept alive across the teardown, if there was one. */
    var orphan: SurfaceTexture? = null

    fun releaseOrphan() {
        orphan?.release()
        orphan = null
    }
}

/** Begins at the frame the clip shows elsewhere (the bar's, the player's), so that the first one drawn is that one, not frame 0. */
private fun ExoPlayer.open(url: String, syncKey: String) {
    val item = MediaItem.Builder().setUri(url)
    mimeTypeOf(url)?.let { item.setMimeType(it) }
    val start = ClipSync.startPosition(syncKey)
    if (start != null && start > 0L) setMediaItem(item.build(), start) else setMediaItem(item.build())
    prepare()
}

/** The player of one moving cover: silent, round and round, and what it has read stays in [CanvasCache]. */
@OptIn(UnstableApi::class)
private fun clipPlayer(context: android.content.Context, maxVideoPx: Int?, weight: Int): ExoPlayer =
    ExoPlayer.Builder(context)
        // Shares the app's one OkHttp client, as everything that fetches
        // over the network here does — and wrapped in CanvasCache so a
        // loop past the first is read off disk rather than re-fetched;
        // see that object's doc for why this matters far more here than
        // it would for a clip played once.
        // Raw-resource clips (the Flow station) bypass the HTTP cache
        // through DefaultDataSource, while remote clips keep it.
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                DefaultDataSource.Factory(
                    context,
                    CanvasCache.dataSourceFactory(OkHttpDataSource.Factory(Http.client)),
                ),
            ),
        )
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    CANVAS_MIN_BUFFER_MS,
                    CANVAS_MAX_BUFFER_MS,
                    CANVAS_START_BUFFER_MS,
                    CANVAS_RESUME_BUFFER_MS,
                )
                .setTargetBufferBytes(CANVAS_TARGET_BUFFER_BYTES)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build(),
        )
        .build()
        .apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                // A motion cover is a few seconds of video, so there is
                // no bandwidth reason to step down a rendition: take the
                // highest the device can decode. AVC first because every
                // Apple motion HLS carries it and it is the variant least
                // likely to fail on a phone whose HEVC decoder is picky.
                .setPreferredVideoMimeType(MimeTypes.VIDEO_H264)
                .setForceLowestBitrate(false)
                .apply {
                    // A card in a list asks for the rendition its size
                    // needs; a page header or the player keeps the best.
                    if (maxVideoPx != null) {
                        // The list rule (see CanvasCache.listClipRendition):
                        // one fixed rendition, the one a card of this size
                        // prefetched, so an opened page's header can start
                        // from the bytes its card already fetched.
                        setForceHighestSupportedBitrate(true)
                        setMaxVideoSize(maxVideoPx, maxVideoPx)
                        setMaxVideoBitrate(CanvasCache.LIST_CLIP_MAX_BITRATE)
                    } else {
                        setForceHighestSupportedBitrate(true)
                        setMaxVideoBitrate(ClipWeight.most(weight))
                    }
                }
                .build()
        }

/**
 * The moving cover of a page that is just opening. Its player is put together with the page's first frame, before anything
 * moves, and reads and decodes while the page comes; the page takes it over as it stands. Made only then, the cover stood still
 * for 1.2 s on every page (the user's film, 2026-12-30).
 */
@OptIn(UnstableApi::class)
internal object ClipAhead {
    private class Made(val url: String, val maxVideoPx: Int?, val player: ExoPlayer)

    private var made: Made? = null

    fun make(context: android.content.Context, canvas: CanvasArtwork, maxVideoPx: Int?) {
        made?.let { putAway(it.url) }
        val player = clipPlayer(context, maxVideoPx, if (maxVideoPx == null) ClipWeight.now() else 0)
        player.open(canvas.url, canvas.syncKey)
        made = Made(canvas.url, maxVideoPx, player)
    }

    /** The one made for this very clip, if there is one and nothing went wrong with it. */
    fun take(url: String, maxVideoPx: Int?): ExoPlayer? {
        val ready = made?.takeIf { it.url == url && it.maxVideoPx == maxVideoPx } ?: return null
        if (ready.player.playerError != null) {
            putAway(url)
            return null
        }
        made = null
        return ready.player
    }

    /** The page went before it stood, or took another clip. */
    fun putAway(url: String) {
        val left = made?.takeIf { it.url == url } ?: return
        made = null
        left.player.stop()
        ListClipReleases.release(left.player)
    }
}

/**
 * Knows, by the time its surface is taken away, whether that is because the view itself is going.
 * The framework calls [onDetachedFromWindow] first and drops the surface right after it; an app sent
 * to the background loses the surface without being detached.
 */
private class LeavingTextureView(context: Context) : TextureView(context) {
    var leaving = false
        private set

    override fun onAttachedToWindow() {
        leaving = false
        super.onAttachedToWindow()
    }

    override fun onDetachedFromWindow() {
        leaving = true
        super.onDetachedFromWindow()
    }
}

/**
 * The looping video that plays over a track's cover art, sized to fill and
 * clipped by whatever laid it out.
 *
 * A second, deliberately unassuming ExoPlayer: silent, with its audio track
 * switched off entirely so a clip's soundtrack is never even fetched, and no
 * audio attributes — taking focus here would duck the music this is decorating.
 * It follows the transport, so pausing the track stops the sleeve moving too.
 *
 * Nothing is drawn until the first frame arrives, and the fade in from there
 * means a failed or slow clip simply leaves the still art showing rather than
 * flashing a black square over it. [CanvasArtwork.fallbackUrl] gets one try if
 * the first rendition won't decode.
 */
// Callers wrap this in key(url, fallbackUrl): its player, view and listeners
// belong to one clip. Kept for the next song's clip, the listeners went on
// writing the old song's state, the new one never learnt the video's size, and
// the cover was drawn stretched to the view (2026-12-16, user).
@OptIn(UnstableApi::class)
@Composable
internal fun AndroidCanvasArtworkPlayer(
    canvas: CanvasArtwork,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    contentMode: CanvasContentMode = CanvasContentMode.CROP,
    /** Align a contained portrait clip to the top; other callers retain centered FIT. */
    alignPortraitTop: Boolean = false,
    /** The decoded video's display aspect, or zero until Media3 knows it. */
    onAspectRatioChanged: (Float) -> Unit = {},
    /** The full player bounds required before a portrait hero may reveal its first frame. */
    portraitRevealBounds: IntSize = IntSize.Zero,
    /** Fades a full-player portrait clip away as the existing sleeve collapses. */
    presentationAlpha: () -> Float = { 1f },
    /** Fires once the clip has an actual frame on screen, and again if it drops back to none. */
    onRenderedChanged: (Boolean) -> Unit = {},
    /**
     * A single frame off the playing clip, for callers that want to re-tint
     * around it. Null for a caller with no use for one, which then pays for no
     * readback at all: no copy off the GPU on each fade-in, and no thread to
     * take it on.
     */
    onFrameCaptured: ((ImageBitmap) -> Unit)? = null,
    /**
     * Keep calling [onFrameCaptured] every so many milliseconds instead of
     * only once — for a caller re-tinting its backdrop off a playing clip,
     * which is worth following as it plays rather than settling on whatever
     * colours its opening frame happened to have. That holds for every
     * source, not just
     * [CanvasSource.SPOTIFY][com.music.bitchord.data.canvas.CanvasSource.SPOTIFY]:
     * a clip is a clip, and one that pans or cuts changes colour under its own
     * still sleeve exactly the same way regardless of who published it. Null
     * when a caller has nothing worth re-tinting off a moving colour at all —
     * re-reading a texture off the GPU costs a frame stall, so this stays
     * opt-in rather than always-on.
     */
    refreshFrameEveryMs: Long? = null,
    /**
     * The longest edge of the bitmap [onFrameCaptured] is handed.
     *
     * This is the whole cost of following a clip. `getBitmap()` with no
     * arguments hands back a copy at the view's own size — full-bleed, so most
     * of a phone screen, five or six megabytes read back off the GPU and
     * allocated afresh on every call. Nobody wants that resolution: the one
     * caller there is averages the frame down to a handful of colours. Asking
     * for a small copy instead makes the readback scale during the blit, which
     * is what turns a refresh from something worth doing every few seconds into
     * something affordable several times a second.
     */
    frameCapturePx: Int = FRAME_CAPTURE_PX,
    /**
     * How much of whatever is behind the clip it is currently hiding: 0 while
     * nothing is drawn, ramping to 1 as the first frame fades in, and back down
     * if it drops out again.
     *
     * A caller that stacks a still image under the clip needs this to take that
     * image back out from under it, and cannot get there from
     * [onRenderedChanged] alone — that fires when the fade *starts*. It matters
     * most with [bottomFade]: one gradient over each of two stacked layers
     * leaves the lower one showing through the upper one instead of the backdrop
     * showing through both, so the still art stays half-visible over the clip
     * for as long as it is left lit underneath.
     */
    onCoverChanged: (Float) -> Unit = {},
    /**
     * Share of the clip's height, measured up from its bottom edge, over which
     * it dissolves to nothing — 0 for a hard edge. See [setBottomFade] for why
     * this is a parameter here rather than a mask the caller could draw.
     */
    bottomFade: Float = 0f,
    /** Optional end of the fade in view pixels; defaults to the view's bottom edge. */
    bottomFadeEndPx: Float? = null,
    /**
     * Halts decoding for the length of a caller-driven transition — the sleeve
     * collapsing into the queue or lyrics panel and back — rather than only at
     * the two ends of it. That collapse is driven by the same clock as this
     * clip's own fade, and a decoder left running through it competes with the
     * slide for the same frame budget; the stutter that produced this flag was
     * the decode, not the animation. The clip keeps its last frame on screen
     * while paused, so there is nothing to fade back in once it lifts.
     */
    pausedForTransition: Boolean = false,
    playbackSpeed: Float = 1f,
    maxVideoPx: Int? = null,
) {
    val context = LocalContext.current

    var url by remember { mutableStateOf(canvas.url) }
    var rendered by remember { mutableStateOf(false) }
    // Whether this copy has played at all: see the held-frame capture below.
    var everPlayed by remember { mutableStateOf(false) }
    // Aspect of the clip itself. Zero until the decoder reports it, which is
    // also the signal that there is nothing sensible to crop to yet.
    var clipAspect by remember { mutableFloatStateOf(0f) }
    // The clip's own size, as the decoder reports it. The live frame copy
    // is sized from this — see [captureLiveFrame].
    var currentVideoSize by remember { mutableStateOf<VideoSize?>(null) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    var textureView by remember { mutableStateOf<TextureView?>(null) }
    // Frames are counted rather than flagged, because [rendered] cannot answer
    // the question the repaint below has to ask: "did a frame land on *this*
    // surface", not "has one ever landed".
    var frameTick by remember { mutableIntStateOf(0) }
    // Bumped by every seek, so a copy held on a frame re-reads the frame it
    // was moved to (see ClipSync.settle and the held-frame capture below).
    var seekTick by remember { mutableIntStateOf(0) }
    // Bumped each time the view is handed a surface to replace one that was
    // taken away — which, in practice, means each time the app comes back from
    // off screen. Not bumped for the first surface of all, which arrives with
    // nothing needing doing to it. See the repaint effect below.
    var surfaceGeneration by remember { mutableIntStateOf(0) }
    val currentContentMode by rememberUpdatedState(contentMode)
    val currentAlignPortraitTop by rememberUpdatedState(alignPortraitTop)
    val currentPortraitRevealBounds by rememberUpdatedState(portraitRevealBounds)
    val currentPresentationAlpha by rememberUpdatedState(presentationAlpha)
    val currentPausedForTransition by rememberUpdatedState(pausedForTransition)
    val reportAspect by rememberUpdatedState(onAspectRatioChanged)
    val teardown = remember { Teardown() }
    // How heavy a rendition the line carries, and whether this copy has gone round once: see [ClipWeight].
    var weight by remember { mutableIntStateOf(if (maxVideoPx == null) ClipWeight.now() else 0) }
    var rounds by remember { mutableIntStateOf(0) }

    // Put together while the page was opening, and as good as playing: see [ClipAhead].
    val given = remember { ClipAhead.take(canvas.url, maxVideoPx) }
    val player = remember { given ?: clipPlayer(context, maxVideoPx, weight) }

    LaunchedEffect(playbackSpeed) {
        player.setPlaybackSpeed(playbackSpeed.coerceIn(0.25f, 2f))
    }

    if (maxVideoPx == null) {
        // Standing although it should move: on with a lighter rendition.
        LaunchedEffect(player, weight) {
            var stood = 0L
            while (weight < ClipWeight.LIGHTEST) {
                delay(STANDS_STEP_MS)
                stood = if (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING) stood + STANDS_STEP_MS else 0L
                if (stood < ClipWeight.STANDS_MS) continue
                weight = ClipWeight.tooHeavy(weight)
                player.trackSelectionParameters =
                    player.trackSelectionParameters.buildUpon().setMaxVideoBitrate(ClipWeight.most(weight)).build()
            }
        }
        // The light one is all here, the line is free for the best one: it takes over once it is all here too.
        LaunchedEffect(player, weight > 0 && rounds > 0, url) {
            if (weight == 0 || rounds == 0 || !CanvasCache.fetchWhole(url)) return@LaunchedEffect
            weight = 0
            player.trackSelectionParameters =
                player.trackSelectionParameters.buildUpon().setMaxVideoBitrate(ClipWeight.most(0)).build()
        }
    }

    // One picture wherever the clip is: see [ClipSync].
    val syncKey = canvas.syncKey
    ClipSync.attach(context)
    DisposableEffect(player, syncKey) {
        ClipSync.join(syncKey, player)
        onDispose { ClipSync.leave(syncKey, player) }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) ClipSync.align(syncKey, player)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) seekTick++
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) rounds++
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) everPlayed = true
                if (isPlaying) {
                    ClipSync.align(syncKey, player)
                } else {
                    // Held on a frame for a move: the other copies (held
                    // too) take the same frame, so whichever shows it next
                    // starts exactly there.
                    ClipSync.settle(syncKey, player)
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val width = videoSize.width * videoSize.pixelWidthHeightRatio
                val aspect = if (width.isFinite() && width > 0f && videoSize.height > 0) {
                    width / videoSize.height
                } else 0f
                // Only a change of a known shape (a switch to another
                // rendition) puts the still back until the new frame is
                // drawn. The first size, landing just after the first frame,
                // changes nothing on screen (the crop follows it as the view
                // lays out; portrait-fit waits for it before showing at all).
                // Resetting on it left a paused copy, which draws no further
                // frame, marked "not shown" for good: the mini bar showed the
                // still cover over its own video (2026-12-13).
                if (clipAspect > 0f && aspect != clipAspect) {
                    rendered = false
                    if (!player.playWhenReady && player.playbackState != Player.STATE_IDLE) {
                        player.seekTo(player.currentPosition)
                    }
                }
                clipAspect = aspect
                currentVideoSize = videoSize
                reportAspect(aspect)
                textureView?.applyContentTransform(clipAspect, currentContentMode, currentAlignPortraitTop)
            }

            override fun onPlayerError(error: PlaybackException) {
                // One retry, at the other rendition. If that is the one that
                // just failed there is nowhere left to go: leave the still
                // art up rather than looping through a broken URL.
                Log.w(
                    TAG,
                    "clip failed (${error.errorCodeName}): ${error.message}; url=$url",
                )
                val alternate = canvas.fallbackUrl
                if (alternate != null && alternate != url) {
                    Log.d(TAG, "retrying at the alternate rendition")
                    url = alternate
                } else {
                    rendered = false
                }
            }
        }
        player.addListener(listener)
        given?.videoSize?.takeIf { it.height > 0 }?.let(listener::onVideoSizeChanged)
        onDispose {
            player.removeListener(listener)
            // Not release(), which blocks the main thread until the decoder
            // has been torn down — 40–50 ms, landing on the last frame of the
            // player closing. stop() hands the decoder back on the player's
            // own thread; the release left after that is a thread quitting,
            // and runs once the close is long over. The surface goes with it,
            // for the reason [Teardown] gives.
            teardown.disposed = true
            player.stop()
            mainHandler.postDelayed(
                {
                    player.release()
                    teardown.releaseOrphan()
                },
                DEFERRED_RELEASE_MS,
            )
        }
    }

    LaunchedEffect(url) {
        if (given != null && url == canvas.url) return@LaunchedEffect
        rendered = false
        clipAspect = 0f
        currentVideoSize = null
        reportAspect(0f)
        player.open(url, syncKey)
    }

    // Gated on the app being on screen as well as on the caller's own state.
    //
    // This is a video decoder. Left to [isPlaying] alone it goes on decoding
    // frames into a surface nobody can see for as long as the composition is
    // alive — which, with the phone in a pocket and music playing, is the whole
    // album. Worse on a detail page, whose caller passes a constant `true`
    // because "the page is only up while it's being read": true of a page being
    // looked at, not of one left open behind a locked screen.
    //
    // Paused audio stops it too. A paused track's clip is a still as far as the
    // listener is concerned, and looping it off-screen is a decoder, a GPU
    // upload and a surface composite spent on a frame that is not changing —
    // the single largest thing the UI did while the phone sat paused in a
    // pocket. The last frame stays on the surface, so resuming picks up where
    // it stopped with nothing to repaint.
    //
    // Held inside this component rather than asked of each caller, so no call
    // site can forget it.
    val foreground = rememberIsForeground()
    val pageAnimationActive = LocalPageAnimationActive.current
    LaunchedEffect(foreground, isPlaying, pausedForTransition, pageAnimationActive) {
        player.playWhenReady = foreground && isPlaying && !pausedForTransition && pageAnimationActive
    }

    // Repaint onto a surface that has just been handed back. A TextureView's
    // SurfaceTexture does not survive every background/layout transition, and
    // ExoPlayer's old "first frame rendered" callback says nothing about the
    // replacement surface. Keep the still artwork visible while waiting, ask
    // the decoder to paint at its current position, and only hand back to the
    // clip when onSurfaceTextureUpdated confirms real pixels below.
    LaunchedEffect(surfaceGeneration) {
        if (surfaceGeneration == 0) return@LaunchedEffect
        rendered = false
        val before = frameTick
        if (player.playbackState != Player.STATE_IDLE) {
            player.seekTo(player.currentPosition)
        }
        delay(REPAINT_TIMEOUT_MS)
        if (frameTick == before) {
            rendered = false
        }
    }

    val reportRendered by rememberUpdatedState(onRenderedChanged)
    // Read where the frame is handed over, so a caller that swaps its lambda
    // does not restart a capture.
    // A view that has drawn nothing yet reads back as plain black. Passed on, it
    // was taken for the clip's own colour and the whole player stood on black.
    val reportFrame by rememberUpdatedState(
        onFrameCaptured?.let { sink -> { frame: ImageBitmap ->
            if (frame.isBlank()) com.music.bitchord.data.TransitionLog.note { "blank clip frame ignored" } else sink(frame)
        } },
    )
    // Whether anyone reads frames at all. Most clips — a Home tile, a detail
    // page's header, the radio card, the landscape sleeve — are only shown,
    // and used to pay for a copy off the GPU on every fade-in and a thread of
    // their own to take it on, for a frame that was dropped on the floor.
    val wantsFrames = onFrameCaptured != null
    // The thread the frame copies report back on — see [FrameCopyThread]. It
    // exists only while a clip that reads frames is on screen.
    val copyThread = remember(wantsFrames) { if (wantsFrames) FrameCopyThread() else null }
    DisposableEffect(copyThread) {
        onDispose { copyThread?.stop() }
    }
    LaunchedEffect(rendered, copyThread, pageAnimationActive) {
        reportRendered(rendered)
        if (rendered) com.music.bitchord.data.TransitionLog.note { "clip on screen" }
        if (!rendered || copyThread == null || !pageAnimationActive) return@LaunchedEffect
        // Let the surface actually paint the frame that just triggered this
        // before reading it back — grabbing it the instant the callback fires
        // can still catch the previous, empty buffer.
        withFrameMillis { }
        val view = textureView ?: return@LaunchedEffect
        // Off the main thread, as the periodic read is. This one lands at the
        // worst possible moment otherwise: the clip has just faded in, which
        // is the frame the player is opening on, and a synchronous copy of
        // the texture there is a GPU stall on the screen's own thread.
        val bitmap = view.captureLiveFrame(
            frameCapturePx,
            currentVideoSize,
            clipAspect,
            contentMode,
            alignPortraitTop,
            copyThread.handler,
        )
        if (bitmap != null) {
            Log.d(TAG, "frame captured after rendered=true, size=${bitmap.width}x${bitmap.height}")
            com.music.bitchord.data.PerfCounters.bump(
                com.music.bitchord.data.PerfCounters.Counter.FRAME_READ,
            )
            reportFrame?.invoke(bitmap.asImageBitmap())
        } else {
            Log.w(TAG, "frame capture returned null after rendered=true")
        }
    }

    // Held for a move (a close, the lyrics, the queue): leave the frame it is
    // held on for the cover that flies, which can't show this view — see
    // [CoverHandoff]. Larger than the colour reads: it is drawn at the
    // card's size while it moves. Only for copies that read frames (the
    // player's sleeve; the bar leaves its own from MiniArtClip).
    // Two cases. A copy that has played and is now held (a close, the
    // lyrics, the queue) leaves the frame it stopped on, always. A copy that
    // opens held (the player rising from the bar, opened on the bar's frame)
    // leaves the same frame at its own, larger size once the video's size is
    // known — before that the read falls back to the view's on-screen size,
    // 123-252 px mid-flight (logged 2026-12-13) — and only if it is sharper
    // than the bar's 360 px one.
    val sizeKnown = currentVideoSize != null
    LaunchedEffect(pausedForTransition, rendered, sizeKnown, copyThread) {
        if (!pausedForTransition || !rendered || copyThread == null) return@LaunchedEffect
        val opening = !everPlayed
        if (opening && !sizeKnown) return@LaunchedEffect
        val view = textureView ?: return@LaunchedEffect
        val bitmap = view.captureLiveFrame(
            maxOf(HOLD_FRAME_PX, view.width, view.height),
            currentVideoSize,
            clipAspect,
            contentMode,
            alignPortraitTop,
            copyThread.handler,
        ) ?: return@LaunchedEffect
        if (opening) {
            CoverHandoff.offerIfSharper(syncKey, bitmap.asImageBitmap())
        } else {
            CoverHandoff.offer(syncKey, bitmap.asImageBitmap())
        }
    }

    // The opt-in follow-up to the capture above, for a caller that asked for
    // one — see [refreshFrameEveryMs]. A separate effect rather than a loop
    // folded into the one above: that one is keyed on [rendered] so it fires
    // again on every fade-in, and this one only needs to start once a fade-in
    // has actually happened and then keep going for as long as it holds.
    LaunchedEffect(
        rendered,
        refreshFrameEveryMs,
        frameCapturePx,
        clipAspect,
        contentMode,
        alignPortraitTop,
        foreground,
        isPlaying,
        pausedForTransition,
        currentVideoSize,
        copyThread,
        pageAnimationActive,
        seekTick,
    ) {
        val requested = refreshFrameEveryMs ?: return@LaunchedEffect
        val frames = copyThread ?: return@LaunchedEffect
        Log.d(TAG, "periodic frame refresh started, interval=$requested")
        // A paused clip has no new colours to follow; re-reading the same
        // frame off the GPU would only stall it.
        if (rendered && foreground && (!isPlaying || pausedForTransition)) {
            // After a seek, the frame it lands on has to reach the surface first.
            if (seekTick > 0) delay(HELD_FRAME_SETTLE_MS)
            // Held on a frame: that frame, once, so the copy that takes over
            // (the player opening over the bar) shows exactly where this
            // one stopped rather than a frame up to [requested] ms older.
            textureView?.captureLiveFrame(
                frameCapturePx,
                currentVideoSize,
                clipAspect,
                contentMode,
                alignPortraitTop,
                frames.handler,
            )?.let { reportFrame?.invoke(it.asImageBitmap()) }
            return@LaunchedEffect
        }
        if (!rendered || !foreground || !isPlaying || pausedForTransition || !pageAnimationActive) return@LaunchedEffect
        while (isActive) {
            val view = textureView
            if (view == null) {
                // The view is not there — the clip has not been laid out, or
                // its surface has gone. This used to be a bare `continue`, and
                // a loop with no delay in it is a loop that spins: a whole
                // core, burning, with no frame read and nothing on screen to
                // show for it. It waits instead.
                delay(100)
                continue
            }
            val started = SystemClock.elapsedRealtime()
            val bitmap = view.captureLiveFrame(
                frameCapturePx,
                currentVideoSize,
                clipAspect,
                contentMode,
                alignPortraitTop,
                frames.handler,
            )
            val cost = SystemClock.elapsedRealtime() - started
            if (bitmap != null) {
                com.music.bitchord.data.PerfCounters.bump(
                com.music.bitchord.data.PerfCounters.Counter.FRAME_READ,
            )
            reportFrame?.invoke(bitmap.asImageBitmap())
            } else {
                Log.w(TAG, "periodic frame capture returned null")
            }
            // The period is the caller's interval, and the read is taken out
            // of it rather than added on top of it: a read that took 12ms of
            // a 33ms interval still leaves a frame every 33ms.
            //
            // The old policy doubled the gap every time a read came back
            // slower than 12ms and never halved it back — so on a phone
            // where the read costs 15ms the picture arrived every 400ms and
            // then every 800ms and then every 1.6s, and the backdrop behind
            // an animated cover lagged it by seconds and looked frozen. What
            // is left here is the read's own cost: a phone that cannot read
            // faster than that has said so, and is not asked to read faster.
            delay((requested - cost).coerceAtLeast(0L))
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (rendered) 1f else 0f,
        // Over the still of the very same picture, as the page comes to rest: nobody is to see it begin.
        animationSpec = tween(durationMillis = if (given != null) 80 else 200),
        label = "canvasAlpha",
    )

    // Published rather than left for the caller to mirror with a second
    // animation off [onRenderedChanged]: one fade, one account of how far along
    // it is. Zeroed on the way out, or a caller would be left holding something
    // hidden behind a clip that is no longer mounted.
    val reportCover by rememberUpdatedState(onCoverChanged)
    LaunchedEffect(Unit) {
        snapshotFlow { alpha * currentPresentationAlpha() }.collect { reportCover(it) }
    }
    DisposableEffect(Unit) {
        onDispose {
            // The parent owns the still/canvas handoff. Never leave it holding
            // a Success from a player or TextureView that no longer exists.
            reportRendered(false)
            reportCover(0f)
            reportAspect(0f)
        }
    }

    AndroidView(
        factory = { viewContext ->
            val texture = LeavingTextureView(viewContext).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                // Blend rather than punch a hole: the still sleeve stays
                // visible underneath for the length of the fade.
                isOpaque = false
                this.alpha = 0f
                player.setVideoTextureView(this)
                // setVideoTextureView installs ExoPlayer's own listener, and
                // the player has to keep it — it is how the surface reaches
                // the video renderer at all. So wrap it rather than replace
                // it: everything is passed straight through, and the one
                // callback that matters here is noted on the way past.
                //
                // Asking the lifecycle instead would be simpler and wrong. The
                // surface comes back on the first traversal after the activity
                // is visible, which is *after* ON_RESUME — a repaint fired
                // there lands on the placeholder surface and the real one
                // arrives blank a moment later.
                val delegate = surfaceTextureListener
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    /** Whether the next surface is a replacement for one taken away. */
                    private var replacing = false

                    override fun onSurfaceTextureAvailable(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) {
                        delegate?.onSurfaceTextureAvailable(surface, width, height)
                        // The player has moved onto the new surface, so the one
                        // it was left holding can go.
                        teardown.releaseOrphan()
                        // The first surface needs nothing: prepare() paints it.
                        if (!replacing) return
                        replacing = false
                        Log.d(TAG, "surface recreated (gen $surfaceGeneration), waiting for frame")
                        surfaceGeneration++
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) {
                        delegate?.onSurfaceTextureSizeChanged(surface, width, height)
                        if (currentContentMode == CanvasContentMode.FIT_PORTRAIT && clipAspect in 0f..PORTRAIT_FIT_MAX_ASPECT) {
                            rendered = false
                        }
                    }

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        replacing = true
                        Log.d(TAG, "surface destroyed, rendered=$rendered")
                        // The old buffer is gone now, not when/if ExoPlayer
                        // later reports another first frame. Restore the still
                        // artwork immediately so an empty replacement surface
                        // can never become the only visible artwork layer.
                        rendered = false
                        // Going with the player — see [Teardown]. The surface
                        // is kept alive rather than handed back, so the
                        // decoder's teardown cannot block the thread that is
                        // drawing the screen while the player is closing.
                        // A closing page takes its views away before any of its
                        // effects hear of it, so `disposed` alone comes too late.
                        if (currentPausedForTransition || teardown.disposed || leaving) {
                            teardown.orphan = surface
                            return false
                        }
                        return delegate?.onSurfaceTextureDestroyed(surface) ?: true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                        delegate?.onSurfaceTextureUpdated(surface)
                        // This callback is the proof that the current
                        // TextureView, rather than some previously destroyed
                        // surface, contains a drawable video buffer.
                        // In portrait-fit mode the frame is not handed to the
                        // still artwork until its aspect and transform are ready.
                        if (!rendered) {
                            val transformed = textureView?.applyContentTransform(
                                clipAspect, currentContentMode, currentAlignPortraitTop,
                            ) == true
                            val portrait = currentContentMode == CanvasContentMode.FIT_PORTRAIT &&
                                clipAspect > 0f && clipAspect <= PORTRAIT_FIT_MAX_ASPECT
                            val expected = currentPortraitRevealBounds
                            val view = textureView
                            val layoutReady = !portrait ||
                                (expected != IntSize.Zero && view?.width == expected.width &&
                                    view?.height == expected.height)
                            if ((currentContentMode == CanvasContentMode.CROP || transformed) && layoutReady) {
                                if (!rendered) {
                                    com.music.bitchord.data.TrackLog.d(
                                        "BitChord",
                                        "TIMING motion first frame ${url.takeLast(24)}",
                                    )
                                }
                                rendered = true
                                frameTick++
                                Log.d(TAG, "first frame on surface (tick $frameTick, gen $surfaceGeneration)")
                            }
                        }
                    }
                }
            }
            textureView = texture
            // The crop is made for one view size. The view can be laid out
            // again after the last update below, so it follows the layout.
            texture.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
                if (r - l != oldR - oldL || b - t != oldB - oldT) {
                    texture.applyContentTransform(clipAspect, currentContentMode, currentAlignPortraitTop)
                }
            }
            // Wrapped on every API level so there is one view tree to reason
            // about: below API 31 the frame is what draws [bottomFade], and
            // above it the frame is just a box around the texture.
            FadingBottomFrame(viewContext).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                addView(texture)
            }
        },
        update = { frame ->
            val view = frame.getChildAt(0) as TextureView
            val applied = frame.applied
            // Set on the view itself. A Compose alpha layer over a TextureView
            // is not reliably composited, and this is the same fade either way.
            view.alpha = if (contentMode == CanvasContentMode.FIT_PORTRAIT && clipAspect <= 0f) {
                0f
            } else {
                // Called here, in the view's update, so a fade driven by the
                // player's collapse re-runs this block rather than
                // recomposing the player around it.
                alpha * presentationAlpha()
            }
            // Only when something they are made of has changed. The fade above
            // re-runs this block on every frame of a collapse or of the player
            // closing into the mini player, and each pass built a fresh matrix,
            // gradient and three RenderEffects for a picture that hadn't
            // moved — and re-setting the effect makes the node rebuild it.
            if (applied.transformDiffers(clipAspect, contentMode, alignPortraitTop, view.width, view.height)) {
                view.applyContentTransform(clipAspect, contentMode, alignPortraitTop)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (applied.fadeDiffers(bottomFade, bounds, bottomFadeEndPx)) {
                    view.setBottomFade(bottomFade, bounds, bottomFadeEndPx)
                }
            } else {
                frame.fadeFraction = bottomFade
                frame.fadeEndPx = bottomFadeEndPx
            }
        },
        modifier = modifier.onSizeChanged { bounds = it },
    )
}

/**
 * A frame off the clip, no bigger than [maxPx] on its longest edge — see
 * [CanvasArtworkPlayer]'s `frameCapturePx`.
 *
 * The aspect is kept rather than squared off. Nothing downstream draws this,
 * but everything downstream *averages* it, and squashing one axis would quietly
 * reweight which part of the frame each average is mostly made of.
 *
 * Null whenever the view has no frame to give — it is laid out but not yet
 * measured, or its surface has gone. A caller that gets null should keep what
 * it already had; the next tick will have one.
 */
private fun TextureView.captureAt(
    maxPx: Int,
    clipAspect: Float,
    contentMode: CanvasContentMode,
    alignPortraitTop: Boolean,
): Bitmap? {
    val viewWidth = width
    val viewHeight = height
    if (viewWidth <= 0 || viewHeight <= 0) return null
    val scale = maxPx.toFloat() / maxOf(viewWidth, viewHeight)
    return runCatching {
        // TextureView.getBitmap copies its texture layer, before the view's
        // RenderEffect; the pre-31 mask is on the parent frame instead.
        // Neither display-only fade is baked into the mesh's sampled frame.
        val frame = if (scale >= 1f) {
            getBitmap()
        } else {
            getBitmap(
                (viewWidth * scale).roundToInt().coerceAtLeast(1),
                (viewHeight * scale).roundToInt().coerceAtLeast(1),
            )
        } ?: return null
        if (contentMode != CanvasContentMode.FIT_PORTRAIT || clipAspect > PORTRAIT_FIT_MAX_ASPECT || clipAspect <= 0f) {
            return frame
        }

        // getBitmap includes the view's transform. Read back only at the small
        // requested size, then exclude the transparent contain margins before
        // handing pixels to the mesh or legacy palette (both average RGB).
        val viewAspect = viewWidth.toFloat() / viewHeight
        val contentWidth = if (clipAspect < viewAspect) frame.height * clipAspect else frame.width.toFloat()
        val contentHeight = if (clipAspect < viewAspect) frame.height.toFloat() else frame.width / clipAspect
        val left = ceil((frame.width - contentWidth) / 2f).toInt().coerceIn(0, frame.width - 1)
        val top = if (alignPortraitTop) 0 else
            ceil((frame.height - contentHeight) / 2f).toInt().coerceIn(0, frame.height - 1)
        val right = (frame.width - left).coerceAtLeast(left + 1)
        val bottom = if (alignPortraitTop) contentHeight.toInt().coerceIn(1, frame.height) else
            (frame.height - top).coerceAtLeast(top + 1)
        Bitmap.createBitmap(frame, left, top, right - left, bottom - top)
    }.getOrNull()
}

/** Run the synchronous TextureView fallback on the same worker as PixelCopy. */
private suspend fun TextureView.captureAtOffMain(
    maxPx: Int,
    clipAspect: Float,
    contentMode: CanvasContentMode,
    alignPortraitTop: Boolean,
    copyHandler: Handler,
): Bitmap? = suspendCancellableCoroutine { continuation ->
    val posted = copyHandler.post {
        val frame = captureAt(maxPx, clipAspect, contentMode, alignPortraitTop)
        if (continuation.isActive) continuation.resume(frame)
    }
    if (!posted && continuation.isActive) continuation.resume(null)
}

/**
 * A frame off the clip, copied off the GPU without stalling the main thread.
 *
 * [TextureView.getBitmap] is a synchronous copy: it takes the texture layer's
 * pixels back off the GPU and blocks until they are here. Done on the thread
 * that draws the screen, that is a stall on every frame of a moving clip — and
 * the stall was what made the caller back its own cadence off, so the picture
 * arrived every 400ms and then every 800ms, and the backdrop behind an
 * animated cover lagged it by seconds.
 *
 * [PixelCopy] asks the render thread for the copy instead and hands the
 * picture back when it is done, so the main thread keeps running and the
 * cadence stays where the caller asked for it.
 *
 * The copy is of the clip's own frame — no view transform, no letterbox
 * margins — which is what the colour averages want anyway: they used to have
 * to crop the transparent margins out of a contained portrait clip first, and
 * a frame with no margins in it needs none of that.
 *
 * Where the copy cannot be made, the view is read the old way instead.
 */
private suspend fun TextureView.captureLiveFrame(
    maxPx: Int,
    video: VideoSize?,
    clipAspect: Float,
    contentMode: CanvasContentMode,
    alignPortraitTop: Boolean,
    copyHandler: Handler,
): Bitmap? {
    val texture = surfaceTexture
    val size = video
    if (texture == null || size == null || size.width <= 0 || size.height <= 0) {
        return captureAtOffMain(maxPx, clipAspect, contentMode, alignPortraitTop, copyHandler)
    }
    val videoWidth = (size.width * size.pixelWidthHeightRatio).roundToInt()
    val videoHeight = size.height
    if (videoWidth <= 0 || videoHeight <= 0) {
        return captureAtOffMain(maxPx, clipAspect, contentMode, alignPortraitTop, copyHandler)
    }
    // The clip's own shape, no bigger than [maxPx] on its longest edge.
    val scale = minOf(1f, maxPx.toFloat() / maxOf(videoWidth, videoHeight))
    val bitmap = Bitmap.createBitmap(
        (videoWidth * scale).roundToInt().coerceAtLeast(1),
        (videoHeight * scale).roundToInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    )
    val surface = Surface(texture)
    val result = runCatching {
        suspendCancellableCoroutine { continuation ->
            PixelCopy.request(
                surface,
                bitmap,
                { copied ->
                    // Let go of the surface here rather than on cancellation:
                    // the copy may still be reading from it.
                    if (continuation.isActive) continuation.resume(copied)
                },
                // The copy's own thread, not the main one: the copy finishes
                // when the GPU finishes with it, and the main thread's
                // backlog is not part of that. See [FrameCopyThread].
                copyHandler,
            )
        }
    }.getOrDefault(PixelCopy.ERROR_UNKNOWN)
    surface.release()
    if (result != PixelCopy.SUCCESS) {
        bitmap.recycle()
        // A paused clip often has no fresh buffer to copy. Reading the view
        // instead gave a picture already cropped to *this* view's shape, and
        // a square bar cropping that again framed it differently from the
        // live clip: a held Spotify frame visibly jumped (2026-12-14, user).
        // Read the whole video frame instead: the view's own crop is lifted
        // for the one synchronous read, on the main thread, between frames.
        if (contentMode != CanvasContentMode.FIT_PORTRAIT) {
            val whole = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                runCatching {
                    val kept = getTransform(null)
                    setTransform(null)
                    try {
                        getBitmap(
                            (videoWidth * scale).roundToInt().coerceAtLeast(1),
                            (videoHeight * scale).roundToInt().coerceAtLeast(1),
                        )
                    } finally {
                        setTransform(kept)
                    }
                }.getOrNull()
            }
            if (whole != null) return whole
        }
        Log.w(TAG, "live frame copy failed ($result), reading the view instead")
        return captureAtOffMain(maxPx, clipAspect, contentMode, alignPortraitTop, copyHandler)
    }
    return bitmap
}

private fun ImageBitmap.isBlank(): Boolean {
    val pixels = IntArray(width * height)
    readPixels(pixels)
    return isBlankFrame(pixels)
}

/** Nothing drawn: every pixel black to the last bit, which no decoded picture is. */
internal fun isBlankFrame(pixels: IntArray): Boolean = pixels.all { it and 0xFFFFFF == 0 }

/**
 * Big enough that averaging it is stable, small enough that reading it back off
 * the GPU is not an event. Every consumer reduces this to a handful of colours.
 */
private const val FRAME_CAPTURE_PX = 128

/**
 * A TextureView stretches its content to its own bounds. Compensate with a
 * transform: cover by default, or contain for a portrait clip when the hero
 * explicitly requests it. An unknown size clears the old transform.
 */
private fun TextureView.applyContentTransform(
    clipAspect: Float,
    contentMode: CanvasContentMode,
    alignPortraitTop: Boolean,
): Boolean {
    val bounds = IntSize(width, height)
    if (bounds.width <= 0 || bounds.height <= 0 || !clipAspect.isFinite() || clipAspect <= 0f) {
        setTransform(Matrix())
        return false
    }
    val viewAspect = bounds.width.toFloat() / bounds.height
    val pivotX = bounds.width / 2f
    val pivotY = if (alignPortraitTop && contentMode == CanvasContentMode.FIT_PORTRAIT && clipAspect <= PORTRAIT_FIT_MAX_ASPECT) {
        0f
    } else if (contentMode == CanvasContentMode.CROP_TOP) {
        0f
    } else bounds.height / 2f
    val matrix = Matrix().apply {
        val fit = contentMode == CanvasContentMode.FIT_PORTRAIT && clipAspect <= PORTRAIT_FIT_MAX_ASPECT
        if (fit && clipAspect > viewAspect) {
            setScale(1f, viewAspect / clipAspect, pivotX, pivotY)
        } else if (fit) {
            setScale(clipAspect / viewAspect, 1f, pivotX, pivotY)
        } else if (clipAspect > viewAspect) {
            setScale(clipAspect / viewAspect, 1f, pivotX, pivotY)
        } else {
            setScale(1f, viewAspect / clipAspect, pivotX, pivotY)
        }
    }
    setTransform(matrix)
    return true
}

/**
 * Dissolves the clip's bottom edge into whatever is behind it.
 *
 * Done here, on the view's own RenderNode, rather than with a DstIn mask in the
 * caller's draw scope: a TextureView's frames are composited from its surface
 * and a Compose blend drawn over the node simply doesn't reach them — the mask
 * lands on the layer around the video and leaves the video's own hard edge
 * exactly where it was.
 *
 * [RenderEffect] is API 31+; below that [FadingBottomFrame] does the same job
 * the older way, with a saveLayer and a Porter-Duff mask.
 */
@RequiresApi(Build.VERSION_CODES.S)
private fun TextureView.setBottomFade(fraction: Float, bounds: IntSize, endPx: Float?) {
    val endY = endPx?.coerceIn(0f, bounds.height.toFloat()) ?: bounds.height.toFloat()
    if (fraction <= 0.001f || endY <= 0f) {
        setRenderEffect(null)
        return
    }
    val gradient = LinearGradient(
        0f,
        endY * (1f - fraction.coerceAtMost(1f)),
        0f,
        endY,
        android.graphics.Color.BLACK,
        android.graphics.Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
    )
    // createOffsetEffect(0, 0) is the identity effect over the node's own
    // content, which is the only way to name "what this view drew" as the
    // destination of a blend.
    setRenderEffect(
        RenderEffect.createBlendModeEffect(
            RenderEffect.createOffsetEffect(0f, 0f),
            RenderEffect.createShaderEffect(gradient),
            BlendMode.DST_IN,
        ),
    )
}

/**
 * The pre-[Build.VERSION_CODES.S] bottom fade: the same dissolve
 * [setBottomFade] gets from a [RenderEffect], done the way it was done before
 * there was one.
 *
 * Draw the child into an offscreen layer, paint a gradient over that layer with
 * [PorterDuff.Mode.DST_IN], then compose the result down. Because the layer is
 * this group's — not the TextureView's own node — the video frames are inside it
 * by the time the mask lands, which is exactly what a Compose blend over the
 * texture cannot achieve.
 *
 * It costs a full-screen offscreen buffer per frame, so it stays off entirely
 * while [fadeFraction] is zero: with no fade asked for this is a plain
 * FrameLayout and `dispatchDraw` takes the ordinary path.
 */
/**
 * What the update block last applied to the clip's view, so it re-applies a
 * transform or a fade only when one of its inputs has actually changed.
 */
private class AppliedLook {
    private var aspect = Float.NaN
    private var mode: CanvasContentMode? = null
    private var alignTop = false
    private var width = -1
    private var height = -1

    private var fade = Float.NaN
    private var fadeBounds = IntSize(-1, -1)
    private var fadeEnd: Float? = Float.NaN

    fun transformDiffers(
        clipAspect: Float,
        contentMode: CanvasContentMode,
        alignPortraitTop: Boolean,
        viewWidth: Int,
        viewHeight: Int,
    ): Boolean {
        if (clipAspect == aspect && contentMode == mode && alignPortraitTop == alignTop &&
            viewWidth == width && viewHeight == height
        ) return false
        aspect = clipAspect
        mode = contentMode
        alignTop = alignPortraitTop
        width = viewWidth
        height = viewHeight
        return true
    }

    fun fadeDiffers(fraction: Float, bounds: IntSize, endPx: Float?): Boolean {
        if (fraction == fade && bounds == fadeBounds && endPx == fadeEnd) return false
        fade = fraction
        fadeBounds = bounds
        fadeEnd = endPx
        return true
    }
}

private class FadingBottomFrame(context: Context) : FrameLayout(context) {
    /** See [AppliedLook]. */
    val applied = AppliedLook()

    /** Share of the height, from the bottom, over which the child dissolves. */
    var fadeFraction: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (clamped == field) return
            field = clamped
            // A software layer would defeat the point — the texture has to stay
            // hardware-composited — so this is only ever the invalidate.
            gradient = null
            invalidate()
        }
    /** Optional video bottom in this frame's pixels; null retains the historical view bottom. */
    var fadeEndPx: Float? = null
        set(value) {
            if (value == field) return
            field = value
            gradient = null
            invalidate()
        }

    private val maskPaint = Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private var gradient: LinearGradient? = null
    private var gradientHeight = 0

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        gradient = null
    }

    override fun dispatchDraw(canvas: Canvas) {
        val fade = fadeFraction
        val endY = fadeEndPx?.coerceIn(0f, height.toFloat()) ?: height.toFloat()
        if (fade <= 0.001f || endY <= 0f) {
            super.dispatchDraw(canvas)
            return
        }
        val shader = gradient?.takeIf { gradientHeight == height } ?: LinearGradient(
            0f,
            endY * (1f - fade),
            0f,
            endY,
            android.graphics.Color.BLACK,
            android.graphics.Color.TRANSPARENT,
            Shader.TileMode.CLAMP,
        ).also {
            gradient = it
            gradientHeight = height
        }
        maskPaint.shader = shader
        val layer = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        super.dispatchDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), maskPaint)
        canvas.restoreToCount(layer)
    }
}

/**
 * Apple serves HLS, Tidal and the community index serve MP4. Naming the type
 * saves ExoPlayer a sniff, and an unrecognised URL is left for it to work out.
 */
private fun mimeTypeOf(url: String): String? {
    val path = url.substringBefore('?').lowercase(Locale.ROOT)
    return when {
        path.endsWith(".m3u8") -> MimeTypes.APPLICATION_M3U8
        path.endsWith(".mp4") -> MimeTypes.VIDEO_MP4
        else -> null
    }
}

/** The phone's decoder behind [CanvasArtworkPlayer] — see [PlayerHost.CanvasVideo]. */
@Composable
internal fun AndroidCanvasVideo(spec: CanvasVideoSpec, modifier: Modifier) {
    // A cover in a list or a hero card reads no frames back and needs none
    // of the TextureView's tricks, so it plays on a SurfaceView instead. The
    // system compositor draws its frames: the app does not redraw for them.
    // On a TextureView each new frame re-rendered the window, every layer
    // and blur included, and four covers looping out of phase held Home at
    // the panel's full 120 Hz with a third of those frames late.
    val listMaxPx = spec.maxVideoPx
    if (listMaxPx != null && !spec.inLayers && spec.onFrameCaptured == null && spec.canvas.url.isNotBlank() &&
        spec.contentMode != CanvasContentMode.CROP_TOP
    ) {
        AndroidListClip(spec.canvas.url, spec.isPlaying, listMaxPx, modifier)
        return
    }
    androidx.compose.runtime.key(spec.canvas.url, spec.canvas.fallbackUrl) {
        AndroidCanvasArtworkPlayer(
            canvas = spec.canvas,
            isPlaying = spec.isPlaying,
            modifier = modifier,
            contentMode = spec.contentMode,
            alignPortraitTop = spec.alignPortraitTop,
            onAspectRatioChanged = spec.onAspectRatioChanged,
            portraitRevealBounds = spec.portraitRevealBounds,
            presentationAlpha = spec.presentationAlpha,
            onRenderedChanged = spec.onRenderedChanged,
            onFrameCaptured = spec.onFrameCaptured,
            refreshFrameEveryMs = spec.refreshFrameEveryMs,
            frameCapturePx = spec.frameCapturePx,
            onCoverChanged = spec.onCoverChanged,
            bottomFade = spec.bottomFade,
            bottomFadeEndPx = spec.bottomFadeEndPx,
            pausedForTransition = spec.pausedForTransition,
            playbackSpeed = spec.playbackSpeed,
            maxVideoPx = spec.maxVideoPx,
        )
    }
}


/**
 * A muted, looping clip on a [SurfaceView], for covers in lists and hero cards.
 *
 * The surface is punched through the window wherever the view is drawn, inside
 * whatever clip its parents apply, so a rounded card keeps its corners. It
 * stays transparent until the first frame lands, which leaves the still
 * artwork beneath in view while the clip loads.
 */
/**
 * Lets list clips go one at a time, after the frame that dropped them.
 *
 * A page leaving takes every tile on it with it in one composition, and
 * [ExoPlayer.release] blocks the main thread until its decoder is down. A
 * Home full of moving covers stopped the screen for all of those in a row,
 * right as the page change finished. Queued here, they go a frame apart once
 * the change is over, and nothing on screen is waiting for them.
 */
internal object ListClipReleases {
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var nextAt = 0L

    fun release(player: ExoPlayer) {
        val now = android.os.SystemClock.uptimeMillis()
        nextAt = maxOf(now + LIST_CLIP_RELEASE_DELAY_MS, nextAt + LIST_CLIP_RELEASE_GAP_MS)
        handler.postAtTime({ player.release() }, nextAt)
    }
}

/** Past a page change (about 350 ms) before the first one goes. */
private const val LIST_CLIP_RELEASE_DELAY_MS = 450L
/** About one frame between two of them. */
private const val LIST_CLIP_RELEASE_GAP_MS = 20L
/**
 * How long a list clip's release holds the main thread. The decoder carries on
 * releasing on the player's own thread after this, and ExoPlayer only reports
 * the overrun to listeners, of which a released list clip has none.
 */
private const val LIST_CLIP_RELEASE_WAIT_MS = 4L

/** How much of a list clip's card must be clear of the glass bars for it to show. */
private const val LIST_CLIP_CLEAR_FRACTION = 0.6f

@Composable
private fun AndroidListClip(url: String, isPlaying: Boolean, maxVideoPx: Int, modifier: Modifier) {
    val context = LocalContext.current
    var shown by remember(url) { mutableStateOf(false) }
    val player = remember(url) {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    DefaultDataSource.Factory(
                        context,
                        CanvasCache.dataSourceFactory(OkHttpDataSource.Factory(Http.client)),
                    ),
                ),
            )
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        CANVAS_MIN_BUFFER_MS,
                        CANVAS_MAX_BUFFER_MS,
                        CANVAS_START_BUFFER_MS,
                        CANVAS_RESUME_BUFFER_MS,
                    )
                    .setTargetBufferBytes(CANVAS_TARGET_BUFFER_BYTES)
                    .setPrioritizeTimeOverSizeThresholds(false)
                    .build(),
            )
            // A list clip's release is not waited for: see [ListClipReleases].
            .setReleaseTimeoutMs(LIST_CLIP_RELEASE_WAIT_MS)
            // Wake for the next frame, not a hundred times a second.
            .experimentalSetDynamicSchedulingEnabled(true)
            .build()
            .apply {
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ONE
                videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .setPreferredVideoMimeType(MimeTypes.VIDEO_H264)
                    .setMaxVideoSize(maxVideoPx, maxVideoPx)
                    // One fixed rendition, the one CanvasCache.prefetchOpening
                    // cached: the best H.264 under the card's size and the
                    // list bitrate cap. Adaptive selection started from a
                    // bandwidth guess, so the first frame came from a
                    // rendition nobody had fetched (and often jumped in
                    // quality a few seconds later).
                    .setMaxVideoBitrate(CanvasCache.LIST_CLIP_MAX_BITRATE)
                    .setForceHighestSupportedBitrate(true)
                    .build()
                val item = MediaItem.Builder().setUri(url)
                mimeTypeOf(url)?.let { item.setMimeType(it) }
                setMediaItem(item.build())
                prepare()
            }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                Log.d(TAG, "list clip first frame ${url.takeLast(24)} @${maxVideoPx}px")
                shown = true
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.playWhenReady = false
            ListClipReleases.release(player)
        }
    }
    val foreground = rememberIsForeground()
    val pageAnimationActive = LocalPageAnimationActive.current
    val pageSettled = com.music.bitchord.ui.LocalPageSettled.current
    // A glass menu over the page: the still shows, and blurs with the page.
    val covered = com.music.bitchord.ui.MotionCovers.covered
    // Clear of the glass bars, top and bottom. Under one, the surface is
    // hidden and its hole closed, so the bar blurs the still art as before.
    var clear by remember { mutableStateOf(false) }
    // Not clear means not shown, so nothing is decoded for it either: cards
    // beside and below the screen were costing a tenth of a core each
    // (2026-12-19). The frame it stopped on stays in the surface.
    LaunchedEffect(player, foreground, isPlaying, pageAnimationActive, pageSettled, covered, clear) {
        player.playWhenReady =
            foreground && isPlaying && pageAnimationActive && pageSettled && !covered && clear
    }
    val holeKey = remember { Any() }
    val surface = remember { arrayOfNulls<android.view.SurfaceView>(1) }
    // The surface went while the window was still visible, and the player
    // was not told: see the surface callback below.
    val lostSurface = remember { booleanArrayOf(false) }
    val placed = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    // The copy the glass bars blur while the clip lies under them: see
    // [com.music.bitchord.ui.components.VideoUnderlays].
    val underlay = androidx.compose.ui.graphics.rememberGraphicsLayer()
    var underGlass by remember { mutableStateOf(false) }
    var copied by remember(url) { mutableStateOf(false) }
    val measure = remember(url) {
        {
            placed[0]?.takeIf { it.isAttached }?.let { coordinates ->
                val bounds = coordinates.boundsInWindow()
                val limitTop = com.music.bitchord.ui.ChromeInsets.topPx.toFloat()
                val windowBottom = coordinates.findRootCoordinates().size.height.toFloat()
                val barTop = windowBottom - com.music.bitchord.ui.ChromeInsets.bottomPx
                val glass = com.music.bitchord.ui.ChromeInsets.glassShowsVideo
                underGlass = glass && bounds.height > 0f && bounds.bottom > barTop
                val at = coordinates.positionInWindow()
                underlay.topLeft = androidx.compose.ui.unit.IntOffset(at.x.roundToInt(), at.y.roundToInt())
                // Bars that blur the clip themselves hide none of it, once
                // there is a copy for them to blur.
                val runsUnder = com.music.bitchord.ui.ChromeInsets.videoRunsUnder
                val limitBottom = if (runsUnder) windowBottom else barTop
                val cutBottom = if (runsUnder && (copied || !glass)) windowBottom else barTop
                // Most of the card clear of the bars, not all of it: a row
                // resting half under the tab bar used to stay still until it
                // was scrolled fully clear, and flip to moving at that instant.
                val top = maxOf(bounds.top, limitTop)
                val bottom = minOf(bounds.bottom, limitBottom)
                clear = bounds.height > 0f && (bottom - top) >= bounds.height * LIST_CLIP_CLEAR_FRACTION
                com.music.bitchord.ui.components.VideoHoles.set(holeKey, bounds)
                // The part that does lie under a bar is cut off the video, so
                // its still is what the bar blurs. The video used to run on
                // beneath, and the mini player was see-through there.
                surface[0]?.let { view ->
                    val y = coordinates.positionInWindow().y
                    val height = coordinates.size.height
                    val from = (limitTop - y).toInt().coerceIn(0, height)
                    val to = (cutBottom - y).toInt().coerceIn(from, height)
                    val cut = if (from == 0 && to == height) {
                        null
                    } else {
                        android.graphics.Rect(0, from, coordinates.size.width, to)
                    }
                    if (view.clipBounds != cut) view.clipBounds = cut
                }
            }
            Unit
        }
    }
    // The bars change size with the page at rest too (the mini player folds).
    LaunchedEffect(measure) {
        androidx.compose.runtime.snapshotFlow {
            listOf(
                com.music.bitchord.ui.ChromeInsets.topPx,
                com.music.bitchord.ui.ChromeInsets.bottomPx,
                com.music.bitchord.ui.ChromeInsets.glassShowsVideo,
                com.music.bitchord.ui.ChromeInsets.videoRunsUnder,
            )
        }.collect { measure() }
    }
    val visible = shown && clear && pageSettled && pageAnimationActive && !covered
    val density = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(url, visible, underGlass, foreground) {
        if (!visible || !underGlass || !foreground) return@LaunchedEffect
        while (isActive) {
            surface[0]?.copyForGlass()?.let { picture ->
                val image = picture.asImageBitmap()
                val size = surface[0]?.let { IntSize(it.width, it.height) } ?: return@let
                underlay.record(density, androidx.compose.ui.unit.LayoutDirection.Ltr, size) {
                    drawImage(image, dstSize = size, blendMode = androidx.compose.ui.graphics.BlendMode.DstOver)
                }
                com.music.bitchord.ui.components.VideoUnderlays.set(holeKey, underlay)
                com.music.bitchord.ui.components.VideoUnderlays.pictureChanged()
                if (!copied) {
                    copied = true
                    measure()
                }
            }
            // On the same beat for every clip, so the bars draw once for all.
            delay(GLASS_COPY_MS - SystemClock.uptimeMillis() % GLASS_COPY_MS)
        }
    }
    AndroidView(
        factory = { viewContext ->
            android.view.SurfaceView(viewContext).also { view ->
                surface[0] = view
                view.alpha = 0f
                // The surface is handed over by hand rather than with
                // setVideoSurfaceView. ExoPlayer's own callback takes the
                // surface back from the decoder as the view goes, and makes
                // the main thread wait while it does: a page of tiles leaving
                // waited for every decoder in turn, over 100 ms in one frame.
                // Here the view just goes. The clip is paused from the moment
                // its page starts to leave, so nothing is drawing into the
                // surface, and the decoder lets it go on its own thread when
                // the player is released a little later.
                view.holder.addCallback(object : android.view.SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: android.view.SurfaceHolder) {
                        // A surface lost while the window still counted as
                        // visible (to Recents, or the screen going off) was
                        // never taken back, and the holder hands back the
                        // same Surface object: the player took it for the
                        // one it already had, kept drawing into the dead
                        // one, and the tile stayed black until it was
                        // scrolled away and back (2026-12-22, user). Taken
                        // back here first, so the new surface is new to it.
                        if (lostSurface[0]) {
                            lostSurface[0] = false
                            player.clearVideoSurface(holder.surface)
                        }
                        player.setVideoSurface(holder.surface)
                    }

                    override fun surfaceChanged(
                        holder: android.view.SurfaceHolder,
                        format: Int,
                        width: Int,
                        height: Int,
                    ) = Unit

                    override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {
                        // Taken back properly when the app itself is leaving
                        // the screen: the view stays, and the surface it gets
                        // back on return is the same Surface object, which the
                        // player would take for the one it already has and
                        // leave the tile black. Nothing is on screen to stall
                        // then. A page leaving keeps the window visible, and
                        // that is the case not to wait in.
                        if (view.windowVisibility != android.view.View.VISIBLE) {
                            player.clearVideoSurface(holder.surface)
                        } else {
                            // Not taken back now (that is the wait not to
                            // pay), so it is taken back when a surface
                            // comes again: see surfaceCreated.
                            lostSurface[0] = true
                        }
                        // The surface it comes back to is empty: the still
                        // shows until a frame is in it. Left on, the tile
                        // was a black square on every return to the app.
                        shown = false
                    }
                })
            }
        },
        update = { view ->
            // Hidden while the page is changing or covered: the surface
            // would otherwise stay put on screen while its page slides and
            // fades away under it.
            //
            // Hidden by alpha, never by visibility. An invisible SurfaceView
            // gives its surface up, and showing it again builds a new one and
            // reattaches the decoder to it. Every playing tile on a page did
            // that at once as the page began to leave, and again as it came
            // back, on the thread drawing the slide: the stall felt going to
            // Settings and back. At zero alpha (API 29+, this app's floor) the
            // surface, its hole and its last frame all stay, and showing it
            // again is a property change.
            view.alpha = if (visible) 1f else 0f
        },
        // Nothing to hand back here: see the surface callback above.
        onRelease = {},
        modifier = modifier.onGloballyPositioned { coordinates ->
            placed[0] = coordinates
            measure()
        },
    )
    androidx.compose.runtime.DisposableEffect(holeKey) {
        onDispose {
            com.music.bitchord.ui.components.VideoHoles.set(holeKey, null)
            com.music.bitchord.ui.components.VideoUnderlays.set(holeKey, null)
        }
    }
}

/** How often the glass bars get a new copy of a clip under them: 15 times a second, all under a heavy blur. */
private const val GLASS_COPY_MS = 66L
/** The copy's width. The blur leaves nothing a larger one would add. */
private const val GLASS_COPY_PX = 96

/** The frame on this surface, small; null while it has none. */
private suspend fun android.view.SurfaceView.copyForGlass(): Bitmap? {
    if (width <= 0 || height <= 0 || !holder.surface.isValid) return null
    val bitmap = Bitmap.createBitmap(
        GLASS_COPY_PX,
        (GLASS_COPY_PX * height / width).coerceIn(1, GLASS_COPY_PX * 4),
        Bitmap.Config.ARGB_8888,
    )
    val result = runCatching {
        suspendCancellableCoroutine { continuation ->
            PixelCopy.request(
                this,
                bitmap,
                { copied -> if (continuation.isActive) continuation.resume(copied) },
                handler ?: Handler(android.os.Looper.getMainLooper()),
            )
        }
    }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else PixelCopy.ERROR_UNKNOWN }
    return bitmap.takeIf { result == PixelCopy.SUCCESS }
}

/** How long a held copy waits after a seek before reading the frame it moved to. */
private const val HELD_FRAME_SETTLE_MS = 120L
