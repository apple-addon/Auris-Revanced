package com.music.bitchord.ui.components

import androidx.compose.runtime.collectAsState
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
    /** Ask for the title again at SD; false when there is nothing lower. */
    onLicenceRefused: (() -> Boolean)? = null,
    onChangeFormat: ((String, Long) -> Unit)? = null,
) {
    // Back steps the video down to the player rather than ending it
    // (VideoSession); this full-screen window is only the first of its sizes.
    val stage by VideoSession.stage.collectAsState()
    val session by VideoSession.active.collectAsState()
    val ready = state is UiState.Success
    LaunchedEffect(state) {
        // Something else asked for: whatever was left playing in the bar goes.
        if (!ready || !VideoSession.plays(state.data.manifestURL)) VideoSession.replacing()
        VideoSession.bindDismiss(onDismiss)
    }
    if (ready && session != null && stage != VideoSession.Stage.FULL) return
    val stepDown: () -> Unit = {
        if (ready && VideoSession.active.value != null) VideoSession.toPlayer() else onDismiss()
    }
    Dialog(
        onDismissRequest = stepDown,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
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
                    CircularProgressIndicator(color = Color.White)
                }

                is UiState.Error -> TvDialogMessage(
                    title = "Apple TV",
                    message = state.message,
                    onDismiss = onDismiss,
                )

                is UiState.Success -> TvVideoPlayer(
                    playback = state.data,
                    onDismiss = stepDown,
                    onClose = onDismiss,
                    onLicenceRefused = onLicenceRefused,
                    onChangeFormat = onChangeFormat,
                )
            }
        }
    }
}

@Composable
private fun TvVideoPlayer(
    playback: AppleTvPlayback,
    onDismiss: () -> Unit,
    onClose: () -> Unit,
    onLicenceRefused: (() -> Boolean)?,
    onChangeFormat: ((String, Long) -> Unit)?,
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
        onClose = onClose,
        artist = playback.artist.ifBlank { playback.showTitle },
        onLicenceRefused = onLicenceRefused,
        onChangeFormat = onChangeFormat,
    )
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
