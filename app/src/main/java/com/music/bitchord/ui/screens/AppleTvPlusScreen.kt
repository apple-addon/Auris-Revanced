@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import com.music.bitchord.data.apple.AppleTvPlusItem
import com.music.bitchord.data.apple.AppleTvPlusPage
import com.music.bitchord.data.apple.AppleTvPlusShelf
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.components.AppleLargeTitle
import com.music.bitchord.ui.components.AppleSectionHeader
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER

/**
 * Apple TV+'s catalogue: Apple's own home shelves and the same shelves for a
 * search term.
 *
 * The data is tv.apple.com's server-rendered catalogue, reduced by the addon
 * to the catalogue ids its show and playback routes already serve. Shows open
 * the existing episode dialog and movies open the existing movie sheet, so
 * this page is a browser and not a third playback path.
 */
@Composable
fun AppleTvPlusScreen(
    home: UiState<AppleTvPlusPage>,
    results: UiState<AppleTvPlusPage>,
    query: String,
    onQueryChange: (String) -> Unit,
    onRetry: () -> Unit,
    onItemClick: (AppleTvPlusItem) -> Unit,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    /** Holding a card: its menu (Add to Library). */
    onItemLongPress: ((AppleTvPlusItem) -> Unit)? = null,
) {
    // Buy/rent, other channels, other regions and upcoming titles cannot
    // play here: they open Apple's own page for the title instead.
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val playOrOpen: (AppleTvPlusItem) -> Unit = { item ->
        if (item.playable) {
            onItemClick(item)
        } else {
            item.url?.let { runCatching { uriHandler.openUri(it) } }
        }
    }
    // A shelf's "See All", a room, a section, or everything, over the home.
    var route by remember { mutableStateOf<TvPlusRoute?>(null) }
    val routeStack = remember { mutableListOf<TvPlusRoute>() }
    route?.let { open ->
        val back = { route = routeStack.removeLastOrNull() }
        androidx.activity.compose.BackHandler { back() }
        TvPlusCollectionPage(
            route = open,
            onBack = back,
            onOpen = { next -> routeStack.add(open); route = next },
            onItemClick = playOrOpen,
            onItemLongPress = onItemLongPress,
            contentPadding = contentPadding,
            modifier = modifier,
        )
        return
    }
    val focusManager = LocalFocusManager.current
    val searching = query.isNotBlank()
    val state = if (searching) results else home

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = contentPadding,
    ) {
        item(key = "tvplus:title") {
            AppleLargeTitle(title = "Apple TV+")
        }
        item(key = "tvplus:search") {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PAGE_GUTTER, vertical = 12.dp),
                placeholder = { Text("Search Apple TV+") },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null)
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { focusManager.clearFocus() },
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
        }
        when (state) {
            is UiState.Loading -> item(key = "tvplus:loading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PAGE_GUTTER, vertical = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = if (searching) "Searching Apple TV+…" else "Loading Apple TV+…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            is UiState.Error -> item(key = "tvplus:error") {
                MessageState(
                    message = state.message,
                    actionLabel = "Retry",
                    onAction = onRetry,
                )
            }

            is UiState.Success -> {
                val shelves = state.data.shelves
                if (shelves.isEmpty()) {
                    item(key = "tvplus:empty") {
                        MessageState(
                            if (searching) {
                                "No Apple TV+ titles found for \u201c$query\u201d."
                            } else {
                                "Apple TV+ published no titles for this storefront."
                            },
                        )
                    }
                } else {
                    itemsIndexed(
                        items = shelves,
                        key = { _, shelf -> "tvplus:shelf:${shelf.id}:${shelf.title}" },
                    ) { _, shelf ->
                        val title = shelf.title.replace('\u00A0', ' ').trim()
                        if (shelf.rooms.isNotEmpty()) {
                            TvPlusRoomsRow(
                                shelf = shelf,
                                onRoom = { room -> route = TvPlusRoute.Room(room.id, room.title) },
                                onAll = { route = TvPlusRoute.All },
                            )
                        } else if (title.equals("Featured", ignoreCase = true)) {
                            TvPlusHeroShelf(shelf = shelf, onItemClick = onItemClick, onItemLongPress = onItemLongPress)
                        } else {
                            TvPlusShelfRow(
                                shelf = shelf,
                                onItemClick = onItemClick,
                                onItemLongPress = onItemLongPress,
                                onSeeAll = if (shelf.nextToken != null && !searching) {
                                    { route = TvPlusRoute.Shelf(shelf.id, title) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvPlusHeroShelf(
    shelf: AppleTvPlusShelf,
    onItemClick: (AppleTvPlusItem) -> Unit,
    onItemLongPress: ((AppleTvPlusItem) -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        AppleSectionHeader(title = shelf.title)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(
                items = shelf.items,
                key = { item -> "tvplus:hero:${item.kind}:${item.id}" },
            ) { item ->
                Column(
                    modifier = Modifier
                        .width(300.dp)
                        .combinedClickable(
                            onClick = { onItemClick(item) },
                            onLongClick = onItemLongPress?.let { { it(item) } },
                        ),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        val art = item.wideArtworkURL ?: item.artworkURL
                        if (art != null) {
                            AsyncImage(
                                model = art,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.35f to Color.Transparent,
                                        1f to Color.Black.copy(alpha = 0.82f),
                                    ),
                                ),
                        )
                        Column(
                            Modifier
                                .align(Alignment.BottomStart)
                                .padding(14.dp),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = item.subtitle.ifBlank { item.type }
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.74f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun TvPlusShelfRow(
    shelf: AppleTvPlusShelf,
    onItemClick: (AppleTvPlusItem) -> Unit,
    onItemLongPress: ((AppleTvPlusItem) -> Unit)? = null,
    onSeeAll: (() -> Unit)? = null,
) {
    // Apple's page uses a non-breaking space in "Top 10", so normalizing the
    // title is what decides whether this shelf gets the ranked portrait card
    // or the standard wide one.
    val title = shelf.title.replace('\u00A0', ' ').trim()
    val ranked = title.startsWith("Top 10", ignoreCase = true)
    Column(Modifier.fillMaxWidth()) {
        AppleSectionHeader(title = title, onSeeAll = onSeeAll)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(
                items = shelf.items,
                key = { _, item -> "tvplus:item:${item.kind}:${item.id}" },
            ) { index, item ->
                if (ranked) {
                    RankedTvPlusCard(item = item, rank = index + 1, onClick = { onItemClick(item) }, onLongClick = onItemLongPress?.let { { it(item) } })
                } else {
                    PosterTvPlusCard(item = item, onClick = { onItemClick(item) }, onLongClick = onItemLongPress?.let { { it(item) } })
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun RankedTvPlusCard(
    item: AppleTvPlusItem,
    rank: Int,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    if (item.isWideArt()) {
        // Apple's catalogue API: its 16:9 TV+ card, the rank beside it.
        Row(
            modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = rank.toString(),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f),
                fontWeight = FontWeight.Black,
                fontSize = 54.sp,
                modifier = Modifier.width(if (rank >= 10) 64.dp else 38.dp),
            )
            TvPlusWideArt(item = item, modifier = Modifier.width(220.dp))
        }
        return
    }
    Row(
        modifier = Modifier
            .height(174.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f),
            fontWeight = FontWeight.Black,
            fontSize = 54.sp,
            modifier = Modifier.width(38.dp),
        )
        Box(
            modifier = Modifier
                .width(112.dp)
                .height(168.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (item.artworkURL != null) {
                AsyncImage(
                    model = item.artworkURL,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Rounded.Tv,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}

@Composable
private fun PosterTvPlusCard(
    item: AppleTvPlusItem,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    if (item.isWideArt()) {
        TvPlusWideCard(item = item, onClick = onClick, onLongClick = onLongClick, modifier = Modifier.width(240.dp))
        return
    }
    Column(
        modifier = Modifier
            .width(com.music.bitchord.ui.components.AppleTokens.ShelfCardWidth)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (item.artworkURL != null) {
                AsyncImage(
                    model = item.artworkURL,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Rounded.Tv,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Apple's catalogue API gives 16:9 cards; the rendered page gave 2:3 posters. */
private fun AppleTvPlusItem.isWideArt(): Boolean = artworkURL?.contains("600x900") != true

/** Where "See All", a room card or "All Apple Originals" leads. */
private sealed interface TvPlusRoute {
    val title: String
    data class Shelf(val id: String, override val title: String) : TvPlusRoute
    data class Room(val id: String, override val title: String) : TvPlusRoute
    data class Section(val id: String, override val title: String) : TvPlusRoute
    data object All : TvPlusRoute { override val title = "All on Apple TV" }
}

@Composable
private fun TvPlusWideArt(item: AppleTvPlusItem, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val art = item.wideArtworkURL ?: item.artworkURL
        if (art != null) {
            AsyncImage(
                model = art,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(Icons.Rounded.Tv, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TvPlusWideCard(
    item: AppleTvPlusItem,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        TvPlusWideArt(item = item, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** "Browse All Apple Originals": every title first, then Apple's category rooms. */
@Composable
private fun TvPlusRoomsRow(
    shelf: AppleTvPlusShelf,
    onRoom: (com.music.bitchord.data.apple.AppleTvPlusRoom) -> Unit,
    onAll: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        AppleSectionHeader(title = shelf.title.replace('\u00A0', ' ').trim())
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "tvplus:room:all") {
                Column(Modifier.width(200.dp).clickable(onClick = onAll)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                Brush.linearGradient(listOf(Color(0xFF2B2B2F), Color(0xFF0B0B0D))),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "All on Apple TV",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Every title, every region",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            items(items = shelf.rooms, key = { room -> "tvplus:room:${room.id}" }) { room ->
                Column(Modifier.width(200.dp).clickable { onRoom(room) }) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        if (room.artworkURL != null) {
                            AsyncImage(
                                model = room.artworkURL,
                                contentDescription = room.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        room.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

/**
 * A shelf in full, a room, or every Apple Original. A room keeps Apple's
 * shelves as rows; a shelf and the full list are a two-column grid.
 */
@Composable
private fun TvPlusCollectionPage(
    route: TvPlusRoute,
    onBack: () -> Unit,
    onOpen: (TvPlusRoute) -> Unit,
    onItemClick: (AppleTvPlusItem) -> Unit,
    onItemLongPress: ((AppleTvPlusItem) -> Unit)?,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    var attempt by remember(route) { mutableStateOf(0) }
    val page by androidx.compose.runtime.produceState<UiState<AppleTvPlusPage>>(UiState.Loading, route, attempt) {
        val handle = com.music.bitchord.data.apple.AppleSources.handle()
        if (handle == null) {
            value = UiState.Error("The Apple Music addon is not signed in.")
            return@produceState
        }
        val result = when (route) {
            is TvPlusRoute.Shelf -> com.music.bitchord.data.apple.AppleCatalogue.tvPlusShelf(handle.baseUrl, route.id)
            is TvPlusRoute.Room -> com.music.bitchord.data.apple.AppleCatalogue.tvPlusRoom(handle.baseUrl, route.id)
            is TvPlusRoute.Section -> com.music.bitchord.data.apple.AppleCatalogue.tvPlusSection(handle.baseUrl, route.id, 0)
            TvPlusRoute.All -> com.music.bitchord.data.apple.AppleCatalogue.tvPlusAll(handle.baseUrl)
        }
        value = result.fold({ UiState.Success(it) }, { UiState.Error(it.message ?: "Apple TV+ could not be loaded.") })
    }
    // A section's later pages (the server sends 300 at a time).
    val sectionPages = remember(route, attempt) { androidx.compose.runtime.mutableStateListOf<AppleTvPlusItem>() }
    var nextOffset by remember(route, attempt) { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(page) {
        if (sectionPages.isEmpty()) {
            nextOffset = (page as? UiState.Success)?.data?.shelves?.firstOrNull()?.nextToken
        }
    }
    val pageScope = androidx.compose.runtime.rememberCoroutineScope()
    var loadingOffset by remember(route, attempt) { mutableStateOf<String?>(null) }
    val loadMore: (String) -> Unit = loadMore@{ offset ->
        val section = route as? TvPlusRoute.Section ?: return@loadMore
        if (loadingOffset == offset) return@loadMore
        loadingOffset = offset
        pageScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return@launch
            com.music.bitchord.data.apple.AppleCatalogue
                .tvPlusSection(handle.baseUrl, section.id, offset.toIntOrNull() ?: return@launch)
                .onSuccess { next ->
                    val shelf = next.shelves.firstOrNull()
                    if (shelf != null) {
                        sectionPages.addAll(shelf.items)
                        nextOffset = shelf.nextToken
                    } else {
                        nextOffset = null
                    }
                }
        }
    }
    LazyColumn(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = contentPadding,
    ) {
        item(key = "tvplus:page:back") {
            Row(
                Modifier.padding(start = 4.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            }
        }
        item(key = "tvplus:page:title") {
            val loaded = (page as? UiState.Success)?.data?.title?.takeIf { it.isNotBlank() }
            AppleLargeTitle(title = (loaded ?: route.title).replace('\u00A0', ' '))
        }
        when (val state = page) {
            is UiState.Loading -> item(key = "tvplus:page:loading") {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
            is UiState.Error -> item(key = "tvplus:page:error") {
                MessageState(message = state.message, actionLabel = "Retry", onAction = { attempt++ })
            }
            is UiState.Success -> {
                val shelves = state.data.shelves
                if (route is TvPlusRoute.Room || route is TvPlusRoute.All) {
                    itemsIndexed(shelves, key = { i, shelf -> "tvplus:page:shelf:$i:${shelf.id}" }) { _, shelf ->
                        TvPlusShelfRow(
                            shelf = shelf,
                            onItemClick = onItemClick,
                            onItemLongPress = onItemLongPress,
                            // Every section of "All" opens in full; a room's shelves are already whole.
                            onSeeAll = if (route is TvPlusRoute.All) {
                                { onOpen(TvPlusRoute.Section(shelf.id, shelf.title)) }
                            } else {
                                null
                            },
                        )
                    }
                } else {
                    val extra = sectionPages
                    val all = if (extra.isEmpty()) shelves else listOf(
                        shelves.first().copy(items = shelves.first().items + extra),
                    ) + shelves.drop(1)
                    val more = if (route is TvPlusRoute.Section) nextOffset else null
                    all.forEachIndexed { index, shelf ->
                        if (shelves.size > 1) {
                            item(key = "tvplus:page:head:$index") {
                                AppleSectionHeader(title = "${shelf.title} (${shelf.items.size})")
                            }
                        }
                        val rows = shelf.items.chunked(2)
                        items(rows.size, key = { r -> "tvplus:page:$index:$r" }) { r ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                rows[r].forEach { item ->
                                    TvPlusWideCard(
                                        item = item,
                                        onClick = { onItemClick(item) },
                                        onLongClick = onItemLongPress?.let { { it(item) } },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (rows[r].size == 1) Spacer(Modifier.weight(1f))
                            }
                            // Within a few rows of the end: fetch the next page.
                            if (more != null && index == all.lastIndex && r >= rows.size - 4) {
                                androidx.compose.runtime.LaunchedEffect(more) { loadMore(more) }
                            }
                        }
                    }
                    if (more != null) {
                        item(key = "tvplus:page:more") {
                            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}
