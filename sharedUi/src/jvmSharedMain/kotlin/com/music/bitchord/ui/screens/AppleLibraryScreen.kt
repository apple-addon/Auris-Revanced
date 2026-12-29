package com.music.bitchord.ui.screens

import com.music.bitchord.ui.components.besideMenuButton
import androidx.compose.foundation.clickable
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.sharedui.resources.apple_library_downloaded
import com.music.bitchord.sharedui.resources.downloaded
import androidx.compose.material.icons.rounded.DownloadForOffline
import com.music.bitchord.ui.components.ExplicitTitleText

import com.music.bitchord.ui.components.verticalShelfPassThrough
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.AppleLibraryContent
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import com.music.bitchord.sharedui.resources.library_pins
import com.music.bitchord.sharedui.resources.library_saved_videos
import com.music.bitchord.sharedui.resources.library_extras
import com.music.bitchord.sharedui.resources.library_local
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.radio
import com.music.bitchord.sharedui.resources.apple_library_radio
import com.music.bitchord.sharedui.resources.apple_library_saved_videos
import com.music.bitchord.sharedui.resources.apple_library_pins
import com.music.bitchord.sharedui.resources.apple_library_playlists
import com.music.bitchord.sharedui.resources.apple_library_artists
import com.music.bitchord.sharedui.resources.apple_library_album
import com.music.bitchord.sharedui.resources.apple_library_songs
import com.music.bitchord.sharedui.resources.apple_library_tv_movies
import com.music.bitchord.sharedui.resources.apple_library_local
import com.music.bitchord.sharedui.resources.apple_albums
import com.music.bitchord.sharedui.resources.apple_playlists
import com.music.bitchord.sharedui.resources.apple_recently_added
import com.music.bitchord.sharedui.resources.apple_songs
import com.music.bitchord.sharedui.resources.artists
import com.music.bitchord.sharedui.resources.retry
import com.music.bitchord.ui.components.AppleLargeTitle
import com.music.bitchord.ui.components.AppleLibraryCategoryRow
import com.music.bitchord.ui.components.AppleTokens
import com.music.bitchord.ui.components.AppleSectionHeader
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.PullToRefresh
import com.music.bitchord.ui.components.feedSkeleton
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.words.stringResource

/** One row of Apple's Library category list. */
data class AppleLibraryCategory(
    val id: String,
    val label: String,
    val icon: ImageVector? = null,
    /** Apple's own glyph (LibrarySections.getIconResource), preferred to [icon]. */
    val glyph: org.jetbrains.compose.resources.DrawableResource? = null,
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
    hiddenCategories: Set<String> = emptySet(),
    query: String = "",
    onQueryChange: (String) -> Unit = {},
    onPinClick: (ShelfItem) -> Unit = onItemClick,
    onPinLongPress: ((ShelfItem) -> Unit)? = onItemLongPress,
    onEdit: (() -> Unit)? = null,
    onSeeAllRecentlyAdded: (() -> Unit)? = null,
    /** Whether there is a row for what was downloaded. */
    hasDownloads: Boolean = false,
    /** Only these rows, by id: offline mode shows what is on the phone and nothing else. */
    onlyCategories: Set<String>? = null,
    /** The grid's heading when it is not Apple's Recently Added. */
    gridTitle: String? = null,
) {
    val columns = com.music.bitchord.ui.components.WideGrid.covers(com.music.bitchord.ui.components.windowWidth())
    val categories = rememberLibraryCategories(supportedCollections, pins.isNotEmpty(), hasDownloads)
        .filter { it.id !in hiddenCategories }
        .filter { onlyCategories == null || it.id in onlyCategories }
    val big = com.music.bitchord.ui.components.windowWidth() >= 600.dp && com.music.bitchord.ui.components.windowLies()
    // The menu beside the page has them all; offline it leads elsewhere, and they stay.
    val listed = com.music.bitchord.ui.components.LocalSideMenuStands.current && onlyCategories == null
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
                    AppleLargeTitle(title = title, modifier = Modifier.besideMenuButton(), topPadding = 0.dp, bottomPadding = 10.dp, onMore = onEdit)
                }
            }
            if (pins.isNotEmpty()) {
                item(key = "apple-library:pins-header") {
                    AppleSectionHeader(
                        title = stringResource(Res.string.library_pins),
                        showDivider = false,
                        onSeeAll = null,
                    )
                }
                item(key = "apple-library:pins") {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().verticalShelfPassThrough(),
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
            if (!listed) item(key = "apple-library:categories") {
                if (big) LibraryTiles(categories, onCategoryClick) else Column {
                    categories.forEach { category ->
                        AppleLibraryCategoryRow(
                            label = category.label,
                            icon = category.icon,
                            glyph = category.glyph,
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
                            // Apple's stands 50dp below the last category, to its middle.
                            Spacer(Modifier.height(23.dp))
                            AppleSectionHeader(
                                title = gridTitle ?: stringResource(Res.string.apple_recently_added),
                            )
                        }
                        itemsIndexed(
                            items = visible.chunked(columns),
                            key = { index, row ->
                                "apple-library:recent:$index:${row.first().browseId ?: row.first().title}"
                            },
                        ) { _, row ->
                            AppleTileRow(
                                items = row,
                                columns = columns,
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

/** The shelves on a big screen: four across, where a row each left a hand's width of nothing beside every name. */
@Composable
private fun LibraryTiles(categories: List<AppleLibraryCategory>, onClick: (String) -> Unit) = Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER).padding(top = 8.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    categories.chunked(TILES_ACROSS).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { category ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onClick(category.id) }
                        .padding(horizontal = 10.dp),
                ) {
                    val glyph = category.glyph
                    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        if (glyph != null) {
                            Icon(org.jetbrains.compose.resources.painterResource(glyph), null, tint = MaterialTheme.colorScheme.onBackground)
                        } else if (category.icon != null) {
                            Icon(category.icon, null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(24.dp))
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = category.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            repeat(TILES_ACROSS - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private const val TILES_ACROSS = 4

@Composable
private fun ApplePinCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .width(104.dp)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongClick, ahead = item),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(10.dp))
                .thumbnailBorder(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            com.music.bitchord.ui.components.AppleCollectionArtwork(
                item = item,
                artPx = CARD_ART_PX,
                modifier = Modifier.fillMaxSize(),
            )
            com.music.bitchord.ui.components.AppleMotionArtwork(
                url = item.motionArtworkUrl,
                previewUrl = item.motionPreviewUrl,
                modifier = Modifier.matchParentSize(),
                appleAnimates = item.motionInLists,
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
        ExplicitTitleText(
            text = item.title,
            explicit = item.explicit,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The library's shelves, in Apple's order: the rows of its page, and of a big screen's menu. */
@Composable
fun rememberLibraryCategories(
    supported: Set<String>,
    hasPins: Boolean,
    hasDownloads: Boolean,
): List<AppleLibraryCategory> {
    val out = ArrayList<AppleLibraryCategory>()
    if (hasPins) {
        out += AppleLibraryCategory("pins", stringResource(Res.string.library_pins), Icons.Rounded.PushPin, Res.drawable.apple_library_pins)
    }
    // Apple Music's Library is five categories, in this order. Video titles
    // are one destination, not four competing rows.
    out += AppleLibraryCategory("playlists", stringResource(Res.string.apple_playlists), Icons.Rounded.PlaylistPlay, Res.drawable.apple_library_playlists)
    out += AppleLibraryCategory("artists", stringResource(Res.string.artists), Icons.Rounded.Person, Res.drawable.apple_library_artists)
    out += AppleLibraryCategory("albums", stringResource(Res.string.apple_albums), Icons.Rounded.Album, Res.drawable.apple_library_album)
    out += AppleLibraryCategory("songs", stringResource(Res.string.apple_songs), Icons.Rounded.LibraryMusic, Res.drawable.apple_library_songs)
    // Stations, episodes and interviews starred in the player.
    out += AppleLibraryCategory("radio", stringResource(Res.string.radio), Icons.Rounded.Radio, Res.drawable.apple_library_radio)
    // Every film, documentary, show, Apple TV+ title, music video and
    // video extra the listener saved, each kind in its own section.
    out += AppleLibraryCategory("tv_and_movies", stringResource(Res.string.library_saved_videos), Icons.Rounded.Tv, Res.drawable.apple_library_saved_videos)
    // Apple's film and TV catalogue. Spotify's and YouTube Music's playlists
    // are in Playlists, under its provider menu.
    out += AppleLibraryCategory("extras", stringResource(Res.string.library_extras), Icons.Rounded.Tv, Res.drawable.apple_library_tv_movies)
    // Apple's own row for what is on the phone; only for who has downloaded something.
    if (hasDownloads) {
        out += AppleLibraryCategory("downloaded", stringResource(Res.string.downloaded), Icons.Rounded.DownloadForOffline, Res.drawable.apple_library_downloaded)
    }
    // Everything on this phone: All Songs, Downloaded, the listener's own
    // playlists, and folders added as playlists.
    out += AppleLibraryCategory("local", stringResource(Res.string.library_local), Icons.Rounded.Folder, Res.drawable.apple_library_local)
    return out
}

@Composable
private fun AppleTileRow(
    items: List<ShelfItem>,
    columns: Int,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 6.dp, bottom = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(AppleTokens.GridGutter),
    ) {
        items.forEach { item ->
            Column(
                modifier = Modifier
                    .weight(1f)
                    .longPressMenuClickable(
                        onClick = { onItemClick(item) },
                        onLongClick = onItemLongPress?.let { { it(item) } },
                        enabled = item.hasDestination,
                        ahead = item,
                    ),
            ) {
                // Recently Added animates the way Apple's own does: the
                // release's motion artwork over its still, under the
                // listener's Animated cover art setting.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(AppleTokens.CornerMedium))
                        .thumbnailBorder(RoundedCornerShape(AppleTokens.CornerMedium))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    com.music.bitchord.ui.components.AppleCollectionArtwork(
                        item = item,
                        artPx = CARD_ART_PX,
                        modifier = Modifier.fillMaxSize(),
                    )
                    com.music.bitchord.ui.components.AppleMotionArtwork(
                        url = item.motionArtworkUrl,
                        previewUrl = item.motionPreviewUrl,
                        modifier = Modifier.matchParentSize(),
                        appleAnimates = item.motionInLists,
                    )
                }
                Spacer(Modifier.height(4.dp))
                ExplicitTitleText(
                    text = item.title,
                    explicit = item.explicit,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = AppleTokens.SubheadSize,
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = AppleTokens.SubheadSize,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        repeat((columns - items.size).coerceAtLeast(0)) {
            Spacer(Modifier.weight(1f))
        }
    }
}

/** One row of a Library sub-page: what it opens, its label, and an optional count. */
data class AppleLibrarySubcategory(
    val id: String,
    val label: String,
    val trailing: String? = null,
)

/**
 * A Library group's own list of rows, styled as Library's: Apple TV+'s
 * four ways into the catalogue, Movies and videos' kinds of saved title.
 */
@Composable
fun AppleLibrarySubcategoryScreen(
    title: String,
    rows: List<AppleLibrarySubcategory>,
    onCategoryClick: (String) -> Unit,
    listState: LazyListState,
    contentPadding: PaddingValues,
    /** A search field under the title (Apple TV+: every film and series). */
    searchBar: (@Composable () -> Unit)? = null,
    /** While searching: the results, in place of the rows. */
    results: (androidx.compose.foundation.lazy.LazyListScope.() -> Unit)? = null,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "apple-library-sub:title") {
            AppleLargeTitle(title = title, topPadding = 2.dp, bottomPadding = 10.dp, subPage = true)
        }
        if (searchBar != null) {
            item(key = "apple-library-sub:search") { searchBar() }
        }
        if (results != null) {
            results()
            return@LazyColumn
        }
        item(key = "apple-library-sub:rows") {
            Column {
                rows.forEach { row ->
                    AppleLibraryCategoryRow(
                        label = row.label,
                        icon = Icons.Rounded.Tv,
                        glyph = Res.drawable.apple_library_tv_movies,
                        trailing = row.trailing,
                        onClick = { onCategoryClick(row.id) },
                    )
                }
            }
        }
    }
}
