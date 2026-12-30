package com.music.bitchord.ui.components

import com.music.bitchord.ui.screens.episodeMark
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
    /** Its episodes are still on their way: Play is [onPlayNow] until they are here. */
    reading: Boolean = false,
    onPlayNow: (() -> Unit)? = null,
) {
    TitleWindow(onDismiss) {
        // Newer details of the same series are no other page; another series is.
        TitleSwap(state, key = { (it as? UiState.Success)?.data?.id ?: it::class }) { state -> when (state) {
            is UiState.Loading -> Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0B0B0C)),
                contentAlignment = Alignment.Center,
            ) {
                LateSpinner()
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
                        reading = reading,
                        onPlayNow = onPlayNow,
                    )
                }
            }
        } }
    }
}

/** A row that comes in with the others when the page's answer is here. */
private fun androidx.compose.foundation.lazy.LazyListScope.part(key: String, content: @Composable () -> Unit) = item(key = key) {
    Column(Modifier.animateItem(fadeInSpec = androidx.compose.animation.core.tween(170), placementSpec = null, fadeOutSpec = null)) { content() }
}

@Composable
internal fun TvShowPage(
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
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    reading: Boolean = false,
    onPlayNow: (() -> Unit)? = null,
) {
    val waits = reading && show.episodes.isEmpty()
    // The episodes and the page's own facts are asked for together and shown together.
    val whole = rememberWhole(show.id to waits, !waits && (about != null || !show.id.startsWith("umc.")), if (waits) 60_000L else 900L)
    val seasons = remember(show.id, show.episodes) {
        show.episodes.mapNotNull { it.seasonNumber }.distinct().sorted()
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val watched by remember(context) { com.music.bitchord.data.apple.Watching.titles(context) }.collectAsStateWithLifecycle()
    // Where this series goes on: the episode begun, or the one after the last seen.
    val begun = watched.firstOrNull { it.kind == "episode" && (it.showId == show.id || show.episodes.any { e -> e.id == it.id }) }
    val next = show.episodes.firstOrNull { it.id == begun?.id } ?: show.episodes.firstOrNull()
    var selectedSeason by remember(show.id, waits) { mutableStateOf(next?.seasonNumber ?: seasons.firstOrNull()) }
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
    TitleFrame({ listState.scrolledPx() }, onDismiss) { LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "tv-show:top") {
            Column {
                TitleTop(
                    id = show.id,
                    title = title,
                    artworkUrl = artworkUrl,
                    detail = about,
                    info = about?.let { titleInfoLine(it, extra = episodeCount) } ?: episodeCount,
                    length = episodeCount,
                    onPlay = next?.let { { onPlayEpisode(it) } } ?: onPlayNow.takeIf { waits },
                    playText = when {
                        waits && begun != null ->
                            listOfNotNull(uiText("Resume"), episodeMark(begun.season, begun.episode)).joinToString(" ")
                        next == null || next === show.episodes.firstOrNull() && begun == null -> uiText("Play")
                        else -> listOfNotNull(
                            uiText(if (begun != null && begun.positionMs > 0L) "Resume" else "Play"),
                            episodeMark(next.seasonNumber, next.episodeNumber),
                        ).joinToString(" ")
                    },
                    isSaved = isSaved,
                    onToggleSaved = onToggleSaved,
                    about = show.description.ifBlank { about?.description.orEmpty() },
                    whole = whole,
                )
            }
        }
        if (!whole) {
            item(key = "tv-show:waits") { WholePart(false) {} }
            return@LazyColumn
        }
        part("tv-show:episodes-title") {
            TitleSectionTitle(uiText("Episodes"))
        }
        if (seasons.size > 1) {
            part("tv-show:seasons") {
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
        part("tv-show:episodes") {
            val row = androidx.compose.foundation.lazy.rememberLazyListState()
            // It begins at the episode Play means.
            LaunchedEffect(episodes, next?.id) {
                row.scrollToItem(episodes.indexOfFirst { it.id == next?.id }.coerceAtLeast(0))
            }
            LazyRow(
                state = row,
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(episodes, key = { episode -> episode.id }) { episode ->
                    TvEpisodeCard(
                        episode, seen = watched.firstOrNull { it.id == episode.id }?.part ?: 0f,
                        onClick = { onPlayEpisode(episode) },
                    )
                }
            }
        }
        if (show.episodes.isEmpty()) {
            part("tv-show:no-episodes") {
                Text(
                    text = uiText("No episodes are available for this account."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 12.dp),
                )
            }
        }
        part("tv-show:extras") { Column { TitleExtraRows(about, onPlayExtra) } }
        // In the order of Apple's own page: trailers, bonus, related, cast.
        part("tv-show:related") {
            TitleRelatedRow(about?.related.orEmpty(), onOpenRelated)
        }
        part("tv-show:cast") {
            TitleCastRow(about?.people.orEmpty(), onOpenList)
        }
        part("tv-show:collections") { TitleCollections(about, onOpenList) }
        part("tv-show:information") { TitleInformation(about) }
    } }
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
    if (!lingers(!(ready && session != null && stage != VideoSession.Stage.FULL))) return
    val stepDown: () -> Unit = {
        if (ready && VideoSession.active.value != null) VideoSession.toPlayerFromFull() else onDismiss()
    }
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
        // Apple Music's films come without a key; so do Apple TV's trailers, and those carry their title's name.
        val open = playback.licenseURL.isBlank() && playback.keysURL.isBlank() && playback.keys.isEmpty()
        add(if (open && playback.showTitle.isBlank()) "APPLE MUSIC" else "APPLE TV")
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
