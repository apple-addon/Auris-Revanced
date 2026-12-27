package com.music.bitchord.ui.screens

import com.music.bitchord.ui.components.songColumns
import com.music.bitchord.ui.components.itemsInColumns
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.sharedui.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.music.bitchord.ui.components.AppleDancingBars
import com.music.bitchord.ui.components.ExplicitTitleText

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.ui.components.songListSkeleton
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.model.isSameTrackAs
import com.music.bitchord.ui.components.AppleLargeTitle
import com.music.bitchord.ui.components.AppleSectionHeader
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.components.verticalShelfPassThrough

/**
 * Apple's Top Charts page.
 *
 * Apple publishes a chart per storefront and genre, with songs, albums and
 * playlists in the same answer. The page keeps that order: the song chart is
 * the numbered list, and the album/playlist charts are the shelves beneath it.
 */
@Composable
fun AppleChartsScreen(
    state: UiState<List<Song>>,
    sections: List<HomeShelf>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    currentSong: Song?,
    isPlaying: Boolean,
    genres: List<GenreTile> = emptyList(),
    selectedGenre: String? = null,
    onGenreClick: (GenreTile) -> Unit = {},
    onSongClick: (List<Song>, Int) -> Unit,
    onItemClick: (ShelfItem) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val songColumns = songColumns()
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "charts:title") {
            AppleLargeTitle(title = "Top Charts")
        }
        if (genres.isNotEmpty()) {
            item(key = "charts:genres") {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().verticalShelfPassThrough(),
                    contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(genres, key = { it.id }) { genre ->
                        val selected = genre.id == selectedGenre.orEmpty()
                        Text(
                            text = genre.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                )
                                .clickable { onGenreClick(genre) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
        when (state) {
            is UiState.Loading -> songListSkeleton(keyPrefix = "skeleton:charts")
            is UiState.Error -> item(key = "charts:error") {
                MessageState(
                    message = state.message,
                    actionLabel = "Retry",
                    onAction = onRetry,
                )
            }
            is UiState.Success -> {
                if (state.data.isNotEmpty()) {
                    item(key = "charts:songs-header") {
                        AppleSectionHeader(title = "Top Songs", showDivider = false)
                    }
                    itemsInColumns(
                        state.data,
                        songColumns,
                        key = { index, song -> "charts:song:$index:${song.videoId}" },
                    ) { index, song, _ ->
                        ChartSongRow(
                            position = index + 1,
                            song = song,
                            isCurrent = song.isSameTrackAs(currentSong),
                            isPlaying = song.isSameTrackAs(currentSong) && isPlaying,
                            onClick = { onSongClick(state.data, index) },
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = PAGE_GUTTER + 82.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                }
                sections.forEach { shelf ->
                    item(key = "charts:shelf:${shelf.title}") {
                        AppleSectionHeader(title = shelf.title)
                    }
                    item(key = "charts:row:${shelf.title}") {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth().verticalShelfPassThrough(),
                            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(shelf.items, key = { it.browseId ?: it.title }) { item ->
                                ChartCard(item = item, onClick = { onItemClick(item) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartSongRow(
    position: Int,
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = PAGE_GUTTER, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = position.toString(),
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
            color = if (isCurrent) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.width(26.dp),
        )
        AsyncImage(
            model = song.thumbnailUrl?.artworkAt(ROW_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(5.dp))
                .thumbnailBorder(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isPlaying) {
            val nowPlaying = stringResource(Res.string.now_playing)
            AppleDancingBars(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 10.dp).semantics { contentDescription = nowPlaying },
            )
        }
    }
}

@Composable
private fun ChartCard(item: ShelfItem, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(com.music.bitchord.ui.components.AppleTokens.ShelfCardWidth)
            .longPressMenuClickable(onClick = onClick, onLongClick = null),
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(7.dp))
                .thumbnailBorder(RoundedCornerShape(7.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            com.music.bitchord.ui.components.AppleMotionArtwork(
                url = item.motionArtworkUrl,
                previewUrl = item.motionPreviewUrl,
                modifier = Modifier.matchParentSize(),
                appleAnimates = item.motionInLists,
            )
        }
        Spacer(Modifier.height(6.dp))
        ExplicitTitleText(
            text = item.title,
            explicit = item.explicit,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
