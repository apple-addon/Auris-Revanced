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
import com.music.bitchord.ui.components.PAGE_GUTTER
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
    if (page.editorialDestination?.kind !in SINGLE_LIST_KINDS || page.concertHub != null) return false
    if (page.songs is UiState.Error) return false
    // A room opened from a card that already carries its editorial hero is
    // the multi-row layout from the first frame; do not draw the single-list
    // room grid while the rows load.
    if (page.heroArtworkUrl != null || !page.description.isNullOrBlank()) return false
    val elements = page.editorialElements
    if (elements.isNullOrEmpty()) {
        return page.songs is UiState.Loading && page.editorialDestination?.presentation != "rows"
    }
    val only = elements.singleOrNull() ?: return false
    return only.links.isEmpty() && only.items.isNotEmpty() && only.items.none { it.videoId != null }
}

/** Rooms, and the rows of an artist's page and Recently Played opened whole. */
private val SINGLE_LIST_KINDS = setOf("room", "artist", "recent", "chart", "schedule")

/** Any Apple multi-room destination: the floating back button is its only top-bar action. */
internal fun isAppleEditorialRoom(page: DetailPage): Boolean = page.editorialDestination?.kind == "room"

/** Apple draws an artist round, with the name under the middle of the photo. */
internal fun ShelfItem.isArtistCard(): Boolean = browseId?.startsWith(AppleSources.ARTIST_PREFIX) == true

internal fun ShelfItem.isWide(): Boolean = browseId?.let {
    it.startsWith(AppleSources.MUSIC_VIDEO_PREFIX) || it.startsWith(AppleSources.VIDEO_EXTRA_PREFIX)
} == true || editorialType.startsWith("uploaded-video")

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
        // Apple lists radio episodes one under the other, as in their shelf.
        val episodes = remember(lockups) { !lockups.isNullOrEmpty() && lockups.all { it.isEpisode || it.editorialType == "radio-event" } }
        val ratio = remember(lockups) { if (!lockups.isNullOrEmpty() && lockups.all { it.isWide() }) 16f / 9f else 1f }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = if (episodes) PAGE_GUTTER else ROOM_MARGIN,
                end = if (episodes) PAGE_GUTTER else ROOM_MARGIN,
                bottom = contentPadding.calculateBottomPadding(),
            ),
        ) {
            // The title goes up with the list; only the back button stays.
            item(key = "room:title", contentType = "title") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = topWindowInset() + com.music.bitchord.ui.components.topButtonsDrop())
                        // An episode's row brings 8dp of its own.
                        .padding(bottom = if (episodes) ROOM_TITLE_GAP - 8.dp else ROOM_TITLE_GAP)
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
            } else if (episodes) {
                itemsIndexed(
                    items = lockups,
                    key = { index, item -> "room:episode:$index:${item.stationId ?: item.title}" },
                    contentType = { _, _ -> "episode" },
                ) { index, item ->
                    AppleEpisodeRow(
                        item = item,
                        onClick = { onItemClick(item) },
                        onMenu = onItemLongPress?.takeIf { item.hasDestination && item.editorialType != "radio-event" }?.let { { it(item) } },
                        divider = index < lockups.lastIndex,
                    )
                }
            } else {
                itemsIndexed(
                    items = rows,
                    key = { index, row -> "room:$index:${row.first().browseId ?: row.first().title}" },
                    contentType = { _, _ -> "row" },
                ) { _, row ->
                    RoomRow(columns, row.size, if (ratio > 1.2f) 18.dp else ROOM_ROW_GAP) { at, cell ->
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
private fun RoomRow(columns: Int, count: Int, gap: androidx.compose.ui.unit.Dp = ROOM_ROW_GAP, cell: @Composable (Int, Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = gap), horizontalArrangement = Arrangement.spacedBy(ROOM_GAP)) {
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
    val artist = item.isArtistCard()
    // Apple sets its rooms of videos tighter than its rooms of covers.
    val wide = ratio > 1.2f
    val corner = if (artist) androidx.compose.foundation.shape.CircleShape else if (wide) androidx.compose.foundation.shape.RoundedCornerShape(10.dp) else ROOM_CORNER
    Column(
        modifier.longPressMenuClickable(
            onClick = onClick,
            onLongClick = onLongPress,
            enabled = item.hasDestination,
            ahead = item,
        ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(corner)
                .thumbnailBorder(corner)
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
        Column(
            Modifier.fillMaxWidth().padding(top = if (wide) 6.dp else 4.dp).heightIn(min = if (wide) 34.dp else ROOM_LABEL_MIN - 4.dp),
            horizontalAlignment = if (artist) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            com.music.bitchord.ui.components.ExplicitTitleText(
                text = item.title,
                explicit = item.explicit,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = if (wide) 14.3.sp else 15.sp, lineHeight = if (wide) 17.sp else 20.sp),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val note = item.subtitle.ifBlank { item.description }
            if (note.isNotBlank()) {
                Text(
                    text = note,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (wide) 14.3.sp else 15.sp,
                    lineHeight = if (wide) 17.sp else 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
