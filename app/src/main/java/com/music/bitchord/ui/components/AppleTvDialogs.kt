package com.music.bitchord.ui.components

import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.music.bitchord.data.apple.AppleTvEpisode
import com.music.bitchord.data.apple.AppleTvPlayback
import com.music.bitchord.data.apple.AppleTvShow
import com.music.bitchord.data.model.UiState
import com.music.bitchord.playback.WIDEVINE_UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * An Apple TV show's episode list.
 *
 * Episode rows start a playback session; unlike a [AppleMusicVideoDialog]
 * preview, these are the account's full episodes, protected by Widevine and
 * decrypted by the phone's own CDM.
 */
@Composable
fun AppleTvShowDialog(
    state: UiState<AppleTvShow>,
    onDismiss: () -> Unit,
    onPlayEpisode: (AppleTvEpisode) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(onBack = onDismiss)
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0B0C)),
        ) {
            when (state) {
                is UiState.Loading -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = Color.White)
                }

                is UiState.Error -> TvDialogMessage(
                    title = "Apple TV",
                    message = state.message,
                    onDismiss = onDismiss,
                )

                is UiState.Success -> TvEpisodeList(
                    show = state.data,
                    onDismiss = onDismiss,
                    onPlayEpisode = onPlayEpisode,
                )
            }
        }
    }
}

@Composable
private fun TvEpisodeList(
    show: AppleTvShow,
    onDismiss: () -> Unit,
    onPlayEpisode: (AppleTvEpisode) -> Unit,
) {
    val seasons = remember(show.id, show.episodes) {
        show.episodes.mapNotNull { it.seasonNumber }.distinct().sorted()
    }
    var selectedSeason by remember(show.id) { mutableStateOf(seasons.firstOrNull()) }
    val episodes = remember(show.episodes, selectedSeason) {
        selectedSeason?.let { season -> show.episodes.filter { it.seasonNumber == season } }
            ?: show.episodes
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 96.dp, bottom = 32.dp),
    ) {
        item(key = "tv-show:header") {
            Column(Modifier.padding(bottom = 14.dp)) {
                show.artworkURL?.takeIf { it.isNotBlank() }?.let { artwork ->
                    AsyncImage(
                        model = artwork,
                        contentDescription = show.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.06f)),
                    )
                    Spacer(Modifier.height(12.dp))
                }
                if (show.description.isNotBlank()) {
                    Text(
                        text = show.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.74f),
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                show.episodes.firstOrNull()?.let { first ->
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = { onPlayEpisode(first) }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Play")
                    }
                }
            }
        }
        if (seasons.size > 1) {
            item(key = "tv-show:seasons") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    items(seasons, key = { season -> "tv-season:$season" }) { season ->
                        val selected = season == selectedSeason
                        Text(
                            text = "Season $season",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) Color.Black else Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) Color.White else Color.White.copy(alpha = 0.14f),
                                )
                                .clickable { selectedSeason = season }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
        itemsIndexed(episodes, key = { _, episode -> episode.id }) { index, episode ->
            val previous = episodes.getOrNull(index - 1)
            if (previous == null || previous.seasonNumber != episode.seasonNumber) {
                val season = episode.seasonNumber
                Text(
                    text = if (season != null) "Season $season" else "Episodes",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = if (index == 0) 0.dp else 22.dp, bottom = 10.dp),
                )
            }
            TvEpisodeRow(episode = episode, onClick = { onPlayEpisode(episode) })
        }
        if (show.episodes.isEmpty()) {
            item {
                Text(
                    text = "No episodes are available for this account.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = show.title.ifBlank { "Apple TV" },
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val count = show.episodes.size
            Text(
                text = if (count == 1) "1 episode" else "$count episodes",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.66f),
            )
        }
        IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
        }
    }
}

@Composable
private fun TvEpisodeRow(
    episode: AppleTvEpisode,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = episode.artworkURL,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(128.dp)
                .height(72.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White.copy(alpha = 0.06f)),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = episode.title.ifBlank { "Episode" },
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val label = buildList {
                val season = episode.seasonNumber
                val number = episode.episodeNumber
                if (season != null && number != null) add("S$season E$number")
                if (episode.durationMs > 0L) add(tvTime(episode.durationMs))
            }.joinToString("  ·  ")
            if (label.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.62f),
                )
            }
            if (episode.description.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = episode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Full-screen Apple TV playback.
 *
 * The manifest is the addon's proxied HLS playlist and the license URI is the
 * addon's broker. Media3 reads the Widevine PSSH from the playlist, asks the
 * phone's CDM for a challenge, and posts that challenge to the addon. The
 * addon forwards it to Apple with the account tokens and returns the opaque
 * license; the content key never leaves the phone.
 */
@Composable
fun AppleTvPlayerDialog(
    state: UiState<AppleTvPlayback>,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(onBack = onDismiss)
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
                    CircularProgressIndicator(color = Color.White)
                }

                is UiState.Error -> TvDialogMessage(
                    title = "Apple TV",
                    message = state.message,
                    onDismiss = onDismiss,
                )

                is UiState.Success -> TvVideoPlayer(
                    playback = state.data,
                    onDismiss = onDismiss,
                )
            }
        }
    }
}

@Composable
private fun TvVideoPlayer(
    playback: AppleTvPlayback,
    onDismiss: () -> Unit,
) {
    val title = playback.title.ifBlank { "Apple TV" }
    val subtitle = buildList {
        if (playback.showTitle.isNotBlank()) add(playback.showTitle)
        val season = playback.seasonNumber
        val number = playback.episodeNumber
        if (season != null && number != null) add("S$season E$number")
        add(if (playback.licenseURL.isBlank()) "APPLE MUSIC" else "APPLE TV")
    }.joinToString("  ·  ")
    AppleHlsVideoPlayer(
        playback = playback,
        title = title,
        subtitle = subtitle,
        errorTitle = playback.showTitle.ifBlank { "Apple TV" },
        onDismiss = onDismiss,
    )
}

/**
 * Full-screen HLS playback with the phone's own Widevine CDM.
 *
 * Shared by Apple TV episodes/movies and full Apple Music music videos. The
 * addon serves the proxied HLS manifest and brokers the license; the CDM on
 * this device produces the challenge and applies the returned key, so no
 * content key or Apple account token ever reaches the app.
 */
@Composable
fun AppleHlsVideoPlayer(
    playback: AppleTvPlayback,
    title: String,
    subtitle: String,
    errorTitle: String = title,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val player = remember(playback.manifestURL, playback.licenseURL, playback.type, title) {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true,
            )
            // Video Extras are clear progressive MP4; everything else on this
            // player is Apple's HLS (TV+, music videos, movies).
            val mime = if (playback.type.equals("mp4", ignoreCase = true)) {
                MimeTypes.VIDEO_MP4
            } else {
                MimeTypes.APPLICATION_M3U8
            }
            val builder = MediaItem.Builder()
                .setUri(playback.manifestURL)
                .setMimeType(mime)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(title.ifBlank { "Apple Music" })
                        .build(),
                )
            if (playback.licenseURL.isNotBlank() && playback.drm != "none") {
                // Audio and video are encrypted under different KIDs. Multiple
                // sessions let Media3 request a license for each one; a single
                // session would keep the first key and fail on the other track.
                builder.setDrmConfiguration(
                    MediaItem.DrmConfiguration.Builder(WIDEVINE_UUID)
                        .setLicenseUri(playback.licenseURL)
                        .setMultiSession(true)
                        .build(),
                )
            }
            setMediaItem(builder.build())
            prepare()
            playWhenReady = true
        }
    }
    var playing by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var duration by remember { mutableStateOf(0L) }
    var position by remember { mutableStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                playbackError = error.message ?: "This title could not be played."
            }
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
            buffering = player.playbackState == Player.STATE_BUFFERING
            delay(400)
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { viewContext ->
                SurfaceView(viewContext).also { player.setVideoSurfaceView(it) }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (buffering && playbackError == null) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        playbackError?.let { message ->
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = errorTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                    Spacer(Modifier.height(18.dp))
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = Color.White)
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.42f))
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
            }
        }

        if (playbackError == null) {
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
                    contentDescription = if (playing) "Pause" else "Play",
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
                        text = tvTime(position),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                    Text(
                        text = if (duration > 0L) tvTime(duration) else "--:--",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }
            }
        }
    }
}

@Composable
private fun TvDialogMessage(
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
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.75f),
            )
            Spacer(Modifier.height(18.dp))
            TextButton(onClick = onDismiss) {
                Text("Close", color = Color.White)
            }
        }
    }
}

private fun tvTime(ms: Long): String {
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
