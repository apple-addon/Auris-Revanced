package com.music.bitchord.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.ui.AspectRatioFrameLayout
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.player.PlayerDock
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** The playing video's clock, read four times a second. */
private class VideoClock {
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var playing by mutableStateOf(false)
}

@Composable
private fun rememberVideoClock(player: Player, fallbackDuration: Long): VideoClock {
    val clock = remember(player) { VideoClock() }
    LaunchedEffect(player) {
        while (isActive) {
            clock.position = player.currentPosition.coerceAtLeast(0L)
            clock.duration = player.duration.takeIf { it > 0L } ?: fallbackDuration.coerceAtLeast(0L)
            clock.playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED
            delay(250)
        }
    }
    return clock
}

private fun Player.togglePlay() {
    when {
        playbackState == Player.STATE_ENDED -> { seekTo(0L); play() }
        playWhenReady -> pause()
        else -> play()
    }
}

private fun Player.seekStep(side: Int) {
    val end = duration.takeIf { it > 0L } ?: Long.MAX_VALUE
    seekTo((currentPosition + side * 10_000L).coerceIn(0L, end))
}

/**
 * Apple Music's player for a video: the picture where the artwork goes, the
 * title and artist under it, the scrubber, and — since a video has no next
 * track — back 10 / play / forward 10. Tapping the picture goes full screen;
 * Back folds it into the mini bar and the video plays on.
 */
@Composable
fun VideoSessionPlayer() {
    val active by VideoSession.active.collectAsState()
    val stage by VideoSession.stage.collectAsState()
    // The player is portrait, as Apple's is: Back from a landscape full
    // screen turns the phone's picture upright. Full screen goes back to
    // whatever the app had; the bar and the end of the video restore it.
    val activity = androidx.compose.ui.platform.LocalContext.current.let { it.findActivity() }
    LaunchedEffect(active != null, stage) {
        val act = activity ?: return@LaunchedEffect
        val playing = active != null
        when {
            playing && stage == VideoSession.Stage.PLAYER -> {
                if (VideoSession.savedOrientation == null) VideoSession.savedOrientation = act.requestedOrientation
                act.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            playing && stage == VideoSession.Stage.FULL ->
                VideoSession.savedOrientation?.let { act.requestedOrientation = it }
            else -> VideoSession.savedOrientation?.let {
                act.requestedOrientation = it
                VideoSession.savedOrientation = null
            }
        }
    }
    val session = active ?: return
    if (stage != VideoSession.Stage.PLAYER) return
    Dialog(
        onDismissRequest = VideoSession::toMini,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BackHandler(onBack = VideoSession::toMini)
        VideoPlayerPage(session)
    }
}

@Composable
private fun VideoPlayerPage(session: VideoSession.Active) {
    val player = session.player
    val clock = rememberVideoClock(player, session.durationMs)
    var videoSize by remember(player) { mutableStateOf(player.videoSize) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) { videoSize = size }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val aspect = if (videoSize.width > 0 && videoSize.height > 0) {
        videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
    } else {
        16f / 9f
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val h = maxHeight
        val side = maxWidth * 0.084f
        // Measured on Apple Music 7.0.3 (1080x2340): the picture is 74.4 % of
        // the width with its top at 21 %; title 59 %, scrubber 68 %,
        // transport 81 %.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = h * 0.211f)
                .fillMaxWidth(0.744f)
                .aspectRatio(aspect.coerceIn(0.5f, 2.4f))
                .clip(RoundedCornerShape(10.dp))
                .border(0.5.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
                .clickable(onClick = VideoSession::toFull),
        ) {
            VideoSurface(
                player = player,
                videoSize = videoSize,
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT,
                modifier = Modifier.fillMaxSize(),
            )
            Icon(
                Icons.Rounded.Fullscreen,
                contentDescription = "Full screen",
                tint = Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(22.dp),
            )
        }
        Column(
            Modifier
                .align(Alignment.TopStart)
                .offset(y = h * 0.585f)
                .fillMaxWidth()
                .padding(horizontal = side),
        ) {
            Text(
                session.title,
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (session.artist.isNotBlank()) {
                Text(
                    session.artist,
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 22.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        VideoScrubber(
            player = player,
            clock = clock,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(y = h * 0.672f)
                .fillMaxWidth()
                .padding(horizontal = side),
        )
        Row(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = h * 0.81f - 36.dp)
                .fillMaxWidth()
                .padding(horizontal = side),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SeekTenButton(forward = false, size = 72, background = Color.Transparent, iconFraction = 0.62f) {
                player.seekStep(-1)
            }
            Box(
                Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .clickable { player.togglePlay() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (clock.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (clock.playing) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(56.dp),
                )
            }
            SeekTenButton(forward = true, size = 72, background = Color.Transparent, iconFraction = 0.62f) {
                player.seekStep(1)
            }
        }
    }
}

@Composable
private fun VideoScrubber(player: Player, clock: VideoClock, modifier: Modifier = Modifier) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = clock.duration
    val fraction = dragging ?: if (duration > 0) (clock.position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(duration) {
                    detectTapGestures { offset ->
                        if (duration > 0) player.seekTo((offset.x / size.width * duration).toLong())
                    }
                }
                .pointerInput(duration) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = (it.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = {
                            dragging?.let { if (duration > 0) player.seekTo((it * duration).toLong()) }
                            dragging = null
                        },
                        onDragCancel = { dragging = null },
                    ) { change, _ ->
                        dragging = (change.position.x / size.width).coerceIn(0f, 1f)
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.2f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .background(Color.White.copy(alpha = 0.55f)),
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            val shown = dragging?.let { (it * duration).toLong() } ?: clock.position
            Text(clockText(shown), color = Color.White.copy(alpha = 0.35f), fontSize = 14.sp)
            Spacer(Modifier.weight(1f))
            Text(
                "-" + clockText((duration - shown).coerceAtLeast(0L)),
                color = Color.White.copy(alpha = 0.35f),
                fontSize = 14.sp,
            )
        }
    }
}

private fun clockText(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/**
 * The mini bar while a video plays: the same bar as for a song, showing the
 * video. Tapping it opens the video's player; the next/previous buttons step
 * 10 seconds, since a video has no queue.
 */
@Composable
fun VideoMiniPlayer(
    session: VideoSession.Active,
    hazeState: HazeState,
    dock: PlayerDock?,
    modifier: Modifier = Modifier,
) {
    val clock = rememberVideoClock(session.player, session.durationMs)
    val song = remember(session.key) {
        Song(
            videoId = "video:" + session.key.hashCode(),
            title = session.title,
            artist = session.artist,
            thumbnailUrl = session.artworkUrl,
        )
    }
    MiniPlayer(
        song = song,
        isPlaying = clock.playing,
        isLoading = false,
        hazeState = hazeState,
        onPlayPause = { session.player.togglePlay() },
        onNext = { session.player.seekStep(1) },
        onPrevious = { session.player.seekStep(-1) },
        onExpand = VideoSession::toPlayer,
        dock = dock,
        modifier = modifier,
    )
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
