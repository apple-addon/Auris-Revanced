@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.music.bitchord.ui.screens

import com.music.bitchord.ui.motion.pagePlace
import com.music.bitchord.ui.motion.titleHead
import com.music.bitchord.ui.motion.pageZoom
import com.music.bitchord.ui.motion.ignoresEarlyTaps
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.draw.drawBehind
import com.music.bitchord.ui.plainWords
import com.music.bitchord.ui.inOrder
import com.music.bitchord.ui.appText
import com.music.bitchord.ui.uiText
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
    stage: TvStageDoings = TvStageDoings(),
    watching: TvWatching = TvWatching(),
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
    val route by TvPlusMemory.route
    androidx.activity.compose.BackHandler(enabled = route != null) { backInTvPlus() }
    val motionMode by com.music.bitchord.data.settings.AppSettings.effectiveMotionMode.collectAsStateWithLifecycle()
    val tier = com.music.bitchord.ui.motion.LocalPageTier.current
    val fill = MaterialTheme.colorScheme.background
    // Its pages open over each other and go back as every other page of the app does.
    androidx.compose.animation.AnimatedContent(
        targetState = route,
        transitionSpec = com.music.bitchord.latestTransitionSpec { com.music.bitchord.ui.motion.pageStack(back = TvPlusMemory.goesBack) },
        modifier = modifier.fillMaxSize(),
        label = "tvPlusPage",
    ) { open ->
        val turn = transition
        val hidden = androidx.compose.animation.EnterExitState.PostExit
        val shown = androidx.compose.animation.EnterExitState.Visible
        val place = turn.pagePlace(motionMode, tier) { TvPlusMemory.goesBack }
        com.music.bitchord.ui.motion.InnerTitlePage(
            place = { place.value },
            goes = turn.targetState == hidden && !TvPlusMemory.goesBack,
            tier = tier,
        ) { titleBox ->
            Box(
                titleBox
                    .fillMaxSize()
                    .pageZoom(tier, leaving = { turn.targetState != shown }) { place.value }
                    .ignoresEarlyTaps { place.value }
                    .drawBehind { drawRect(fill) },
            ) {
                if (open == null) {
                    TvPlusHome(
                        home, results, query, onQueryChange, onRetry, playOrOpen, onItemLongPress, listState, contentPadding,
                        stage, watching,
                    )
                } else {
                    // Its own state per page: shared, going back from a room shelf's
                    // grid kept the grid's one-shelf page and drew the room as that list.
                    androidx.compose.runtime.key(open) {
                        TvPlusCollectionPage(
                            route = open,
                            onOpen = TvPlusMemory::open,
                            onItemClick = playOrOpen,
                            onItemLongPress = onItemLongPress,
                            contentPadding = contentPadding,
                        )
                    }
                }
            }
        }
    }
}

/** The pages of the Library whose name goes up with the list. Inside Apple TV+ the bar's shade stands as on every other page. */
internal fun scrollsItsName(browseId: String): Boolean = when (browseId) {
    "apple:tvplus" -> TvPlusMemory.route.value == null
    "apple:library:radio", "apple:library:extras", com.music.bitchord.ui.SAVED_VIDEOS_HOME_ID -> true
    else -> false
}

/** The page open inside Apple TV+, as a key; null for its first one. */
internal fun openTvPlusPage(): Any? = TvPlusMemory.route.value

/** One page back inside Apple TV+; false when its first page is open, and the app's own Back is meant. */
internal fun backInTvPlus(): Boolean = TvPlusMemory.back()

@Composable
private fun TvPlusHome(
    home: UiState<AppleTvPlusPage>,
    results: UiState<AppleTvPlusPage>,
    query: String,
    onQueryChange: (String) -> Unit,
    onRetry: () -> Unit,
    onItemClick: (AppleTvPlusItem) -> Unit,
    onItemLongPress: ((AppleTvPlusItem) -> Unit)?,
    listState: LazyListState,
    contentPadding: PaddingValues,
    stage: TvStageDoings,
    watching: TvWatching,
) {
    val focusManager = LocalFocusManager.current
    LeaveFieldBehindPages(focusManager)
    val searching = query.isNotBlank()
    val state = if (searching) results else home
    val page = (state as? UiState.Success)?.data
    LearnTvArt(page)
    // Apple's page begins with a picture as high as three quarters of the window; the page's name stands on it, beside the
    // back button, and stays where it is while the picture is not there yet.
    val top = if (searching) null else page?.let { it.stage ?: it.shelves.firstOrNull()?.takeIf(AppleTvPlusShelf::isStage) }
        ?.takeIf { it.items.isNotEmpty() }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
    ) {
        item(key = "tvplus:stage") {
            Box {
                if (top != null) TvStage(top.items, stage, onItemClick)
                TvPlusName(if (top != null) Color.White else MaterialTheme.colorScheme.onBackground)
            }
        }
        item(key = "tvplus:search") {
            com.music.bitchord.ui.components.SearchField(
                query = query,
                onQueryChange = onQueryChange,
                onSubmit = { focusManager.clearFocus() },
                focusRequester = remember { androidx.compose.ui.focus.FocusRequester() },
                placeholder = uiText("Search Apple TV+"),
                modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 14.dp, bottom = 6.dp),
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
                        text = if (searching) uiText("Searching…") else uiText("Loading Apple TV+…"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            is UiState.Error -> item(key = "tvplus:error") {
                MessageState(
                    message = state.message,
                    actionLabel = uiText("Retry"),
                    onAction = onRetry,
                )
            }

            is UiState.Success -> {
                val shelves = state.data.shelves.filterNot { !searching && it.isStage() }
                if (!searching && watching.titles.isNotEmpty()) {
                    item(key = "tvplus:watching") { TvWatchingRow(watching) }
                }
                if (shelves.isEmpty()) {
                    item(key = "tvplus:empty") {
                        MessageState(
                            if (searching) {
                                uiText("Nothing found for “%1\$s”.", query)
                            } else {
                                uiText("Apple TV+ has no titles for this country.")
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
                                rowState = TvPlusMemory.list("home:rooms:${shelf.id}"),
                                shelf = shelf,
                                onRoom = { room -> TvPlusMemory.open(TvPlusRoute.Room(room.id, room.title)) },
                                onAll = { TvPlusMemory.open(TvPlusRoute.All) },
                            )
                        } else {
                            TvPlusShelfRow(
                                shelf = shelf,
                                rowState = TvPlusMemory.list(
                                    if (searching) "search:${shelf.id}:${shelf.title}" else "home:row:${shelf.id}:${shelf.title}",
                                ),
                                onItemClick = onItemClick,
                                onItemLongPress = onItemLongPress,
                                onSeeAll = if (shelf.nextToken != null && !searching) {
                                    { TvPlusMemory.open(TvPlusRoute.Shelf(shelf.id, title)) }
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

/** The titles across the top of Apple's page; an addon that names no display calls the row "Featured". */
internal fun AppleTvPlusShelf.isStage(): Boolean =
    display.startsWith("epicStage") || display.isEmpty() && title.equals("Featured", ignoreCase = true)

/** The pages one opens from here begin with the pictures the rows have. */
@Composable
internal fun LearnTvArt(page: AppleTvPlusPage?) {
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(page) {
        if (page != null) com.music.bitchord.data.apple.TvArt.learn(context, page)
    }
}

/** The page's name, on the level of its buttons. */
@Composable
private fun TvPlusName(color: Color) {
    val words = com.music.bitchord.ui.motion.rememberTitleWords()
    val row = com.music.bitchord.ui.components.TopBarContentHeight
    val menuButton = com.music.bitchord.ui.components.LocalMenuButtonRoom.current
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = com.music.bitchord.ui.components.topBarHeight() - row)
            .height(row)
            .startsAfter { com.music.bitchord.ui.components.WAY_BACK + menuButton() },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = "Apple TV+".inOrder(),
            style = MaterialTheme.typography.displayLarge,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.titleHead(words),
            onTextLayout = words.read,
        )
    }
}

/** What was begun on this phone and not seen to its end. */
@Composable
private fun TvWatchingRow(watching: TvWatching) = Column(Modifier.fillMaxWidth()) {
    AppleSectionHeader(title = uiText("Continue Watching"))
    LazyRow(
        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(TvLook.Gap),
    ) {
        items(watching.titles, key = { it.id }) { title ->
            Box(Modifier.animateItem()) {
                TvContinueCard(title, onClick = { watching.onGoOn(title) }, onForget = { watching.onForget(title) })
            }
        }
    }
    Spacer(Modifier.height(TvRowBottom))
}

/** 35 dp from one row's pictures to the next row's name, as on Apple's; [AppleSectionHeader] brings 13 of them. */
private val TvRowBottom = 22.dp

/** The search field of Library > Apple TV+, styled as Apple TV+'s own. */
@Composable
fun TvCatalogueSearchField(query: String, onQueryChange: (String) -> Unit) {
    val focusManager = LocalFocusManager.current
    LeaveFieldBehindPages(focusManager)
    com.music.bitchord.ui.components.SearchField(
        query = query,
        onQueryChange = onQueryChange,
        onSubmit = { focusManager.clearFocus() },
        focusRequester = remember { androidx.compose.ui.focus.FocusRequester() },
        placeholder = uiText("Movies, TV shows, documentaries"),
        modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 2.dp, bottom = 8.dp),
    )
}

/**
 * Library > Apple TV+'s search results: Apple TV+ series and films and Apple
 * Music's own films (documentaries, concerts), one shelf per kind.
 */
fun androidx.compose.foundation.lazy.LazyListScope.tvCatalogueShelves(
    state: UiState<AppleTvPlusPage>,
    query: String,
    onItemClick: (AppleTvPlusItem) -> Unit,
    onItemLongPress: ((AppleTvPlusItem) -> Unit)?,
    onRetry: () -> Unit,
) {
    when (state) {
        is UiState.Loading -> item(key = "tvcat:loading") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PAGE_GUTTER, vertical = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = uiText("Searching…"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        is UiState.Error -> item(key = "tvcat:error") {
            MessageState(message = state.message, actionLabel = uiText("Retry"), onAction = onRetry)
        }
        is UiState.Success -> {
            val shelves = state.data.shelves.filter { it.items.isNotEmpty() }
            if (shelves.isEmpty()) {
                item(key = "tvcat:empty") {
                    MessageState(uiText("Nothing found for “%1\$s”.", query))
                }
            } else {
                itemsIndexed(
                    items = shelves,
                    key = { _, shelf -> "tvcat:shelf:${shelf.id}:${shelf.title}" },
                ) { _, shelf ->
                    TvPlusShelfRow(
                        shelf = shelf,
                        rowState = TvPlusMemory.list("tvcat:${shelf.id}:${shelf.title}"),
                        onItemClick = onItemClick,
                        onItemLongPress = onItemLongPress,
                        onSeeAll = null,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvPlusShelfRow(
    shelf: AppleTvPlusShelf,
    onItemClick: (AppleTvPlusItem) -> Unit,
    onItemLongPress: ((AppleTvPlusItem) -> Unit)? = null,
    onSeeAll: (() -> Unit)? = null,
    rowState: LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    // Apple's page uses a non-breaking space in "Top 10", so normalizing the
    // title is what decides whether this shelf gets the ranked portrait card
    // or the standard wide one.
    val title = shelf.title.replace('\u00A0', ' ').trim()
    val ranked = shelf.display == "chart" || title.startsWith("Top 10", ignoreCase = true)
    val window = com.music.bitchord.ui.components.windowWidth()
    val posters = remember(shelf.items) { shelf.items.havePosters() }
    val showcase = shelf.display == "epicShowcase" && posters
    Column(Modifier.fillMaxWidth()) {
        AppleSectionHeader(title = title, onSeeAll = onSeeAll)
        if (shelf.subtitle.isNotBlank()) {
            Text(
                text = shelf.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, bottom = 12.dp),
            )
        }
        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(TvLook.Gap),
        ) {
            itemsIndexed(
                items = shelf.items,
                key = { _, item -> "tvplus:item:${item.kind}:${item.id}" },
            ) { index, item ->
                val rank = if (ranked) index + 1 else 0
                val open = { onItemClick(item) }
                val hold: (() -> Unit)? = onItemLongPress?.let { { it(item) } }
                when {
                    showcase -> TvShowcase(item, open, hold, Modifier.width((window - PAGE_GUTTER * 2).coerceAtMost(344.dp)))
                    posters -> TvPoster(item, open, hold, Modifier.width(TvLook.poster(window)), rank)
                    else -> PosterTvPlusCard(item, open, hold, rank)
                }
            }
        }
        Spacer(Modifier.height(TvRowBottom))
    }
}

@Composable
private fun PosterTvPlusCard(
    item: AppleTvPlusItem,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    rank: Int = 0,
) {
    if (item.isWideArt()) {
        TvPlusWideCard(item, onClick, onLongClick, Modifier.width(TvLook.ContinueWidth), rank)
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
internal sealed interface TvPlusRoute {
    val title: String
    data class Shelf(val id: String, override val title: String) : TvPlusRoute
    data class Room(val id: String, override val title: String) : TvPlusRoute
    data class Section(val id: String, override val title: String) : TvPlusRoute
    /** One shelf of a room in full, as a grid; the room already sent every title. */
    data class RoomShelf(
        val roomId: String,
        val shelfId: String,
        override val title: String,
    ) : TvPlusRoute
    data object All : TvPlusRoute { override val title = "All on Apple TV" }
}

/**
 * Where the listener is inside Apple TV+, kept outside the screen: opening a
 * show or film takes the screen away, and coming back used to land on the
 * home at the top. Holds the open "See All"/room/All page and the ones under
 * it, every list's and row's scroll, and pages already read. Cleared when
 * Apple TV+ is opened afresh ([resetAppleTvPlusMemory]).
 */
internal object TvPlusMemory {
    val route = androidx.compose.runtime.mutableStateOf<TvPlusRoute?>(null)
    private val stack = mutableListOf<TvPlusRoute>()

    /** Which way the last change of page went. */
    var goesBack = false
        private set

    fun open(next: TvPlusRoute) {
        route.value?.let(stack::add)
        goesBack = false
        route.value = next
    }

    fun back(): Boolean {
        val open = route.value ?: return false
        forget(open)
        goesBack = true
        route.value = stack.removeLastOrNull()
        return true
    }

    private val lists = HashMap<String, LazyListState>()
    val pages = HashMap<TvPlusRoute, AppleTvPlusPage>()
    val extraItems = HashMap<TvPlusRoute, androidx.compose.runtime.snapshots.SnapshotStateList<AppleTvPlusItem>>()
    val nextOffsets = HashMap<TvPlusRoute, androidx.compose.runtime.MutableState<String?>>()

    fun list(key: String): LazyListState = lists.getOrPut(key) { LazyListState() }

    /** A page left with Back: the next visit starts it at the top. */
    fun forget(route: TvPlusRoute) {
        val prefix = "page:$route"
        lists.keys.removeAll { it.startsWith(prefix) }
        extraItems.remove(route)
        nextOffsets.remove(route)
    }

    fun reset() {
        goesBack = false
        route.value = null
        stack.clear()
        lists.clear()
        pages.clear()
        extraItems.clear()
        nextOffsets.clear()
    }
}

/** A fresh visit to Apple TV+: start at its home, at the top. */
internal fun resetAppleTvPlusMemory() = TvPlusMemory.reset()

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
    rank: Int = 0,
) {
    Column(modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Box {
            TvPlusWideArt(item = item, modifier = Modifier.fillMaxWidth())
            if (rank > 0) Box(Modifier.matchParentSize().clip(RoundedCornerShape(10.dp))) { TvRank(rank) }
        }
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

/** One title across the page: the wide art, then its name, date and note. */
@Composable
private fun TvPlusListCard(
    item: AppleTvPlusItem,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp),
    ) {
        TvPlusWideArt(item = item, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = listOf(item.note, item.subtitle).filter { it.isNotBlank() }.joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (item.description.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = item.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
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
    rowState: LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    Column(Modifier.fillMaxWidth()) {
        AppleSectionHeader(title = shelf.title.replace('\u00A0', ' ').trim())
        if (shelf.rooms.any { it.posterURL != null }) {
            val width = Modifier.width(TvLook.poster(com.music.bitchord.ui.components.windowWidth()))
            LazyRow(
                state = rowState,
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(TvLook.Gap),
            ) {
                item(key = "tvplus:room:all") { TvRoomPoster(uiText("All on Apple TV"), null, onAll, width) }
                items(items = shelf.rooms, key = { room -> "tvplus:room:${room.id}" }) { room ->
                    TvRoomPoster(room.title, room.posterURL ?: room.artworkURL, { onRoom(room) }, width)
                }
            }
        } else LazyRow(
            state = rowState,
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
                            uiText("All on Apple TV"),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        uiText("Every title, every region"),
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
        Spacer(Modifier.height(TvRowBottom))
    }
}

/**
 * A shelf in full, a room, or every Apple Original. A room keeps Apple's
 * shelves as rows; a shelf and the full list are a two-column grid.
 */
@Composable
private fun TvPlusCollectionPage(
    route: TvPlusRoute,
    onOpen: (TvPlusRoute) -> Unit,
    onItemClick: (AppleTvPlusItem) -> Unit,
    onItemLongPress: ((AppleTvPlusItem) -> Unit)?,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    var attempt by remember(route) { mutableStateOf(0) }
    // A page read before shows at once, so the kept scroll has rows to land on.
    val page by androidx.compose.runtime.produceState<UiState<AppleTvPlusPage>>(
        TvPlusMemory.pages[route]?.let { UiState.Success(it) } ?: UiState.Loading,
        route,
        attempt,
    ) {
        if (attempt == 0 && TvPlusMemory.pages[route] != null) return@produceState
        val handle = com.music.bitchord.data.apple.AppleSources.handle()
        if (handle == null) {
            value = UiState.Error(appText("Sign in to Apple Music first."))
            return@produceState
        }
        // As it was last read, at once; the fresh answer below replaces it.
        val kept = when (route) {
            is TvPlusRoute.Shelf -> com.music.bitchord.data.apple.AppleCatalogue.keptTvPlus(handle.baseUrl, "shelf", route.id)
            is TvPlusRoute.Room -> com.music.bitchord.data.apple.AppleCatalogue.keptTvPlus(handle.baseUrl, "room", route.id)
            is TvPlusRoute.Section -> com.music.bitchord.data.apple.AppleCatalogue.keptTvPlus(handle.baseUrl, "section", route.id)
            TvPlusRoute.All -> com.music.bitchord.data.apple.AppleCatalogue.keptTvPlus(handle.baseUrl, "all")
            is TvPlusRoute.RoomShelf -> null
        }
        if (kept != null && kept.shelves.isNotEmpty()) value = UiState.Success(kept)
        val result = when (route) {
            is TvPlusRoute.Shelf -> com.music.bitchord.data.apple.AppleCatalogue.tvPlusShelf(handle.baseUrl, route.id)
            is TvPlusRoute.Room -> com.music.bitchord.data.apple.AppleCatalogue.tvPlusRoom(handle.baseUrl, route.id)
            is TvPlusRoute.Section -> com.music.bitchord.data.apple.AppleCatalogue.tvPlusSection(handle.baseUrl, route.id, 0)
            TvPlusRoute.All -> com.music.bitchord.data.apple.AppleCatalogue.tvPlusAll(handle.baseUrl)
            is TvPlusRoute.RoomShelf -> {
                val parent = TvPlusRoute.Room(route.roomId, "")
                val room = TvPlusMemory.pages.entries.firstOrNull { (key, _) ->
                    key is TvPlusRoute.Room && key.id == route.roomId
                }?.value?.let { Result.success(it) }
                    ?: com.music.bitchord.data.apple.AppleCatalogue.tvPlusRoom(handle.baseUrl, parent.id)
                room.map { page ->
                    page.copy(
                        title = route.title,
                        shelves = page.shelves.filter { shelfKey(it) == route.shelfId }.take(1),
                    )
                }
            }
        }
        result.onSuccess { TvPlusMemory.pages[route] = it }
        if (result.isFailure && value is UiState.Success) return@produceState
        value = result.fold({ UiState.Success(it) }, { UiState.Error(it.plainWords()) })
    }
    // A section's later pages (the server sends 300 at a time), kept with
    // the page so a return finds the rows it had scrolled to.
    val sectionPages = remember(route, attempt) {
        if (attempt > 0) TvPlusMemory.extraItems.remove(route)
        TvPlusMemory.extraItems.getOrPut(route) { androidx.compose.runtime.mutableStateListOf() }
    }
    var nextOffset by remember(route, attempt) {
        TvPlusMemory.nextOffsets.getOrPut(route) { mutableStateOf(null) }
    }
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
    LearnTvArt((page as? UiState.Success)?.data)
    val window = com.music.bitchord.ui.components.windowWidth()
    val posters = remember(page) {
        (page as? UiState.Success)?.data?.shelves?.flatMap { it.items }?.havePosters() == true
    }
    val columns = if (posters) com.music.bitchord.ui.components.WideGrid.posters(window) else com.music.bitchord.ui.components.WideGrid.wide(window)
    LazyColumn(
        state = TvPlusMemory.list("page:$route"),
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = contentPadding,
    ) {
        item(key = "tvplus:page:title") {
            val loaded = (page as? UiState.Success)?.data?.title?.takeIf { it.isNotBlank() }
            AppleLargeTitle(
                // Its row's own words while it opens: they fly here, and Apple's own page may call itself otherwise.
                title = uiText(route.title).ifBlank { loaded.orEmpty() }.replace("\uFEFF", "").replace('\u00A0', ' ').trim(),
                topPadding = 2.dp, bottomPadding = 10.dp, subPage = true,
            )
        }
        when (val state = page) {
            is UiState.Loading -> item(key = "tvplus:page:loading") {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
            is UiState.Error -> item(key = "tvplus:page:error") {
                MessageState(message = state.message, actionLabel = uiText("Retry"), onAction = { attempt++ })
            }
            is UiState.Success -> {
                val shelves = state.data.shelves
                if (route is TvPlusRoute.Room && shelves.size == 1) {
                    // A room that is one list ("Coming to Apple TV+"): down
                    // the page, one title to a row, with its date and note,
                    // rather than a single row scrolled sideways.
                    val shelf = shelves.first()
                    item(key = "tvplus:page:single:head") {
                        AppleSectionHeader(title = shelf.title.replace('\u00A0', ' ').trim())
                    }
                    items(shelf.items, key = { "tvplus:page:single:${it.kind}:${it.id}" }) { item ->
                        TvPlusListCard(
                            item = item,
                            onClick = { onItemClick(item) },
                            onLongClick = onItemLongPress?.let { { it(item) } },
                        )
                    }
                } else if (route is TvPlusRoute.Room || route is TvPlusRoute.All) {
                    itemsIndexed(shelves, key = { i, shelf -> "tvplus:page:shelf:$i:${shelf.id}" }) { _, shelf ->
                        TvPlusShelfRow(
                            shelf = shelf,
                            rowState = TvPlusMemory.list("page:$route:row:${shelf.id}:${shelf.title}"),
                            onItemClick = onItemClick,
                            onItemLongPress = onItemLongPress,
                            // Every section of "All" opens in full from the server;
                            // a room's shelf opens as a grid of what the room sent.
                            onSeeAll = when (route) {
                                is TvPlusRoute.All -> {
                                    { onOpen(TvPlusRoute.Section(shelf.id, shelf.title)) }
                                }
                                is TvPlusRoute.Room -> {
                                    {
                                        onOpen(
                                            TvPlusRoute.RoomShelf(
                                                roomId = route.id,
                                                shelfId = shelfKey(shelf),
                                                title = shelf.title.replace('\u00A0', ' ').trim(),
                                            ),
                                        )
                                    }
                                }
                                else -> null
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
                        val rows = shelf.items.chunked(columns)
                        items(rows.size, key = { r -> "tvplus:page:$index:$r" }) { r ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                rows[r].forEach { item ->
                                    if (posters) TvPoster(
                                        item = item,
                                        onClick = { onItemClick(item) },
                                        onLongClick = onItemLongPress?.let { { it(item) } },
                                        modifier = Modifier.weight(1f),
                                    ) else TvPlusWideCard(
                                        item = item,
                                        onClick = { onItemClick(item) },
                                        onLongClick = onItemLongPress?.let { { it(item) } },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(columns - rows[r].size) { Spacer(Modifier.weight(1f)) }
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

/** A room shelf's identity: Apple's id, or its title where the id is blank. */
private fun shelfKey(shelf: AppleTvPlusShelf): String = shelf.id.ifBlank { shelf.title }

/** A title opened over the field: coming back must not bring the keyboard up again. */
@Composable
private fun LeaveFieldBehindPages(focusManager: androidx.compose.ui.focus.FocusManager) {
    val inFront = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    androidx.compose.runtime.LaunchedEffect(inFront) { if (!inFront) focusManager.clearFocus() }
}
