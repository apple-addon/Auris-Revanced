package com.music.bitchord.ui.components

import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.mutableIntStateOf
import com.music.bitchord.ui.plainWords
import com.music.bitchord.ui.appText
import com.music.bitchord.ui.uiText
import androidx.compose.runtime.collectAsState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.ExoPlayer
import com.music.bitchord.data.apple.AppleCatalogue
import com.music.bitchord.data.apple.AppleMusicVideo
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.apple.AppleTvPlayback
import com.music.bitchord.data.model.UiState
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * An Apple Music music video, full-screen.
 *
 * Opening the row asks the addon for the full stream: Apple mints it through
 * webPlayback, the addon proxies the HLS manifest and brokers the Widevine
 * license, and the phone's own CDM decrypts it — the same path an Apple TV
 * episode takes, with no Apple token or key ever reaching the app.
 *
 * Only when Apple genuinely publishes no full stream for the account does the
 * screen fall back to the catalogue's clear preview, and that fallback is
 * labelled as a preview so it never pretends to be the complete video.
 */
@Composable
fun AppleMusicVideoDialog(
    state: UiState<AppleMusicVideo>,
    onDismiss: () -> Unit,
    /** More by the artist, and more like it. */
    onOpenList: (TvListTarget) -> Unit = {},
) {
    // Back steps the video down to the player rather than ending it
    // (VideoSession); this full-screen window is only the first of its sizes.
    val stage by VideoSession.stage.collectAsState()
    val session by VideoSession.active.collectAsState()
    val ready = state is UiState.Success
    LaunchedEffect(state) {
        // Something else asked for: whatever was left playing in the bar goes.
        if (!ready || VideoSession.loadedPlayback(state.data.id) == null) VideoSession.replacing()
        VideoSession.bindDismiss(onDismiss)
    }
    if (!lingers(!(ready && session != null && stage != VideoSession.Stage.FULL))) return
    val stepDown: () -> Unit = {
        if (ready && VideoSession.active.value != null) VideoSession.toPlayerFromFull() else onDismiss()
    }
    var again by remember { mutableIntStateOf(0) }
    Dialog(
        onDismissRequest = stepDown,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val view = androidx.compose.ui.platform.LocalView.current
        // Out of the bar or its page it takes over in one piece; asked for the first time it comes as every window does.
        val takesOver = remember { VideoSession.active.value != null }
        androidx.compose.runtime.SideEffect {
            if (takesOver || VideoSession.stage.value != VideoSession.Stage.FULL) {
                (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setWindowAnimations(0)
            }
        }
        BackHandler(onBack = stepDown)
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            when (state) {
                is UiState.Loading -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    VideoRing()
                }

                is UiState.Error -> MusicVideoMessage(
                    title = uiText("Music video"),
                    message = state.message,
                    onDismiss = onDismiss,
                )

                is UiState.Success -> MusicVideoPlayback(
                    video = state.data,
                    onDismiss = stepDown,
                    onClose = onDismiss,
                    onMore = { onOpenList(TvListTarget.Video(state.data.id, state.data.title)) },
                    again = again,
                )
            }
            // Refused or stopped for another device: asked in here, over the video.
            VideoTurnAsked(onAgain = { again++ }, onClose = onDismiss)
        }
    }
}

/** The full stream for [video], or the clear preview when Apple has none. */
@Composable
private fun MusicVideoPlayback(
    video: AppleMusicVideo,
    onDismiss: () -> Unit,
    onClose: () -> Unit,
    onMore: () -> Unit,
    /** One more each time the stream is to be asked for anew. */
    again: Int,
) {
    var descriptor by remember(video.id) {
        mutableStateOf<UiState<AppleTvPlayback>?>(VideoSession.loadedPlayback(video.id)?.let { UiState.Success(it) })
    }
    var previewFallback by remember(video.id) { mutableStateOf(false) }

    LaunchedEffect(video.id, again) {
        // Already playing (back to full screen from the player or the bar).
        if (descriptor is UiState.Success) return@LaunchedEffect
        descriptor = UiState.Loading
        previewFallback = false
        val handle = AppleSources.handle()
        if (handle == null) {
            descriptor = UiState.Error(appText("Sign in to Apple Music first."))
            return@LaunchedEffect
        }
        com.music.bitchord.data.TrackLog.d("BitChord", "TIMING video requested ${video.id}")
        com.music.bitchord.perf.Marks.say("video: asked for")
        val result = MusicVideoStreamAhead.take(video.id)
            ?: AppleCatalogue.musicVideoPlayback(handle.baseUrl, video.id)
        com.music.bitchord.data.TrackLog.d("BitChord", "TIMING video descriptor ${result.isSuccess}")
        com.music.bitchord.perf.Marks.say("video: answer")
        val playback = result.getOrNull()
        when {
            playback != null && playback.isPlayable -> {
                VideoSession.rememberLoaded(video.id, playback)
                descriptor = UiState.Success(playback)
            }

            // Apple returned no full stream for this account or title: the
            // clear preview the catalogue already published is all there is.
            playback != null || isNoFullStream(result.exceptionOrNull()) -> {
                previewFallback = true
                descriptor = null
            }

            else -> descriptor = UiState.Error(
                result.exceptionOrNull()?.plainWords() ?: appText("This video could not be opened.")
            )
        }
    }

    val playback = descriptor
    when {
        previewFallback -> MusicVideoPreview(video = video, onDismiss = onClose)

        playback == null || playback is UiState.Loading -> Box(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            VideoRing()
        }

        // The question over it says the same, with something to do about it.
        playback is UiState.Error && turnAsked() -> Unit

        playback is UiState.Error -> MusicVideoMessage(
            title = video.title.ifBlank { uiText("Music video") },
            message = playback.message,
            onDismiss = onClose,
        )

        playback is UiState.Success -> {
            val full = playback.data
            val artist = full.artist.ifBlank { video.artist }
            AppleHlsVideoPlayer(
                playback = full,
                title = full.title.ifBlank { video.title.ifBlank { uiText("Music video") } },
                subtitle = listOf(artist, uiText("Music video").uppercase())
                    .filter { it.isNotBlank() }
                    .joinToString("  ·  "),
                onDismiss = onDismiss,
                onClose = onClose,
                artist = artist,
                onMore = onMore,
            )
        }
    }
}

/**
 * Whether the addon said Apple has no full stream, rather than that the
 * request failed. The addon answers 422 for a video Apple will not stream to
 * this account and 404 for a catalogue id it does not know.
 */
private fun isNoFullStream(failure: Throwable?): Boolean {
    val message = failure?.message ?: return false
    return message.contains("(422)") || message.contains("(404)")
}

/**
 * Apple's clear music-video preview, full-screen.
 *
 * This is the catalogue's short preview asset, used only when the full
 * Widevine stream is not available. It is labelled as a preview so it never
 * pretends to be the complete video.
 */
@Composable
private fun MusicVideoPreview(
    video: AppleMusicVideo,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val source = video.previewURL?.takeIf { it.isNotBlank() }
        ?: video.hlsURL?.takeIf { it.isNotBlank() }
        ?: video.url.orEmpty()
    if (source.isBlank()) {
        MusicVideoMessage(
            title = video.title.ifBlank { uiText("Music video") },
            message = uiText("This music video cannot be played."),
            onDismiss = onDismiss,
        )
        return
    }
    val isHls = video.previewURL.isNullOrBlank() && !video.hlsURL.isNullOrBlank()
    val player = remember(video.id, source, isHls) {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true,
            )
            val item = MediaItem.Builder().setUri(source)
            if (isHls) item.setMimeType(MimeTypes.APPLICATION_M3U8)
            setMediaItem(item.build())
            prepare()
            playWhenReady = true
        }
    }
    var playing by remember { mutableStateOf(true) }
    var duration by remember { mutableStateOf(0L) }
    var position by remember { mutableStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }

    // The preview at its own proportions, not stretched to the screen.
    var videoSize by remember { mutableStateOf(androidx.media3.common.VideoSize.UNKNOWN) }
    DisposableEffect(player) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) { videoSize = size }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player) {
        while (isActive) {
            if (!scrubbing) {
                position = player.currentPosition.coerceAtLeast(0L)
            }
            duration = player.duration.takeIf { it > 0L } ?: 0L
            playing = player.isPlaying
            delay(400)
        }
    }

    Box(Modifier.fillMaxSize()) {
        VideoSurface(
            player = player,
            videoSize = videoSize,
            resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT,
            modifier = Modifier.fillMaxSize(),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.42f))
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = video.title.ifBlank { uiText("Music video") },
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOf(video.artist, uiText("Preview").uppercase())
                        .filter { it.isNotBlank() }
                        .joinToString("  ·  "),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = uiText("Close"), tint = Color.White)
            }
        }

        IconButton(
            onClick = {
                if (player.isPlaying) player.pause() else player.play()
            },
            modifier = Modifier
                .align(Alignment.Center)
                .size(72.dp)
                .background(Color.Black.copy(alpha = 0.38f), RoundedCornerShape(36.dp)),
        ) {
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playing) uiText("Pause") else uiText("Play"),
                tint = Color.White,
                modifier = Modifier.size(40.dp),
            )
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.46f))
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Slider(
                modifier = Modifier.systemGestureExclusion(),
                value = if (duration > 0L) {
                    (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                },
                onValueChange = { fraction ->
                    scrubbing = true
                    if (duration > 0L) position = (fraction * duration).toLong()
                },
                onValueChangeFinished = {
                    if (duration > 0L) player.seekTo(position)
                    scrubbing = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                ),
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatVideoTime(position),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                )
                Text(
                    text = if (duration > 0L) formatVideoTime(duration) else "--:--",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }
        }
    }
}

@Composable
private fun MusicVideoMessage(
    title: String,
    message: String,
    onDismiss: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            TextButton(onClick = onDismiss) {
                Text(uiText("Close"), color = Color.White)
            }
        }
    }
}

private fun formatVideoTime(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val hours = total / 3600L
    val minutes = (total % 3600L) / 60L
    val seconds = total % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

/**
 * The full stream of the music video being opened, asked for at the same time
 * as its details instead of after them: the two don't depend on each other,
 * and one after the other the video waited for both. Taken once, and only
 * while fresh, so a minted stream is never reused long after it was made.
 */
object MusicVideoStreamAhead {
    private const val FRESH_MS = 60_000L
    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
    )
    private val pending = java.util.concurrent.ConcurrentHashMap<
        String,
        Pair<Long, kotlinx.coroutines.Deferred<Result<com.music.bitchord.data.apple.AppleTvPlayback>>>,
        >()

    fun start(
        videoId: String,
        fetch: suspend () -> Result<com.music.bitchord.data.apple.AppleTvPlayback>,
    ) {
        val now = android.os.SystemClock.elapsedRealtime()
        pending.entries.removeIf { now - it.value.first > FRESH_MS }
        pending[videoId] = now to scope.async { fetch() }
    }

    /** The stream started for [videoId], or null if there is none still fresh. */
    suspend fun take(videoId: String): Result<com.music.bitchord.data.apple.AppleTvPlayback>? {
        val (at, deferred) = pending.remove(videoId) ?: return null
        if (android.os.SystemClock.elapsedRealtime() - at > FRESH_MS) {
            deferred.cancel()
            return null
        }
        return deferred.await()
    }
}
