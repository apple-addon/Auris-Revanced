package com.music.bitchord.ui.screens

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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.AppleLibraryContent
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.apple_albums
import com.music.bitchord.sharedui.resources.apple_playlists
import com.music.bitchord.sharedui.resources.apple_recently_added
import com.music.bitchord.sharedui.resources.apple_songs
import com.music.bitchord.sharedui.resources.artists
import com.music.bitchord.sharedui.resources.retry
import com.music.bitchord.ui.components.AppleLargeTitle
import com.music.bitchord.ui.components.AppleLibraryCategoryRow
import com.music.bitchord.ui.components.AppleSectionHeader
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.PullToRefresh
import com.music.bitchord.ui.components.feedSkeleton
import com.music.bitchord.ui.components.longPressMenuClickable
import org.jetbrains.compose.resources.stringResource

/** One row of Apple's Library category list. */
data class AppleLibraryCategory(
    val id: String,
    val label: String,
    val icon: ImageVector? = null,
)

/**
 * Apple's Library landing page.
 *
 * The reference is not four labels and a grid: it is a large Library title, a
 * search field, a Pins row, the listener's chosen categories, and a mixed
 * Recently Added section. The categories this addon can actually serve come
 * from its manifest; Downloaded and Recently Added are local and always
 * available.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppleLibraryScreen(
    state: UiState<AppleLibraryContent>,
    listState: LazyListState,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    onCategoryClick: (String) -> Unit = {},
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    title: String? = null,
    pins: List<ShelfItem> = emptyList(),
    supportedCollections: Set<String> = setOf("playlists", "artists", "albums", "songs"),
    query: String = "",
    onQueryChange: (String) -> Unit = {},
    onPinClick: (ShelfItem) -> Unit = onItemClick,
    onPinLongPress: ((ShelfItem) -> Unit)? = onItemLongPress,
    onEdit: (() -> Unit)? = null,
    onSeeAllRecentlyAdded: (() -> Unit)? = null,
) {
    val categories = rememberLibraryCategories(supportedCollections, pins.isNotEmpty())
    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            if (title != null) {
                item(key = "apple-library:title") {
                    AppleLargeTitle(title = title, onMore = onEdit)
                }
            }
            item(key = "apple-library:search") {
                AppleLibrarySearchField(
                    query = query,
                    onQueryChange = onQueryChange,
                )
            }
            if (pins.isNotEmpty()) {
                item(key = "apple-library:pins-header") {
                    AppleSectionHeader(
                        title = "Pins",
                        showDivider = false,
                        onSeeAll = null,
                    )
                }
                item(key = "apple-library:pins") {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(pins, key = { it.browseId ?: it.videoId ?: it.title }) { item ->
                            ApplePinCard(
                                item = item,
                                onClick = { onPinClick(item) },
                                onLongClick = onPinLongPress?.let { { it(item) } },
                            )
                        }
                    }
                }
            }
            item(key = "apple-library:categories") {
                Column {
                    categories.forEach { category ->
                        AppleLibraryCategoryRow(
                            label = category.label,
                            icon = category.icon,
                            onClick = { onCategoryClick(category.id) },
                        )
                    }
                }
            }
            when (val page = state) {
                is UiState.Loading -> feedSkeleton(firstIsHero = false)
                is UiState.Error -> item(key = "apple-library:error") {
                    MessageState(
                        message = page.message,
                        actionLabel = stringResource(Res.string.retry),
                        onAction = onRetry,
                    )
                }
                is UiState.Success -> {
                    val visible = page.data.recentlyAdded.filter { item ->
                        query.isBlank() ||
                            item.title.contains(query, ignoreCase = true) ||
                            item.subtitle.contains(query, ignoreCase = true)
                    }
                    if (visible.isNotEmpty()) {
                        item(key = "apple-library:recent-header") {
                            AppleSectionHeader(
                                title = stringResource(Res.string.apple_recently_added),
                                onSeeAll = onSeeAllRecentlyAdded,
                            )
                        }
                        itemsIndexed(
                            items = visible.chunked(2),
                            key = { index, row ->
                                "apple-library:recent:$index:${row.first().browseId ?: row.first().title}"
                            },
                        ) { _, row ->
                            AppleTileRow(
                                items = row,
                                onItemClick = onItemClick,
                                onItemLongPress = onItemLongPress,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppleLibrarySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 2.dp, bottom = 8.dp),
        placeholder = { Text("Search Library") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {}),
    )
}

@Composable
private fun ApplePinCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .width(104.dp)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Icon(
                Icons.Rounded.PushPin,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(16.dp),
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun rememberLibraryCategories(
    supported: Set<String>,
    hasPins: Boolean,
): List<AppleLibraryCategory> {
    val out = ArrayList<AppleLibraryCategory>()
    if (hasPins) {
        out += AppleLibraryCategory("pins", "Pins", Icons.Rounded.PushPin)
    }
    out += AppleLibraryCategory("playlists", stringResource(Res.string.apple_playlists), Icons.Rounded.PlaylistPlay)
    out += AppleLibraryCategory("artists", stringResource(Res.string.artists), Icons.Rounded.Person)
    // Apple Music people are an account-level social surface, but the screen
    // that reads them is part of the catalogue shell rather than Settings.
    out += AppleLibraryCategory("people", "People", Icons.Rounded.People)
    out += AppleLibraryCategory("albums", stringResource(Res.string.apple_albums), Icons.Rounded.Album)
    out += AppleLibraryCategory("songs", stringResource(Res.string.apple_songs), Icons.Rounded.LibraryMusic)
    if ("made_for_you" in supported || "made-for-you" in supported) {
        out += AppleLibraryCategory("made_for_you", "Made For You", Icons.Rounded.Star)
    }
    if ("music_videos" in supported || "music-videos" in supported) {
        out += AppleLibraryCategory("music_videos", "Music Videos", Icons.Rounded.Movie)
    }
    if ("movies" in supported) {
        out += AppleLibraryCategory("movies", "Movies", Icons.Rounded.Movie)
    }
    if ("documentaries" in supported || "movies" in supported) {
        out += AppleLibraryCategory("documentaries", "Documentaries", Icons.Rounded.Movie)
    }
    if ("concerts" in supported || "movies" in supported) {
        out += AppleLibraryCategory("concerts", "Concerts", Icons.Rounded.Movie)
    }
    // Apple TV+ is a video catalogue of its own; it belongs beside the video
    // categories rather than above Albums.
    out += AppleLibraryCategory("tvplus", "Apple TV+", Icons.Rounded.Tv)
    if ("genres" in supported) {
        out += AppleLibraryCategory("genres", "Genres", Icons.Rounded.GraphicEq)
    }
    if ("compilations" in supported) {
        out += AppleLibraryCategory("compilations", "Compilations", Icons.Rounded.Album)
    }
    if ("composers" in supported) {
        out += AppleLibraryCategory("composers", "Composers", Icons.Rounded.Mic)
    }
    out += AppleLibraryCategory("downloaded", "Downloaded", Icons.Rounded.Download)
    out += AppleLibraryCategory(
        "recentlyAdded",
        stringResource(Res.string.apple_recently_added),
        Icons.Rounded.LibraryMusic,
    )
    return out
}

@Composable
private fun AppleTileRow(
    items: List<ShelfItem>,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items.forEach { item ->
            Column(
                modifier = Modifier
                    .weight(1f)
                    .longPressMenuClickable(
                        onClick = { onItemClick(item) },
                        onLongClick = onItemLongPress?.let { { it(item) } },
                        enabled = item.browseId != null || item.videoId != null,
                    ),
            ) {
                AsyncImage(
                    model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.title,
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
        repeat((2 - items.size).coerceAtLeast(0)) {
            Spacer(Modifier.weight(1f))
        }
    }
}
