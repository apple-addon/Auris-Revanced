package com.music.bitchord.ui.screens

import com.music.bitchord.ui.components.ends
import com.music.bitchord.ui.components.slidingLine
import com.music.bitchord.ui.components.pillPlace
import com.music.bitchord.ui.components.PillPlaces
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import com.music.bitchord.ui.components.tileClickable
import com.music.bitchord.ui.components.besideMenuButton
import com.music.bitchord.ui.components.songColumns
import com.music.bitchord.ui.components.itemsInColumns
import kotlin.math.abs
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.music.bitchord.ui.components.ExplicitTitleText

import com.music.bitchord.ui.components.AppleLargeTitle
import com.music.bitchord.ui.components.contextClick
import androidx.compose.ui.unit.Dp
import com.music.bitchord.ui.components.appleTitle
import com.music.bitchord.sharedui.resources.*
import com.music.bitchord.ui.words.stringResource
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.music.bitchord.ui.components.longPressMenuClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import com.music.bitchord.ui.components.hangIntoGutter
import com.music.bitchord.ui.components.shownKindLine
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.isSameTrackAs
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.SearchHistoryEntity
import com.music.bitchord.data.model.EntityType
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.AppleTokens
import com.music.bitchord.ui.components.LazyContent
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.RowMoreButton
import com.music.bitchord.ui.components.PlayingAccent
import com.music.bitchord.ui.components.ROW_DIVIDER_INSET
import com.music.bitchord.ui.components.SearchField
import com.music.bitchord.ui.motion.AppMotion
import com.music.bitchord.ui.motion.rememberMotionMode
import com.music.bitchord.data.settings.MotionMode
import com.music.bitchord.ui.components.SongRow
import com.music.bitchord.ui.components.SearchPlayingBars
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.components.songListSkeleton
import com.music.bitchord.ui.components.verticalShelfPassThrough
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import java.util.Locale

/** Comes up softly each time [what] changes; whole the first time. Not from nothing: a bare page is a blink. For a layer. */
@Composable
private fun comesUp(what: Boolean, still: Boolean): () -> Float {
    val at = remember(what) { androidx.compose.animation.core.Animatable(COMES_UP_FROM) }
    val first = remember { booleanArrayOf(true) }
    val whole = still || remember(what) { first[0].also { first[0] = false } }
    LaunchedEffect(at) { if (!whole) at.animateTo(1f, androidx.compose.animation.core.tween(COMES_UP_MS)) }
    return remember(at, whole) { { if (whole) 1f else at.value } }
}

private const val COMES_UP_FROM = 0.25f
private const val COMES_UP_MS = 140

@Composable
fun SearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    /** The source's own Top Results for [query]; empty when it has none. */
    topResults: List<SearchResult> = emptyList(),
    /** Apple's order of the All page's sections for this query ("stations", "songs", …). */
    sectionOrder: List<String> = emptyList(),
    /** The mended query the page answers, when what was typed was misspelt. */
    correctedQuery: String? = null,
    /** Searches exactly what was typed, unmended. */
    onSearchInstead: (String) -> Unit = {},
    filter: SearchFilter,
    currentSong: Song?,
    isPlaying: Boolean,
    onFilterChange: (SearchFilter) -> Unit,
    /**
     * The filters this build offers.
     *
     * All of them by default. An app that can switch podcasts off takes the
     * podcasts filter out of the list rather than leaving a pill that leads
     * to an empty answer.
     */
    availableFilters: List<SearchFilter> = SearchFilter.entries,
    results: UiState<List<SearchResult>>?,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    listState: LazyListState,
    scrollResetTrigger: Int,
    focusRequested: Boolean,
    onFocusHandled: () -> Unit,
    /** Explicit dedicated-search state, independent of keyboard focus. */
    searchActive: Boolean = false,
    /** The field was tapped: the page is now the search, not the wall, and Back has to know it. */
    onFieldFocused: () -> Unit = {},
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    onTopResultPlay: (Song) -> Unit,
    onTopResultPlaylist: (Song) -> Unit,
    onBrowseClick: (BrowseItem) -> Unit,
    /**
     * Holding an album or playlist hit rather than tapping it — the same menu
     * the shelves open, so a release found by searching can go on the queue
     * without a trip through its page.
     */
    onBrowseLongPress: ((BrowseItem) -> Unit)? = null,
    history: List<SearchHistoryEntity>,
    suggestions: List<String>,
    /** Predicted searches shown above the results while typing, as Apple's app does. */
    predictions: List<String> = emptyList(),
    typeaheadResults: List<SearchResult>,
    onSubmit: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    onHistoryClick: (SearchHistoryEntity) -> Unit,
    onHistoryRemove: (String) -> Unit,
    onHistoryClear: () -> Unit,
    /**
     * The song menu of a searched song. With it the rows are Apple's: the dots
     * on songs only, and a row is taken off the list by swiping it left.
     * Without it (the desktop, where nobody swipes) each keeps its cross.
     */
    onHistoryMore: ((SearchHistoryEntity) -> Unit)? = null,
    /** Apple's genre wall, shown where the page is otherwise empty. */
    genres: List<GenreTile> = emptyList(),
    onGenreClick: (GenreTile) -> Unit = {},
    /**
     * The catalogue beneath the genre wall, drawn only while the field is at
     * rest. Once the field is tapped the page is about the search — history,
     * the source selector and what was typed — not about browsing.
     */
    catalogue: List<HomeShelf> = emptyList(),
    onCatalogueClick: (ShelfItem) -> Unit = {},
    /** The tracks that played most recently, newest first. */
    recentlyPlayed: List<Song> = emptyList(),
    /** Localised heading for the recently-played rows. */
    recentlyPlayedTitle: String = "",
    /** Long-press handler for typeahead rows — opens the song actions sheet. */
    onTypeaheadLongPress: ((Song) -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** What [results] says when the search went well and found nothing; anything else can be tried again. */
    noResultsText: String? = null,
    contentPadding: PaddingValues,
    /**
     * Room above the search field. The phone's frosted bar floats over the top
     * of the tab, so the field has to clear it; the desktop has no such bar.
     */
    topPadding: Dp,
    /**
     * Whether the page draws its own search field. The desktop's sidebar has
     * the one search box the window needs, so the page there is results only.
     */
    showField: Boolean = true,
    /** Apple's large Search title above the field. Null on the other looks. */
    title: String? = null,
    /**
     * Leaves the search for the page under it. Given, the search itself is
     * Apple's: no title, the field at the very top ([searchTopPadding]) with
     * the arrow inside it. Null keeps the title and the plain field.
     */
    onExitSearch: (() -> Unit)? = null,
    searchTopPadding: Dp = topPadding,
    /** Draw Apple's 15sp underlined result tabs instead of the pill filters. */
    appleTabs: Boolean = false,
    /**
     * Whether the page is searching the device's Local Music folder instead of
     * YouTube. The phone's top bar flips this; the desktop never does.
     */
    searchingLibrary: Boolean = false,
    /** The Library source's tracks for [query]; null while nothing is typed. */
    libraryResults: UiState<List<Song>>? = null,
    /** Files on the device are a running order to play through, not a station seed. */
    onLibrarySongClick: (List<Song>, Int) -> Unit = onSongClick,
    /**
     * The YouTube / Library switcher, full width at the head of the page. Up
     * only while the field is empty: once something is typed the page is
     * about the results, and the switcher would just push them down.
     */
    sourceSwitcher: (@Composable () -> Unit)? = null,
) {
    val motionMode = rememberMotionMode()
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    // Apple's search page is two pages in one: the wall of genres while the
    // field rests, and the search itself — history, source, results — from the
    // moment the field is tapped. The split is the field's focus, not the
    // presence of a query: an empty field that has been tapped is still a
    // search being started, and a wall that suddenly replaced the history
    // under the cursor would be the wrong page.
    var fieldActive by remember { mutableStateOf(false) }
    var fieldTouched by remember { mutableStateOf(false) }
    val clearingFocus = remember { booleanArrayOf(false) }
    val searching = searchActive || fieldActive || query.isNotEmpty()
    // Tapping the search tab from the nav bar sets focusRequested;
    // respond by focusing the field and opening the keyboard.
    LaunchedEffect(focusRequested) {
        if (focusRequested && showField) {
            focusRequester.requestFocus()
            keyboardController?.show()
            onFocusHandled()
        }
    }
    // A finger moving the list puts the keyboard away, as in Apple's app: it
    // stood over half the results for as long as they were read. The field
    // keeps its words and its focus, so a tap on it brings the keyboard back.
    LaunchedEffect(listState, keyboardController) {
        listState.interactionSource.interactions.collect {
            if (it is androidx.compose.foundation.interaction.DragInteraction.Start) keyboardController?.hide()
        }
    }
    LaunchedEffect(query) {
        if (query.isNotEmpty()) com.music.bitchord.data.TransitionLog.note { "search: ${query.length} letters typed" }
    }
    LaunchedEffect(results, topResults, predictions) {
        if (results != null || topResults.isNotEmpty() || predictions.isNotEmpty()) com.music.bitchord.data.TransitionLog.note {
            val rows = (results as? UiState.Success)?.data?.size
            "search shows ${predictions.size} words, ${topResults.size} top results, " +
                (rows?.let { "$it rows" } ?: if (results is UiState.Loading) "loading" else "no rows")
        }
    }
    // Search keeps one list state while its contents change. Reset it for each
    // new request so choosing a recent search cannot inherit the history's
    // previous scroll position (or a previous result page's position).
    LaunchedEffect(scrollResetTrigger) {
        if (scrollResetTrigger > 0) listState.scrollToItem(0)
    }
    // A non-empty suggestion list means the field is mid-edit — see
    // MainViewModel.suggestions. Nothing below it is worth showing while it is
    // up: the results are for whatever was searched before this edit began,
    // and so are the filter tabs above them.
    val suggesting = suggestions.isNotEmpty() && !searchingLibrary
    // Live media results arrive from the parallel typeahead pipeline; show
    // them only while the user is still typing (suggestions visible), so they
    // appear as a dropdown beneath the text completions rather than floating
    // after the search has committed.
    val showTypeahead = typeaheadResults.isNotEmpty() && !searchingLibrary
    // What was found while typing stays until the search itself answers, 1 to 2 s later: grey bars stood in its
    // place, and rows that were there already came a second time (2026-12-27).
    val foundTyping = remember { arrayOf<Pair<String, List<SearchResult>>>("" to emptyList()) }
    if (showTypeahead) foundTyping[0] = query.trim() to typeaheadResults
    val keptRows = foundTyping[0].takeIf { it.first == query.trim() && filter == SearchFilter.ALL }?.second.orEmpty()
    // "Showing results for ..." arrives as a new first row above Top Results,
    // and the list keeps its old first row in place, hiding the line above
    // the top. At the top of the list, show it.
    LaunchedEffect(correctedQuery) {
        if (correctedQuery != null && listState.firstVisibleItemIndex <= 1) listState.scrollToItem(0)
    }

    // Likewise the predicted searches, which come and go above the results.
    LaunchedEffect(predictions.size) {
        if (predictions.isNotEmpty() && listState.firstVisibleItemIndex <= predictions.size) listState.scrollToItem(0)
    }

    LaunchedEffect(listState, results, loadingMore, searchingLibrary) {
        if (results !is UiState.Success || searchingLibrary) return@LaunchedEffect
        snapshotFlow {
            val layout = listState.layoutInfo
            (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
        }.collect { (lastVisible, total) ->
            if (!loadingMore && total > 0 && lastVisible >= total - 4) onLoadMore()
        }
    }
    // Playback order, the promoted hit and section membership belong to the
    // response/filter snapshot, not to each lazy item's composition.
    val resultRows = (results as? UiState.Success)?.data.orEmpty()
    val genreColumns = com.music.bitchord.ui.components.byWidth(com.music.bitchord.ui.components.WideGrid::genres)
    val presentation = remember(resultRows, filter, query, topResults, sectionOrder) {
        searchPresentation(resultRows, filter, query, topResults, sectionOrder)
    }
    // The wall, the searches made before and the answers are three pages in one place: each comes up
    // softly instead of standing there from one frame to the next, the field with it where it moves.
    val still = motionMode == com.music.bitchord.data.settings.MotionMode.OFF
    val opened = comesUp(searching, still)
    val answered = comesUp(results != null || suggesting, still)
    Column(modifier = modifier.fillMaxSize().graphicsLayer { alpha = opened() }) {
        // Search field and filter tabs stay fixed at the top, outside the
        // scrolling list, so they're always reachable rather than scrolling
        // away with the results or recent searches beneath them.
        // The FrostedTopBar is visible on this tab (showing "Search"), so we
        // clear it fully — status bar inset + bar height + breathing gap — so
        // the search field sits cleanly below the bar instead of overlapping it.
        val exitSearch = onExitSearch?.takeIf { searching }
        Column(modifier = Modifier.padding(top = if (exitSearch != null) searchTopPadding else topPadding)) {
            if (title != null && exitSearch == null) {
                // Room for the account button, which is level with the title and taller than it.
                AppleLargeTitle(title = title, modifier = Modifier.besideMenuButton(), topPadding = 0.dp, bottomPadding = 12.dp)
            }
            if (showField) {
                Box(
                    Modifier
                        // A finger on the field, seen before the focus it
                        // causes: only a tap (or the tab's own second tap,
                        // focusRequested) opens the search.
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                fieldTouched = true
                            }
                        }
                        .onFocusChanged { state ->
                            // hasFocus covers the field's own children (the clear
                            // button, the cursor) so the page does not flip back
                            // to the wall while one of them is held.
                            val nowActive = state.isFocused || state.hasFocus
                            if (nowActive && !fieldActive) {
                                if (!fieldTouched && !focusRequested && !searchActive && !clearingFocus[0]) {
                                    // Focus nobody asked for — handed back to the
                                    // field as the tab came back. It opened the
                                    // recent searches over the genres, and Back,
                                    // not knowing a search was open, left the tab.
                                    // With a keyboard or a remote Android has to
                                    // put focus somewhere and hands it straight
                                    // back, inside this very call: then it stays.
                                    // Clearing it again went round until the app
                                    // died (Enter on a keyboard, 2026-12-15).
                                    clearingFocus[0] = true
                                    try {
                                        focusManager.clearFocus()
                                    } finally {
                                        clearingFocus[0] = false
                                    }
                                    return@onFocusChanged
                                }
                                onFieldFocused()
                            }
                            if (!nowActive) fieldTouched = false
                            fieldActive = nowActive
                        },
                ) {
                    SearchField(
                        query = query,
                        onQueryChange = onQueryChange,
                        onSubmit = onSubmit,
                        focusRequester = focusRequester,
                        placeholder = if (searchingLibrary) {
                            stringResource(Res.string.search_library_hint)
                        } else {
                            stringResource(Res.string.search_hint)
                        },
                        // On a tablet's window the menu's button stands at the head of the page: it covered the field's
                        // own arrow back (2026-12-30).
                        modifier = (if (exitSearch != null) Modifier.besideMenuButton() else Modifier).padding(
                            start = PAGE_GUTTER,
                            end = PAGE_GUTTER,
                            bottom = if (exitSearch != null) 8.dp else 4.dp,
                        ),
                        onBack = exitSearch?.let {
                            {
                                fieldTouched = false
                                it()
                            }
                        },
                    )
                }
            }
            if (sourceSwitcher != null) {
                // The source belongs to the search, not to the wall: Apple,
                // Spotify, YouTube and the device's own library are choices
                // about what a query is asked of, so they sit under the field
                // only once the listener has gone to search.
                AnimatedVisibility(
                    visible = searching && query.isEmpty(),
                    // There with the page, which would be pushed down by it.
                    enter = androidx.compose.animation.EnterTransition.None,
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Box(Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, bottom = 4.dp)) {
                        sourceSwitcher()
                    }
                }
            }
            // The filters only mean something once there is a result set to narrow;
            // they stay up for an empty or failed search too, or picking a filter
            // that finds nothing would take away the control needed to leave it.
            // They are YouTube's categories, so the Library source has none.
            if (results != null && !suggesting && !searchingLibrary) {
                SearchFilterTabs(
                    filter = filter,
                    onFilterChange = onFilterChange,
                    availableFilters = availableFilters,
                    appleStyle = appleTabs,
                )
            }
        }

        val songColumns = songColumns()
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .graphicsLayer { alpha = answered() }
                .then(
                    if (results != null && !suggesting && !searchingLibrary) Modifier.swipesTabs(filter, availableFilters, onFilterChange) else Modifier,
                ),
            contentPadding = contentPadding.ends(),
        ) {
            if (results != null && !searchingLibrary && !suggesting && !showTypeahead) {
                // Keyed by place, so a new letter changes the words in place.
                itemsIndexed(
                    predictions,
                    key = { index, _ -> "predicted:$index" },
                    contentType = { _, _ -> "prediction" },
                ) { _, term ->
                    PredictedSearchRow(term = term, typed = query) {
                        onSuggestionClick(term)
                        focusManager.clearFocus()
                    }
                }
            }
            when {
                searchingLibrary -> librarySearchResults(
                    query = query.trim(),
                    results = libraryResults,
                    currentSong = currentSong,
                    isPlaying = isPlaying,
                    onSongClick = onLibrarySongClick,
                    onSongLongPress = onSongLongPress,
                    onSongSwipe = onSongSwipe,
                    songColumns = songColumns,
                )
                suggesting || showTypeahead -> {
                    if (suggesting) searchSuggestions(
                        suggestions = suggestions,
                        // Picking one is done typing, so the keyboard comes down
                        // with it and the results get the whole screen.
                        onClick = { term ->
                            onSuggestionClick(term)
                            focusManager.clearFocus()
                        },
                        onFill = onQueryChange,
                    )
                    if (showTypeahead) {
                        searchTypeaheadDropdown(
                            typeaheadResults = typeaheadResults,
                            onSongClick = { song -> onTopResultPlay(song) },
                            onSongLongPress = onTypeaheadLongPress,
                            onBrowseClick = { item ->
                                onBrowseClick(item)
                            },
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                        )
                    }
                }
                results == null -> {
                    if (searching) {
                        // Apple's page, once the field is tapped: recently
                        // searched, with a Clear at the heading. No recently
                        // played rows and no second list under it.
                        if (history.isNotEmpty()) {
                            recentSearches(
                                history = history,
                                currentSong = currentSong,
                                isPlaying = isPlaying,
                                onClick = onHistoryClick,
                                onRemove = onHistoryRemove,
                                onMore = onHistoryMore,
                                onClear = onHistoryClear,
                                motionMode = motionMode,
                            )
                        }
                        if (history.isEmpty()) {
                            item { MessageState(stringResource(Res.string.search_empty)) }
                        }
                    }
                    if (!searching && genres.isNotEmpty()) {
                        itemsIndexed(
                            items = genres.chunked(genreColumns),
                            key = { index, row -> "genre-row:$index:${row.first().id}" },
                        ) { index, row ->
                            GenreGridRow(row = row, columns = genreColumns, first = index == 0, onGenreClick = onGenreClick)
                        }
                    }
                    if (genres.isEmpty() && !searching) {
                        item { MessageState(stringResource(Res.string.search_empty)) }
                    }
                }
                results is UiState.Loading && keptRows.isNotEmpty() -> searchTypeaheadDropdown(
                    typeaheadResults = keptRows,
                    onSongClick = { song -> onTopResultPlay(song) },
                    onSongLongPress = onTypeaheadLongPress,
                    onBrowseClick = onBrowseClick,
                    currentSong = currentSong,
                    isPlaying = isPlaying,
                )
                results is UiState.Loading -> songListSkeleton(circular = filter == SearchFilter.ARTISTS)
                results is UiState.Error -> item {
                    // Nothing went wrong when there is nothing of that name.
                    MessageState(
                        message = results.message,
                        actionLabel = stringResource(Res.string.retry).takeIf { results.message != noResultsText },
                        onAction = onSubmit,
                    )
                }
                // An answer with nothing in it: say so, not an empty page.
                results is UiState.Success && results.data.isEmpty() && topResults.isEmpty() && noResultsText != null ->
                    item { MessageState(noResultsText) }
                results is UiState.Success -> {
                    val tracks = presentation.tracks
                    val topResult = presentation.topResult
                    if (correctedQuery != null) {
                        item(key = "search:corrected:$correctedQuery") {
                            Column(
                                modifier = Modifier.padding(
                                    start = PAGE_GUTTER,
                                    end = PAGE_GUTTER,
                                    top = 8.dp,
                                    bottom = 4.dp,
                                ),
                            ) {
                                val showingResultsFor = stringResource(Res.string.search_showing_results_for)
                                Text(
                                    text = buildAnnotatedString {
                                        append(showingResultsFor)
                                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Color.White)) {
                                            append(correctedQuery)
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                    color = Color.White.copy(alpha = 0.6f),
                                )
                                Text(
                                    text = stringResource(Res.string.search_instead_for, query.trim()),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .clickable { onSearchInstead(query.trim()) },
                                )
                            }
                        }
                    }
                    if (filter == SearchFilter.ALL && topResult != null) {
                        item(key = "search:top-result:${topResult.song.videoId}") {
                            TopResultCard(
                                song = topResult.song,
                                onPlay = { onTopResultPlay(topResult.song) },
                                onPlaylist = { onTopResultPlaylist(topResult.song) },
                                onLongPress = { onSongLongPress(topResult.song) },
                            )
                        }
                    }
                    presentation.sections.forEach { section ->
                        // The tab says it already.
                        section.title?.takeIf { presentation.sections.size > 1 }?.let { title ->
                            item(key = "search-section:$title") {
                                Text(
                                    text = appleTitle(title),
                                    modifier = Modifier.padding(
                                        start = PAGE_GUTTER,
                                        end = PAGE_GUTTER,
                                        top = 16.dp,
                                        bottom = 6.dp,
                                    ),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontSize = AppleTokens.SectionTitleSize,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        itemsInColumns(
                            items = section.rows,
                            columns = songColumns,
                            // Top Results repeats a row that also sits in its
                            // own section, so the section is part of the key.
                            key = { index, row ->
                                val scope = section.title ?: ""
                                when (row) {
                                    is SearchResult.TopTrack -> "$scope:top_${row.song.videoId}_$index"
                                    is SearchResult.Track -> "$scope:track_${row.song.videoId}_$index"
                                    is SearchResult.Browse -> "$scope:browse_${row.item.browseId}_$index"
                                }
                            },
                            contentType = { _, row -> row.lazyContentType() },
                        ) { _, row, last ->
                            // Only a list of several kinds says what each row is.
                            val mixed = section.title == "Top Results" || section.title == "More"
                            when (row) {
                                is SearchResult.TopTrack -> Unit
                                is SearchResult.Track -> SongRow(
                                    song = row.song,
                                    onClick = {
                                        // The row tapped, not another edition with the same name.
                                        val at = tracks.indexOfFirst { it.videoId == row.song.videoId }
                                            .takeIf { it >= 0 } ?: tracks.indexOfFirst { it.isSameTrackAs(row.song) }
                                        onSongClick(tracks, at.coerceAtLeast(0))
                                    },
                                    onLongPress = { onSongLongPress(row.song) },
                                    // A swipe goes to the next tab here, as in Apple's search.
                                    isCurrent = row.song.isPlayingAmong(tracks, currentSong),
                                    isPlaying = isPlaying && row.song.isPlayingAmong(tracks, currentSong),
                                    searchPlayingStyle = true,
                                    activeTint = PlayingAccent,
                                    titleStyle = searchRowTitle(),
                                    subtitleStyle = searchRowDetail(),
                                    artSize = SEARCH_ART,
                                    artGap = SEARCH_ART_GAP,
                                    artCorner = SEARCH_ART_CORNER,
                                    rowVerticalPadding = SEARCH_ROW_PADDING,
                                    showDuration = false,
                                    kind = "Song".takeIf { mixed },
                                )
                                is SearchResult.Browse -> BrowseRow(
                                    item = row.item,
                                    showKind = mixed,
                                    onClick = { onBrowseClick(row.item) },
                                    onLongPress = onBrowseLongPress?.let { { it(row.item) } },
                                )
                            }
                            if (!last) SearchRowDivider()
                        }
                    }
                    if (loadingMore) {
                        songListSkeleton(
                            count = 3,
                            keyPrefix = "skeleton:search:more",
                            circular = filter == SearchFilter.ARTISTS,
                        )
                    }
                }
            }
        }
    }
}

internal data class SearchSection(val title: String?, val rows: List<SearchResult>)

internal data class SearchPresentation(
    val tracks: List<Song>,
    val topResult: SearchResult.TopTrack?,
    val sections: List<SearchSection>,
)

/**
 * Everything the result list needs from one snapshot, partitioned in one pass.
 * The unfiltered page is useful only when its mixed result types are readable at a glance.
 */
private const val APPLE_MUSIC_VIDEO_PREFIX = "apple:mv:"

/**
 * The one row named exactly what was typed, in the order Apple weighs them:
 * the song of that name first, then a playlist, album or station, and an
 * artist last — a query that is a song title also matches the tribute acts
 * named after it, and those are never what was meant; an artist whose songs
 * the search found is, and comes first. Each kind keeps the
 * catalogue's own ranking, so the first match of a kind is its best one.
 * Nothing is promoted when the promoted song at the top already is that match.
 */
internal fun exactTopResult(
    rows: List<SearchResult>,
    topResult: SearchResult.TopTrack?,
    query: String,
): SearchResult? {
    val key = searchMatchKey(query)
    if (key.isEmpty()) return null
    if (topResult != null && searchMatchKey(topResult.song.title) == key) return null
    val named = rows.filterIsInstance<SearchResult.Browse>().filter {
        it.item.type != BrowseType.PODCAST && searchMatchKey(it.item.title) == key
    }
    // Most of the songs found are theirs: "Coldplay" is the band, not somebody's album of that name (2026-12-30).
    named.firstOrNull { it.item.type == BrowseType.ARTIST }?.let { artist ->
        val songs = rows.filterIsInstance<SearchResult.Track>().take(SONGS_ASKED)
        if (songs.count { key in searchMatchKey(it.song.artist) } * 2 > songs.size) return artist
    }
    rows.firstOrNull { it is SearchResult.Track && searchMatchKey(it.song.title) == key }?.let { return it }
    return named.firstOrNull { it.item.type != BrowseType.ARTIST } ?: named.firstOrNull()
}

/** The songs asked whose they are. */
private const val SONGS_ASKED = 6

/** Case, accents' spacing and punctuation do not decide whether a title is what was typed. */
internal fun searchMatchKey(text: String): String =
    text.lowercase().filter { it.isLetterOrDigit() || it.isWhitespace() }.trim().replace(Regex("\\s+"), " ")
private const val APPLE_STATION_PREFIX = "apple:station:"
private const val APPLE_CURATOR_PREFIX = "apple:curator:"
private const val APPLE_MULTIROOM_PREFIX = "apple:multiroom:"
private const val APPLE_VIDEO_EXTRA_PREFIX = "apple:videoextra:"

internal fun searchPresentation(
    rows: List<SearchResult>,
    filter: SearchFilter,
    query: String = "",
    /** The source's own Top Results for this query, best first, of any kind. */
    topResults: List<SearchResult> = emptyList(),
    sectionOrder: List<String> = emptyList(),
): SearchPresentation {
    val tracks = mutableListOf<Song>()
    var topResult: SearchResult.TopTrack? = null
    val songs = mutableListOf<SearchResult>()
    val artists = mutableListOf<SearchResult>()
    val albums = mutableListOf<SearchResult>()
    val playlists = mutableListOf<SearchResult>()
    val videos = mutableListOf<SearchResult>()
    val stations = mutableListOf<SearchResult>()
    val curators = mutableListOf<SearchResult>()
    val categories = mutableListOf<SearchResult>()
    val videoExtras = mutableListOf<SearchResult>()
    val more = mutableListOf<SearchResult>()
    rows.forEach { row ->
        when (row) {
            is SearchResult.TopTrack -> {
                tracks += row.song
                if (topResult == null) topResult = row
            }
            is SearchResult.Track -> {
                tracks += row.song
                songs += row
            }
            is SearchResult.Browse -> when {
                row.item.type == BrowseType.ARTIST -> artists += row
                row.item.type == BrowseType.ALBUM -> albums += row
                row.item.type == BrowseType.PLAYLIST -> playlists += row
                // Apple's mixed All page keeps each catalogue kind in its own
                // section. The addon tags them by the page prefix they open,
                // because they all arrive as the same BrowseItem type.
                row.item.browseId.startsWith(APPLE_MUSIC_VIDEO_PREFIX) -> videos += row
                row.item.browseId.startsWith(APPLE_STATION_PREFIX) -> stations += row
                row.item.browseId.startsWith(APPLE_CURATOR_PREFIX) -> curators += row
                row.item.browseId.startsWith(APPLE_MULTIROOM_PREFIX) -> categories += row
                row.item.browseId.startsWith(APPLE_VIDEO_EXTRA_PREFIX) -> videoExtras += row
                row.item.type == BrowseType.PODCAST -> Unit
                else -> more += row
            }
        }
    }
    val sections = if (filter == SearchFilter.ALL) {
        // Apple's All page: Top Results (Apple's own mix of the best rows of
        // every kind, in Apple's order), then each kind in a fixed order:
        // Songs, Albums, Artists, Playlists and the rest.
        listOf(
            SearchSection("Songs", songs),
            SearchSection("Albums", albums),
            SearchSection("Artists", artists),
            SearchSection("Playlists", playlists),
            SearchSection("Music Videos", videos),
            SearchSection("Stations", stations),
            SearchSection("Curators", curators),
            SearchSection("Categories", categories),
            SearchSection("Video Extras", videoExtras),
            SearchSection("More", more),
        ).filter { it.rows.isNotEmpty() }
            .let { fixed ->
                // Apple orders the sections per query ("pip station": Stations
                // before Songs). Sections it names come in its order; the rest
                // keep theirs after them.
                if (sectionOrder.isEmpty()) return@let fixed
                val keyOf = mapOf(
                    "Songs" to "songs", "Albums" to "albums", "Artists" to "artists",
                    "Playlists" to "playlists", "Music Videos" to "music-videos",
                    "Stations" to "stations", "Curators" to "curators",
                )
                fixed.sortedBy { section ->
                    sectionOrder.indexOf(keyOf[section.title]).let { if (it < 0) Int.MAX_VALUE else it }
                }
            }
            .let { catalogue ->
            // Apple leads the All page with what you typed: a playlist, album,
            // artist or station named exactly that comes first, whatever its
            // kind, instead of waiting below every artist row. It also stays
            // in its own section, as it does in Apple Music.
            if (topResults.isNotEmpty()) {
                // Apple's own Top Results lead the page. A song in it that the
                // song list does not hold joins the play queue, so tapping it
                // plays that song rather than whatever sits first.
                topResults.forEach { row ->
                    if (row is SearchResult.Track && tracks.none { it.videoId == row.song.videoId }) tracks += row.song
                }
                return@let listOf(SearchSection("Top Results", mixedResults(topResults, catalogue)))
            }
            val exact = exactTopResult(rows, topResult, query)
            if (exact == null) catalogue else listOf(SearchSection("Top Results", listOf(exact))) + catalogue
        }
    } else {
        listOf(SearchSection(null, rows))
    }
    return SearchPresentation(tracks = tracks, topResult = topResult, sections = sections)
}

/**
 * Apple's Top Results are one list of every kind. Its own rows lead; after them the rest of each kind in turn,
 * three songs to one of the others, so that nothing found is missing from the page.
 */
private fun mixedResults(top: List<SearchResult>, sections: List<SearchSection>): List<SearchResult> {
    fun SearchResult.id() = when (this) {
        is SearchResult.TopTrack -> song.videoId
        is SearchResult.Track -> song.videoId
        is SearchResult.Browse -> item.browseId
    }
    val seen = top.mapTo(HashSet()) { it.id() }
    val rest = sections.map { section -> section.title to section.rows.filter { it.id() !in seen }.toMutableList() }
    return buildList {
        addAll(top)
        while (rest.any { it.second.isNotEmpty() }) {
            rest.forEach { (kind, rows) ->
                repeat(if (kind == "Songs") 3 else 1) { if (rows.isNotEmpty()) rows.removeAt(0).let { if (seen.add(it.id())) add(it) } }
            }
        }
    }
}

/**
 * The Library source's page: the Local Music folder's tracks that match, as
 * plain song rows. An artist or album hit needs no row of its own — every
 * track under that name matches too, so they are already here.
 */
/**
 * Whether this row is the song playing. When the exact recording is in [rows]
 * only it is marked: a search lists several editions under one name.
 */
private fun Song.isPlayingAmong(rows: List<Song>, current: Song?): Boolean =
    if (current != null && rows.any { it.videoId == current.videoId }) videoId == current.videoId
    else isSameTrackAs(current)

private fun LazyListScope.librarySearchResults(
    query: String,
    results: UiState<List<Song>>?,
    currentSong: Song?,
    isPlaying: Boolean,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    songColumns: Int,
) {
    when (results) {
        null -> item(key = "library:empty") {
            MessageState(stringResource(Res.string.search_library_empty))
        }
        UiState.Loading -> songListSkeleton(keyPrefix = "skeleton:search:library")
        is UiState.Error -> item(key = "library:error") { MessageState(results.message) }
        is UiState.Success -> if (results.data.isEmpty()) {
            item(key = "library:no-match") {
                MessageState(stringResource(Res.string.search_library_no_results, query))
            }
        } else {
            val tracks = results.data
            itemsInColumns(
                tracks,
                songColumns,
                key = { index, song -> "library_${song.videoId}_$index" },
                contentType = { _, _ -> LazyContent.SONG_ROW },
            ) { index, song, last ->
                SongRow(
                    song = song,
                    onClick = { onSongClick(tracks, index) },
                    onLongPress = { onSongLongPress(song) },
                    onSwipeToQueue = { onSongSwipe(song) },
                    isCurrent = song.isSameTrackAs(currentSong),
                    isPlaying = isPlaying && song.isSameTrackAs(currentSong),
                    searchPlayingStyle = true,
                    activeTint = PlayingAccent,
                )
                if (!last) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }
    }
}

/** The All response carries its highest-confidence music hit as a promoted card. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopResultCard(
    song: Song,
    onPlay: () -> Unit,
    onPlaylist: () -> Unit,
    onLongPress: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 18.dp, bottom = 8.dp)
            .longPressMenuClickable(onClick = onPlay, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        Text(
            text = appleTitle("Top Results"),
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = AppleTokens.SectionTitleSize,
                fontWeight = FontWeight.Bold,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = song.thumbnailUrl?.artworkAt(ROW_ART_PX),
                contentDescription = null,
                modifier = Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            RowMoreButton(
                onClick = onLongPress,
                tint = MaterialTheme.colorScheme.onSurface,
                iconSize = 24.dp,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onPlay,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.play))
            }
            OutlinedButton(
                onClick = onPlaylist,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            ) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.playlist_action))
            }
        }
    }
}

/**
 * What YouTube would complete the half-typed query to, in place of the results
 * while it is being typed.
 *
 * The first row is the text as typed, put there by the view model rather than
 * taken from YouTube's answer, so running exactly what was asked for is always
 * the nearest row to the keyboard rather than something the thumb has to aim
 * past.
 */
private fun LazyListScope.searchSuggestions(
    suggestions: List<String>,
    onClick: (String) -> Unit,
    onFill: (String) -> Unit,
) {
    // This is a list-level inset rather than padding hidden inside the first
    // row. It keeps the gap under the field stable even when that row changes
    // its text or icon treatment.
    item(key = "suggestions:top-inset") { Spacer(Modifier.height(8.dp)) }
    // Skip the echo of the typed text (element 0) — it's already visible in
    // the search field itself — and cap at N so the list stays compact above
    // the playable-media cards.
    itemsIndexed(
        suggestions.drop(1).take(3),
        key = { _, term -> "suggest:$term" },
        contentType = { _, _ -> "suggestion" },
    ) { _, term ->
        SuggestionRow(
            term = term,
            isQueryAction = false,
            onFill = { onFill(term) },
            onClick = { onClick(term) },
        )
    }
}

/**
 * One of Apple's predicted searches: what was typed in white, the rest of the
 * prediction in grey, a hairline under it (Apple Music for Android, from the
 * user's screenshot of 2026-12-16).
 */
@Composable
private fun PredictedSearchRow(term: String, typed: String, onClick: () -> Unit) {
    val match = typed.trim()
    val known = if (match.isNotEmpty() && term.startsWith(match, ignoreCase = true)) match.length else 0
    val strong = MaterialTheme.colorScheme.onBackground
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = PAGE_GUTTER, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = strong,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = strong)) { append(term.take(known)) }
                    append(term.drop(known))
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = PAGE_GUTTER),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

/**
 * One typeahead row: tap the text to search it, or the arrow to put it in the
 * field and carry on typing — the pair YouTube, Google and every mobile
 * keyboard's own suggestion strip use, and the reason a longer completion
 * isn't a dead end when it's only nearly right.
 */
@Composable
private fun SuggestionRow(
    term: String,
    isQueryAction: Boolean,
    onFill: (() -> Unit)?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(
                start = PAGE_GUTTER,
                end = 8.dp,
                top = 6.dp,
                bottom = 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            // The first row is the deliberate action to search the exact text
            // in the field, not a server-provided completion. Naming it makes
            // the otherwise duplicated wording read as intentional.
            text = if (isQueryAction) """${stringResource(Res.string.search)} "$term"""" else term,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onFill != null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.NorthWest,
                    contentDescription = stringResource(Res.string.recent_search_edit, term),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            // Match the arrow button's full touch target, not only its width.
            // A width-only spacer made the first row shorter than the ones
            // below, so its vertical rhythm looked visibly uneven.
            Spacer(Modifier.size(40.dp))
        }
    }
}

/**
 * Hybrid dropdown shown beneath text suggestions while typing: a horizontal
 * divider, then live media rows (cover art + title + subtitle) that play on
 * tap and open the song menu on long-press.
 */
private fun LazyListScope.searchTypeaheadDropdown(
    typeaheadResults: List<SearchResult>,
    onSongClick: (Song) -> Unit,
    onSongLongPress: ((Song) -> Unit)?,
    onBrowseClick: (BrowseItem) -> Unit,
    currentSong: Song?,
    isPlaying: Boolean,
) {
    items(typeaheadResults, key = { result ->
        when (result) {
            is SearchResult.Track -> "ta:track:${result.song.videoId}"
            is SearchResult.Browse -> "ta:browse:${result.item.browseId}"
            is SearchResult.TopTrack -> "ta:top:${result.song.videoId}"
        }
    }, contentType = { it.lazyContentType() }) { result ->
        when (result) {
            is SearchResult.Track -> TypeaheadSongRow(
                song = result.song,
                onClick = { onSongClick(result.song) },
                onLongPress = onSongLongPress?.let { { it(result.song) } },
                isCurrent = result.song.isSameTrackAs(currentSong),
                isPlaying = isPlaying && result.song.isSameTrackAs(currentSong),
            )
            is SearchResult.Browse -> {
                SearchRowDivider()
                BrowseRow(
                    item = result.item,
                    showKind = true,
                    onClick = { onBrowseClick(result.item) },
                    onLongPress = onSongLongPress?.let { { /* browse long-press not applicable */ } },
                )
            }
            is SearchResult.TopTrack -> TypeaheadSongRow(
                song = result.song,
                onClick = { onSongClick(result.song) },
                onLongPress = onSongLongPress?.let { { it(result.song) } },
                isCurrent = result.song.isSameTrackAs(currentSong),
                isPlaying = isPlaying && result.song.isSameTrackAs(currentSong),
            )
        }
    }
}

/**
 * A single media row inside the typeahead dropdown: 52dp cover art, title,
 * and artist/album subtitle. Tap plays the track; long-press opens the menu.
 */
@Composable
private fun TypeaheadSongRow(
    song: Song,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
) {
    SearchRowDivider()
    SongRow(
        song = song,
        onClick = onClick,
        onLongPress = onLongPress,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        searchPlayingStyle = true,
        activeTint = PlayingAccent,
        titleStyle = searchRowTitle(),
        subtitleStyle = searchRowDetail(),
        artSize = SEARCH_ART,
        artGap = SEARCH_ART_GAP,
        artCorner = SEARCH_ART_CORNER,
        rowVerticalPadding = SEARCH_ROW_PADDING,
        showDuration = false,
        kind = "Song",
    )
}

// Apple's search row (search_list_a.xml, and the user's recording of its app):
// a 56dp cover, 10dp around it and before the text, a 17sp title over a 13sp
// line, and a hairline from the cover's edge to the end of the screen.
private val SEARCH_ART = 56.dp
private val SEARCH_ART_GAP = 10.dp
private val SEARCH_ART_CORNER = 5.dp
private val SEARCH_ROW_PADDING = 10.dp

@Composable
private fun searchRowTitle() = MaterialTheme.typography.titleMedium.copy(
    fontSize = 17.sp,
    lineHeight = 22.sp,
    fontWeight = FontWeight.Normal,
)

@Composable
private fun searchRowDetail() = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp)

@Composable
private fun SearchRowDivider() = HorizontalDivider(
    modifier = Modifier.padding(start = PAGE_GUTTER),
    thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.outline,
)

/**
 * What was searched for before, shown in place of the results while the field
 * is empty — the same spot Spotify and Apple Music put it, and the reason the
 * blank search page isn't just a sentence any more.
 */
private fun LazyListScope.recentSearches(
    history: List<SearchHistoryEntity>,
    currentSong: Song?,
    isPlaying: Boolean,
    onClick: (SearchHistoryEntity) -> Unit,
    onRemove: (String) -> Unit,
    onMore: ((SearchHistoryEntity) -> Unit)?,
    onClear: () -> Unit,
    motionMode: MotionMode,
) {
    item(key = "recent:header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PAGE_GUTTER, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.recent_searches),
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(Res.string.clear),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    // The word ends at the page edge, as Apple's does.
                    .hangIntoGutter(10.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .clickable(onClick = onClear)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
    items(history, key = { "recent:${it.id}" }, contentType = { "recent-search" }) { entity ->
        RecentSearchEntityRow(
            entity = entity,
            isCurrent = entity.entityType == EntityType.TRACK && entity.id == currentSong?.videoId,
            isPlaying = isPlaying,
            onClick = { onClick(entity) },
            onRemove = { onRemove(entity.id) },
            onMore = onMore?.let { { it(entity) } },
            modifier = if (motionMode == MotionMode.OFF) {
                Modifier
            } else {
                Modifier.animateItem(
                    fadeInSpec = null,
                    fadeOutSpec = null,
                    placementSpec = AppMotion.tween(motionMode),
                )
            },
        )
    }
}

/**
 * One searched thing, as Apple's Recently Searched draws it: cover, title, and
 * what it is with whose it is. See [SearchScreen]'s `onHistoryMore` for how a
 * row is removed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecentSearchEntityRow(
    entity: SearchHistoryEntity,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    onMore: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (onMore == null) {
        Column(modifier) {
            SearchRowDivider()
            RecentSearchEntityContent(entity, isCurrent, isPlaying, onClick, onMore = null, onRemove = onRemove)
        }
        return
    }
    val swipe = rememberSwipeToDismissBoxState(positionalThreshold = { distance -> distance * 0.4f })
    LaunchedEffect(swipe.currentValue) {
        if (swipe.currentValue == SwipeToDismissBoxValue.EndToStart) onRemove()
    }
    Column(modifier) {
        SearchRowDivider()
        SwipeToDismissBox(
            state = swipe,
            enableDismissFromStartToEnd = false,
            backgroundContent = {
                // Only while the row is being pulled aside: the rows have no
                // background of their own to hide it.
                if (swipe.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                    Box(
                        Modifier.fillMaxSize().padding(end = PAGE_GUTTER),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(Res.string.recent_search_remove, entity.title),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            },
        ) {
            RecentSearchEntityContent(entity, isCurrent, isPlaying, onClick, onMore = onMore, onRemove = null)
        }
    }
}

/** A row of searched words: a line of text with room to tap. */
private val WORDS_ROW_HEIGHT = 44.dp

@Composable
private fun RecentSearchEntityContent(
    entity: SearchHistoryEntity,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onMore: (() -> Unit)?,
    onRemove: (() -> Unit)?,
) {
    val words = entity.entityType == EntityType.QUERY || entity.id.startsWith("q:")
    val song = !words && !entity.opensPage && entity.entityType == EntityType.TRACK
    val menu = onMore?.takeIf { song }
    // Searched words are one line beside the glass; the glass says the rest.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(onClick = onClick, onLongClick = menu)
            .contextClick(menu)
            .padding(horizontal = PAGE_GUTTER, vertical = if (words) 0.dp else SEARCH_ROW_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = SEARCH_ART, height = if (words) WORDS_ROW_HEIGHT else SEARCH_ART)) {
            if (words) {
                // Words that were searched have no cover of their own.
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center).size(22.dp),
                )
            } else {
                val shape = if (entity.entityType == EntityType.ARTIST) {
                    CircleShape
                } else {
                    RoundedCornerShape(SEARCH_ART_CORNER)
                }
                AsyncImage(
                    // The size the result row drew: already on the phone.
                    model = entity.artworkUrl.artworkAt(ROW_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .clip(shape)
                        .thumbnailBorder(shape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
            if (isCurrent && isPlaying) {
                SearchPlayingBars(Modifier.align(Alignment.Center))
            }
        }
        Spacer(Modifier.width(SEARCH_ART_GAP))
        Column(Modifier.weight(1f)) {
            ExplicitTitleText(
                text = entity.title,
                explicit = entity.explicit,
                style = searchRowTitle(),
                color = if (isCurrent) PlayingAccent else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!words) Spacer(Modifier.height(2.dp))
            if (!words) Text(
                // A page's own line already says what it is ("Category").
                text = if (entity.opensPage && entity.subtitle.isNotBlank()) entity.subtitle else shownKindLine(
                    when {
                        song -> "Song"
                        else -> entity.entityType.name.lowercase(Locale.ROOT)
                            .replaceFirstChar { it.uppercase(Locale.ROOT) }
                    },
                    entity.subtitle,
                ),
                style = searchRowDetail(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (menu != null) RowMoreButton(onClick = menu)
        if (onRemove != null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(Res.string.recent_search_remove, entity.title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
/** The same thing as a card, whose page is made ready while it is on the screen. */
private fun BrowseItem.asCard() = ShelfItem(
    title = title, subtitle = subtitle, thumbnailUrl = thumbnailUrl, videoId = null, browseId = browseId,
)

@Composable
private fun BrowseRow(
    item: BrowseItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    /** Beside rows of other kinds: "Album • The Weeknd". */
    showKind: Boolean = false,
) {
    // Apple's video results are landscape lockups, not square album rows.
    val video = item.browseId.startsWith("apple:mv:") ||
        item.browseId.startsWith("apple:videoextra:")
    val shape = if (item.type == BrowseType.ARTIST) CircleShape else RoundedCornerShape(SEARCH_ART_CORNER)
    val subtitle = when {
        item.browseId.startsWith("apple:videoextra:") && item.subtitle.isNotBlank() ->
            appleTitle("Video Extras") + " • ${item.subtitle}"
        item.browseId.startsWith("apple:mv:") && item.subtitle.isNotBlank() ->
            appleTitle("Music Video") + " • ${item.subtitle}"
        else -> {
            val kind = item.type.takeIf { it != BrowseType.OTHER }?.name
                ?.lowercase(Locale.ROOT)?.replaceFirstChar { it.uppercase(Locale.ROOT) }
            if (showKind || item.subtitle.isBlank()) shownKindLine(kind, item.subtitle) else item.subtitle
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress, ahead = remember(item) { item.asCard() })
            .contextClick(onLongPress)
            .padding(horizontal = PAGE_GUTTER, vertical = SEARCH_ROW_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = item.thumbnailUrl.artworkAt(ROW_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .then(
                    if (video) {
                        Modifier
                            .width(112.dp)
                            .aspectRatio(16f / 9f)
                    } else {
                        Modifier.size(SEARCH_ART)
                    },
                )
                .clip(shape)
                .thumbnailBorder(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(SEARCH_ART_GAP))
        Column(Modifier.weight(1f)) {
            ExplicitTitleText(
                text = item.title,
                explicit = item.isExplicit,
                style = searchRowTitle(),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = searchRowDetail(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Filter pills rather than a tab row: squarish rounded rectangles, the selected
 * one inverted. They scroll horizontally so a long label set never squeezes the
 * text, and the gutter padding sits inside the scroll so it scrolls with them.
 */
@Composable
private fun SearchFilterTabs(
    filter: SearchFilter,
    onFilterChange: (SearchFilter) -> Unit,
    availableFilters: List<SearchFilter> = SearchFilter.entries,
    appleStyle: Boolean = false,
) {
    val haptics = rememberHaptics()
    if (appleStyle) {
        // content_layout_search2_results: a scrollable 15sp tab strip with a
        // 2dp pink indicator, not the pill row used by the other sources.
        val places = remember { PillPlaces() }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .verticalShelfPassThrough()
                .slidingLine(places, availableFilters.indexOf(filter).coerceAtLeast(0), MaterialTheme.colorScheme.primary, 2.dp)
                .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            availableFilters.forEachIndexed { index, entry ->
                val selected = entry == filter
                val label = appleTitle(if (entry == SearchFilter.ALL) "Top Results" else entry.label)
                Column(
                    modifier = Modifier
                        .clickable {
                            if (!selected) haptics.play(Haptic.Select)
                            onFilterChange(entry)
                        }
                        .padding(bottom = 4.dp)
                        .pillPlace(places, index),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val ink by animateColorAsState(
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        tween(180),
                        label = "searchTab",
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = AppleTokens.SubheadSize,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        ),
                        color = ink,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .verticalShelfPassThrough()
            .padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        availableFilters.forEach { entry ->
            val selected = entry == filter
            Box(
                modifier = Modifier
                    .clip(FILTER_PILL_SHAPE)
                    .background(
                        if (selected) MaterialTheme.colorScheme.onBackground
                        else MaterialTheme.colorScheme.surfaceVariant,
                    )
                    // Only the pill that isn't already selected has anything to
                    // report — re-tapping the current filter changes nothing, so
                    // buzzing for it would be feedback for a no-op.
                    .clickable {
                        if (!selected) haptics.play(Haptic.Select)
                        onFilterChange(entry)
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = appleTitle(entry.label),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.background
                    else MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Rounded, but well short of a capsule — the corner reads as a cut, not a curve. */
private val FILTER_PILL_SHAPE = RoundedCornerShape(12.dp)

/** Tracks and browse results draw differently, so a slot is only reused within its kind. */
private fun SearchResult.lazyContentType(): String = when (this) {
    is SearchResult.TopTrack -> "top-result"
    is SearchResult.Track -> LazyContent.SONG_ROW
    is SearchResult.Browse -> LazyContent.BROWSE_ROW
}


/**
 * Apple's genre wall: two across, the way Apple's own search page opens.
 *
 * Artwork comes from the addon where it has any. A genre without art gets a
 * stable gradient of its own rather than a hole, so the wall is whole.
 */
@Composable
private fun GenreGridRow(row: List<GenreTile>, columns: Int, first: Boolean, onGenreClick: (GenreTile) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER)
            .padding(top = if (first) GENRE_WALL_TOP else 0.dp, bottom = GENRE_GAP),
    ) {
        row.forEachIndexed { index, genre ->
            GenreCard(
                genre = genre,
                modifier = Modifier.weight(1f),
                onClick = { onGenreClick(genre) },
            )
            if (index != row.lastIndex) Spacer(Modifier.width(GENRE_GAP))
        }
        // Each empty place with the gap before it, or the last row's tiles were wider than the others.
        repeat(columns - row.size) {
            Spacer(Modifier.width(GENRE_GAP))
            Spacer(Modifier.weight(1f))
        }
    }
}

/** Between the tiles, and from the search field to the first of them (18 dp with the field's own 4), measured on Apple's page. */
private val GENRE_GAP = 12.dp
private val GENRE_WALL_TOP = 14.dp

@Composable
private fun GenreCard(genre: GenreTile, modifier: Modifier, onClick: () -> Unit) {
    val art = genre.artworkUrl
    Box(
        modifier = modifier
            .aspectRatio(AppleTokens.SearchTileAspect)
            .tileClickable(RoundedCornerShape(AppleTokens.CornerMedium), onClick)
            // A tile from the first moment: with nothing under a picture that was still on its way, a black hole stood in the
            // wall with a name in it (2026-12-29).
            .then(
                if (art.isNullOrBlank()) Modifier.background(genreBrush(genre.name))
                else Modifier.background(Color(0xFF3A3A3C)),
            ),
    ) {
        if (!art.isNullOrBlank()) {
            AsyncImage(
                model = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Apple's own tiles are one flat colour behind the name; only a gradient of ours is darkened under it.
        if (art.isNullOrBlank()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.52f)),
                        ),
                    ),
            )
        }
        Text(
            text = genre.name,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = AppleTokens.TileLabelSize,
            ),
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 10.dp, vertical = 10.dp),
        )
    }
}

/** One genre tile as the search page draws it. */
data class GenreTile(
    val name: String,
    val artworkUrl: String? = null,
    /** The curator id behind the tile, when the addon published one. */
    val id: String = "",
    /** "curator", "editorial", "playlist" or "replay". */
    val kind: String = "curator",
    /** The Apple page an editorial or playlist tile opens. */
    val url: String? = null,
)

/** Apple's tile palette, used when the addon has no artwork for a genre. */
private val GENRE_COLORS = listOf(
    Color(0xFFE8447A),
    Color(0xFF7A5CE0),
    Color(0xFF3C8CE7),
    Color(0xFF22A06B),
    Color(0xFFE07B39),
    Color(0xFFB03CE0),
    Color(0xFF2FB6C4),
    Color(0xFFD0365A),
)

private fun genreBrush(name: String): Brush {
    if (name.startsWith("Replay ")) {
        return Brush.linearGradient(
            listOf(
                Color(0xFFFFB800),
                Color(0xFFE4405F),
                Color(0xFF7A5CE0),
                Color(0xFF00C6FF),
            ),
        )
    }
    val hash = name.hashCode()
    val first = GENRE_COLORS[(hash and 0x7fffffff) % GENRE_COLORS.size]
    val second = GENRE_COLORS[((hash / 7) and 0x7fffffff) % GENRE_COLORS.size]
    return Brush.linearGradient(listOf(first, second))
}

/** A finger drawn sideways over the results goes to the tab beside; the list follows it and the new one comes after it. */
@Composable
private fun Modifier.swipesTabs(filter: SearchFilter, tabs: List<SearchFilter>, onFilterChange: (SearchFilter) -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val at = remember { Animatable(0f) }
    val there = remember { Animatable(1f) }
    val still = rememberMotionMode() == MotionMode.OFF
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val now by rememberUpdatedState(filter)
    val all by rememberUpdatedState(tabs)
    val change by rememberUpdatedState(onFilterChange)
    fun beside(way: Float): SearchFilter? = all.getOrNull(all.indexOf(now) + if (way < 0f) forward else -forward)
    return this
        .pointerInput(still) {
            val speed = VelocityTracker()
            var drawn = 0f
            fun leave() {
                val flick = speed.calculateVelocity().x
                val way = if (abs(flick) > 500.dp.toPx() && flick * drawn > 0f) flick else drawn
                val next = beside(way).takeIf { abs(drawn) > size.width * 0.28f || way == flick && abs(drawn) > 24.dp.toPx() }
                scope.launch {
                    if (next == null) return@launch run { at.animateTo(0f, spring(1f, 600f)) }
                    // It goes where the finger left it, and the new one settles in from the other side: nothing leaves
                    // through the edge of the screen (user, 2026-12-29).
                    val side = if (way < 0f) -1f else 1f
                    if (!still) {
                        launch { at.animateTo(at.value + side * 20.dp.toPx(), tween(90, easing = LinearEasing)) }
                        there.animateTo(0f, tween(90, easing = LinearEasing))
                    }
                    change(next)
                    if (still) at.snapTo(0f) else {
                        at.snapTo(-side * 36.dp.toPx())
                        launch { there.animateTo(1f, tween(200, easing = LinearOutSlowInEasing)) }
                        at.animateTo(0f, spring(1f, 500f))
                    }
                }
            }
            detectHorizontalDragGestures(
                onDragStart = { drawn = 0f; speed.resetTracking() },
                onDragEnd = ::leave,
                onDragCancel = { scope.launch { at.animateTo(0f, spring(1f, 600f)) } },
            ) { touch, by ->
                touch.consume()
                speed.addPosition(touch.uptimeMillis, touch.position)
                drawn += by
                // Nothing there: it gives a little and comes back.
                val shown = if (beside(drawn) == null) drawn * 0.2f else drawn
                scope.launch { at.snapTo(shown) }
            }
        }
        .graphicsLayer {
            translationX = at.value
            alpha *= there.value
            if (size.width > 0f) alpha *= 1f - (abs(at.value) / size.width).coerceIn(0f, 1f) * 0.7f
        }
}
