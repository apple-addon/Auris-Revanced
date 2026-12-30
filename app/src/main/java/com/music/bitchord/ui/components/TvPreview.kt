package com.music.bitchord.ui.components

import android.content.Context
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import com.music.bitchord.data.Http
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.MotionMode
import com.music.bitchord.ui.MotionCovers
import com.music.bitchord.ui.player.AnimatedArtwork
import com.music.bitchord.ui.player.ListClipReleases
import com.music.bitchord.ui.uiText
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The clip that plays by itself behind a title, as Apple's own TV app does it. Its rules are read out of that app
 * (`BackgroundVideoCoordinatorViewModel` and its `CollectionConfig` of the large picture: 0.4, false, true, true, 700):
 * one clip on the whole page, only while at least [LEAST_SEEN] of the picture is on the screen and the app is in front; the
 * picture goes over into the clip and back in [FADE_MS]; run to its end it gives way to the picture and is not begun again
 * while its title stands there.
 */
@Stable
internal class TvPreviewState {
    /** How far the clip is, 0 to 1; below 0 while none is on its way. What turns the pages waits for it. */
    var at by mutableFloatStateOf(NONE)
        internal set

    /** Whether it is on the screen, so that the way to its sound may stand there too. */
    var shown by mutableStateOf(false)
        internal set

    var sound by mutableStateOf(false)

    val busy: Boolean get() = at >= 0f

    companion object {
        const val NONE = -1f
        const val LEAST_SEEN = 0.4f
        const val FADE_MS = 700

        /** After the page or the turn is over: a player put together while something moves costs that movement pictures. */
        const val SETTLES_MS = 450L

        /** A clip that has nothing to show by then is let go, and the pages turn as without one. */
        const val WAITS_MS = 9_000L

        /** Whether a clip may be on its way at all, whoever asks. */
        fun mayPlay(front: Boolean, seen: Float, stands: Boolean, ended: Boolean, covered: Boolean) =
            front && stands && !ended && !covered && seen >= LEAST_SEEN
    }
}

@Composable
internal fun rememberTvPreview(id: String): TvPreviewState = remember(id) { TvPreviewState() }

/**
 * Lies over the picture it takes the place of, cut like it ([alignment]).
 * [stands] is false while its page turns or is not the one in front.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun TvPreview(
    url: String?,
    state: TvPreviewState,
    stands: Boolean,
    alignment: Alignment,
    modifier: Modifier = Modifier,
) {
    val artwork by AppSettings.animatedArtwork.collectAsStateWithLifecycle()
    val motion by AppSettings.effectiveMotionMode.collectAsStateWithLifecycle()
    if (url.isNullOrBlank() || artwork == AnimatedArtwork.OFF || motion != MotionMode.FULL) return
    val context = LocalContext.current
    val life by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val front = LocalWindowInfo.current.isWindowFocused && life.isAtLeast(Lifecycle.State.RESUMED)
    val film by VideoSession.active.collectAsStateWithLifecycle()
    var enough by remember { mutableStateOf(true) }
    var ended by remember(url) { mutableStateOf(false) }
    // Another title came to stand here in the meantime: back at this one it plays again, as Apple's does.
    LaunchedEffect(stands) { if (!stands) ended = false }
    val wanted = TvPreviewState.mayPlay(front, if (enough) 1f else 0f, stands, ended, MotionCovers.covered || film != null)

    var player by remember(url) { mutableStateOf<ExoPlayer?>(null) }
    var aspect by remember(url) { mutableFloatStateOf(0f) }
    val strength = remember(url) { Animatable(0f) }
    val sound by rememberUpdatedState(state.sound)

    LaunchedEffect(url, wanted) {
        if (!wanted) {
            state.shown = false
            if (strength.value > 0f) strength.animateTo(0f, tween(if (ended) TvPreviewState.FADE_MS else 160, easing = FastOutSlowInEasing))
            state.at = TvPreviewState.NONE
            player?.let { player = null; it.stop(); ListClipReleases.release(it) }
            return@LaunchedEffect
        }
        delay(TvPreviewState.SETTLES_MS)
        state.at = 0f
        val clip = player ?: previewPlayer(context, url).also { player = it }
        var waited = 0L
        clip.playWhenReady = true
        while (true) {
            delay(100L)
            val length = clip.duration
            if (state.shown && length > 0) state.at = (clip.currentPosition / length.toFloat()).coerceIn(0f, 1f)
            if (!state.shown) waited += 100L
            if (clip.playbackState == Player.STATE_ENDED || clip.playerError != null || waited >= TvPreviewState.WAITS_MS) break
        }
        ended = true
    }
    DisposableEffect(player) {
        val clip = player
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.height > 0) aspect = size.width * size.pixelWidthHeightRatio / size.height
            }

            override fun onRenderedFirstFrame() {
                state.shown = true
            }

            override fun onPlayerError(error: PlaybackException) = com.music.bitchord.perf.Marks.say("clip: left out, ${error.errorCodeName} ${error.cause?.javaClass?.simpleName} ${error.cause?.message?.take(80)}")
        }
        clip?.addListener(listener)
        onDispose { clip?.removeListener(listener) }
    }
    // The page is gone, or shows another title: nothing of it may play on.
    DisposableEffect(url) {
        onDispose {
            state.shown = false
            state.at = TvPreviewState.NONE
            player?.let { it.stop(); ListClipReleases.release(it) }
            player = null
        }
    }
    LaunchedEffect(state.shown) {
        if (state.shown) strength.animateTo(1f, tween(TvPreviewState.FADE_MS, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(player, state.sound) { player?.let { heard(it, sound) } }

    Box(
        modifier
            .clipToBounds()
            .onGloballyPositioned { at ->
                val seen = if (at.size.height == 0) 1f else at.boundsInWindow().height / at.size.height
                val now = seen >= TvPreviewState.LEAST_SEEN
                if (now != enough) enough = now
            },
    ) {
        val clip = player
        if (clip != null) {
            AndroidView(
                factory = { TextureView(it).apply { isOpaque = false } },
                update = { clip.setVideoTextureView(it) },
                modifier = Modifier
                    .graphicsLayer { alpha = strength.value }
                    .layout { measurable, room ->
                        // Filled and cut like the picture under it.
                        val shape = if (aspect > 0f) aspect else room.maxWidth / room.maxHeight.toFloat()
                        val wide = max(room.maxWidth.toFloat(), room.maxHeight * shape).roundToInt()
                        val high = max(room.maxHeight.toFloat(), room.maxWidth / shape).roundToInt()
                        val placed = measurable.measure(Constraints.fixed(wide, high))
                        layout(room.maxWidth, room.maxHeight) {
                            placed.place(alignment.align(IntSize(wide, high), IntSize(room.maxWidth, room.maxHeight), layoutDirection))
                        }
                    },
            )
        }
    }
}

/** The way to the clip's sound, silent until it is asked for. */
@Composable
internal fun TvPreviewSound(state: TvPreviewState, modifier: Modifier = Modifier) {
    if (!state.shown) return
    Box(
        modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color(0x8F2A2A2E))
            .toggleable(state.sound, role = Role.Switch) { state.sound = it },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (state.sound) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
            contentDescription = uiText("Sound"), tint = Color.White, modifier = Modifier.size(20.dp),
        )
    }
}

/** With sound it is a film like any other and the music makes room; without, its sound is not even fetched. */
@OptIn(UnstableApi::class)
private fun heard(player: ExoPlayer, sound: Boolean) {
    val kind = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
    player.setAudioAttributes(kind, sound)
    player.volume = if (sound) 1f else 0f
    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !sound).build()
}

@OptIn(UnstableApi::class)
private fun previewPlayer(context: Context, url: String): ExoPlayer =
    ExoPlayer.Builder(context)
        .setMediaSourceFactory(androidx.media3.exoplayer.hls.HlsMediaSource.Factory(OkHttpDataSource.Factory(Http.client)).setPlaylistParserFactory(ClipListReader()))
        .build()
        .apply {
            repeatMode = Player.REPEAT_MODE_OFF
            // The picture's own colours: over a still cover an HDR clip would light up the page.
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .setPreferredVideoMimeType(MimeTypes.VIDEO_H264)
                .setMaxVideoSize(1920, 1440)
                .build()
            setMediaItem(MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
            prepare()
        }
