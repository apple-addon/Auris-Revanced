package com.music.bitchord.ui.screens

import com.music.bitchord.ui.components.upBesideTheButtons
import com.music.bitchord.ui.components.songColumns
import com.music.bitchord.ui.components.itemsInColumns
import com.music.bitchord.ui.components.LazyContent
import com.music.bitchord.ui.components.rememberSongKeys
import com.music.bitchord.R

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import com.music.bitchord.words.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.isSameTrackAs
import com.music.bitchord.ui.components.AppleLargeTitle
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PlayingAccent
import com.music.bitchord.ui.components.ROW_DIVIDER_INSET
import com.music.bitchord.ui.components.SongRow
import com.music.bitchord.ui.components.songListSkeleton

/**
 * What the account has been listening to, most recent first.
 *
 * A plain list rather than a page with a header: no single cover stands for a
 * history, and borrowing one — the newest track's, say — would claim the page
 * belonged to it.
 *
 * Tapping a row plays it with the rest of the history behind it, so the list
 * doubles as a queue that has already been approved once. That is the useful
 * reading of a history: not a receipt, but everything worth playing again.
 */
@Composable
fun HistoryScreen(
    state: UiState<List<Song>>,
    /** When each song was last heard, by its id; the list is then headed by day. */
    heardAt: Map<String, Long>,
    listState: LazyListState,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier,
) {
    // The videoId alone is not a key here: the feed is deduplicated on it, but
    // a list keyed on something that could repeat is one bad response away
    // from a crash, so repeats are counted off. Not the index, which a new
    // play at the top shifted for every row below it — the list then rebuilt
    // the whole history rather than slotting one row in.
    val keys = rememberSongKeys((state as? UiState.Success)?.data.orEmpty())
    val columns = songColumns()
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "history:title") {
            val beside = com.music.bitchord.ui.components.headInOneRow()
            val menuButton = com.music.bitchord.ui.components.LocalMenuButtonRoom.current
            AppleLargeTitle(
                stringResource(R.string.listening_history),
                modifier = if (beside) {
                    Modifier.padding(bottom = 6.dp).upBesideTheButtons { com.music.bitchord.ui.components.WAY_BACK - PAGE_GUTTER + menuButton() }
                } else {
                    Modifier
                },
                topPadding = if (beside) 0.dp else 2.dp,
                bottomPadding = if (beside) 0.dp else 10.dp,
                subPage = true,
            )
        }
        when (state) {
            is UiState.Loading -> songListSkeleton(count = 10, keyPrefix = "skeleton:history")

            is UiState.Error -> item(key = "history:message") {
                MessageState(
                    message = state.message,
                    // Nothing went wrong when nothing has been played yet.
                    actionLabel = stringResource(R.string.try_again)
                        .takeIf { state.message != stringResource(R.string.history_empty) },
                    onAction = onRetry,
                )
            }

            is UiState.Success -> {
                val songs = state.data
                if (songs.isEmpty()) {
                    item(key = "history:message") { MessageState(message = stringResource(R.string.history_empty), actionLabel = null, onAction = {}) }
                }
                val today = LocalDate.now()
                fun dayOf(song: Song): LocalDate? = heardAt[song.videoId]
                    ?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
                fun row(index: Int, last: Boolean): @Composable () -> Unit = {
                    val song = songs[index]
                    SongRow(
                        song = song,
                        onClick = { onSongClick(songs, index) },
                        onLongPress = { onSongLongPress(song) },
                        onSwipeToQueue = { onSongSwipe(song) },
                        isCurrent = song.isSameTrackAs(currentSong),
                        isPlaying = song.isSameTrackAs(currentSong) && isPlaying,
                        searchPlayingStyle = true,
                        activeTint = PlayingAccent,
                    )
                    if (!last) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                }
                if (columns == 1) {
                    itemsIndexed(songs, keys) { index, song ->
                        val day = dayOf(song)
                        val before = songs.getOrNull(index - 1)?.let(::dayOf)
                        if (day != null && (index == 0 || day != before)) DayHeading(day, today, first = index == 0)
                        row(index, last = index == songs.lastIndex || dayOf(songs[index + 1]) != day)()
                    }
                } else {
                    // Every day starts a line of its own.
                    var from = 0
                    while (from < songs.size) {
                        val start = from
                        val day = dayOf(songs[start])
                        while (from < songs.size && dayOf(songs[from]) == day) from++
                        if (day != null) item(key = "history:day:${keys[start]}") { DayHeading(day, today, first = start == 0) }
                        itemsInColumns(songs.subList(start, from), columns, key = { index, _ -> keys[start + index] }) { index, _, last ->
                            row(start + index, last)()
                        }
                    }
                }
            }
        }
    }
}

/** "Today", "Yesterday", "Monday", then the date, over the first song of each day. */
@Composable
private fun DayHeading(day: LocalDate, today: LocalDate, first: Boolean) {
    val locale = LocalConfiguration.current.locales[0]
    val days = ChronoUnit.DAYS.between(day, today)
    Text(
        text = when {
            days <= 0L -> stringResource(R.string.history_today)
            days == 1L -> stringResource(R.string.history_yesterday)
            days < 7L -> day.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale)
            else -> day.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dMMMM"), locale))
        },
        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = if (first) 4.dp else 22.dp, bottom = 6.dp)
            .semantics { heading() },
    )
}

/** Keyed by [keys], for the reason given where they are made. */
private fun androidx.compose.foundation.lazy.LazyListScope.itemsIndexed(
    songs: List<Song>,
    keys: List<String>,
    row: @Composable (Int, Song) -> Unit,
) = items(
    count = songs.size,
    key = { keys[it] },
    contentType = { LazyContent.SONG_ROW },
) { index -> row(index, songs[index]) }
