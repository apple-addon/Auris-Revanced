package com.music.bitchord.ui.components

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.apple.AppleTvEpisode
import com.music.bitchord.data.apple.AppleTvPlayback
import com.music.bitchord.data.apple.AppleTvShow
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.uiText
import com.music.bitchord.words.stringResource

/**
 * An Apple TV series' page, laid out as a film's ([AppleMovieSheet]): the
 * picture, title and info line, Play and Library, the description, cast and
 * crew, then the seasons and their episodes, then related titles.
 *
 * Episode rows start a playback session; these are the account's full
 * episodes, protected by Widevine and decrypted by the phone's own CDM.
 */
@Composable
fun AppleTvShowDialog(
    state: UiState<AppleTvShow>,
    onDismiss: () -> Unit,
    onPlayEpisode: (AppleTvEpisode) -> Unit,
    /** The series' own page (info, cast, related); null until it loads. */
    about: com.music.bitchord.data.apple.AppleTvMovieDetail? = null,
    isSaved: Boolean = false,
    onToggleSaved: (() -> Unit)? = null,
    onOpenRelated: ((com.music.bitchord.data.apple.AppleTvPlusItem) -> Unit)? = null,
    onPlayExtra: (String) -> Unit = {},
    onOpenList: (TvListTarget) -> Unit = {},
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(onBack = onDismiss)
        when (state) {
            is UiState.Loading -> Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0B0B0C)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = Color.White)
            }

            is UiState.Error -> Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0B0B0C)),
            ) {
                TvDialogMessage(
                    title = "Apple TV",
                    message = state.message,
                    onDismiss = onDismiss,
                )
            }

            is UiState.Success -> {
                val show = state.data
                val art = show.artworkURL ?: about?.artworkURL
                TitleBackdrop(artworkUrl = art, key = show.id, onDismiss = onDismiss) {
                    TvShowPage(
                        show = show,
                        about = about,
                        artworkUrl = art,
                        onDismiss = onDismiss,
                        onPlayEpisode = onPlayEpisode,
                        isSaved = isSaved,
                        onToggleSaved = onToggleSaved,
                        onOpenRelated = onOpenRelated,
                        onPlayExtra = onPlayExtra,
                        onOpenList = onOpenList,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvShowPage(
    show: AppleTvShow,
    about: com.music.bitchord.data.apple.AppleTvMovieDetail?,
    artworkUrl: String?,
    onDismiss: () -> Unit,
    onPlayEpisode: (AppleTvEpisode) -> Unit,
    isSaved: Boolean,
    onToggleSaved: (() -> Unit)?,
    onOpenRelated: ((com.music.bitchord.data.apple.AppleTvPlusItem) -> Unit)?,
    onPlayExtra: (String) -> Unit,
    onOpenList: (TvListTarget) -> Unit,
) {
    val seasons = remember(show.id, show.episodes) {
        show.episodes.mapNotNull { it.seasonNumber }.distinct().sorted()
    }
    var selectedSeason by remember(show.id) { mutableStateOf(seasons.firstOrNull()) }
    val episodes = remember(show.episodes, selectedSeason) {
        selectedSeason?.let { season -> show.episodes.filter { it.seasonNumber == season } }
            ?: show.episodes
    }
    val title = show.title.ifBlank { about?.title.orEmpty() }.ifBlank { "Apple TV" }
    val count = show.episodes.size
    val episodeCount = when {
        seasons.size > 1 -> uiText("%1\$d seasons", seasons.size)
        count == 1 -> uiText("1 episode")
        count > 1 -> uiText("%1\$d episodes", count)
        else -> ""
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "tv-show:hero") {
            TitleHero(artworkUrl = artworkUrl, title = title, onDismiss = onDismiss)
        }
        item(key = "tv-show:heading") {
            TitleHeading(
                title = title,
                info = about?.let { titleInfoLine(it, extra = episodeCount) } ?: episodeCount,
            )
        }
        item(key = "tv-show:badges") { TitleBadges(about) }
        item(key = "tv-show:actions") {
            TitleActions(
                onPlay = show.episodes.firstOrNull()?.let { first -> { onPlayEpisode(first) } },
                isSaved = isSaved,
                onToggleSaved = onToggleSaved,
            )
        }
        item(key = "tv-show:about") {
            TitleAbout(show.description.ifBlank { about?.description.orEmpty() })
        }
        item(key = "tv-show:cast") {
            TitleCastRow(about?.people.orEmpty(), onOpenList)
        }
        item(key = "tv-show:episodes-title") {
            TitleSectionTitle(uiText("Episodes"))
        }
        if (seasons.size > 1) {
            item(key = "tv-show:seasons") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(start = PAGE_GUTTER, end = PAGE_GUTTER, bottom = 8.dp),
                ) {
                    items(seasons, key = { season -> "tv-season:$season" }) { season ->
                        val selected = season == selectedSeason
                        Text(
                            text = uiText("Season %1\$s", season.toString()),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) Color.Black else Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) Color.White else Color.White.copy(alpha = 0.18f),
                                )
                                .clickable { selectedSeason = season }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
        items(episodes, key = { episode -> episode.id }) { episode ->
            Box(Modifier.padding(horizontal = PAGE_GUTTER)) {
                TvEpisodeRow(episode = episode, onClick = { onPlayEpisode(episode) })
            }
        }
        if (show.episodes.isEmpty()) {
            item(key = "tv-show:no-episodes") {
                Text(
                    text = uiText("No episodes are available for this account."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 12.dp),
                )
            }
        }
        item(key = "tv-show:extras") { Column { TitleExtraRows(about, onPlayExtra) } }
        item(key = "tv-show:related") {
            TitleRelatedRow(about?.related.orEmpty(), onOpenRelated)
        }
        item(key = "tv-show:collections") { TitleCollections(about, onOpenList) }
        item(key = "tv-show:information") { TitleInformation(about) }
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
                text = episode.title.ifBlank { uiText("Episode") },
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
    onTooHeavy: ((Long) -> Unit)? = null,
    onOther: (suspend (format: String?, size: String) -> AppleTvPlayback?)? = null,
    onChanged: (AppleTvPlayback) -> Unit = {},
    /** The same title once more, after room was made for it among the devices that play. */
    onAgain: () -> Unit = {},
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
                    if (com.music.bitchord.data.apple.VideoLine.lighter.collectAsStateWithLifecycle().value) {
                        Text(
                            stringResource(R.string.video_slow_line),
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 112.dp),
                        )
                    }
                }

                is UiState.Error -> if (!turnAsked()) TvDialogMessage(
                    title = "Apple TV",
                    message = state.message,
                    onDismiss = onDismiss,
                )

                is UiState.Success -> TvVideoPlayer(
                    playback = state.data,
                    onDismiss = stepDown,
                    onClose = onDismiss,
                    onLicenceRefused = onLicenceRefused,
                    onTooHeavy = onTooHeavy,
                    onOther = onOther,
                    onChanged = onChanged,
                )
            }
            VideoTurnAsked(onAgain = onAgain, onClose = onDismiss)
        }
    }
}

@Composable
private fun TvVideoPlayer(
    playback: AppleTvPlayback,
    onDismiss: () -> Unit,
    onClose: () -> Unit,
    onLicenceRefused: (() -> Boolean)?,
    onTooHeavy: ((Long) -> Unit)?,
    onOther: (suspend (format: String?, size: String) -> AppleTvPlayback?)?,
    onChanged: (AppleTvPlayback) -> Unit,
) {
    val title = playback.title.ifBlank { "Apple TV" }
    val subtitle = buildList {
        if (playback.showTitle.isNotBlank()) add(playback.showTitle)
        val season = playback.seasonNumber
        val number = playback.episodeNumber
        if (season != null && number != null) add("S$season E$number")
        add(if (playback.licenseURL.isBlank() && playback.keysURL.isBlank() && playback.keys.isEmpty()) "APPLE MUSIC" else "APPLE TV")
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
        onTooHeavy = onTooHeavy,
        onOther = onOther,
        onChanged = onChanged,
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
                Text(uiText("Close"), color = Color.White)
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
