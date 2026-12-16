package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.AppleMotionArtwork
import com.music.bitchord.ui.components.TopBarContentHeight
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.components.topWindowInset

// Measured on Apple Music for Android (Moods and Activities, 1080 px wide at
// 384 dp, the user's recording of 2026-12-15).
private val ROOM_MARGIN = 16.dp
private val ROOM_GAP = 16.dp
private val ROOM_TITLE_GAP = 22.dp
private val ROOM_ROW_GAP = 26.dp
private val ROOM_LABEL_MIN = 44.dp
private val ROOM_CORNER = RoundedCornerShape(4.dp)
private val ROOM_CARD_MIN = 150.dp
private const val ROOM_ART_PX = 600

/**
 * Whether this page is one of Apple's rooms that is a single list: Decades or
 * Moods and Activities under New's More to Explore, Pop or Jazz under Radio's.
 * Apple opens those straight as the grid of everything in them. A page of
 * several rows (Music Videos, Spatial Audio) is not one, nor is a list of songs.
 *
 * While it loads a room is taken to be one, as nearly all are, so the page does
 * not change its title and buttons as the list arrives. Search's own rooms
 * ("rows") are always pages of several rows.
 */
internal fun isAppleRoomGrid(page: DetailPage): Boolean {
    if (page.editorialDestination?.kind != "room" || page.concertHub != null) return false
    if (page.songs is UiState.Error) return false
    val elements = page.editorialElements
    if (elements.isNullOrEmpty()) {
        return page.songs is UiState.Loading && page.editorialDestination?.presentation != "rows"
    }
    val only = elements.singleOrNull() ?: return false
    return only.links.isEmpty() && only.items.isNotEmpty() && only.items.none { it.videoId != null }
}

private fun ShelfItem.isWide(): Boolean = browseId?.let {
    it.startsWith(AppleSources.MUSIC_VIDEO_PREFIX) || it.startsWith(AppleSources.VIDEO_EXTRA_PREFIX)
} == true

/** A room as Apple draws it: its name centred beside the back button, then everything in it two across. */
@Composable
internal fun AppleRoomGridPage(
    page: DetailPage,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val lockups = page.editorialElements?.singleOrNull()?.items
    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val columns = maxOf(2, ((maxWidth - ROOM_MARGIN * 2 + ROOM_GAP) / (ROOM_CARD_MIN + ROOM_GAP)).toInt().coerceAtMost(6))
        val rows = remember(lockups, columns) { lockups.orEmpty().chunked(columns) }
        val ratio = remember(lockups) { if (!lockups.isNullOrEmpty() && lockups.all { it.isWide() }) 16f / 9f else 1f }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = ROOM_MARGIN,
                end = ROOM_MARGIN,
                bottom = contentPadding.calculateBottomPadding(),
            ),
        ) {
            // The title goes up with the list; only the back button stays.
            item(key = "room:title", contentType = "title") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = topWindowInset())
                        .padding(bottom = ROOM_TITLE_GAP)
                        .height(TopBarContentHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = page.title,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // Clear of the back button on both sides, so it stays centred.
                        modifier = Modifier.padding(horizontal = 48.dp).semantics { heading() },
                    )
                }
            }
            if (lockups == null) {
                items(count = 4, key = { "room:wait:$it" }, contentType = { "wait" }) {
                    RoomRow(columns, columns) { _, cell ->
                        Column(cell) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(ROOM_CORNER)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            )
                            Spacer(Modifier.height(ROOM_LABEL_MIN))
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = rows,
                    key = { index, row -> "room:$index:${row.first().browseId ?: row.first().title}" },
                    contentType = { _, _ -> "row" },
                ) { _, row ->
                    RoomRow(columns, row.size) { at, cell ->
                        val item = row[at]
                        RoomCard(item, ratio, { onItemClick(item) }, onItemLongPress?.let { { it(item) } }, cell)
                    }
                }
            }
        }
    }
}

/** [count] equal cells of a row of [columns]; the last row's empty ones keep their room. */
@Composable
private fun RoomRow(columns: Int, count: Int, cell: @Composable (Int, Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = ROOM_ROW_GAP), horizontalArrangement = Arrangement.spacedBy(ROOM_GAP)) {
        repeat(count) { cell(it, Modifier.weight(1f)) }
        repeat(columns - count) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun RoomCard(
    item: ShelfItem,
    ratio: Float,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier,
) {
    Column(
        modifier.longPressMenuClickable(
            onClick = onClick,
            onLongClick = onLongPress,
            enabled = item.browseId != null || item.externalUrl != null,
        ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(ROOM_CORNER)
                .thumbnailBorder(ROOM_CORNER)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        ) {
            AsyncImage(
                model = item.thumbnailUrl.artworkAt(ROOM_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            AppleMotionArtwork(
                url = item.motionArtworkUrl,
                previewUrl = item.motionPreviewUrl,
                modifier = Modifier.matchParentSize(),
                appleAnimates = item.motionInLists,
            )
        }
        Column(Modifier.padding(top = 4.dp).heightIn(min = ROOM_LABEL_MIN - 4.dp)) {
            Text(
                text = item.title,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val note = item.subtitle.ifBlank { item.description }
            if (note.isNotBlank()) {
                Text(
                    text = note,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
