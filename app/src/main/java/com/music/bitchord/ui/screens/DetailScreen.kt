package com.music.bitchord.ui.screens

import com.music.bitchord.ui.components.ends
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.foundation.layout.wrapContentHeight
import com.music.bitchord.ui.motion.flightRest
import com.music.bitchord.ui.motion.flightCover
import com.music.bitchord.ui.motion.flightName
import com.music.bitchord.ui.motion.flightWideHead
import com.music.bitchord.ui.motion.flightHead
import com.music.bitchord.ui.components.besideMenuButton
import androidx.compose.foundation.layout.widthIn
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.onFocusChanged
import com.music.bitchord.download.Downloads
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Download
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import com.music.bitchord.ui.theme.appleLine
import com.music.bitchord.ui.theme.appleQuiet
import com.music.bitchord.ui.components.SongRowMeasure
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.heading
import com.music.bitchord.ui.components.APPLE_ALBUM_TEXT_START
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Radio
import com.music.bitchord.ui.sentencesInOrder
import com.music.bitchord.ui.inLine
import androidx.compose.ui.platform.LocalContext
import com.music.bitchord.ui.durationText
import androidx.compose.ui.draw.alpha
import com.music.bitchord.ui.appText
import androidx.compose.ui.platform.LocalConfiguration
import com.music.bitchord.ui.uiText
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.music.bitchord.ui.motion.drawerDrag
import com.music.bitchord.ui.motion.drawerPlace
import com.music.bitchord.ui.motion.rememberDrawerScroll
import com.music.bitchord.ui.components.recordHeaderPicture
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.music.bitchord.data.apple.ESSENTIAL_ALBUMS_VIEW
import com.music.bitchord.data.apple.LATEST_RELEASE_VIEW
import com.music.bitchord.ui.theme.AppleCollectionScheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.draw.drawBehind
import android.os.Build
import android.os.SystemClock
import com.music.bitchord.R
import com.music.bitchord.data.DebugLog as Log

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.music.bitchord.ui.components.AnchoredMenu
import com.music.bitchord.ui.components.ArrangePageEffects
import com.music.bitchord.ui.components.Arranging
import com.music.bitchord.ui.components.arrangeRows
import com.music.bitchord.ui.components.rememberArrangeDrag
import com.music.bitchord.ui.inOrder
import com.music.bitchord.ui.components.MenuAnchor
import com.music.bitchord.ui.components.longPressMenuClickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import com.music.bitchord.ui.components.LazyContent
import com.music.bitchord.ui.components.rememberShelfKeys
import com.music.bitchord.ui.components.uniqueKeys
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.graphics.luminance
import com.music.bitchord.data.model.LibraryState
import com.music.bitchord.data.spotify.SpotifyArtistStats
import com.music.bitchord.data.spotify.SpotifyArtistStatsProvider
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.music.bitchord.ui.components.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.music.bitchord.words.stringResource
import com.music.bitchord.words.pluralStringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import com.music.bitchord.data.canvas.AppleArtistArt
import com.music.bitchord.data.canvas.AppleArtistArtRepository
import com.music.bitchord.data.canvas.keyColors
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.data.canvas.CanvasRepository
import com.music.bitchord.data.model.AppleConcertEvent
import com.music.bitchord.data.model.AppleEditorialLink
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HEADER_ART_PX
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.settings.SongSort
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.SubscriptionState
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.data.model.isSameTrackAs
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.AppleLargeTitle
import com.music.bitchord.ui.components.DownloadedBadge
import com.music.bitchord.ui.components.ExplicitSongTitle
import com.music.bitchord.ui.components.LIBRARY_GRID_SPACING
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.NUMBERED_ROW_DIVIDER_INSET
import com.music.bitchord.ui.components.RowMoreButton
import com.music.bitchord.ui.components.ROW_DIVIDER_INSET
import com.music.bitchord.ui.components.SHELF_CARD_WIDTH
import com.music.bitchord.ui.components.SongRow
import com.music.bitchord.ui.components.SearchPlayingBars
import com.music.bitchord.ui.components.libraryGrid
import com.music.bitchord.ui.components.lightweightLiquidGlass
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.components.detailSkeleton
import com.music.bitchord.ui.components.feedSkeleton
import com.music.bitchord.ui.components.SongRowShape
import com.music.bitchord.ui.components.songListSkeleton
import com.music.bitchord.ui.components.topBarContentPadding
import com.music.bitchord.ui.components.trackColumnWidth
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.player.CanvasArtworkPlayer
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.rememberArtworkColors
import com.music.bitchord.ui.theme.ArtworkPalette
import com.music.bitchord.ui.theme.rememberArtworkPalette
import com.music.bitchord.ui.theme.appleSecondary
import com.music.bitchord.ui.theme.onArtworkPage
import com.music.bitchord.ui.theme.withAppleArtistPage
import com.music.bitchord.ui.theme.withAppleInk
import com.music.bitchord.ui.theme.withApplePageBackground
import com.music.bitchord.ui.theme.fillFlipsType
import kotlin.math.roundToInt
import java.util.Locale
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong
import kotlinx.coroutines.flow.first

private const val MAX_ARTIST_SONGS = 20
private const val SONGS_PER_COLUMN = 4
private const val ARTIST_ROW_MAX_ITEMS = 5

/** The artist photo, very slightly taller than it is wide. */
private const val ARTIST_PHOTO_RATIO = 1f

/** The same on a big screen (`header_page_h_aspect_ratio`, w600dp): square, it was all there was to see. */
private const val ARTIST_PHOTO_RATIO_BIG = 2.28f

/** Which part of a square picture a wide header shows: faces are in its upper half. */
private val WideHeaderPart = androidx.compose.ui.BiasAlignment(0f, -0.45f)

/** A release's sleeve, given a little more height than the artist photo. */
private const val SLEEVE_RATIO = 0.92f

/** Apple's wide 1.56 editorial header for an opened album or playlist. */
private const val COLLECTION_HERO_RATIO = 1.56f

private val PILL_SHAPE = RoundedCornerShape(12.dp)

/** The cover beside the title, and the room of the page's buttons, on a phone held sideways. */
private val SIDEWAYS_COVER = 150.dp
private val SIDEWAYS_BUTTONS = 170.dp

/**
 * From here on a page has Apple's header for tablets: a cover of 300 dp and everything else beside it
 * (`layout-w600dp/ep_collection_page_header`). Not a phone on its side, which is as wide but has no height for it.
 */
private val WIDE_HEADER_FROM = 600.dp
private val WIDE_HEADER_HEIGHT = 480.dp
private val WIDE_COVER = 300.dp
private val WIDE_BESIDE_FROM = 900.dp

/**
 * Where the search field sits once it is open — directly under the header,
 * which is item zero. The one place that has to know, so that opening the
 * search can carry the page up to it.
 */

/** The inset the header text and the action pills share. */
private val HEADER_GUTTER: Dp get() = PAGE_GUTTER + 8.dp

/** Extra breathing room for the editorial copy on album and artist pages. */
private val ABOUT_GUTTER: Dp get() = PAGE_GUTTER + 6.dp

/** The artist bio and everything below it: the page edge every page shares. */
private val ARTIST_CONTENT_GUTTER: Dp get() = PAGE_GUTTER

/**
 * How far past the foot of the artwork the title block is allowed to hang.
 *
 * Sat flush to the bottom of the picture it lands wherever the picture happens
 * to be busy, and on a sleeve with anything going on down there the title reads
 * as part of the artwork rather than as a caption to it. Dropped clear, it sits
 * on the blurred colour instead, which has nothing in it to compete.
 */
private val HEADER_DROP = 44.dp

/** How far the artist name/logo and everything under it sit above the usual [HEADER_DROP]. */
private val ARTIST_HEADER_LIFT = 54.dp

/** The artist action row: a large Play flanked by two smaller glass circles. */
private val ARTIST_PLAY_BUTTON = 70.dp

/** A larger share of a smaller circle than the release headers' 0.44. */
private const val ARTIST_PLAY_ICON_SCALE = 0.56f
private val ARTIST_SIDE_BUTTON = 48.dp
private val ARTIST_ACTION_GAP = 24.dp

/** The title logo's widest share of the page, and tallest share of the photo. */
private const val ARTIST_LOGO_WIDTH = 0.82f
private const val ARTIST_LOGO_MAX_HEIGHT = 0.30f

private const val LOGO_RETRIES = 2
private const val LOGO_RETRY_DELAY_MS = 800L

/**
 * Rows past which sorting and filtering move off the main thread.
 *
 * Below this the lists are short enough that the dispatch costs more than the
 * work; above it a sort on the composition thread is a visible frame drop on
 * a long playlist.
 */
private const val LARGE_LIST_THRESHOLD = 100

/**
 * How close to the end of an endless mix the next page is asked for.
 *
 * Some distance before the last row is in view, so the page is already on the
 * wire by the time the listener reaches it. The page's own [DetailPage.loadingMore]
 * guard keeps this from asking twice.
 */
private const val DETAIL_PREFETCH_DISTANCE = 5

private val CREDIT_SEPARATOR = Regex(""",\s|\s&\s|\s(?:x|and|feat\.?|ft\.?|with)\s""", RegexOption.IGNORE_CASE)

/** An EP shelf's title, matched as a whole word so "EPs" and "EP" both land. */
private val ARTIST_EP_TITLE = Regex("""\bEPs?\b""", RegexOption.IGNORE_CASE)

/** Whether this reads as several artists credited together rather than one name. */
private fun String.looksLikeCredit() = CREDIT_SEPARATOR.containsMatchIn(this)

/**
 * Album / artist / playlist page. Rendered inside the main content area
 * rather than as a sheet, so the tab bar and mini player stay visible.
 *
 * The page paints itself in the artwork's own colours — one solid tint behind
 * everything, the artwork itself across the top of it, and an accent taken off
 * the sleeve for the credit line and the Play/Shuffle pair. See
 * [rememberArtworkPalette] for how those are derived and kept legible.
 *
 * Two layers: [PageBackground] — the artwork, dissolving into the tint, and
 * nothing you can read — and the list of titles, buttons and rows over it.
 * Nothing in either is re-blurred while the page scrolls.
 */
@Composable
fun DetailScreen(
    page: DetailPage,
    currentSong: Song?,
    isPlaying: Boolean,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onSectionItemClick: (ShelfItem) -> Unit,
    /** Asks for the page again, from its error message. */
    onRetry: () -> Unit = {},
    onEditorialLinkClick: (AppleEditorialLink) -> Unit = {},
    onConcertLocation: (String) -> Unit = {},
    onConcertTicket: (String) -> Unit = {},
    onArtistClick: (String, String) -> Unit,
    onAddSuggested: (Song) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    /** Every song of this list, onto the phone. */
    onDownload: (List<Song>) -> Unit = {},
    activeShelf: HomeShelf? = null,
    onActiveShelfChange: (HomeShelf?) -> Unit = {},
    /**
     * Holding one of the album cards on an artist page — the same menu the
     * shelves on every other tab open, so a release can be queued from
     * wherever it is seen rather than only from its own page.
     */
    onSectionItemLongPress: ((ShelfItem) -> Unit)? = null,
    /**
     * The header's overflow: everything this page can do to its whole track
     * list that isn't already one of the buttons beside it — downloading it
     * among them, see [com.music.bitchord.ui.components.BrowseActionsSheet].
     * Null on the pages with no list to act on.
     */
    onMore: ((List<Song>) -> Unit)? = null,
    /**
     * Hides this act everywhere. Null on non-artist pages, where the menu item
     * has no meaning. The caller owns persistence and popping the page so the
     * same op works from the player's artist menu later.
     */
    onHideArtist: (() -> Unit)? = null,
    /** Plays the station Apple keeps for the artist; null where there is none. */
    onArtistStation: (() -> Unit)? = null,
    onShareArtist: (() -> Unit)? = null,
    /**
     * Saves this release to the account's library, or takes it out —
     * [DetailPage.library] says which way round. Null hides the control
     * entirely, which is the answer for a guest and for the pages YouTube never
     * offers to save; there is nothing to show a signed-out user here that
     * wouldn't just be refused.
     */
    onToggleLibrary: (() -> Unit)? = null,
    /**
     * Subscribes to this artist's channel, or unsubscribes —
     * [DetailPage.subscription] says which way round. The artist page's answer
     * to [onToggleLibrary], and null in the same circumstances: a guest, or a
     * page whose header never offered the button.
     */
    onToggleSubscription: (() -> Unit)? = null,
    /** Library state of releases shown as cards on this page, by browse id. */
    releaseLibrary: Map<String, LibraryState> = emptyMap(),
    onLoadReleaseLibrary: ((String) -> Unit)? = null,
    /** Null where saving isn't offered — a guest. */
    onToggleReleaseLibrary: ((String) -> Unit)? = null,
    /**
     * How the track list is ordered — the release's own running order by
     * default, or alphabetical. Owned by the caller rather than this page
     * because the control for it lives in the top bar, alongside the account
     * photo, not in this header.
     */
    songSort: SongSort = SongSort.DEFAULT,
    /**
     * Whether this playlist keeps itself downloaded: songs added to it are
     * fetched by themselves, and a song deleted by hand stays deleted.
     *
     * Null on everything that is not a downloaded playlist, which is what
     * hides the switch. Non-null on both the playlist's catalogue page and the
     * downloaded copy's page, so the answer is where the tracks are either way.
     */
    autoDownloadSongs: Boolean? = null,
    /** Flips [autoDownloadSongs]. Null in the same places it is. */
    onToggleAutoDownloadSongs: (() -> Unit)? = null,
    /**
     * Asks for the next page of an endless mix — a Super Mix, an artist radio.
     *
     * Those pages have no last one, so the list grows as the listener reaches
     * its end rather than being fetched to the end in the background. Null on
     * the pages whose tracks are all there already.
     */
    onLoadMore: (() -> Unit)? = null,
    /** Library › Local's "+": choose folders on the phone to add as playlists. */
    onAddLocalFolders: (() -> Unit)? = null,
    /** Playlists: opens another service's playlists in this page's place. */
    onPlaylistProvider: ((String) -> Unit)? = null,
    /** A library category's Play / Shuffle: (collection, shuffle). */
    onPlayLibraryCollection: ((String, Boolean) -> Unit)? = null,
    /** Library › Radio with nothing starred yet shows these. */
    liveStations: List<ShelfItem> = emptyList(),
) {
    val destination = page.editorialDestination
    if (activeShelf == null && isAppleRoomGrid(page)) {
        AppleRoomGridPage(
            page = page,
            listState = listState,
            contentPadding = contentPadding,
            onItemClick = onSectionItemClick,
            onItemLongPress = onSectionItemLongPress,
            modifier = modifier,
        )
        return
    }
    if (destination != null && activeShelf == null) {
        AppleEditorialDestinationDetail(
            page = page,
            listState = listState,
            contentPadding = contentPadding,
            onItemClick = onSectionItemClick,
            onItemLongPress = onSectionItemLongPress,
            onShelfHeaderClick = onActiveShelfChange,
            onLinkClick = onEditorialLinkClick,
            onConcertLocation = onConcertLocation,
            onConcertTicket = onConcertTicket,
            modifier = modifier,
        )
        return
    }
    val appleLibraryCollection = page.browseId.removePrefix("apple:library:")
        .takeIf { it != page.browseId }
    if (appleLibraryCollection == "radio") {
        RadioPlacePage(page, liveStations, onSectionItemClick, onSectionItemLongPress, listState, contentPadding, modifier)
        return
    }
    if (appleLibraryCollection != null && appleLibraryCollection != "songs") {
        AppleLibraryShelfCategory(
            page = page,
            collection = appleLibraryCollection,
            listState = listState,
            contentPadding = contentPadding,
            onItemClick = onSectionItemClick,
            onItemLongPress = onSectionItemLongPress,
            onAdd = onAddLocalFolders.takeIf { appleLibraryCollection == "local" },
            onPlaylistProvider = onPlaylistProvider,
            onPlayAll = onPlayLibraryCollection?.let { play -> { shuffle -> play(appleLibraryCollection, shuffle) } },
            modifier = modifier,
        )
        return
    }
    val rawSongs = (page.songs as? UiState.Success)?.data.orEmpty()
    val appleSongLibrary = page.browseId == "apple:library:songs"
    // Long lists are sorted off the composition thread. produceState keeps the
    // previous order on screen while the new one is computed, so changing the
    // sort never blanks the page.
    val sortedAside by produceState(rawSongs, Triple(rawSongs, songSort, appleSongLibrary)) {
        value = if (rawSongs.size > LARGE_LIST_THRESHOLD) {
            withContext(Dispatchers.Default) {
                rawSongs.sortedForDetail(songSort, appleSongLibrary)
            }
        } else {
            rawSongs.sortedForDetail(songSort, appleSongLibrary)
        }
    }
    // A short list is sorted on the spot: done aside, it came a frame or more after the page's answer,
    // and in between the shelves stood where the songs belong (2026-12-24, S22).
    val songs = if (rawSongs.size > LARGE_LIST_THRESHOLD) sortedAside else {
        remember(rawSongs, songSort, appleSongLibrary) { rawSongs.sortedForDetail(songSort, appleSongLibrary) }
    }
    com.music.bitchord.playback.SongAddressesAhead(songs, listState)
    // The page's own latency probe: from composition starting for this page to
    // the first frame that has rows to draw. Silent without a log sink.
    val detailOpenedAt = remember(page.browseId) { SystemClock.elapsedRealtime() }
    var detailFirstPaintLogged by remember(page.browseId) { mutableStateOf(false) }
    LaunchedEffect(page.browseId, page.songs) {
        if (!detailFirstPaintLogged && page.songs is UiState.Success) {
            detailFirstPaintLogged = true
            Log.i(
                "BitChord",
                "detail render ${page.browseId.take(28)}: " +
                    "${(page.songs as? UiState.Success<List<Song>>)?.data?.size ?: 0} rows in " +
                    "${SystemClock.elapsedRealtime() - detailOpenedAt}ms",
            )
        }
    }
    // What a numbered row shows regardless of [songSort] — an album's track
    // numbers are the sleeve's own and must not relabel themselves to match
    // wherever a sort put the row.
    val appleAlbum = page.type == BrowseType.ALBUM && page.appleCatalogue
    val originalTrackNumbers = remember(rawSongs, appleAlbum) {
        if (appleAlbum) albumNumbers(rawSongs) else rawSongs.withIndex().associate { (i, s) -> s.videoId to i + 1 }
    }
    // A playlist, Apple's or the listener's own there: covers, and margins narrower than an album's.
    val appleList = page.type == BrowseType.PLAYLIST && page.appleCatalogue && page.browseId != "apple:library:songs"
    // "Disc 2" stands over its songs only while they are in the sleeve's order.
    val discs = remember(rawSongs, appleAlbum, songSort) {
        if (appleAlbum && songSort == SongSort.DEFAULT) discStarts(rawSongs) else emptyMap()
    }
    val isArtist = page.type == BrowseType.ARTIST
    val isAppleCurator = page.browseId.startsWith(com.music.bitchord.data.apple.AppleSources.CURATOR_PREFIX)
    val isAppleEditorial = page.browseId.startsWith(com.music.bitchord.data.apple.AppleSources.GENRE_PREFIX) ||
        page.browseId.startsWith(com.music.bitchord.data.apple.AppleSources.CURATOR_PREFIX) ||
        page.editorialDestination != null
    // A radio show: Apple's wide picture, its text, and rows whose headings
    // open nothing.
    val isRadioShow = isAppleEditorial && !isAppleCurator && page.editorialHeroes.isEmpty() && page.heroArtworkUrl != null
    // The overflow menu's two shortcuts. Titles are localised, so the match is
    // on the stable words YouTube uses across locales plus a positional
    // fallback — an artist page's first shelf is albums and its second singles.
    // The fallback only ever considers shelves that open *releases*: Spotify's
    // artist page carries a "Fans also like" shelf of artists, and choosing it
    // for "Singles & EPs" is exactly how that menu came to open a page of
    // unrelated artists.
    val releaseShelves = page.sections.filter { shelf ->
        shelf.items.any { item -> item.browseId?.startsWith("spotify:artist:") == false }
    }
    val albumsShelf = page.sections.firstOrNull { it.title.contains("album", true) }
        ?: releaseShelves.getOrNull(0)
        ?: page.sections.getOrNull(0)
    val singlesShelf = page.sections.firstOrNull {
        it.title.contains("single", true) || ARTIST_EP_TITLE.containsMatchIn(it.title)
    } ?: releaseShelves.firstOrNull { it !== albumsShelf }
    // Whether the top release card's album is already saved isn't on the shelf
    // item; it is read off the album once, as soon as the card is known.
    val topReleaseId = if (isArtist) page.sections.topRelease()?.browseId else null
    LaunchedEffect(topReleaseId) {
        // YouTube's own answer; an Apple release is saved from its page.
        topReleaseId?.takeIf { it.startsWith("MPRE") }?.let { onLoadReleaseLibrary?.invoke(it) }
    }
    // Apple's newest release is the card above, not a row of one as well.
    val sectionRows = remember(page.sections, isArtist) {
        if (isArtist) page.sections.filterNot { it.layout == LATEST_RELEASE_VIEW } else page.sections
    }
    // Apple Music's hero photo and title logo for this artist, found by name.
    // Null until (and unless) it arrives; the YouTube header stands in meanwhile.
    var appleArt by remember(page.browseId) {
        mutableStateOf(if (isArtist) AppleArtistArtRepository.cached(page.title, page.browseId) else null)
    }
    // The page's own answer brings the header with it, before Apple's web page does.
    if (isArtist) {
        LaunchedEffect(page.browseId, page.title) {
            AppleArtistArtRepository.updates.collect {
                AppleArtistArtRepository.cached(page.title, page.browseId)?.let { appleArt = it }
            }
        }
    }
    // Until the answer is in, the page's colour is not known: counted as known,
    // a white page was kept as this artist's own colour and shown next time.
    var artistArtAsked by remember(page.browseId) { mutableStateOf(false) }
    // Opened from a track, the title is the whole credit ("A, B & C") until the
    // page loads and swaps in the one artist's name. Searching a credit finds
    // nobody, so a title that reads as several artists waits for that swap; any
    // other name starts the moment the page opens.
    val nameSettled = !page.title.looksLikeCredit() || page.songs !is UiState.Loading
    LaunchedEffect(page.browseId, page.title, nameSettled) {
        // Apple's id names the artist by itself; only a name has to settle first.
        if (isArtist && (nameSettled || page.appleCatalogue)) {
            appleArt = AppleArtistArtRepository.artFor(page.title, page.browseId) ?: appleArt
            artistArtAsked = true
        }
    }
    // Spotify publishes listeners only on the artist page, not in its API.
    // Fetched in the background so a miss costs the page nothing.
    var spotifyStats by remember(page.browseId) { mutableStateOf<SpotifyArtistStats?>(null) }
    LaunchedEffect(page.browseId, page.title, nameSettled, isArtist) {
        if (isArtist && nameSettled) {
            spotifyStats = SpotifyArtistStatsProvider.load(page.title)
        }
    }
    val applePagePalette by AppSettings.applePagePaletteInEffect.collectAsStateWithLifecycle()
    // A page without a picture is a list of the library, the charts, the phone's own songs: it has no colour, and took
    // its first song's (seen on Library > Songs, 2026-12-27). Only a playlist stands for its songs' covers.
    val mosaic = remember(page.thumbnailUrl, page.type, page.browseId, page.mosaicArtworkUrls, songs) {
        page.fourCovers().ifEmpty { coversOfItsSongs(page, songs) }
    }
    val paletteImage = mosaic.firstOrNull() ?: appleArt?.heroUrl
        ?: page.heroArtworkUrl?.takeIf {
            // The editorial picture only. Without one the addon names the
            // cover again at 1200x1600, a second download of the same picture
            // that held the colour back by a second or more (2026-12-16).
            page.heroIsEditorial && it.isNotBlank() &&
                (
                    page.type == BrowseType.PLAYLIST ||
                        page.type == BrowseType.ALBUM &&
                        com.music.bitchord.data.apple.ReleaseLooks.tallHeader(true, it, true, page.motionTallUrl)
                    )
        }
        ?: page.thumbnailUrl
        ?: page.heroArtworkUrl
    // An Apple page whose wash is still on its way. Sampling the sleeve in
    // the meantime painted a colour of our own (brown, on a grey Apple page)
    // that then changed to Apple's as the tracks arrived. Until Apple's colour
    // is known the page stays on the plain theme background, and Apple's
    // colour fades in over it: one change, to the right colour.
    // Light mode's fill is made from the artwork's own colour, dark mode's is
    // the addon's finished one: each waits for the colour it will use.
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val awaitingAppleWash = applePagePalette && page.appleCatalogue && isArtist &&
        appleArt == null && !artistArtAsked ||
        applePagePalette &&
        page.appleCatalogue &&
        // A playlist drawn as its songs' covers has the first one's colour, and Apple sends none: it waited for nothing, on
        // black, until its songs were there (S24, 2026-12-29).
        mosaic.isEmpty() &&
        (if (darkTheme) page.pageBackgroundColor else page.artworkBgColor).isNullOrBlank() &&
        // Apple has no colour for this cover, so there is none to wait for.
        !com.music.bitchord.data.apple.ReleaseLooks.readsOwnColour(page.browseId) &&
        // Nor for any playlist of the library ("Favourite Songs" opened in a guess and faded to its own colour, 2026-12-30).
        !com.music.bitchord.data.apple.AppleSources.isLibraryPlaylist(page.browseId) &&
        page.songs is UiState.Loading ||
        // A library playlist with only Apple's generated placeholder: its
        // colour comes from the collage of its own songs, so reading the
        // grey placeholder first would be a second, wrong colour change.
        applePagePalette && mosaic.isEmpty() &&
        page.thumbnailUrl?.contains("/image/thumb/gen/") == true &&
        page.songs is UiState.Loading
    val basePalette = rememberArtworkPalette(
        // Off is Auris's own theme palette, not a different artwork tint.
        imageUrl = paletteImage.takeIf { applePagePalette && !awaitingAppleWash },
        keyColors = appleArt?.keyColors().takeIf { applePagePalette && !awaitingAppleWash },
        // The page runs the one fade itself, below.
        animate = false,
    )
    // Apple has no colour for some artists; the cover's stands for it then, from the first frame to the last.
    val artistCover = com.music.bitchord.ui.theme.rememberArtistCoverColour(
        page.browseId, page.thumbnailUrl,
        wanted = isArtist && applePagePalette && page.appleCatalogue && appleArt?.keyColors() == null,
    )
    val targetPalette = if (applePagePalette) {
        // Musicify paints the page under a collection header in the artwork's
        // own Oklch-adjusted key colour. The addon publishes that finished
        // value; sampling the sleeve's bottom edge gave the same bright green
        // hero a teal page instead of Apple's navy.
        basePalette.withApplePageBackground(page.pageBackgroundColor, page.artworkBgColor, darkTheme, page.artworkTextColor)
            .withAppleArtistPage(appleArt?.takeIf { isArtist }?.keyColors()?.background ?: artistCover)
    } else {
        basePalette
    }
    // The page starts in the colour it settled on last time (kept on the
    // device), so a page seen before never opens on black. A colour that is
    // new still eases in, slowly enough to read as the page warming up rather
    // than switching.
    val colourContext = androidx.compose.ui.platform.LocalContext.current
    val colourKey = com.music.bitchord.ui.components.PagePalettes.colourKey(page.browseId, darkTheme)
    val remembered = remember(colourKey) {
        com.music.bitchord.ui.components.PageColourMemory.get(colourContext, colourKey)
            ?.takeIf { applePagePalette }
    }
    // A page whose songs are here from the first frame has not read its cover yet: it went from the colour it wore last to
    // black and back (S24, 2026-12-29).
    var colourWaited by remember(page.browseId) { mutableStateOf(false) }
    LaunchedEffect(page.browseId) {
        delay(COLOUR_IS_LATE_MS)
        colourWaited = true
    }
    val colourSettled = pageColourSettled(
        answered = !awaitingAppleWash && page.songs !is UiState.Loading,
        read = !applePagePalette || targetPalette.background != MaterialTheme.colorScheme.background,
        waited = colourWaited,
    )
    // A page nobody opened before, waiting for Apple's colour: the cover it was
    // opened from gives nearly the same one, through the same formula, instead
    // of the theme's black for as long as the answer takes (2026-12-23, user).
    val coverAverage = com.music.bitchord.ui.theme.rememberCoverAverage(
        page.thumbnailUrl.takeIf { awaitingAppleWash && remembered == null && !isArtist },
    )
    val expectedFill = remember(coverAverage, artistCover, darkTheme, isArtist) {
        val scheme = com.music.bitchord.ui.theme.AppleCollectionScheme
        when {
            isArtist -> artistCover?.let(scheme::artistPage)
            coverAverage == null -> null
            darkTheme -> scheme.darkPage(coverAverage)
            else -> scheme.lightPage(coverAverage)
        }
    }.takeIf { awaitingAppleWash }
    val emptyFill = MaterialTheme.colorScheme.background
    val openedAt = remember(page.browseId) { android.os.SystemClock.uptimeMillis() }
    // While the page is still sliding in, its first colour is simply there.
    fun arriving(from: androidx.compose.ui.graphics.Color) =
        from == emptyFill && android.os.SystemClock.uptimeMillis() - openedAt < PAGE_ARRIVAL_MS
    // Until the page's own colour is known, hold the remembered one rather
    // than fading to the theme's black and back.
    val shownBackground = when {
        !colourSettled && remembered != null -> remembered.first
        else -> expectedFill ?: targetPalette.background
    }
    val shownWash = when {
        !colourSettled && remembered != null -> remembered.second
        else -> expectedFill ?: targetPalette.wash
    }
    val colourFade = androidx.compose.animation.core.tween<androidx.compose.ui.graphics.Color>(
        durationMillis = 300,
        easing = androidx.compose.animation.core.FastOutSlowInEasing,
    )
    val backgroundAnim = remember(page.browseId) {
        androidx.compose.animation.Animatable(remembered?.first ?: shownBackground)
    }
    val washAnim = remember(page.browseId) {
        androidx.compose.animation.Animatable(remembered?.second ?: shownWash)
    }
    // Type changes colour at once. A fill that has to cross from one that takes
    // black type to one that takes white (a dark page over the light theme) is
    // set at once too: faded, white type stood on a white page until it was done.
    LaunchedEffect(shownBackground) {
        if (fillFlipsType(backgroundAnim.value, shownBackground) || arriving(backgroundAnim.value)) backgroundAnim.snapTo(shownBackground)
        else backgroundAnim.animateTo(shownBackground, colourFade)
    }
    LaunchedEffect(colourSettled) {
        if (colourSettled) com.music.bitchord.data.TransitionLog.note { "page content is in" }
    }
    LaunchedEffect(shownWash) {
        if (washAnim.value != shownWash) com.music.bitchord.data.TransitionLog.note {
            "page colour ${com.music.bitchord.data.TransitionLog.hex(washAnim.value.toArgb())} > ${com.music.bitchord.data.TransitionLog.hex(shownWash.toArgb())} " +
                if (fillFlipsType(washAnim.value, shownWash)) "at once" else "fades"
        }
        if (fillFlipsType(washAnim.value, shownWash) || arriving(washAnim.value)) washAnim.snapTo(shownWash)
        else washAnim.animateTo(shownWash, colourFade)
    }
    LaunchedEffect(colourKey, colourSettled, targetPalette.background, targetPalette.wash) {
        if (colourSettled && applePagePalette) {
            com.music.bitchord.ui.components.PageColourMemory.put(
                colourContext, colourKey, targetPalette.background, targetPalette.wash,
            )
        }
    }
    // The floating bars' top and bottom fades follow this same fade frame by
    // frame, read at draw time, so the whole screen changes colour together.
    LaunchedEffect(page.browseId) {
        androidx.compose.runtime.snapshotFlow { washAnim.value }.collect {
            com.music.bitchord.ui.components.PagePalettes.liveFill[page.browseId] = it
        }
    }
    // A fill that is about to be set at once is set in this very frame: the
    // type has already turned, and for a frame it stood white on white.
    val pageBackground = if (fillFlipsType(backgroundAnim.value, shownBackground)) shownBackground else backgroundAnim.value
    val pageWash = if (fillFlipsType(washAnim.value, shownWash)) shownWash else washAnim.value
    // What a page turning from light to dark fades out of, over everything on
    // it, so a new page comes up out of the empty one instead of snapping in.
    val veil = remember(page.browseId, shownWash) {
        washAnim.value.takeIf { fillFlipsType(it, shownWash) }?.let { it to androidx.compose.animation.core.Animatable(1f) }
    }
    LaunchedEffect(veil) { veil?.second?.animateTo(0f, androidx.compose.animation.core.tween(PAGE_VEIL_MS)) }
    @Suppress("NAME_SHADOWING")
    val modifier = modifier.drawWithContent {
        drawContent()
        veil?.let { (colour, alpha) -> if (alpha.value > 0f) drawRect(colour, alpha = alpha.value) }
    }
    // While the page wears its remembered fill, so does its type.
    val inked = if (!darkTheme && !colourSettled && (remembered != null || expectedFill != null) && page.appleCatalogue) {
        targetPalette.withAppleInk(shownWash)
    } else {
        targetPalette
    }
    val palette = inked.copy(background = pageBackground, wash = pageWash)
    val appScheme = MaterialTheme.colorScheme
    val pageScheme = remember(appScheme, inked, shownWash, darkTheme, applePagePalette, isAppleEditorial) {
        if (darkTheme || !applePagePalette || isAppleEditorial) appScheme
        else appScheme.onArtworkPage(inked.copy(wash = shownWash))
    }
    // A dark page in light mode needs light clock and battery glyphs over it.
    val darkUnderBar = !darkTheme && pageScheme !== appScheme &&
        com.music.bitchord.ui.theme.AppleCollectionScheme.takesWhiteType(shownWash)
    androidx.compose.runtime.DisposableEffect(page.browseId, darkUnderBar) {
        val open = com.music.bitchord.ui.components.PagePalettes.darkUnderBar
        if (darkUnderBar) open[page.browseId] = true
        onDispose { open.remove(page.browseId) }
    }
    // The bars floating over a page in a colour of its own take a shade of it.
    val barFill = shownWash.takeIf { applePagePalette && !isAppleEditorial && it != appScheme.background }
    androidx.compose.runtime.SideEffect {
        val said = barFill ?: androidx.compose.ui.graphics.Color.Unspecified
        val fills = com.music.bitchord.ui.components.PagePalettes.barFill
        if (fills[colourKey] != said) fills[colourKey] = said
    }
    // What the page is actually filled with (an Apple release page is the
    // flat wash), for a sheet raised from this page's own ⋯ to wear.
    androidx.compose.runtime.SideEffect {
        com.music.bitchord.ui.components.PagePalettes.byBrowseId[page.browseId] =
            targetPalette.copy(background = targetPalette.wash)
    }

    // The page's menu hangs from the three dots in the bar.
    // Releases and playlists have one; a room, a chart or an artist has nothing to put in it.
    com.music.bitchord.ui.components.PageMenu.Offer(
        onMore
            ?.takeIf { !isAppleEditorial && !appleSongLibrary && (page.type == BrowseType.ALBUM || page.type == BrowseType.PLAYLIST) }
            ?.let { open -> { open(songs) } },
    )

    // An Apple artist's menu hangs there too, and its share button beside it, as in Apple's app; the dots
    // used to stand alone under the name, level with nothing.
    val appleArtist = isArtist && page.appleCatalogue
    if (appleArtist) {
        com.music.bitchord.ui.components.PageMenu.Offer(
            listOfNotNull(
                onArtistStation?.let { AnchoredMenu.Option(stringResource(R.string.play_station), Icons.Rounded.Radio, onClick = it) },
                albumsShelf?.let { shelf -> AnchoredMenu.Option(stringResource(R.string.albums), Icons.Rounded.Album) { onActiveShelfChange(shelf) } },
                singlesShelf?.let { shelf -> AnchoredMenu.Option(stringResource(R.string.singles_eps), Icons.Rounded.MusicNote) { onActiveShelfChange(shelf) } },
                onHideArtist?.let { AnchoredMenu.Option(stringResource(R.string.hide_artist), Icons.Rounded.VisibilityOff, onClick = it) },
            ),
        )
    }

    // Narrowing the running order in place — the release equivalent of the
    // filter box on the Local Music tab, and the one thing a long track list
    // needs that scrolling can't give it. Off by default and reset with the
    // page: a filter left on an album that was closed and reopened would be a
    // page that appears to have lost most of its tracks.
    val likes by com.music.bitchord.data.LikeState.overrides.collectAsStateWithLifecycle()
    var searching by rememberSaveable(page.browseId) { mutableStateOf(false) }
    var query by rememberSaveable(page.browseId) { mutableStateOf("") }
    val pulledSearch = rememberPulledSearch(listState)
    val pullScope = rememberCoroutineScope()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val closeSearch: () -> Unit = {
        searching = false
        query = ""
        focusManager.clearFocus()
        pullScope.launch { pulledSearch.putAway() }
    }
    // Back closes the search first — this handler is registered after the one
    // that pops the page, so it is the one that answers while it's enabled.
    BackHandler(enabled = searching) { closeSearch() }

    // Each surviving row still knows where it sat in the full running order, so
    // an album's track numbers stay the album's rather than becoming positions
    // in the filtered list. Filtering a long list per keystroke runs off the
    // composition thread for the same reason as the sort above.
    val initialMatches = remember(songs) { songs.withIndex().toList() }
    val matchedAside by produceState(initialMatches, songs, query) {
        value = if (songs.size > LARGE_LIST_THRESHOLD) {
            withContext(Dispatchers.Default) { songs.matching(query) }
        } else {
            songs.matching(query)
        }
    }
    val matches = if (songs.size > LARGE_LIST_THRESHOLD) matchedAside else {
        remember(songs, query) { songs.matching(query) }
    }
    // What a tap plays: the filtered set of tracks currently standing in the
    // list. When no filter is active, matches contains the full running order
    // and plays the complete release/playlist from the tapped position.
    val queue = remember(matches) { matches.map { it.value } }
    val opening = firstFramesOf(matches.isNotEmpty(), listState)
    // Nothing may stand below a list that is still growing: the shelves after the songs were drawn at the
    // songs' own place and pushed down as those came in (user, 2026-12-24).
    val credit = page.headerLines(songs.size).first.ifBlank {
        if (page.type == BrowseType.ALBUM) songs.firstOrNull()?.artist.orEmpty() else ""
    }
    val appleMeasure = when {
        appleAlbum -> SongRowMeasure(moreTint = palette.appleQuiet(), moreSize = 24.dp, moreOutset = 6.dp)
        appleList -> SongRowMeasure(gutter = APPLE_LIST_GUTTER, lineGap = 0.5.dp, moreTint = palette.appleQuiet(), moreSize = 22.dp, moreOutset = 10.dp)
        else -> SongRowMeasure()
    }
    // The rows' own measure, for the places of those still to come.
    val rowShape = when {
        appleSongLibrary -> SongRowShape(art = 48.dp, padding = 8.dp)
        appleList -> SongRowShape(art = 48.dp, padding = 4.dp, gutter = APPLE_LIST_GUTTER, gap = 12.dp)
        appleAlbum -> SongRowShape(
            numbered = true,
            appleAlbum = true,
            credit = if (rawSongs.isEmpty()) namesSeveral(page.subtitle) else rawSongs.any { !it.artist.equals(credit, ignoreCase = true) },
        )
        page.type == BrowseType.ALBUM -> SongRowShape(art = 52.dp, padding = 4.dp, numbered = true)
        else -> SongRowShape(art = 48.dp, padding = 4.dp)
    }
    val rowsAreIn = isArtist || isAppleEditorial ||
        page.songs !is UiState.Loading && opening >= matches.size &&
        // The songs are here and still being sorted or searched through.
        (matches.isNotEmpty() || rawSongs.isEmpty() || query.isNotBlank())
    ArrangePageEffects(page.browseId)
    val arranging = Arranging.on(page.browseId)
    val arrangeDrag = rememberArrangeDrag(listState, arranging)
    // What Play, Shuffle and a tapped row may queue: never a track Apple
    // greys out, exactly as Apple's own album page behaves.
    val playableSongs = remember(songs) { songs.filter { it.queueable } }
    val suggested = remember(page.suggestedSongs, query) {
        page.suggestedSongs.matching(query).map { it.value }
    }

    // What marks a row as already downloaded, tinted from the sleeve like the
    // rest of the page. Null on any page that is itself a reading of this
    // device — the Downloads folder, one downloaded playlist — where every row
    // qualifies and the badge would be decoration rather than information.
    val downloadedTint = palette.accent.takeUnless { page.browseId.startsWith("local:") }

    // Animated cover art on the header, the same feature the player has.
    // Apple publishes motion renditions for catalogue albums and playlists
    // alike; a user playlist has no label clip, and an artist page's clip is
    // the artist hero video handled separately below.
    val canvasEnabled by AppSettings.animatedCanvas.collectAsStateWithLifecycle()
    val prioritizeSpotifyCanvas by AppSettings.prioritizeSpotifyCanvas.collectAsStateWithLifecycle()
    val spotifyCanvasEnabled by AppSettings.spotifyCanvasEnabled.collectAsStateWithLifecycle()
    // The credit line the header shows is the artist as far as the catalogue
    // services are concerned. A browse card's subtitle sometimes omits it, in
    // which case the tracks themselves know who it is. Only for an album: a
    // playlist's first track says nothing about who made the playlist.
    var canvas by remember(page.browseId) {
        mutableStateOf<CanvasArtwork?>(
            (page.motionArtworkUrl ?: page.motionTallUrl)
                ?.takeIf { canvasEnabled }
                ?.let { url ->
                    CanvasArtwork(
                        url = url,
                        fallbackUrl = if (url == page.motionArtworkUrl) {
                            page.motionTallUrl
                        } else {
                            page.motionArtworkUrl
                        },
                    )
                },
        )
    }
    LaunchedEffect(
        page.browseId,
        page.title,
        credit,
        page.type,
        page.motionArtworkUrl,
        canvasEnabled,
        prioritizeSpotifyCanvas,
        spotifyCanvasEnabled,
    ) {
        // An artist's clip is set below, by the lookup that finds it.
        if (isArtist) return@LaunchedEffect
        if (!canvasEnabled || (page.type != BrowseType.ALBUM && page.type != BrowseType.PLAYLIST)) {
            canvas = null
            return@LaunchedEffect
        }
        // The addon's own motion rendition is authoritative and free; only a
        // page without one asks the providers by name.
        (page.motionArtworkUrl ?: page.motionTallUrl)?.let { url ->
            canvas = CanvasArtwork(
                url = url,
                fallbackUrl = if (url == page.motionArtworkUrl) {
                    page.motionTallUrl
                } else {
                    page.motionArtworkUrl
                },
            )
            return@LaunchedEffect
        }
        // As on the player: the credit fills in once the tracks load, so this
        // can run twice. Keep a clip that is already playing if the second
        // pass comes back empty.
        canvas = CanvasRepository.canvasForAlbum(page.title, credit) ?: canvas
    }
    // An artist's clip comes with the same Apple lookup as its photograph.
    val artistVideo = appleArt?.videoUrl
    LaunchedEffect(artistVideo, canvasEnabled) {
        if (isArtist) canvas = artistVideo?.takeIf { canvasEnabled }?.let { CanvasArtwork(url = it) }
    }

    // A whole-shelf page carries its shelf itself; an artist page's shelf is
    // opened over the page through [activeShelf].
    val pageShelf = page.sections.singleOrNull()
        ?.takeIf { page.browseId.startsWith(com.music.bitchord.data.model.SHELF_PAGE_PREFIX) }
    // Everything on the page reads the page's own ink, not the app theme's.
    MaterialTheme(colorScheme = pageScheme) {
    androidx.compose.runtime.CompositionLocalProvider(LocalAppScheme provides appScheme) {
    AnimatedContent(
        targetState = activeShelf ?: pageShelf,
        transitionSpec = {
            fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(180))
        },
        label = "artist_shelf_transition",
        modifier = modifier.fillMaxSize(),
    ) { targetShelf ->
        if (targetShelf == null) {
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .background(if (isAppleEditorial) MaterialTheme.colorScheme.background else palette.wash),
            ) {
                // The artwork is drawn behind the list rather than in it, so both need
                // to agree on its height without being able to ask each other. The
                // width is the page's, so the ratio decides it and both can work it out
                // alone.
                //
                // Measured rather than read off the window. The player runs
                // full-screen at every window size, so this page's own width in
                // landscape is the *whole* window. Straight off that width, the ratio hands back
                // a hero taller than the window itself — the artwork and track list
                // end up scrolled out of sight beneath what reads as a blank page.
                // Capping against the window's own height is what keeps the ratio's
                // math honest once the width it's fed is no longer guaranteed to be
                // the narrow one it was written for.
                // Apple's album and playlist pages lead with a wide 1.56
                // editorial photo, not the square sleeve the old shell used.
                // A page without one keeps the sleeve ratio.
                val wideHero = !isArtist && page.appleCatalogue && page.heroArtworkUrl != null
                val bigScreen = com.music.bitchord.ui.components.LocalBigScreen.current
                val songsAcross = if (bigScreen) com.music.bitchord.ui.components.WideGrid.songs(maxWidth) else 1
                // Musicify's "uber" collection header is the full-bleed 3:4
                // editorial treatment. On Apple's own phone player that is
                // the editorial playlist page; a user-made playlist falls
                // back to the square-cover header.
                // Only when there is a tall editorial image or clip to fill it:
                // a listener's own playlist has neither, and Apple Music gives
                // it the square-cover header, cover on top. An album with one
                // gets it too (After Hours, 2026-12-16, user side by side).
                // Nor sideways: 3:4 of that width is twice the screen's height.
                val wide = page.appleCatalogue && !isArtist && bigScreen && maxWidth >= WIDE_HEADER_FROM && maxHeight >= WIDE_HEADER_HEIGHT
                val sideways = maxWidth > maxHeight && !wide
                val uberRelease = page.appleCatalogue && !isArtist && !sideways && !wide &&
                    (page.type == BrowseType.PLAYLIST || page.type == BrowseType.ALBUM) &&
                    com.music.bitchord.data.apple.ReleaseLooks.tallHeader(
                        album = page.type == BrowseType.ALBUM,
                        heroUrl = page.heroArtworkUrl,
                        heroIsEditorial = page.heroIsEditorial,
                        motionTallUrl = page.motionTallUrl.takeIf { canvasEnabled },
                    )
                val artHeight = (
                    maxWidth / when {
                        isArtist -> if (bigScreen) ARTIST_PHOTO_RATIO_BIG else ARTIST_PHOTO_RATIO
                        wideHero -> COLLECTION_HERO_RATIO
                        else -> SLEEVE_RATIO
                    }
                    ).coerceAtMost(maxHeight * if (sideways && isArtist && !bigScreen) 0.46f else if (sideways) 0.36f else 0.6f)
                val releasePictureHeight = (maxWidth * 4f / 3f).coerceAtMost(maxHeight * 0.9f)
                val coverLimit = maxHeight * 0.5f
                // The header's own clip. An uber header is the 3:4 editorial
                // image, so it wants the tall rendition first; every other
                // collection header leads with the square cover.
                val releaseMotion = if (uberRelease) {
                    page.motionTallUrl?.takeIf { canvasEnabled }?.let { tall ->
                        CanvasArtwork(
                            url = tall,
                            fallbackUrl = page.motionArtworkUrl,
                        )
                    } ?: canvas
                } else {
                    canvas
                }
                // Play the clip only while the header is on screen. The list
                // composes an item slightly outside the viewport, and a
                // decoder looping a cover scrolled away is the kind of work
                // that keeps a phone warm while the listener reads tracks.
                val headerVisible by remember(listState) {
                    derivedStateOf {
                        listState.layoutInfo.visibleItemsInfo.any { it.key == "header" }
                    }
                }

                if (uberRelease && !searching) {
                    // Musicify's uber header is the 3:4 editorial image
                    // itself, full-bleed, not a mesh made from it.
                    UberReleaseBackdrop(
                        imageUrl = page.heroArtworkUrl.takeIf { page.heroIsEditorial },
                        fallbackImageUrl = page.thumbnailUrl,
                        trackKey = page.browseId,
                        palette = palette,
                        motion = releaseMotion,
                        playing = headerVisible,
                        artworkColours = applePagePalette,
                        listState = listState,
                        height = releasePictureHeight,
                        modifier = Modifier.matchParentSize(),
                    )
                } else if (page.appleCatalogue && !isArtist && !isAppleEditorial) {
                    // Genre and curator pages are drawn on the plain page
                    // background, as Apple's are; only releases take a wash.
                    AppleReleaseBackdrop(
                        imageUrl = mosaic.firstOrNull() ?: page.heroArtworkUrl ?: page.thumbnailUrl,
                        trackKey = page.browseId,
                        palette = palette,
                        artworkColours = applePagePalette,
                        modifier = Modifier.matchParentSize(),
                    )
                } else if (!isAppleEditorial) {
                    PageBackground(
                        page = page,
                        palette = palette,
                        canvas = canvas,
                        artHeight = artHeight,
                        listState = listState,
                        heroUrl = appleArt?.heroUrl ?: page.heroArtworkUrl,
                        modifier = Modifier.matchParentSize(),
                    )
                }

                Column(Modifier.fillMaxSize()) {
                if (appleSongLibrary) {
                    AppleLibraryCategoryTitle(title = page.title, onAdd = null) { place ->
                        AppleLibrarySearchField(
                            query = query,
                            onQueryChange = { query = it },
                            hint = stringResource(R.string.apple_library_search_in, page.title),
                            modifier = place,
                        )
                    }
                }
                // On every album and playlist there is something to search in.
                // With a word typed only what it finds is on the page.
                val found = searching && query.isNotBlank()
                val canSearch = !isArtist && !isAppleEditorial && !appleSongLibrary && rawSongs.isNotEmpty()
                LazyColumn(
                    state = listState,
                    modifier = Modifier.flightRest().weight(1f).fillMaxWidth().then(if (canSearch) Modifier.nestedScroll(pulledSearch) else Modifier),
                    // Both artist photos and release artwork run edge-to-edge up under
                    // the glass bar — the image is the top of the page, not a card on it.
                    contentPadding = contentPadding.ends(),
                ) {
            // A page Apple does not have, or that could not be loaded, with no
            // name of its own: the message is the page, not a Play button over it.
            val nothingHere = page.songs is UiState.Error && page.title.isBlank()
            item(key = "header") {
                if (nothingHere) {
                    Spacer(Modifier.height(artHeight * 0.6f))
                } else if (isAppleEditorial) {
                    EditorialGenreHeader(
                        title = page.title,
                        heroes = page.editorialHeroes,
                        palette = palette,
                        onItemClick = onSectionItemClick,
                        curatorBannerUrl = page.heroArtworkUrl.takeIf { isAppleCurator || isRadioShow },
                        curatorLogoUrl = page.curatorLogoUrl,
                        curatorLogoColor = page.curatorLogoColor,
                        description = page.description.takeIf { isAppleCurator || isRadioShow },
                    )
                } else if (isArtist) {
                    ArtistHeader(page = page, palette = palette, artHeight = artHeight, appleArt = appleArt)
                } else if (appleSongLibrary) {
                    // Library › Songs is a category page in Apple's app, not
                    // a release: its title and "Search in Songs" stand over the
                    // list, the two Play / Shuffle pills lead it.
                    Column {
                        AppleLibraryPlayPills(
                            onPlay = { if (playableSongs.isNotEmpty()) onSongClick(playableSongs, 0) },
                            onShuffle = { if (playableSongs.isNotEmpty()) onShuffle(playableSongs) },
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                } else WithPulledSearch(
                    pull = pulledSearch,
                    searching = searching && canSearch,
                    field = {
                        DetailSearchField(
                            query = query,
                            onQueryChange = { query = it },
                            onClose = closeSearch,
                            onFocused = { searching = true },
                            searching = searching,
                            palette = palette,
                        )
                    },
                ) { if (page.appleCatalogue) {
                    AppleReleaseHeader(
                        page = page,
                        palette = palette,
                        // Over a playlist's tall picture Apple counts its own bar, 56dp, whatever ours is.
                        topPadding = if (uberRelease && page.type == BrowseType.PLAYLIST) {
                            com.music.bitchord.ui.components.topWindowInset() + 56.dp
                        } else if (uberRelease) {
                            topBarContentPadding() + 17.dp
                        } else {
                            topBarContentPadding() + 8.dp
                        },
                        uber = uberRelease,
                        sideways = sideways,
                        wide = wide,
                        coverLimit = if (uberRelease) releasePictureHeight * 0.75f - 144.dp else coverLimit,
                        appleScheme = applePagePalette && page.appleCatalogue && !isAppleEditorial,
                        description = page.description,
                        canvas = releaseMotion,
                        headerVisible = headerVisible,
                        trackCount = songs.size,
                        songs = songs,
                        // Apple draws the transport with the header, before
                        // the rows land. It is disabled, not absent, so the
                        // page does not jump when the tracks arrive.
                        onPlay = { if (playableSongs.isNotEmpty()) onSongClick(playableSongs, 0) },
                        onShuffle = { if (playableSongs.isNotEmpty()) onShuffle(playableSongs) },
                        onDownload = onDownload,
                        onArtistClick = onArtistClick,
                        onCuratorClick = { browseId, name ->
                            onSectionItemClick(
                                ShelfItem(
                                    title = name,
                                    subtitle = "",
                                    thumbnailUrl = null,
                                    videoId = null,
                                    browseId = browseId,
                                ),
                            )
                        },
                        onToggleLibrary = onToggleLibrary,
                    )
                } else {
                    ReleaseHeader(
                        page = page,
                        palette = palette,
                        artHeight = artHeight,
                        trackCount = songs.size,
                        songs = songs,
                        onPlay = { if (playableSongs.isNotEmpty()) onSongClick(playableSongs, 0) },
                        onShuffle = { if (playableSongs.isNotEmpty()) onShuffle(playableSongs) },
                        onDownload = onDownload,
                        onArtistClick = onArtistClick,
                        onToggleLibrary = onToggleLibrary,
                    )
                } }
            }

            if (isArtist && !nothingHere) {
                item(key = "artist-meta") {
                    if (appleArtist && spotifyStats == null) Spacer(Modifier.height(10.dp)) else ArtistMetaRow(
                        page = page,
                        palette = palette,
                        albumsShelf = albumsShelf,
                        singlesShelf = singlesShelf,
                        spotifyStats = spotifyStats,
                        onOpenShelf = onActiveShelfChange,
                        onHideArtist = onHideArtist,
                        onStation = onArtistStation,
                        onShare = onShareArtist,
                    )
                }
            }

            if (autoDownloadSongs != null && onToggleAutoDownloadSongs != null) {
                item(key = "auto-download") {
                    KeepPlaylistWholeRow(
                        checked = autoDownloadSongs,
                        onCheckedChange = { onToggleAutoDownloadSongs() },
                    )
                }
            }

            val description = page.description

            if (songs.isNotEmpty() && isArtist) {
                item(key = "actions") {
                    ActionRow(
                        palette = palette,
                        onPlay = { if (playableSongs.isNotEmpty()) onSongClick(playableSongs, 0) },
                        onShuffle = { if (playableSongs.isNotEmpty()) onShuffle(playableSongs) },
                        subscription = page.subscription?.takeIf { onToggleSubscription != null },
                        onToggleSubscription = onToggleSubscription,
                        bottomSpace = if (appleArtist) 26.dp else 22.dp,
                        playColor = appleArt?.keyColor?.let { Color(it) },
                        // Apple's "i": who they are, in its own words.
                        about = page.description?.takeIf { appleArtist && it.isNotBlank() }?.let { page.title to it },
                    )
                }
            }

            // The first release on the shelves below, pulled out as a card of its own.
            val topRelease = if (isArtist) page.sections.topRelease() else null
            // With room for three columns the release is the first of them, beside the songs.
            val besideSongs = topRelease != null && songsAcross > 2 && page.appleCatalogue && songs.isNotEmpty()
            if (topRelease != null && !besideSongs) {
                item(key = "top-release") {
                    TopReleaseCard(
                        item = topRelease,
                        palette = palette,
                        onClick = { onSectionItemClick(topRelease) },
                        onLongPress = onSectionItemLongPress?.let { { it(topRelease) } },
                        saved = topRelease.browseId?.let { releaseLibrary[it]?.saved },
                        onToggleSaved = onToggleReleaseLibrary?.let { toggle ->
                            topRelease.browseId?.let { id -> { toggle(id) } }
                        },
                    )
                }
            }

            // YouTube's own editorial blurb — an album or an artist only, per
            // [DetailPage.description]. A playlist never carries one, and the
            // section is skipped for it even on the rare response that does.
            //
            // The artist's counts no longer live here: they sit under the
            // header with the overflow menu, so they are readable without
            // scrolling to the foot of a long discography.
            // Musicify's collection header already carries the editorial
            // note, clamped to two lines. Adding the old About section below
            // it would print the same paragraph twice.
            val showAbout = !page.appleCatalogue && !description.isNullOrBlank() &&
                (page.type == BrowseType.ALBUM || isArtist)
            fun LazyListScope.aboutItem() {
                if (!showAbout) return
                item(key = "about") {
                    // Clear of the last shelf above it.
                    Box(Modifier.padding(top = if (isArtist) 28.dp else 0.dp)) {
                        AboutSection(
                            title = stringResource(
                                if (isArtist) R.string.about_artist else R.string.about_album,
                            ),
                            text = description?.takeIf { it.isNotBlank() },
                            palette = palette,
                            horizontalPadding = if (isArtist) ARTIST_CONTENT_GUTTER else ABOUT_GUTTER,
                            stats = null,
                        )
                    }
                }
            }
            if (!isArtist) aboutItem()

            // A genre or mood page still on its way: the shape of its shelves,
            // not an empty black page under the title.
            if (isAppleEditorial && page.songs is UiState.Loading && page.sections.isEmpty()) {
                feedSkeleton(firstIsHero = false)
            }
            if (!isAppleEditorial || page.songs is UiState.Error) when (val state = page.songs) {
                is UiState.Loading -> if (page.appleCatalogue && !isArtist) {
                    // The collection header already draws its transport; the
                    // generic skeleton would add a second, fake action row
                    // underneath it.
                    songListSkeleton(
                        count = 8,
                        keyPrefix = "skeleton:detail:song",
                        shape = rowShape,
                        alpha = 0.4f,
                    )
                } else {
                    detailSkeleton(isArtist)
                }
                is UiState.Error -> item(key = "error", contentType = LazyContent.MESSAGE) {
                    // Nothing to ask again for: Apple itself has no such page.
                    val gone = state.message == stringResource(R.string.apple_page_missing)
                    MessageState(
                        state.message,
                        actionLabel = stringResource(R.string.retry).takeIf { !gone },
                        onAction = onRetry.takeIf { !gone },
                    )
                }
                is UiState.Success -> if (isArtist) {
                    // An artist's full song list would bury the album shelves, so
                    // it pages sideways four at a time and stops at twenty.
                    item(key = "top-songs", contentType = LazyContent.SHELF) {
                        // Paged once per list, not on every recomposition of the row.
                        val top = remember(state.data) { state.data.take(MAX_ARTIST_SONGS) }
                        val topColumns = remember(top) { top.chunked(SONGS_PER_COLUMN) }
                        val topKeys = remember(topColumns) { uniqueKeys(topColumns) { it.first().videoId } }
                        @Composable
                        fun songsUnderName(columns: Int) = Column {
                        val songsTitle = stringResource(R.string.top_songs)
                        SectionHeading(
                            chevron = page.appleCatalogue,
                            title = songsTitle,
                            palette = palette,
                            // The row stops at twenty; Apple has hundreds.
                            onShowAll = if (page.songsRoomId.isBlank()) null else {
                                {
                                    onActiveShelfChange(
                                        HomeShelf(
                                            title = songsTitle,
                                            items = state.data.map { song ->
                                                ShelfItem(
                                                    title = song.title,
                                                    subtitle = song.artist,
                                                    thumbnailUrl = song.thumbnailUrl,
                                                    videoId = song.videoId,
                                                    browseId = null,
                                                )
                                            },
                                            roomId = page.songsRoomId,
                                        ),
                                    )
                                }
                            },
                            horizontalPadding = ARTIST_CONTENT_GUTTER,
                        )
                        if (page.appleCatalogue) {
                            AppleTopSongs(
                                songs = top.take(if (columns > 1) columns * BIG_SONG_ROWS else APPLE_TOP_SONGS),
                                columns = columns,
                                palette = palette,
                                downloadedTint = downloadedTint,
                                currentSong = currentSong,
                                isPlaying = isPlaying,
                                onSongClick = { onSongClick(top, top.indexOf(it)) },
                                onSongLongPress = onSongLongPress,
                            )
                        } else BoxWithConstraints {
                            val columnWidth = trackColumnWidth(maxWidth)
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = ARTIST_CONTENT_GUTTER),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                itemsIndexed(
                                    topColumns,
                                    key = { index, _ -> topKeys[index] },
                                    contentType = { _, _ -> LazyContent.TRACK_COLUMN },
                                ) { _, column ->
                                    Column(Modifier.width(columnWidth)) {
                                        column.forEach { song ->
                                            CompactSongRow(
                                                song = song,
                                                palette = palette,
                                                onClick = { onSongClick(top, top.indexOf(song)) },
                                                onLongPress = { onSongLongPress(song) },
                                                downloadedTint = downloadedTint,
                                                isCurrent = song.isSameTrackAs(currentSong),
                                                isPlaying = song.isSameTrackAs(currentSong) && isPlaying,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        }
                        if (besideSongs && topRelease != null) {
                            Row(Modifier.padding(end = 4.dp)) {
                                ReleaseBesideSongs(
                                    item = topRelease,
                                    palette = palette,
                                    onClick = { onSectionItemClick(topRelease) },
                                    onLongPress = onSectionItemLongPress?.let { { it(topRelease) } },
                                    saved = topRelease.browseId?.let { releaseLibrary[it]?.saved },
                                    onToggleSaved = onToggleReleaseLibrary?.let { toggle ->
                                        topRelease.browseId?.let { id -> { toggle(id) } }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                Box(Modifier.weight(2f)) { songsUnderName(2) }
                            }
                        } else {
                            songsUnderName(songsAcross)
                        }
                    }
                } else if (state.data.isEmpty() && page.songsStillComing()) {
                    // The meta and the first tracks arrive as separate
                    // responses. On an Apple page the answer in between is not
                    // "nothing here matches"; it is the same skeleton the
                    // header was already standing on.
                    songListSkeleton(
                        count = 8,
                        keyPrefix = "skeleton:detail:song",
                        shape = rowShape,
                        alpha = 0.4f,
                    )
                } else {
                    // Every row on an album carries the same sleeve, which is
                    // already the largest thing on the page — Apple Music
                    // numbers those rows instead, and so does this.
                    val numbered = page.type == BrowseType.ALBUM
                    if (searching && matches.isEmpty() && state.data.isNotEmpty()) {
                        item(key = "no-matches") {
                            MessageState(stringResource(R.string.nothing_matches, query))
                        }
                    }
                    if (state.data.isEmpty() && page.type == BrowseType.PLAYLIST && page.suggestedSongs.isEmpty()) {
                        item(key = "no-songs", contentType = LazyContent.MESSAGE) {
                            MessageState(stringResource(R.string.playlist_no_songs_yet))
                        }
                    }
                    if (arranging != null && arrangeDrag != null) arrangeRows(arranging, arrangeDrag) { row ->
                        ArrangedSongRow(row as Song, page, palette, downloadedTint)
                    } else itemsIndexed(
                        items = if (opening < matches.size) matches.take(opening) else matches,
                        key = { _, entry -> "${entry.index}_${entry.value.videoId}" },
                        contentType = { _, _ -> LazyContent.SONG_ROW },
                    ) { position, entry ->
                        val song = entry.value
                        val isCurrent = song.isSameTrackAs(currentSong)
                        // Made once per row rather than on every recomposition of
                        // it: a fresh copy each time is a new Song for the row to
                        // compare, and an allocation per row per frame of scroll.
                        val videoWord = if (song.musicVideo) com.music.bitchord.ui.components.appleTitle("Music Video") else null
                        val rowSong = remember(song, numbered, page.thumbnailUrl, videoWord) {
                            if (videoWord != null && !appleAlbum) {
                                song.copy(artist = "$videoWord • ${song.artist}")
                            } else if (numbered || song.thumbnailUrl != null) {
                                song
                            } else {
                                song.copy(thumbnailUrl = page.thumbnailUrl)
                            }
                        }
                        val disc = if (query.isBlank()) discs[position] else null
                        if (disc != null) DiscHeading(disc, first = position == 0, palette = palette)
                        val favourite = (appleSongLibrary || page.appleCatalogue) && likes[song.videoId] == com.music.bitchord.data.model.LikeStatus.LIKE
                        // Library › Songs, as Apple's: rows 64dp apart, and a
                        // small star in the left margin on a favourite.
                        Box(contentAlignment = Alignment.CenterStart) {
                        SongRow(
                            song = rowSong,
                            // Apple's greyed row: 30% of the page's text, and
                            // a tap that does nothing.
                            modifier = (if (song.unavailable) {
                                Modifier.graphicsLayer { alpha = 0.3f }
                            } else {
                                Modifier
                            }),
                            onClick = {
                                if (song.musicVideo && !song.unavailable) {
                                    onSectionItemClick(song.asMusicVideoCard())
                                } else if (!song.unavailable) {
                                    val playable = queue.filter { it.queueable }
                                    val at = playable.indexOfFirst { it === song }
                                    if (at >= 0) onSongClick(playable, at)
                                }
                            },
                            // A video has no song's menu and no place in the queue.
                            onLongPress = { onSongLongPress(song) }.takeUnless { song.musicVideo },
                            onSwipeToQueue = { onSongSwipe(song) }.takeUnless { song.musicVideo },
                            rowBackground = Color.Transparent,
                            // The track's place on the release, not its place in
                            // what the filter — or a sort — left standing.
                            trackNumber = originalTrackNumbers[song.videoId].takeIf { numbered },
                            chartPosition = originalTrackNumbers[song.videoId].takeIf { page.showsPositions && !numbered },
                            album = if (bigScreen && !numbered) song.albumName.orEmpty() else null,
                            subtitleColor = if (appleAlbum || appleList) {
                                palette.appleQuiet()
                            } else if (page.appleCatalogue) {
                                palette.appleSecondary(0.58f)
                            } else {
                                palette.onBackgroundVariant
                            },
                            downloadedTint = downloadedTint,
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && isPlaying,
                            // Apple's current row is a quiet white veil over
                            // the page, not a saturated artwork accent.
                            activeTint = if (page.appleCatalogue) palette.onBackground else palette.accent,
                            searchPlayingStyle = !page.appleCatalogue,
                            appleNowPlaying = page.appleCatalogue,
                            titleStyle = if (appleList) {
                                MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp)
                            } else if (page.appleCatalogue) {
                                MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp)
                            } else {
                                MaterialTheme.typography.titleMedium
                            },
                            subtitleStyle = if (appleSongLibrary) {
                                // Library › Songs: Apple's credit line is 15sp.
                                MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp)
                            } else if (appleAlbum) {
                                MaterialTheme.typography.bodyMedium
                            } else if (appleList) {
                                MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)
                            } else if (page.appleCatalogue) {
                                MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                            } else {
                                MaterialTheme.typography.bodyMedium
                            },
                            artSize = if (page.appleCatalogue) 48.dp else 52.dp,
                            rowVerticalPadding = when {
                                appleSongLibrary -> 8.dp
                                // Fifty-six with the line under it.
                                appleList -> 3.75.dp
                                else -> 4.dp
                            },
                            // Musicify's collection rows are title, credit
                            // and ⋮; the running time belongs to the player,
                            // not this list.
                            // Apple's rows name the length where there is room for it.
                            showDuration = !page.appleCatalogue || wide,
                            // The header names the album's artist; a row names
                            // only someone else, as Apple's does.
                            showArtist = videoWord != null && !appleAlbum || !numbered || !song.artist.equals(credit, ignoreCase = true),
                            artGap = if (appleList) 12.dp else 14.dp,
                            measure = appleMeasure,
                            favourite = favourite && appleAlbum,
                            videoMark = videoWord.takeIf { appleAlbum },
                        )
                        if (favourite && !appleAlbum) {
                            Icon(
                                androidx.compose.material.icons.Icons.Rounded.Star,
                                contentDescription = null,
                                tint = Color(0xFFFFCC00),
                                modifier = if (appleList) Modifier.padding(start = 2.5.dp).size(11.dp) else Modifier.padding(start = 6.dp).size(12.dp),
                            )
                        }
                        }
                        if (appleAlbum) {
                            when {
                                position == matches.lastIndex -> AppleLine(palette)
                                // The last song of a disc has the next one's name under it, not a line.
                                query.isNotBlank() || (position + 1) !in discs -> AppleLine(palette, start = APPLE_ALBUM_TEXT_START)
                            }
                        } else if (appleList) {
                            AppleLine(
                                palette,
                                start = when {
                                    position == matches.lastIndex -> APPLE_LIST_GUTTER
                                    // Under the position, as Apple's charts have it.
                                    page.showsPositions -> 71.dp
                                    else -> APPLE_LIST_GUTTER + 60.dp
                                },
                                end = APPLE_LIST_GUTTER,
                                thickness = 0.5.dp,
                            )
                        } else if (position < matches.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(
                                    start = when {
                                        numbered -> NUMBERED_ROW_DIVIDER_INSET
                                        // Under the position, as Apple's charts have it.
                                        page.showsPositions -> 71.dp
                                        else -> ROW_DIVIDER_INSET
                                    },
                                ),
                                thickness = 0.5.dp,
                                color = if (page.appleCatalogue) {
                                    if (palette.onBackground == Color.White) Color.White.copy(alpha = 0.08f) else palette.divider
                                } else {
                                    palette.divider
                                },
                            )
                        }
                    }
                }
            }

            // The places of the rows still to come, so that none of them opens one.
            if (!rowsAreIn && page.songs is UiState.Success && arranging == null && page.appleCatalogue) {
                songListSkeleton(
                    count = minOf(rawSongs.size, OPENING_SKELETON),
                    keyPrefix = "skeleton:detail:song",
                    shape = rowShape,
                    alpha = 0.4f,
                    from = if (matches.isEmpty()) 0 else opening,
                )
            }

            // Tracks YouTube offers to round the playlist out, never folded
            // into the list above — see [DetailPage.suggestedSongs].
            if (rowsAreIn && suggested.isNotEmpty()) {
                item(key = "suggested-heading") {
                    SectionHeading(stringResource(R.string.suggested), palette)
                }
                itemsIndexed(
                    suggested,
                    key = { _, song -> "suggested-${song.videoId}" },
                    contentType = { _, _ -> LazyContent.SONG_ROW },
                ) { index, song ->
                    SuggestedSongRow(
                        song = song,
                        palette = palette,
                        onClick = { onSongClick(suggested, index) },
                        onLongPress = { onSongLongPress(song) },
                        onAdd = { onAddSuggested(song) },
                        downloadedTint = downloadedTint,
                        isCurrent = song.isSameTrackAs(currentSong),
                        isPlaying = song.isSameTrackAs(currentSong) && isPlaying,
                    )
                    if (index < suggested.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                            thickness = 0.5.dp,
                            color = palette.divider,
                        )
                    }
                }
            }

            // Under the songs, as on Apple's page; below the rows of other albums nobody found it.
            if (page.appleCatalogue && !isArtist && rowsAreIn && !found) {
                item(key = "apple-footer") {
                    AppleCollectionFooter(page = page, songs = rawSongs, palette = palette)
                }
            }

            // Albums / Singles & EPs carousels (artist pages).
            itemsIndexed(
                if (rowsAreIn && !found) sectionRows else emptyList(),
                key = { index, shelf -> "section:$index:${shelf.title}" },
                contentType = { _, _ -> LazyContent.SHELF },
            ) { _, shelf ->
                if (isAppleEditorial) {
                    EditorialGenreShelf(
                        shelf = shelf,
                        palette = palette,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        onItemClick = onSectionItemClick,
                        onSongLongPress = onSongLongPress,
                        onItemLongPress = onSectionItemLongPress,
                        onShowAll = { onActiveShelfChange(shelf) }.takeUnless { isRadioShow },
                        cardRows = if (isAppleCurator && shelf.items.size > 2) 2 else 1,
                    )
                } else {
                    // Apple's rows run on as far as Apple sent them; the heading
                    // opens the rest where there is more.
                    val apple = page.appleCatalogue
                    val canShowAll = if (apple) {
                        shelf.roomId.isNotBlank()
                    } else {
                        shelf.items.size > ARTIST_ROW_MAX_ITEMS
                    }
                    val displayItems = remember(shelf.items, apple) {
                        if (canShowAll && !apple) shelf.items.take(ARTIST_ROW_MAX_ITEMS) else shelf.items
                    }
                    val displayKeys = rememberShelfKeys(displayItems)
                    val years = remember(shelf.items, page.title) { shelf.showsYears(page.title) }
                    if (appleArtist && shelf.layout == ESSENTIAL_ALBUMS_VIEW && shelf.items.all { it.description.isNotBlank() }) {
                        AppleEssentialAlbums(shelf, palette, onSectionItemClick, onSectionItemLongPress)
                    } else Column(Modifier.padding(top = 22.dp)) {
                        SectionHeading(
                            title = shelf.title,
                            palette = palette,
                            onShowAll = if (canShowAll) { { onActiveShelfChange(shelf) } } else null,
                            horizontalPadding = if (appleList) APPLE_LIST_GUTTER else ARTIST_CONTENT_GUTTER,
                            chevron = apple,
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = if (appleList) APPLE_LIST_GUTTER else ARTIST_CONTENT_GUTTER),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            itemsIndexed(
                                displayItems,
                                key = { index, _ -> displayKeys[index] },
                                contentType = { _, _ -> LazyContent.CARD },
                            ) { _, item ->
                                SectionCard(
                                    item = item,
                                    palette = palette,
                                    onClick = { onSectionItemClick(item) },
                                    onLongPress = onSectionItemLongPress?.let { { it(item) } },
                                    subtitle = item.cardSubtitle(years),
                                )
                            }
                        }
                    }
                }
            }
            if (isArtist) aboutItem()
        }
        }

        // The end of an endless mix: the next page is asked for when the last
        // row is the one in view, which is where the listener has to be to
        // have got there. The page's own continuation is the only thing that
        // makes it endless — an ordinary playlist's pages were all fetched
        // long before this, and has no token left to spend.
        if (onLoadMore != null && page.continuation != null) {
            val loadMore by rememberUpdatedState(onLoadMore)
            val loading by rememberUpdatedState(page.loadingMore)
            LaunchedEffect(listState, page.continuation) {
                snapshotFlow {
                    val layout = listState.layoutInfo
                    (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
                }.collect { (lastVisible, total) ->
                    // Ask before the last row is reached: the next page should
                    // already be on the wire when the listener gets there.
                    if (!loading && total > 0 && lastVisible >= total - DETAIL_PREFETCH_DISTANCE) {
                        loadMore()
                    }
                }
            }
        }
    }
} else if (targetShelf.items.isNotEmpty() && targetShelf.items.all { it.videoId != null }) {
    ShelfSongListPage(
        shelf = targetShelf,
        palette = palette,
        currentSong = currentSong,
        isPlaying = isPlaying,
        onSongClick = onSongClick,
        onSongLongPress = onSongLongPress,
        downloadedTint = downloadedTint,
        contentPadding = contentPadding,
    )
} else {
    ArtistShelfGridPage(
        shelf = targetShelf,
        palette = palette,
        onItemClick = onSectionItemClick,
        onItemLongPress = onSectionItemLongPress,
        contentPadding = contentPadding,
        // A row of Home, New or Radio opened whole keeps Apple's order too:
        // by release date, The Top Songs of 2026 opened on the radio charts
        // instead of Global and India. An artist's albums still go by date.
        preserveOrder = isAppleEditorial ||
            page.browseId.startsWith(com.music.bitchord.data.model.SHELF_PAGE_PREFIX) &&
            targetShelf.items.any { it.browseId?.startsWith("apple:") == true },
    )
}
}
}
}
}

/** The app's own theme, for a sheet opened from a page that wears its artwork's. */
private val LocalAppScheme =
    androidx.compose.runtime.compositionLocalOf<androidx.compose.material3.ColorScheme?> { null }

/** Apple's typed destination pages, including its real location-based concerts. */
@Composable
private fun AppleEditorialDestinationDetail(
    page: DetailPage,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    onShelfHeaderClick: (HomeShelf) -> Unit,
    onLinkClick: (AppleEditorialLink) -> Unit,
    onConcertLocation: (String) -> Unit,
    onConcertTicket: (String) -> Unit,
    modifier: Modifier,
) {
    val destination = requireNotNull(page.editorialDestination)
    val palette = rememberArtworkPalette(imageUrl = null)
    val isRoom = destination.kind == "room"
    val heroUrl = page.heroArtworkUrl?.takeIf { it.isNotBlank() }
    val description = page.description?.takeIf { it.isNotBlank() }
    val pull = androidx.compose.foundation.rememberOverscrollEffect()
    LazyColumn(
        state = listState,
        overscrollEffect = pull,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = contentPadding.ends(),
    ) {
        if (isRoom && heroUrl != null) {
            // header_b_artwork: full-bleed 16:9 art under the floating back
            // button, with no large heading below it. The room's artwork
            // carries its title (Shaadi Mubarak), as Apple's does.
            item(key = "apple-destination:hero") {
                AppleRoomHero(
                    imageUrl = heroUrl,
                    contentDescription = page.title,
                    ownBanner = page.heroIsEditorial,
                    pull = pull,
                )
            }
        } else {
            item(key = "apple-destination:title") {
                AppleLargeTitle(
                    title = page.title,
                    topPadding = topBarContentPadding() + 12.dp,
                )
            }
        }
        if (isRoom && description != null) {
            item(key = "apple-destination:description") {
                AppleRoomDescription(description = description)
            }
        }
        when (val state = page.songs) {
            // The shape of a page of rows, not of an album.
            is UiState.Loading -> feedSkeleton(firstIsHero = false)
            is UiState.Error -> item(key = "apple-destination:error") {
                MessageState(state.message)
            }
            is UiState.Success -> {
                val elements = page.editorialElements.orEmpty()
                if (isRoom) {
                    // A room of several rows: each shelf's hairline, heading
                    // and card shape as Apple's MultiRoom layout draws them.
                    // A room that is one list is drawn as Apple's grid instead
                    // (AppleRoomGridPage).
                    itemsIndexed(
                        items = elements,
                        key = { index, element -> "apple-room:${index}:${element.id}" },
                    ) { _, element ->
                        AppleRoomEditorialElement(
                            element = element,
                            onItemClick = { item, _ -> onItemClick(item) },
                            onItemLongPress = onItemLongPress,
                            onShelfHeaderClick = onShelfHeaderClick,
                            onLinkClick = onLinkClick,
                        )
                    }
                } else {
                    itemsIndexed(
                        items = elements,
                        key = { index, element -> "apple-destination:${destination.kind}:$index:${element.id}" },
                    ) { _, element ->
                        if (destination.presentation == "radio") {
                            AppleRadioEditorialElement(
                                element = element,
                                onItemClick = { item, _ -> onItemClick(item) },
                                onLinkClick = onLinkClick,
                                onItemLongPress = onItemLongPress,
                            )
                        } else {
                            AppleNewEditorialElement(
                                element = element,
                                onItemClick = { item, _ -> onItemClick(item) },
                                onItemLongPress = onItemLongPress,
                                onShelfHeaderClick = onShelfHeaderClick,
                                onLinkClick = onLinkClick,
                            )
                        }
                    }
                }
                page.concertHub?.let { hub ->
                    item(key = "apple-concerts:location") {
                        ConcertCityPicker(current = hub.geoHashLocation, onPick = { onConcertLocation(it.hash) })
                    }
                    if (!hub.locationRequired && hub.containers.all { it.events.isEmpty() }) {
                        item(key = "apple-concerts:empty") {
                            MessageState(stringResource(R.string.apple_concerts_empty))
                        }
                    }
                    hub.containers.filter { it.events.isNotEmpty() }.forEach { container ->
                        item(key = "apple-concerts:header:${container.id}") {
                            SectionHeading(com.music.bitchord.ui.components.appleTitle(container.title), palette)
                        }
                        itemsIndexed(
                            items = container.events,
                            key = { index, event -> "apple-concerts:${container.id}:$index:${event.id}" },
                        ) { _, event ->
                            AppleConcertEventRow(
                                event = event,
                                palette = palette,
                                onTicket = onConcertTicket,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppleConcertEventRow(
    event: AppleConcertEvent,
    palette: ArtworkPalette,
    onTicket: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = event.artworkUrl.artworkAt(ROW_ART_PX),
            contentDescription = event.artistName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.elevated),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = event.name,
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (event.artistName.isNotBlank() && event.artistName != event.name) {
                Text(
                    text = event.artistName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val place = listOf(event.venueName, event.address).filter { it.isNotBlank() }
                .joinToString(" · ")
            if (place.isNotBlank()) {
                Text(
                    text = place,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onBackgroundVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val date = concertDate(event)
            if (date.isNotBlank()) {
                Text(
                    text = date,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onBackgroundVariant,
                )
            }
            val ticketUrl = event.ticketUrl
            if (ticketUrl != null) {
                Text(
                    text = listOf(stringResource(R.string.apple_concert_ticket), event.ticketVendor)
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onTicket(ticketUrl) }
                        .padding(vertical = 4.dp),
                )
            }
        }
    }
}

/** When it begins, at the clock of the town it is in. */
private fun concertDate(event: AppleConcertEvent): String {
    if (event.startIso.isBlank()) return ""
    val locale = Locale.getDefault()
    return runCatching {
        val at = ZonedDateTime.parse(event.startIso)
        val there = runCatching { java.time.ZoneId.of(event.timezone) }.getOrNull()?.let(at::withZoneSameInstant) ?: at
        there.format(DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEdMMMyyyyhmm"), locale))
    }.getOrDefault(event.startIso)
}

internal enum class AppleLibraryShelfSort { MINE, DEFAULT, TITLE, RECENTLY_ADDED, ARTIST }

/**
 * The sort chosen on each open library category page, keyed by the page's
 * requestId. Apple puts the sort control in the top bar, which is drawn
 * outside the page, so the choice lives here where both can reach it.
 */
internal object AppleLibrarySortState {
    val byRequest = androidx.compose.runtime.mutableStateMapOf<Long, AppleLibraryShelfSort>()

    /** What the page is sorted by: until one is picked, the listener's own order where they made one. */
    @Composable
    fun of(requestId: Long, collection: String): AppleLibraryShelfSort {
        val own by AppSettings.applePlaylistOrder.collectAsStateWithLifecycle()
        return byRequest[requestId]
            ?: if (collection == "playlists" && own.isNotEmpty()) AppleLibraryShelfSort.MINE else AppleLibraryShelfSort.DEFAULT
    }
}

/** The orders a library category offers; empty where Apple offers none. */
internal fun appleLibrarySortOptions(collection: String): List<AppleLibraryShelfSort> = when (collection) {
    // Saved Videos itself has a row for each kind; the kinds are sorted on their own pages.
    "tv_and_movies" -> emptyList()
    "playlists", "local" -> listOfNotNull(
        AppleLibraryShelfSort.MINE.takeIf {
            collection == "playlists" && AppSettings.applePlaylistOrder.value.isNotEmpty()
        },
        AppleLibraryShelfSort.DEFAULT,
        AppleLibraryShelfSort.TITLE,
        AppleLibraryShelfSort.RECENTLY_ADDED,
    )
    // Purchased TV and films read their credit as the row's artist: a film's
    // director, a show's studio/network. That is the field the ARTIST sort and
    // the search box use, so both belong on these pages.
    "albums", "tv-shows", "movies", "documentaries", "concerts",
    "tv-and-movies", "music_videos", "music-videos" -> listOf(
        AppleLibraryShelfSort.DEFAULT,
        AppleLibraryShelfSort.TITLE,
        AppleLibraryShelfSort.RECENTLY_ADDED,
        AppleLibraryShelfSort.ARTIST,
    )
    else -> emptyList() // Apple's top-level Artists category has no sort control.
}

/** [localizedLabel], callable from outside this file's extension scope. */
@Composable
internal fun appleLibrarySortLabel(sort: AppleLibraryShelfSort): String = sort.localizedLabel()

@Composable
internal fun AppleLibraryShelfSort.localizedLabel(): String = stringResource(
    when (this) {
        AppleLibraryShelfSort.MINE -> R.string.sort_my_order
        AppleLibraryShelfSort.DEFAULT -> R.string.sort_default
        AppleLibraryShelfSort.TITLE -> R.string.sort_title_ascending
        AppleLibraryShelfSort.RECENTLY_ADDED -> R.string.sort_date_added
        AppleLibraryShelfSort.ARTIST -> R.string.artists
    },
)

/** The four its card had, unless the page has come with a cover of its own since. */
internal fun DetailPage.fourCovers(): List<String> =
    if (appleCatalogue && thumbnailUrl.orEmpty().let { it.isNotBlank() && PLACEHOLDER_ART_PATH !in it }) emptyList() else mosaicArtworkUrls

/** What a page without a cover shows for one: a playlist its songs' covers; a list of the library or a chart nothing. */
internal fun coversOfItsSongs(page: DetailPage, songs: List<Song>): List<String> {
    val isPlaylist = page.type == BrowseType.PLAYLIST && page.browseId?.startsWith("apple:library:") != true
    return if (page.thumbnailUrl.isNullOrBlank() && !isPlaylist) emptyList() else placeholderMosaic(page.thumbnailUrl, songs)
}

/**
 * Covers for a playlist whose own art is Apple's generated placeholder (a
 * gradient with the name on it): the first four different releases among its
 * tracks, the same rule the addon uses for the library list's grid. Empty for
 * any page with real artwork.
 */
internal fun placeholderMosaic(thumbnailUrl: String?, songs: List<Song>): List<String> {
    // Nor one with no art at all: its page stood there with a hole where the cover belongs (2026-12-27).
    if (!thumbnailUrl.isNullOrBlank() && PLACEHOLDER_ART_PATH !in thumbnailUrl) return emptyList()
    return songs.asSequence()
        .mapNotNull { it.thumbnailUrl?.takeIf { url -> url.isNotBlank() && PLACEHOLDER_ART_PATH !in url } }
        .distinctBy { it.substringBeforeLast('/') }
        .take(4)
        .toList()
}

/** Where Apple serves the artwork it generates for a playlist that has none. */
private const val PLACEHOLDER_ART_PATH = "/image/thumb/gen/"

/** Local title/credit matching for a complete Apple library category. */
internal fun List<ShelfItem>.matchingAppleLibrary(query: String): List<ShelfItem> {
    if (query.isBlank()) return this
    return filter { item ->
        item.title.contains(query, ignoreCase = true) ||
            item.subtitle.contains(query, ignoreCase = true)
    }
}

/** Apple's collection grid, not a five-card artist carousel or release header. */
/** Where a library row's text starts, and its divider with it: 16 + 64 + 16dp. */
private val APPLE_LIBRARY_ROW_TEXT_START = 96.dp

/**
 * Apple's one-column library row, as measured on the phone against Apple
 * Music for Android: a 64dp cover 16dp in, rows 80dp apart, the title at
 * 18sp starting 96dp in, and no disclosure chevron.
 */
@Composable
private fun AppleLibraryListRow(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    /** An artist: a small round picture in a low row, as Apple's Library has them (measured on the S24 FE, 2026-12-27). */
    artist: Boolean = false,
) {
    val picture = if (artist) CircleShape else RoundedCornerShape(6.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (artist) 56.dp else 80.dp)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress, ahead = item)
            .padding(start = 16.dp, end = PAGE_GUTTER),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.music.bitchord.ui.components.AppleCollectionArtwork(
            item = item,
            artPx = ROW_ART_PX,
            modifier = Modifier
                .size(if (artist) 48.dp else 64.dp)
                .clip(picture)
                .thumbnailBorder(picture)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * A library category's large title, as Apple's: 28sp bold, 36dp in (measured
 * on the phone: the "P" of Playlists 55px tall, 104px from the edge).
 */
@Composable
internal fun AppleLibraryCategoryTitle(
    title: String,
    onAdd: (() -> Unit)?,
    /** The open collection; a playlists page offers the other services' beside its title. */
    playlistProvider: String? = null,
    onPlaylistProvider: ((String) -> Unit)? = null,
    /** The page's search field: under the title, or in one row with it. */
    field: (@Composable (Modifier) -> Unit)? = null,
) {
    // A phone on its side is 400 dp high. The name, the field and an empty row over them took half of it, all the way down
    // the list; now they stand between the back button and the others (2026-12-29).
    // On a tablet's side as well: there the name stood under an empty row, and level with the buttons on every tab.
    val low = com.music.bitchord.ui.components.headInOneRow()
    val menuButton = com.music.bitchord.ui.components.LocalMenuButtonRoom.current
    // The page's own buttons, once it stands: those of the page before are still there as it comes, and as it goes they
    // are the next page's already.
    val settled = com.music.bitchord.ui.LocalPageSettled.current
    val taken = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    if (low) LaunchedEffect(settled) {
        if (settled) androidx.compose.runtime.snapshotFlow { com.music.bitchord.ui.components.TopButtons.width }.collect { taken.intValue = it }
    }
    val takes = with(LocalDensity.current) { taken.intValue.toDp() }.coerceAtLeast(if (playlistProvider == "playlists") 156.dp else 48.dp)
    Row(
        modifier = if (low) {
            Modifier
                .fillMaxWidth()
                .startsAfter { com.music.bitchord.ui.components.WAY_BACK + menuButton() }
                .padding(
                    end = takes + 32.dp,
                    top = com.music.bitchord.ui.components.topBarHeight() - com.music.bitchord.ui.components.TopBarContentHeight,
                )
                .height(com.music.bitchord.ui.components.TopBarContentHeight)
        } else {
            Modifier
                .fillMaxWidth()
                .padding(start = PAGE_GUTTER, end = 8.dp, top = topBarContentPadding() + 2.dp, bottom = 10.dp)
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.displayLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                lineHeight = 34.sp,
            ),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = if (low) 1 else Int.MAX_VALUE,
            modifier = (if (low && field != null) Modifier else Modifier.weight(1f)),
        )
        if (low && field != null) field(Modifier.padding(horizontal = 18.dp).weight(1f).height(40.dp))
        val providerName = PLAYLIST_PROVIDERS.firstOrNull { it.first == playlistProvider }?.second
        if (providerName != null && onPlaylistProvider != null) {
            com.music.bitchord.ui.components.MenuAnchor(
                options = PLAYLIST_PROVIDERS.map { (id, name) ->
                    com.music.bitchord.ui.components.AnchoredMenu.Option(
                        label = name,
                        selected = id == playlistProvider,
                    ) { onPlaylistProvider(id) }
                },
                modifier = Modifier.padding(end = 12.dp),
            ) { open ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(appleWellColor())
                        .clickable(onClick = open)
                        .padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = providerName,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                    )
                    Icon(
                        androidx.compose.material.icons.Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        onAdd?.let { add ->
            // No taller than the title, or Local's stood lower than the other lists'.
            IconButton(onClick = add, modifier = Modifier.height(34.dp).wrapContentHeight(unbounded = true)) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.local_add_folders),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
    if (!low) field?.invoke(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(48.dp))
}

/** A start padding read as it is laid out: the button of the side menu comes and goes with the menu, step by step. */
internal fun Modifier.startsAfter(room: () -> Dp): Modifier = layout { measurable, constraints ->
    val start = room().roundToPx().coerceIn(0, constraints.maxWidth)
    val row = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth - start))
    layout(constraints.maxWidth, row.height) { row.placeRelative(start, 0) }
}

/** Whose playlists the Playlists page can show: its Library collection and its name. */
private val PLAYLIST_PROVIDERS = listOf(
    "playlists" to "Apple Music",
    "spotify_playlists" to "Spotify",
    "youtube_playlists" to "YouTube Music",
)

/** Apple's grey well: #1C1C1E on dark, its light counterpart otherwise. */
@Composable
private fun appleWellColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF1C1C1E) else Color(0xFFE9E9EB)

/**
 * Apple's "Search in …" field: a filled grey box 48dp tall, 20dp from each
 * side, the hint 17dp in, no magnifier, no clear button, no outline.
 */
@Composable
private fun AppleLibrarySearchField(query: String, onQueryChange: (String) -> Unit, hint: String, modifier: Modifier) {
    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = 18.sp,
        color = MaterialTheme.colorScheme.onBackground,
    )
    androidx.compose.foundation.text.BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = textStyle,
        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(appleWellColor()),
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize().padding(horizontal = 17.dp), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = hint,
                        style = textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                inner()
            }
        },
    )
}

/**
 * Apple's Play and Shuffle on a library category: two grey pills 48dp tall,
 * 20dp from the sides and 16dp apart, 30dp under the search field.
 */
@Composable
private fun AppleLibraryPlayPills(onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = if (com.music.bitchord.ui.components.headInOneRow()) 14.dp else 30.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AppleLibraryPill(androidx.compose.material.icons.Icons.Rounded.PlayArrow, stringResource(R.string.play), onPlay, Modifier.weight(1f))
        AppleLibraryPill(androidx.compose.material.icons.Icons.Rounded.Shuffle, stringResource(R.string.shuffle), onShuffle, Modifier.weight(1f))
    }
}

@Composable
private fun AppleLibraryPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .background(appleWellColor())
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/**
 * Two albums of Apple's Albums grid: 16dp in and 16dp apart, square covers
 * (168dp on this phone), the title and artist under each at 18sp.
 */
@Composable
private fun AppleLibraryAlbumRow(
    row: List<ShelfItem>,
    columns: Int,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        row.forEach { item ->
            Column(
                Modifier
                    .weight(1f)
                    .longPressMenuClickable(
                        onClick = { onItemClick(item) },
                        onLongClick = onItemLongPress?.let { { it(item) } },
                        ahead = item,
                    ),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .thumbnailBorder(RoundedCornerShape(8.dp))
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
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** Library › Local's invitation to add folders, shown until the first one is. */
@Composable
private fun LocalAddFoldersRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.CreateNewFolder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.local_add_folders),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.local_add_folders_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AppleLibraryPosterCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
    aspect: Float = 2f / 3f,
) {
    Column(modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspect)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress, ahead = item),
        ) {
            AsyncImage(
                model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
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

/** So many saved films, and there is a field to search them. */
private const val SEARCHED_FROM = 9

@Composable
private fun AppleLibraryShelfCategory(
    page: DetailPage,
    collection: String,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    modifier: Modifier,
    /** A "+" beside the title; only Library › Local has one. */
    onPlaylistProvider: ((String) -> Unit)? = null,
    onAdd: (() -> Unit)? = null,
    /** Albums' Play and Shuffle: every library song, shuffled or not. */
    onPlayAll: ((shuffle: Boolean) -> Unit)? = null,
) {
    val palette = rememberArtworkPalette(imageUrl = null)
    var query by rememberSaveable(page.requestId) { mutableStateOf("") }
    val sort = AppleLibrarySortState.of(page.requestId, collection)
    val ownOrder by AppSettings.applePlaylistOrder.collectAsStateWithLifecycle()
    ArrangePageEffects(page.browseId)
    val arranging = Arranging.on(page.browseId)
    val arrangeDrag = rememberArrangeDrag(listState, arranging)
    val rawItems = page.sections.firstOrNull()?.items.orEmpty()
    // On Local, All Songs and Downloaded stay at the top whatever the sort:
    // they are places, and only the playlists under them are ordered.
    // On Playlists, Favourite Songs stays first, as in Apple Music.
    val pinnedLocal: (ShelfItem) -> Boolean = { item ->
        (collection == "local" && (item.browseId == "local:all" || item.browseId == "local:downloads")) ||
            (collection == "playlists" && item.isFavoritesPlaylist)
    }
    val hasLocalFolders = collection == "local" &&
        rawItems.any { it.browseId?.startsWith("local:folder:") == true }
    val items = remember(rawItems, query, sort, ownOrder) {
        val pinned = rawItems.filter(pinnedLocal).matchingAppleLibrary(query)
        val matching = rawItems.filterNot(pinnedLocal).matchingAppleLibrary(query)
        pinned + when (sort) {
            AppleLibraryShelfSort.DEFAULT -> matching
            AppleLibraryShelfSort.MINE -> matching.inOrder(ownOrder)
            AppleLibraryShelfSort.TITLE -> matching.sortedWith(
                compareBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
            AppleLibraryShelfSort.RECENTLY_ADDED -> matching.sortedByDescending {
                it.dateAdded.orEmpty()
            }
            AppleLibraryShelfSort.ARTIST -> matching.sortedWith(
                compareBy<ShelfItem, String>(String.CASE_INSENSITIVE_ORDER) { it.subtitle }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
        }
    }
    val opening = firstFramesOf(items.isNotEmpty(), listState)
    val posterGrid = collection in setOf(
        "movies", "documentaries", "concerts",
        "tv-shows", "tv-and-movies", "tv_and_movies",
    )
    // Apple TV+ series only come as Apple's 16:9 cards (title lockup on
    // them; its tall art has none), so they go two across at their own
    // shape instead of being cut into posters.
    val wideCards = posterGrid && rawItems.firstOrNull()?.browseId
        ?.startsWith(com.music.bitchord.data.apple.AppleSources.TV_SHOW_PREFIX) == true
    val window = com.music.bitchord.ui.components.windowWidth()
    val covers = com.music.bitchord.ui.components.WideGrid.covers(window)
    val perRow = if (wideCards) com.music.bitchord.ui.components.WideGrid.wide(window) else com.music.bitchord.ui.components.WideGrid.posters(window)
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    val low = com.music.bitchord.ui.components.headInOneRow()
    // They stay; only the list under them scrolls, as in Apple's library.
    // A handful of saved films is seen at a glance: a field to search them only pushed them down.
    val few = collection.startsWith("saved_videos") && rawItems.size < SEARCHED_FROM
    AppleLibraryCategoryTitle(
        title = page.title,
        onAdd = onAdd,
        playlistProvider = collection,
        onPlaylistProvider = onPlaylistProvider,
        field = if (few) null else { place ->
            AppleLibrarySearchField(
                query = query,
                onQueryChange = { query = it },
                hint = stringResource(R.string.apple_library_search_in, page.title),
                modifier = place,
            )
        },
    )
    LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = contentPadding.ends(),
    ) {
        if (onPlayAll != null && collection == "albums") {
            item(key = "apple-library-category:play") {
                AppleLibraryPlayPills(
                    onPlay = { onPlayAll(false) },
                    onShuffle = { onPlayAll(true) },
                )
            }
        }
        when (val state = page.songs) {
            // Rows where covers will stand were a second page before the first.
            is UiState.Loading -> if (collection != "albums" && !posterGrid) detailSkeleton(false)
            is UiState.Error -> item(key = "apple-library-category:error") {
                if (collection.startsWith("saved_videos")) PlaceEmpty(
                    Icons.Rounded.Movie, VideoTint, uiText("Films, shows and videos you add to your library appear here."),
                ) else MessageState(state.message)
            }
            is UiState.Success -> {
                if (rawItems.isNotEmpty() && items.isEmpty()) {
                    item(key = "apple-library-category:no-matches") {
                        MessageState(stringResource(R.string.nothing_matches, query))
                    }
                }
                if (collection == "albums") {
                    item(key = "apple-library-category:grid-top") { Spacer(Modifier.height(if (low) 18.dp else 32.dp)) }
                    itemsIndexed(
                        items = items.chunked(covers),
                        key = { index, row ->
                            "apple-library-category:albums:$index:${row.first().browseId ?: row.first().title}"
                        },
                    ) { _, row ->
                        AppleLibraryAlbumRow(
                            row = row,
                            columns = covers,
                            onItemClick = onItemClick,
                            onItemLongPress = onItemLongPress,
                        )
                    }
                } else if (posterGrid) {
                    itemsIndexed(
                        items = items.chunked(perRow),
                        key = { index, row ->
                            "apple-library-category:grid:$index:${row.first().browseId ?: row.first().title}"
                        },
                    ) { _, row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            row.forEach { item ->
                                AppleLibraryPosterCard(
                                    item = item,
                                    onClick = { onItemClick(item) },
                                    onLongPress = onItemLongPress?.let { { it(item) } },
                                    modifier = Modifier.weight(1f),
                                    aspect = if (wideCards) 16f / 9f else 2f / 3f,
                                )
                            }
                            repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } else {
                    // Measured on Apple's: 22dp from the search field to the
                    // first row's divider.
                    item(key = "apple-library-category:list-top") { Spacer(Modifier.height(if (low) 10.dp else 22.dp)) }
                    itemsIndexed(
                        items = when {
                            arranging != null -> items.filter(pinnedLocal)
                            opening < items.size -> items.take(opening)
                            else -> items
                        },
                        key = { index, item ->
                            "apple-library-category:row:$index:${item.browseId ?: item.videoId ?: item.title}"
                        },
                    ) { index, item ->
                        // Apple rules a line above every row, the first one
                        // included, from the text's edge to the screen's. Between
                        // artists it runs to the margin, and there is none on top.
                        val artists = collection == "artists"
                        Column(rowComes(opening)) {
                        if (!artists || index > 0) HorizontalDivider(
                            modifier = if (artists) {
                                Modifier.padding(start = 80.dp, end = PAGE_GUTTER)
                            } else {
                                Modifier.padding(start = APPLE_LIBRARY_ROW_TEXT_START)
                            },
                            thickness = 0.5.dp,
                            color = palette.divider,
                        )
                        AppleLibraryListRow(
                            item = item,
                            onClick = { onItemClick(item) },
                            onLongPress = onItemLongPress?.let { { it(item) } },
                            artist = artists,
                        )
                        }
                    }
                    if (arranging != null && arrangeDrag != null) {
                        arrangeRows(arranging, arrangeDrag) { row ->
                            AppleLibraryListRow(item = row as ShelfItem, onClick = {}, onLongPress = null)
                        }
                    }
                }
                if (onAdd != null && !hasLocalFolders && query.isBlank()) {
                    item(key = "apple-library-category:add-folders") {
                        LocalAddFoldersRow(onClick = onAdd)
                    }
                }
            }
        }
    }
    }
}

/**
 * An album or playlist: the title, credit, meta and action buttons that sit
 * over the foot of the artwork.
 *
 * The artwork itself is not here — [PageBackground] draws it, pinned behind
 * the list while this scrolls over it. What this item holds in
 * its place is a spacer of exactly the picture's height, which is what keeps
 * the two in step: the list reserves the room, the background fills it.
 */
/** The cover at the sizes lists and cards use, only if the phone already holds it. */
@Composable
private fun CachedCover(url: String?, onDrawn: () -> Unit = {}) {
    val context = androidx.compose.ui.platform.LocalContext.current
    for (px in intArrayOf(ROW_ART_PX, CARD_ART_PX)) {
        val request = remember(url, px) {
            ImageRequest.Builder(context)
                .data(url.artworkAt(px))
                .networkCachePolicy(coil3.request.CachePolicy.DISABLED)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onSuccess = { onDrawn() },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Apple's two header styles, measured off its app (2026-12-16): an album is
 * a bold 22 over a plain 20, 28.4 between their baselines; a playlist a medium
 * 20 over a plain 20, 25 apart.
 */
@Composable
private fun appleHeaderTitle(isPlaylist: Boolean) = MaterialTheme.typography.titleLarge.copy(
    fontWeight = if (isPlaylist) FontWeight.Medium else FontWeight.Bold,
    fontSize = if (isPlaylist) 20.5.sp else 22.sp,
    lineHeight = if (isPlaylist) 25.sp else 28.sp,
    letterSpacing = 0.sp,
)

@Composable
private fun appleHeaderCredit(isPlaylist: Boolean) = MaterialTheme.typography.titleLarge.copy(
    fontWeight = FontWeight.Normal,
    fontSize = if (isPlaylist) 20.5.sp else 20.sp,
    lineHeight = 25.sp,
    letterSpacing = 0.sp,
)

/**
 * Apple's album and playlist header.
 *
 * The reference lays a wide 1.56 editorial photo at the top, overlaps a
 * smaller square cover at its foot, then left-aligns a 34sp title, the
 * 22sp credit, the metadata line and a pair of full-width Play/Shuffle pills.
 * The old release header centred a 22sp title over a square sleeve and used
 * five circular icons, which is a different page.
 */
@Composable
private fun AppleReleaseHeader(
    page: DetailPage,
    palette: ArtworkPalette,
    topPadding: Dp,
    uber: Boolean,
    /**
     * The cover beside the words instead of over them. The bars stand over the lower third
     * of a phone held sideways, and one under the other left the title and Play behind them.
     */
    sideways: Boolean,
    /** Apple's header for tablets, see [WIDE_HEADER_FROM]. */
    wide: Boolean,
    /** The largest the cover may be, so that what is under it stays on the first screen. */
    coverLimit: Dp,
    description: String?,
    canvas: CanvasArtwork?,
    headerVisible: Boolean,
    trackCount: Int,
    songs: List<Song>,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onDownload: (List<Song>) -> Unit,
    onArtistClick: (String, String) -> Unit,
    onCuratorClick: (String, String) -> Unit = { _, _ -> },
    onToggleLibrary: (() -> Unit)?,
    appleScheme: Boolean = false,
) {
    val isPlaylist = page.type == BrowseType.PLAYLIST
    val credit = page.curator
        ?.takeIf { it.isNotBlank() }
        ?: page.subtitle.takeIf { it.isNotBlank() }
        // An album's tracks name its artist; a playlist's first track does
        // not name whoever made the playlist, so a playlist shows no line.
        ?: if (isPlaylist) "" else songs.firstOrNull()?.artist.orEmpty()
    val count = page.trackCount ?: trackCount
    val duration = page.durationMs?.let { appleDuration(it) }
        ?: songs.playtime(count)
    val year = page.releaseDate?.take(4)?.takeIf { it.all(Char::isDigit) }
    val albumMeta = listOfNotNull(
        page.genre,
        year,
        if (count > 0) pluralStringResource(R.plurals.song_count_plural, count, count) else null,
        duration,
    ).inLine()
    val updated = page.lastUpdated?.let { appleUpdatedLabel(it) }
    // A playlist's header carries only the update stamp; an album's carries
    // the release line. The audio badges sit beside it, not on a row of their
    // own — Musicify's caption_and_audio_badges_flexbox.
    // A playlist Apple gives no date for (the listener's own) says what it holds.
    val caption = if (isPlaylist) updated ?: albumMeta else albumMeta.takeIf { it.isNotBlank() } ?: updated
    // An Apple album says what it is on one line, genre, year and sound; how many songs and how
    // long is under them, and the Digital Master with it (Apple's own page, 2026-12-26).
    val album = !isPlaylist && page.appleCatalogue
    val albumWords = if (album) listOfNotNull(page.genre, year) else emptyList()
    val badges = appleQualityBadges(page, songs).let { if (album) it - DIGITAL_MASTER else it }
    // The listener's own playlist: already theirs, so the transport's third
    // button is its settings (⋯) rather than an add-to-library that does
    // nothing, and the title loses its own ⋯.
    val captionLine = listOfNotNull(
        (if (album) albumWords.joinToString() else caption)?.takeIf { it.isNotBlank() },
        badges.joinToString(" · ").takeIf { it.isNotBlank() },
    ).joinToString("  ·  ")

    val glow = remember(page.artworkBgColor, page.artworkTextColor, appleScheme) {
        if (appleScheme && !uber) AppleCollectionScheme.contrastGradient(page.artworkBgColor, page.artworkTextColor) else null
    }
    // From the page's fill as it is now, which light mode lightens.
    val coverShadow = if (appleScheme && !uber && !page.pageBackgroundColor.isNullOrBlank()) {
        AppleCollectionScheme.artworkShadow(palette.wash)
    } else {
        null
    }
    val density = LocalDensity.current
    val glowPaint = remember { android.graphics.Paint().apply { isDither = true } }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val color = glow ?: return@drawBehind
                // ViewOnLayoutChangeListenerC22062L5: a radial gradient of
                // radius w/2 centred in the header, scaled 2x about that
                // centre and lifted by (w - coverH) / 2. Apple's header
                // starts 10dp above the cover; ours also carries the
                // toolbar's room, which is left out of its height.
                val top = with(density) { topPadding.toPx() }
                val w = size.width
                val h = size.height - top
                if (w > h * 1.2f) {
                    // A header wider than it is high: the same light, drawn into its own shape, so that it ends nowhere
                    // (2026-12-28: it stopped at a line across the songs).
                    glowPaint.shader = android.graphics.RadialGradient(
                        0f, 0f, 1f, intArrayOf(color.toArgb(), color.copy(alpha = 0f).toArgb()), null, android.graphics.Shader.TileMode.CLAMP,
                    )
                    drawIntoCanvas {
                        it.nativeCanvas.save()
                        it.nativeCanvas.translate(w / 2f, size.height / 2f)
                        it.nativeCanvas.scale(w / 2f, size.height * 0.62f)
                        it.nativeCanvas.drawRect(-1f, -1f, 1f, 1f, glowPaint)
                        it.nativeCanvas.restore()
                    }
                    return@drawBehind
                }
                val coverH = w - with(density) { 136.dp.toPx() }
                val centre = androidx.compose.ui.geometry.Offset(
                    w / 2f,
                    top + h / 2f - (w - coverH) / 2f,
                )
                // A few percent of white across the whole width is only a
                // handful of 8-bit levels: drawn dithered, or it shows rings.
                glowPaint.shader = android.graphics.RadialGradient(
                    centre.x, centre.y, w,
                    intArrayOf(color.toArgb(), color.copy(alpha = 0f).toArgb()),
                    null,
                    android.graphics.Shader.TileMode.CLAMP,
                )
                drawIntoCanvas {
                    it.nativeCanvas.drawRect(-w / 2f, centre.y - h, w * 1.5f, centre.y + h, glowPaint)
                }
            },
    ) {
        // header_non_uber_cover_art_margin_horiz = 72dp each side; the square
        // cover is the width that remains. The uber header uses the same
        // square as an invisible spacer, which is what places its title over
        // the 3:4 editorial image.
        // Apple's app as it ships now (measured on the user's phone,
        // 2026-12-16) leaves 68dp each side of the square cover.
        val coverSide = (maxWidth - if (uber) 144.dp else 136.dp).coerceAtMost(coverLimit).coerceAtLeast(0.dp)

        val cover: @Composable (Dp) -> Unit = { coverSide ->
            // A playlist always has one: its songs' covers where it has none of its own, a note until they are there.
            if (page.thumbnailUrl != null || isPlaylist) {
                val coverShape = RoundedCornerShape(14.dp)
                // Never the square first and the tall moving header after
                // it: until the page says which it has, its place is empty.
                val headerKnown = page.songs !is UiState.Loading || remember(page.browseId) {
                    !com.music.bitchord.data.apple.ReleaseLooks.headerUnknown(page.browseId)
                }
                val coverAlpha by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (headerKnown) 1f else 0f,
                    label = "coverKnown",
                )
                // The card's cover flies here and stays until this one is drawn: see [CoverFlights].
                var coverDrawn by remember(page.browseId) { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .size(coverSide)
                        .graphicsLayer { alpha = coverAlpha }
                        .flightHead(coverShape) { coverDrawn && coverAlpha == 1f }
                        .drawBehind {
                            // C22210U1: a transparent 8dp-rounded rect
                            // the size of the cover, casting a shadow
                            // of blur 8dp, dy 3dp, in Apple's colour.
                            val shade = coverShadow ?: return@drawBehind
                            drawIntoCanvas { canvas ->
                                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                    style = android.graphics.Paint.Style.FILL
                                    color = android.graphics.Color.TRANSPARENT
                                    setShadowLayer(8.dp.toPx(), 0f, 3.dp.toPx(), shade.toArgb())
                                }
                                val r = 8.dp.toPx()
                                canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint)
                            }
                        }
                        .clip(coverShape)
                        // No stroke: on a dark cover it read as a frame
                        // the artwork didn't fill.
                        .background(palette.elevated),
                ) {
                    // The card's own grid first, so the header is the
                    // picture the listener just tapped from the first
                    // frame; the tracks' covers only for a page opened
                    // without one (a link, a search row).
                    val mosaic = remember(page.thumbnailUrl, page.mosaicArtworkUrls, songs) {
                        page.fourCovers().ifEmpty { placeholderMosaic(page.thumbnailUrl, songs) }
                    }
                    // The copy the list already drew, until the sharp one
                    // lands: no grey square while it downloads.
                    if (mosaic.size < 4) CachedCover(mosaic.firstOrNull() ?: page.thumbnailUrl) { coverDrawn = true } else {
                        // What stood here before stays under the four until they are there: Apple's stand-in, then the
                        // four as small as the card had them.
                        CachedCover(page.thumbnailUrl)
                        com.music.bitchord.ui.components.AppleCollectionArtwork(
                            item = ShelfItem(page.title, "", null, videoId = null, browseId = null, mosaicArtworkUrls = mosaic),
                            artPx = CARD_ART_PX,
                            modifier = Modifier.matchParentSize(),
                            contentDescription = null,
                        )
                    }
                    // A playlist with Apple's placeholder art shows the
                    // covers of its first releases, 2x2, as in the library.
                    com.music.bitchord.ui.components.AppleCollectionArtwork(
                        item = ShelfItem(
                            title = page.title,
                            subtitle = "",
                            thumbnailUrl = page.thumbnailUrl?.takeIf { it.isNotBlank() } ?: mosaic.firstOrNull(),
                            videoId = null,
                            browseId = null,
                            mosaicArtworkUrls = mosaic,
                        ),
                        artPx = HEADER_ART_PX,
                        modifier = Modifier.matchParentSize(),
                        onDrawn = { coverDrawn = true },
                    )
                    // Musicify's non-uber header puts a TextureView over
                    // the square cover — see
                    // epoxy_layout_collection_page_header. The still art
                    // stays underneath until the first frame lands, so a
                    // slow decode is a still cover rather than a hole.
                    canvas?.let { clip ->
                        HeaderClip(
                            clip = clip,
                            landed = com.music.bitchord.ui.motion.pageLanded(page.browseId, clipFrom()),
                            isPlaying = headerVisible,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(coverSide))
            }
        }
        val edge = if (wide) 0.dp else 16.dp
        val lines = if (wide) TextAlign.Start else TextAlign.Center
        // A text that came only with the page's answer opens its place: the buttons and the songs jumped down to make room.
        val notes: @Composable (Dp?) -> Unit = { gutter -> Box(Modifier.animateContentSize(tween(260))) {
            if (!description.isNullOrBlank()) {
                // The card's own line is not the page's text: shown first, it was changed for another
                // one and the songs moved down a line with it. Two lines are kept free instead.
                val coming = page.appleCatalogue && page.songs is UiState.Loading
                Box(if (coming) Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics {} else Modifier) {
                    AppleNotesPreview(
                        title = page.title,
                        text = description.sentencesInOrder(),
                        ink = palette.onBackground,
                        quiet = palette.appleQuiet(),
                        inline = isPlaylist,
                        minLines = if (coming) 2 else 1,
                        edge = gutter,
                    )
                }
            }
        } }
        val words: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
            Box(Modifier.fillMaxWidth().padding(horizontal = edge)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(if (wide) Alignment.CenterStart else Alignment.Center)
                        // Apple's runs to 35dp from the screen's edges before it takes a second line.
                        .padding(horizontal = if (wide) 0.dp else if (page.appleCatalogue) 16.dp else 36.dp),
                ) {
                    Text(
                        text = page.title,
                        style = appleHeaderTitle(isPlaylist).let { if (wide) it.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold) else it },
                        color = palette.onBackground,
                        textAlign = lines,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!isPlaylist && songs.any { it.isExplicit == true }) {
                        Spacer(Modifier.width(6.dp))
                        com.music.bitchord.ui.components.ExplicitMark(palette.onBackground, Modifier.size(17.dp))
                    }
                }
            }
            if (credit.isNotBlank()) {
                // A playlist's credit is its curator, whose page Apple opens
                // from the name; only an album's credit is its first artist.
                val curatorId = page.curatorBrowseId?.takeIf { isPlaylist }
                val artistId = if (isPlaylist) null else songs.firstOrNull()?.artistId
                Text(
                    text = credit,
                    style = appleHeaderCredit(isPlaylist),
                    color = palette.onBackground,
                    textAlign = lines,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(horizontal = edge)
                        .padding(top = if (isPlaylist) 0.dp else 2.5.dp)
                        .then(
                            if (curatorId != null) {
                                Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onCuratorClick(curatorId, credit) }
                            } else if (artistId != null) {
                                Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onArtistClick(artistId, credit) }
                            } else {
                                Modifier
                            },
                        ),
                )
            }
            if (captionLine.isNotBlank()) {
                AppleCaptionWithBadges(
                    caption = caption?.takeIf { it.isNotBlank() && !album },
                    words = albumWords,
                    badges = badges,
                    color = palette.appleQuiet(),
                    modifier = Modifier.padding(horizontal = edge, vertical = 4.dp),
                )
            } else if (page.appleCatalogue && (isPlaylist || page.songs is UiState.Loading)) {
                // The tapped card carries the title and credit but not Apple's
                // date, nor an album's release line and badges. Their lines are
                // kept until the answer brings them, the very ones, so the
                // buttons below never move.
                AppleCaptionWithBadges(
                    caption = " ".takeIf { isPlaylist },
                    words = if (isPlaylist) emptyList() else listOf("Pop", "2000"),
                    badges = if (isPlaylist) emptyList() else listOf("Lossless"),
                    color = Color.Transparent,
                    modifier = Modifier.padding(horizontal = edge, vertical = 4.dp).clearAndSetSemantics {},
                )
            }

            if (wide) {
                Spacer(Modifier.height(10.dp))
                notes(0.dp)
            }

            // Musicify's uber header always carries the transport. Keeping it
            // while the first page of tracks is still on the wire avoids the
            // header collapsing and then growing again a second later.
            if (songs.isNotEmpty() || page.appleCatalogue) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().restingWhen(page.songs is UiState.Error),
                    // Apple's playlists have them a little further apart than its albums.
                    horizontalArrangement = Arrangement.spacedBy(if (isPlaylist) 16.dp else 12.dp, if (wide) Alignment.Start else Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleIconButton(
                        icon = BitChordIcons.Shuffle,
                        contentDescription = stringResource(R.string.shuffle),
                        palette = palette,
                        onClick = onShuffle,
                        size = 48.dp,
                        lightFill = true,
                    )
                    ApplePillButton(
                        label = stringResource(R.string.play),
                        primary = true,
                        onClick = onPlay,
                        modifier = Modifier.width(160.dp),
                        palette = palette,
                        icon = BitChordIcons.Play,
                        height = 48.dp,
                    )
                    when {
                        onToggleLibrary != null -> CircleIconButton(
                            icon = if (page.library?.saved == true) BitChordIcons.Check else BitChordIcons.Plus,
                            contentDescription = if (page.library?.saved == true) {
                                stringResource(R.string.remove_from_library)
                            } else {
                                stringResource(R.string.add_to_library)
                            },
                            palette = palette,
                            onClick = onToggleLibrary,
                            size = 48.dp,
                            lightFill = true,
                        )
                        // Already the listener's own: Apple has the download here.
                        else -> DownloadListButton(songs, palette, onDownload, size = 48.dp, lightFill = true)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (wide) {
                // Beside the page's own buttons where the window has the room, else under them, and the cover
                // no wider than leaves shuffle, Play and the third button theirs.
                val beside = this@BoxWithConstraints.maxWidth >= WIDE_BESIDE_FROM
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = if (beside) WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 14.dp else topPadding,
                            bottom = 20.dp,
                        )
                        .padding(start = if (beside) 84.dp else 24.dp, end = if (beside) SIDEWAYS_BUTTONS else 24.dp)
                        // The panel's button stands before the way back.
                        .then(if (beside) Modifier.besideMenuButton() else Modifier),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    cover(minOf(WIDE_COVER, coverLimit * 0.84f, this@BoxWithConstraints.maxWidth * 0.36f))
                    Spacer(Modifier.width(28.dp))
                    // Words and buttons come with the cover, as one piece.
                    Column(modifier = Modifier.weight(1f).flightName(), horizontalAlignment = Alignment.Start, content = words)
                }
            } else if (sideways) {
                // Between the back button and the page's own buttons, level with them.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 12.dp)
                        .padding(start = 84.dp, end = SIDEWAYS_BUTTONS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    cover(SIDEWAYS_COVER)
                    Column(
                        modifier = Modifier.weight(1f).flightName(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        content = words,
                    )
                }
            } else {
                Spacer(Modifier.height(topPadding + if (uber) 10.dp else 6.dp))
                if (!uber) {
                    cover(coverSide)
                    Spacer(Modifier.height(22.dp))
                } else {
                    Spacer(Modifier.height(coverSide + 15.dp))
                }
                Column(Modifier.fillMaxWidth().flightName(), horizontalAlignment = Alignment.CenterHorizontally, content = words)
            }

            if (!wide) Column(Modifier.fillMaxWidth().flightName(), horizontalAlignment = Alignment.CenterHorizontally) { notes(null) }
            if (page.appleCatalogue && page.songs !is UiState.Error) {
                if (isPlaylist) {
                    AppleLine(palette, start = APPLE_LIST_GUTTER, end = APPLE_LIST_GUTTER, thickness = 0.5.dp)
                } else {
                    AppleLine(palette)
                }
            }
        }
    }
}

/**
 * Apple's two-line notes under the buttons. Cut short, they end in MORE,
 * which opens the whole text under the title (Musicify's `ellipsize_more`
 * and `collection_notes_dialog`).
 */
@Composable
private fun AppleNotesPreview(
    title: String,
    text: String,
    ink: Color,
    quiet: Color,
    /** A playlist's: MORE right after the last word that fits. An album's fades out before it. */
    inline: Boolean,
    minLines: Int = 1,
    /** From the edge of where it stands, if not the page's own. */
    edge: Dp? = null,
) {
    var cut by remember(text) { mutableStateOf(false) }
    // Where the words themselves end: English notes on an Urdu page end on the right.
    var endsRight by remember(text) { mutableStateOf(true) }
    var moreWidth by remember { mutableIntStateOf(0) }
    var open by remember(text) { mutableStateOf(false) }
    val more = stringResource(R.string.notes_more)
    val gutter = edge ?: if (inline) APPLE_LIST_GUTTER else PAGE_GUTTER
    val leftToRight = LocalLayoutDirection.current == LayoutDirection.Ltr
    val room = airy(text, 0.6.sp)
    if (inline && leftToRight) {
        val style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 18.sp, letterSpacing = room)
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = gutter, end = gutter, bottom = 16.dp)) {
            val width = constraints.maxWidth
            val shown = remember(text, width, style, more, ink) {
                notesUpToMore(text, more, ink) { !measurer.measure(it, style, maxLines = 2, constraints = androidx.compose.ui.unit.Constraints(maxWidth = width)).hasVisualOverflow }
            }
            cut = shown.length != text.length
            Text(
                text = shown,
                style = style,
                color = quiet,
                minLines = minLines,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth().clickable(enabled = cut) { open = true },
            )
        }
    } else Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = cut) { open = true }
            .padding(start = gutter, end = gutter, bottom = 15.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 15.sp,
                lineHeight = 20.sp,
                letterSpacing = room,
                // Apple writes these in English for Urdu too: they read from their own side.
                textDirection = TextDirection.Content,
            ),
            color = quiet,
            minLines = minLines,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = {
                cut = it.hasVisualOverflow
                val last = it.getLineEnd(it.lineCount - 1, visibleEnd = true) - 1
                endsRight = last < 0 || it.getBidiRunDirection(last) == androidx.compose.ui.text.style.ResolvedTextDirection.Ltr
            },
            // The second line fades out before MORE, as Apple's does.
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { compositingStrategy = if (cut) androidx.compose.ui.graphics.CompositingStrategy.Offscreen else androidx.compose.ui.graphics.CompositingStrategy.Auto }
                .drawWithContent {
                    drawContent()
                    if (!cut) return@drawWithContent
                    val clear = moreWidth + 8.dp.toPx()
                    val fade = 56.dp.toPx()
                    val from = if (endsRight) size.width - clear - fade else clear + fade
                    val to = if (endsRight) size.width - clear else clear
                    drawRect(
                        brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = from, endX = to),
                        topLeft = Offset(0f, size.height / 2f),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstOut,
                    )
                },
        )
        if (cut) {
            Text(
                text = more,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 12.5.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = ink,
                modifier = Modifier
                    .align(if (endsRight) androidx.compose.ui.AbsoluteAlignment.BottomRight else androidx.compose.ui.AbsoluteAlignment.BottomLeft)
                    .onSizeChanged { moreWidth = it.width },
            )
        }
    }
    AppleNotesSheet(open, { open = it }, title, text)
}

/** The whole of Apple's notes, or of an artist's life, over the lower part of the page. */
@Composable
internal fun AppleNotesSheet(open: Boolean, onOpen: (Boolean) -> Unit, title: String, text: String) {
    com.music.bitchord.ui.motion.KeepWhileLeaving(Unit.takeIf { open }, { onOpen(true) }) {
        // Apple's sheet wears the app's theme: white by day, black by night.
        val sheet = LocalAppScheme.current ?: MaterialTheme.colorScheme
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { onOpen(false) },
            // To the very bottom of the screen: inset, the page showed through
            // the strip where the navigation bar is.
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            val notesView = androidx.compose.ui.platform.LocalView.current
            androidx.compose.runtime.SideEffect {
                (notesView.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let {
                    it.setDimAmount(0f)
                    it.setWindowAnimations(0)
                }
            }
            val sheetMotion = com.music.bitchord.ui.motion.rememberDrawerMotion()
            Box(
                contentAlignment = Alignment.BottomCenter,
                // The page behind stays as it is: nothing of ours dims one (user). The sheet stands out by its own colour.
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        onClickLabel = appText("Close"),
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                    ) { onOpen(false) },
            ) {
                val paper = if (sheet.background.luminance() < 0.5f) Color(0xFF1C1C1E) else sheet.background
                val edge = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        // Lines of a readable length on a tablet.
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        // As tall as the text, up to most of the screen: a
                        // short note left a page of white under it (2026-12-22).
                        .heightIn(max = com.music.bitchord.ui.theme.windowHeightDp() * 0.78f)
                        .drawerPlace(sheetMotion)
                        .nestedScroll(rememberDrawerScroll(sheetMotion) { onOpen(false) })
                        .drawerDrag(sheetMotion) { onOpen(false) }
                        .shadow(20.dp, edge, clip = false)
                        .clip(edge)
                        .background(paper)
                        .border(0.5.dp, sheet.onBackground.copy(alpha = 0.14f), edge)
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) {}
                        .padding(horizontal = 20.dp),
                ) {
                    Box(
                        Modifier
                            .padding(top = 8.dp)
                            .size(width = 36.dp, height = 5.dp)
                            .background(sheet.onBackground.copy(alpha = 0.22f), CircleShape),
                    )
                    // A page named in its art has no title: no empty line for it.
                    if (title.isNotBlank()) Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp),
                        color = sheet.onBackground,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 16.dp),
                    )
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp),
                        color = sheet.onBackground,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(top = if (title.isBlank()) 20.dp else 0.dp, bottom = 24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ApplePillButton(
    label: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    palette: ArtworkPalette,
    icon: ImageVector? = null,
    height: Dp = 46.dp,
) {
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(if (primary) palette.onBackground else palette.elevated)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (primary) palette.background else palette.onBackground,
                    modifier = Modifier.size(19.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (primary) palette.background else palette.onBackground,
                maxLines = 1,
            )
        }
    }
}

/** Apple's margin on a playlist; an album has the app's own, 20. */
private val APPLE_LIST_GUTTER = 16.dp

/** One of Apple's lines: 1dp on an album, half that on a playlist, from the margin or the titles to the other margin. */
@Composable
private fun AppleLine(palette: ArtworkPalette, start: Dp = PAGE_GUTTER, end: Dp = PAGE_GUTTER, thickness: Dp = 1.dp) = HorizontalDivider(
    modifier = Modifier.padding(start = start, end = end),
    thickness = thickness,
    color = palette.appleLine(),
)

/**
 * The room Apple leaves between small letters. Not between those that are joined, Hindi's and Urdu's:
 * there it tears the words apart.
 */
@Composable
private fun airy(text: String, room: androidx.compose.ui.unit.TextUnit): androidx.compose.ui.unit.TextUnit =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl || text.any { it.code in 0x0590..0x10FF || it.code in 0xFB1D..0xFEFC }) 0.sp else room

/** An artist's five best-known songs as Apple lists them: the album and its year instead of the artist's name again. */
@Composable
private fun AppleTopSongs(
    songs: List<Song>,
    palette: ArtworkPalette,
    downloadedTint: Color?,
    currentSong: Song?,
    isPlaying: Boolean,
    onSongClick: (Song) -> Unit,
    onSongLongPress: (Song) -> Unit,
    /** Side by side on a big screen, read downwards one after the other, as Apple has them. */
    columns: Int = 1,
) {
    if (columns <= 1) {
        AppleTopSongColumn(songs, palette, downloadedTint, currentSong, isPlaying, onSongClick, onSongLongPress)
        return
    }
    val rows = ((songs.size + columns - 1) / columns).coerceAtLeast(1)
    Row {
        songs.chunked(rows).forEach { part ->
            Box(Modifier.weight(1f)) {
                AppleTopSongColumn(part, palette, downloadedTint, currentSong, isPlaying, onSongClick, onSongLongPress)
            }
        }
    }
}

@Composable
private fun AppleTopSongColumn(
    songs: List<Song>,
    palette: ArtworkPalette,
    downloadedTint: Color?,
    currentSong: Song?,
    isPlaying: Boolean,
    onSongClick: (Song) -> Unit,
    onSongLongPress: (Song) -> Unit,
) = Column(Modifier.padding(top = 4.dp)) {
    songs.forEachIndexed { index, song ->
        val from = listOfNotNull(song.albumName?.takeIf { it.isNotBlank() }, song.releaseYear).joinToString(" • ")
        SongRow(
            song = remember(song, from) { if (from.isEmpty()) song else song.copy(artist = from) },
            onClick = { onSongClick(song) },
            onLongPress = { onSongLongPress(song) },
            rowBackground = Color.Transparent,
            subtitleColor = palette.appleQuiet(),
            downloadedTint = downloadedTint,
            isCurrent = song.isSameTrackAs(currentSong),
            isPlaying = song.isSameTrackAs(currentSong) && isPlaying,
            activeTint = palette.onBackground,
            appleNowPlaying = true,
            titleStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
            subtitleStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            artSize = 48.dp,
            rowVerticalPadding = 4.75.dp,
            showDuration = false,
            artGap = 12.dp,
            artCorner = 5.dp,
            measure = SongRowMeasure(lineGap = 0.5.dp, moreTint = palette.onBackground, moreSize = 22.dp),
        )
        if (index < songs.lastIndex) AppleLine(palette, start = PAGE_GUTTER + 60.dp, end = 10.dp, thickness = 0.5.dp)
    }
}

/** Apple's "i", the letter alone: the button is its circle. */
private val InfoLetter: ImageVector by lazy {
    ImageVector.Builder("InfoLetter", 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = androidx.compose.ui.graphics.vector.addPathNodes(
            "M12,3.6a1.9,1.9 0 1,1 0,3.8a1.9,1.9 0 1,1 0,-3.8z M9.2,9.6h4.4v8.2h1.7v2.1H8.9v-2.1h1.9v-6.1H9.2z",
        ),
        fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
    ).build()
}

/** How many of them Apple shows under the name; the heading opens the rest. */
private const val APPLE_TOP_SONGS = 5

/** Songs under each other where there is more than one column. */
private const val BIG_SONG_ROWS = 4

/** "Essential Albums" as Apple has them: one under the other, each with what makes it one. */
@Composable
private fun AppleEssentialAlbums(
    shelf: HomeShelf,
    palette: ArtworkPalette,
    onClick: (ShelfItem) -> Unit,
    onLongPress: ((ShelfItem) -> Unit)?,
) = Column(Modifier.padding(top = 22.dp)) {
    SectionHeading(title = shelf.title, palette = palette, horizontalPadding = ARTIST_CONTENT_GUTTER)
    shelf.items.forEachIndexed { index, item ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .longPressMenuClickable(onClick = { onClick(item) }, onLongClick = onLongPress?.let { { it(item) } }, ahead = item)
                .padding(start = PAGE_GUTTER, end = 8.dp, top = 8.dp, bottom = 8.dp),
        ) {
            val cover = RoundedCornerShape(7.dp)
            AsyncImage(
                model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(102.dp).clip(cover).thumbnailBorder(cover).background(palette.elevated),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                com.music.bitchord.ui.components.ExplicitTitleText(
                    text = item.title,
                    explicit = item.explicit,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                    color = palette.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 18.sp),
                    color = palette.appleQuiet(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            Icon(BitChordIcons.ChevronRight, contentDescription = null, tint = palette.onBackground, modifier = Modifier.padding(start = 6.dp).size(22.dp))
        }
        if (index < shelf.items.lastIndex) AppleLine(palette, start = PAGE_GUTTER + 114.dp, end = 28.dp, thickness = 0.5.dp)
    }
}

/** "Disc 2", over the songs of an album that has more than one. */
@Composable
private fun DiscHeading(disc: Int, first: Boolean, palette: ArtworkPalette) = Text(
    text = stringResource(R.string.disc_number, disc),
    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
    color = palette.onBackground,
    modifier = Modifier
        .fillMaxWidth()
        .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = if (first) 15.dp else 21.dp, bottom = 14.dp)
        .semantics { heading() },
)

/**
 * What Apple writes under the songs of an album or playlist: the Digital Master, the day it came out,
 * how much there is of it, and whose it is.
 */
@Composable
private fun AppleCollectionFooter(page: DetailPage, songs: List<Song>, palette: ArtworkPalette) {
    if (!page.appleCatalogue) return
    val context = LocalContext.current
    val count = page.trackCount ?: songs.size
    // Each song's time comes without its last part of a second: half of one a song makes up for it, and
    // the White Album has its 1 hour 39 minutes as at Apple, not 38.
    val minutes = ((page.durationMs ?: songs.sumOf { song -> song.durationMillis().let { if (it > 0) it + 500 else 0 } }) / 60_000L).toInt()
    val rows = listOfNotNull(
        page.releaseDate?.takeIf { it.isNotBlank() }?.let { writtenOut(it) },
        if (count > 0) com.music.bitchord.ui.songsAndTime(context, count, minutes) else null,
        page.copyright?.takeIf { it.isNotBlank() },
    )
    if (rows.isEmpty() && !page.digitalMaster) return
    val gutter = if (page.type == BrowseType.PLAYLIST) APPLE_LIST_GUTTER else PAGE_GUTTER
    val style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp)
    val quiet = palette.appleQuiet()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = gutter, end = gutter, top = 24.dp, bottom = 12.dp),
    ) {
        if (page.digitalMaster) {
            Row(Modifier.padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = androidx.compose.ui.res.painterResource(R.drawable.ic_digital_master),
                    contentDescription = null,
                    tint = quiet,
                    modifier = Modifier.size(width = 13.dp, height = 12.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(text = DIGITAL_MASTER, style = style, color = quiet)
            }
        }
        rows.forEach { row -> Text(text = row, style = style.copy(letterSpacing = airy(row, 0.4.sp)), color = quiet) }
    }
}

private const val DIGITAL_MASTER = "Apple Digital Master"

@Composable
private fun appleDuration(ms: Long): String = durationText(LocalContext.current, (ms.coerceAtLeast(0L) / 60_000L).toInt())

/**
 * The audio badges on one centred row, each with its own logo (the Dolby
 * double-D, the lossless wave), and the release or update line on the row
 * under it (user, 2026-12-16; Musicify runs both together and wraps).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AppleCaptionWithBadges(
    caption: String?,
    badges: List<String>,
    color: Color,
    modifier: Modifier = Modifier,
    /** An album's genre and year, on the badges' own line and before them. */
    words: List<String> = emptyList(),
) {
    val all = words + badges + listOfNotNull(caption)
    val between = if (words.isEmpty()) "  ·  " else " • "
    val style = MaterialTheme.typography.labelSmall.copy(
        fontSize = 11.sp,
        fontWeight = if (words.isEmpty()) FontWeight.Medium else FontWeight.SemiBold,
        letterSpacing = airy(all.joinToString(), if (words.isEmpty()) 0.5.sp else 0.3.sp),
    )
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (badges.isNotEmpty() || words.isNotEmpty()) {
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.Center,
                verticalArrangement = Arrangement.Center,
                itemVerticalAlignment = Alignment.CenterVertically,
                maxLines = 2,
            ) {
                (words + badges).forEachIndexed { index, label ->
                    if (index > 0) {
                        Text(text = between, style = style, color = color, maxLines = 1)
                    }
                    val kind = com.music.bitchord.ui.components.appleAudioBadgeKind(label)
                    if (kind != null) {
                        com.music.bitchord.ui.components.AppleAudioBadge(kind = kind, color = color, style = style)
                    } else {
                        Text(text = label, style = style, color = color, maxLines = 1)
                    }
                }
            }
        }
        // A blank one still takes its line: that is how a page keeps the place of one to come.
        if (!caption.isNullOrEmpty()) {
            Text(
                text = caption,
                style = style,
                color = color,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The header's audio badges, as Apple decides them: from the album's or
 * playlist's *own* audio traits only (Musicify `PlaylistPageController` /
 * `AlbumPageController` pass the collection's `audioTraits` to the header),
 * shown for Dolby Atmos, Lossless and Hi-Res Lossless. Never inferred from
 * the tracks: a playlist of Atmos songs whose own trait is just "spatial"
 * carries no badge on Apple's page, and neither does it here.
 */
private fun appleQualityBadges(page: DetailPage, songs: List<Song> = emptyList()): List<String> {
    val out = LinkedHashSet<String>()
    page.qualityBadges.forEach { if (it.isNotBlank()) out += it }
    // A library playlist lists no traits of its own, so they are read off its
    // rows. A catalogue page has only Apple's: none there means none shown.
    val catalogue = page.browseId.startsWith(com.music.bitchord.data.apple.AppleSources.CPAGE_PREFIX) ||
        page.browseId.startsWith(com.music.bitchord.data.apple.AppleSources.ALBUM_PREFIX)
    if (!catalogue && out.isEmpty() && songs.isNotEmpty()) {
        if (songs.any { it.atmosAvailable }) out += "Dolby Atmos"
        when {
            songs.any { it.hiResAvailable } -> out += "Hi-Res Lossless"
            songs.any { it.sourceQuality?.contains("lossless", ignoreCase = true) == true } -> out += "Lossless"
        }
    }
    if (page.digitalMaster) out += DIGITAL_MASTER
    if (!com.music.bitchord.data.apple.PlanGate.dolby) out.removeAll { it.contains("Dolby", ignoreCase = true) }
    return out.toList()
}

@Composable
private fun ReleaseHeader(
    page: DetailPage,
    palette: ArtworkPalette,
    artHeight: Dp,
    trackCount: Int,
    songs: List<Song>,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onDownload: (List<Song>) -> Unit,
    onArtistClick: (String, String) -> Unit,
    onToggleLibrary: (() -> Unit)?,
) {
    val (credit, meta) = page.headerLines(trackCount, songs.playtime(maxOf(trackCount, songs.size)))
    // Every row on a release carries the same credit — see [pageCredit] — so
    // the first one speaks for the whole page, the same source the rows'
    // own long-press "Open artist" already reads from.
    val artist = songs.firstOrNull()

    // The outer Box just needs to be as tall as its content — we don't force
    // an aspect ratio here so the action buttons can extend below the artwork.
    Box(Modifier.fillMaxWidth()) {

        Spacer(Modifier.fillMaxWidth().height(artHeight + HEADER_DROP))

        // Text + action row stacked, pinned to the bottom of the Box.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = page.title,
                style = MaterialTheme.typography.headlineMedium,
                color = palette.onBackground,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = HEADER_GUTTER),
            )
            // Artist / credit line
            if (credit.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = credit,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.accent,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(horizontal = HEADER_GUTTER)
                        .let { m ->
                            val id = artist?.artistId
                            if (id == null) {
                                m
                            } else {
                                m.clip(RoundedCornerShape(6.dp))
                                    .clickable { onArtistClick(id, artist.artist) }
                            }
                        },
                )
            }
            // Metadata (kind • year • count)
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.7.sp),
                    color = palette.onBackgroundVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = HEADER_GUTTER),
                )
            }

            // Action buttons — live inside the header so there is zero gap
            // between the cover zone and the first song row.
            if (songs.isNotEmpty()) {
                // Only where YouTube said the release can be saved and the
                // caller is willing to take the write — see [onToggleLibrary].
                val library = page.library?.takeIf { onToggleLibrary != null }
                // All release actions are circles. On a 360dp screen a full
                // five-control row comes down 4dp so it stays inside the shared
                // header gutter instead of running off the edge.
                val circles = listOfNotNull(library).size + 2 // + Shuffle, Search
                val full = circles >= 4
                val circleSize = if (full) 46.dp else 50.dp
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = HEADER_GUTTER),
                    horizontalArrangement = Arrangement.spacedBy(
                        if (full) 8.dp else 10.dp,
                        Alignment.CenterHorizontally,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (library != null) {
                        CircleIconButton(
                            // A tick, not a filled-in plus: the pair reads as
                            // "not yet / done", which is what the state is.
                            icon = if (library.saved) BitChordIcons.Check else BitChordIcons.Plus,
                            contentDescription = if (library.saved) {
                                stringResource(R.string.remove_from_library)
                            } else {
                                stringResource(R.string.add_to_library)
                            },
                            palette = palette,
                            onClick = { onToggleLibrary?.invoke() },
                            haptic = if (library.saved) Haptic.ToggleOff else Haptic.ToggleOn,
                            size = circleSize,
                        )
                    }
                    CircleIconButton(
                        icon = BitChordIcons.Shuffle,
                        contentDescription = stringResource(R.string.shuffle),
                        palette = palette,
                        onClick = onShuffle,
                        haptic = Haptic.Resume,
                        size = circleSize,
                    )
                    PlayPill(
                        onClick = onPlay,
                        iconOnly = true,
                        size = circleSize,
                        // White on a white page is no button: dark there, as Apple's.
                        containerColor = palette.onBackground.copy(alpha = 1f),
                    )
                    DownloadListButton(songs, palette, onDownload, size = circleSize)
                }
            }
        }
    }
}

/**
 * The switch that keeps a downloaded playlist whole.
 *
 * On the playlist's own page, under its header, because that is where the
 * promise lives: the tracks below it are the playlist's, and this is what
 * says the next ones will be here too.
 *
 * Turning it off stops the next song from arriving and leaves the files that
 * are here where they are. A song the listener deleted by hand is never
 * fetched again either way — see
 * [com.music.bitchord.download.Downloads.deletedByHand].
 */
@Composable
private fun KeepPlaylistWholeRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 22.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.auto_download_songs),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.auto_download_songs_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** Downloads every song of a list that is not on the phone yet; a tick once they all are. */
@Composable
private fun DownloadListButton(songs: List<Song>, palette: ArtworkPalette, onDownload: (List<Song>) -> Unit, size: Dp, lightFill: Boolean = false) {
    val saved by Downloads.saved.collectAsStateWithLifecycle()
    val active by Downloads.active.collectAsStateWithLifecycle()
    val missing = remember(songs, saved) { songs.filter { it.localUri == null && it.radioKind == null && it.videoId !in saved } }
    val coming = missing.any { it.videoId in active }
    CircleIconButton(
        icon = when {
            coming -> Icons.Rounded.Downloading
            missing.isEmpty() && songs.isNotEmpty() -> Icons.Rounded.DownloadDone
            else -> Icons.Rounded.Download
        },
        contentDescription = stringResource(if (missing.isEmpty() && songs.isNotEmpty()) R.string.saved_to_downloads else R.string.download),
        palette = palette,
        onClick = { if (missing.isNotEmpty()) onDownload(missing) },
        size = size,
        lightFill = lightFill,
    )
}

/**
 * The search in a list, pulled out over its cover (see [PulledSearch]).
 *
 * Live rather than submit-on-enter, and for the same reason the Local Music
 * one is (see `LocalSearchField`): the list it narrows is already in memory, so
 * there is nothing for a submit action to wait for.
 */
@Composable
private fun DetailSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    onFocused: () -> Unit,
    /** The cross is there once a finger has been in the field. */
    searching: Boolean,
    palette: ArtworkPalette,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HEADER_GUTTER)
            .height(PULLED_FIELD)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.wash)
            .background(palette.onBackground.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = BitChordIcons.Search,
            contentDescription = null,
            tint = palette.onBackgroundVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_this_list),
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.onBackground),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) onFocused() },
            )
        }
        if (searching) Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                // Clearing and closing are the same gesture: an empty filter
                // showing an unfiltered list is a row of furniture with nothing
                // left to do.
                .clickable { if (query.isEmpty()) onClose() else onQueryChange("") },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(
                    if (query.isEmpty()) R.string.close_search else R.string.clear_search,
                ),
                tint = palette.onBackgroundVariant,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

internal fun List<Song>.sortedForDetail(
    sort: SongSort,
    appleSongLibrary: Boolean = false,
): List<Song> = when (sort) {
    SongSort.DEFAULT -> this
    SongSort.TITLE_ASC -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    SongSort.TITLE_DESC -> sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title })
    SongSort.ARTIST_ASC -> sortedWith(
        compareBy<Song, String>(String.CASE_INSENSITIVE_ORDER) { it.artist }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
    )
    // A catalogue row carries no added date, so its place in the running
    // order stands in for one: a playlist is appended to as songs are added,
    // and reversed that puts the most recent addition on top. Rows that do
    // carry a MediaStore timestamp — device tracks, downloads — are dated
    // properly, with the position order left to break the ties.
    SongSort.DATE_ADDED_ASC -> if (appleSongLibrary) {
        // Apple supplies the date. Unknown dates stay last in stable upstream
        // order; response position is never treated as a timestamp.
        sortedWith(compareBy { it.catalogueDateAddedMs ?: Long.MAX_VALUE })
    } else {
        withIndex()
            .sortedWith(
                compareBy<IndexedValue<Song>> { (_, song) ->
                    song.localDateAddedSeconds ?: Long.MAX_VALUE
                }.thenBy { (position, _) -> position },
            )
            .map { it.value }
    }
    SongSort.DATE_ADDED_DESC -> if (appleSongLibrary) {
        sortedWith(compareByDescending { it.catalogueDateAddedMs ?: Long.MIN_VALUE })
    } else {
        withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<Song>> { (_, song) ->
                    song.localDateAddedSeconds ?: Long.MIN_VALUE
                }.thenByDescending { (position, _) -> position },
            )
            .map { it.value }
    }
}

/**
 * The rows a typed query leaves standing, each still carrying its place in the
 * full list — see the track numbers on an album, which are the release's own
 * and not positions in whatever the filter left.
 */
internal fun List<Song>.matching(query: String): List<IndexedValue<Song>> {
    val all = withIndex().toList()
    if (query.isBlank()) return all
    return all.filter { (_, song) ->
        song.title.contains(query, ignoreCase = true) ||
            song.artist.contains(query, ignoreCase = true) ||
            song.albumName?.contains(query, ignoreCase = true) == true
    }
}

/**
 * An artist: their name across the foot of the photo [PageBackground] is
 * drawing behind this. See [ReleaseHeader] for why the picture isn't here.
 */
@Composable
private fun ArtistHeader(
    page: DetailPage,
    palette: ArtworkPalette,
    artHeight: Dp,
    appleArt: AppleArtistArt?,
) {
    // Over the picture, so it comes with it.
    Box(Modifier.fillMaxWidth().flightName()) {
        Spacer(Modifier.fillMaxWidth().height(artHeight + HEADER_DROP - ARTIST_HEADER_LIFT))
        val logoUrl = appleArt?.logoUrl
        // Whether the logo has actually been drawn. Until it has — a first fetch
        // of an Apple logo is a few hundred KB the CDN may still be resizing — the
        // name stands in for it, so the header is never left with nothing in it.
        var logoShown by remember(logoUrl) { mutableStateOf(false) }
        if (appleArt != null && logoUrl != null) {
            val context = LocalPlatformContext.current
            var attempt by remember(logoUrl) { mutableIntStateOf(0) }
            var failed by remember(logoUrl) { mutableStateOf(false) }
            // Remembered, and at the size the URL already names: nothing about the
            // load waits on layout to decide how big to decode, and a recomposition
            // can't hand Coil a new request that cancels the one in flight.
            val request = remember(logoUrl, attempt) {
                ImageRequest.Builder(context).data(logoUrl).size(coil3.size.Size.ORIGINAL).build()
            }
            // A dropped fetch gets two more tries before the name is left in place.
            LaunchedEffect(failed) {
                if (failed && attempt < LOGO_RETRIES) {
                    delay(LOGO_RETRY_DELAY_MS)
                    failed = false
                    attempt++
                }
            }
            // Apple's own title logo stands in for the name, laid over its photo.
            // Capped in height as well as width: a logo set on two or three
            // lines is nearly square, and by width alone it would swallow the
            // photograph it is meant to sit on.
            val aspect = appleArt.logoAspect.coerceIn(0.4f, 6f)
            val maxLogoHeight = artHeight * ARTIST_LOGO_MAX_HEIGHT
            AsyncImage(
                model = request,
                contentDescription = page.title,
                contentScale = ContentScale.Fit,
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> logoShown = true
                        is AsyncImagePainter.State.Error -> failed = true
                        else -> Unit
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(top = 14.dp, bottom = 20.dp)
                    // Sized from the incoming width in layout rather than through a
                    // BoxWithConstraints, which would subcompose the image.
                    .layout { measurable, constraints ->
                        val widest = constraints.maxWidth * ARTIST_LOGO_WIDTH
                        val height = minOf(widest / aspect, maxLogoHeight.toPx()).roundToInt()
                        val width = (height * aspect).roundToInt()
                        val placeable = measurable.measure(Constraints.fixed(width, height))
                        layout(width, height) { placeable.place(0, 0) }
                    },
            )
        }
        if (!logoShown) Text(
            text = page.title,
            style = MaterialTheme.typography.displayLarge,
            color = palette.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                // Bottom is half the top inset — the stats pills (or, absent
                // those, the action row) sit closer under the name than the
                // name sits under the artwork.
                .padding(start = HEADER_GUTTER, end = HEADER_GUTTER, top = 14.dp, bottom = 7.dp),
        )
    }
}

/**
 * Apple's "Updated 1d ago" caption.
 *
 * The API sends an ISO timestamp. Printing its date turned every playlist
 * into "Updated 2026-12-06"; Apple speaks in age, and so does the page.
 */
@Composable
private fun appleUpdatedLabel(value: String): String? {
    val then = runCatching { Instant.parse(value) }.getOrNull() ?: return null
    val ago = com.music.bitchord.ui.timeAgo(then, LocalConfiguration.current.locales[0], short = true) ?: return uiText("Updated just now")
    return uiText("Updated %1\$s", ago)
}

/**
 * The tall header's picture. The card's own one opens the page and Apple's answer often names another:
 * what stands there stays until the new one has come up over it. The header used to be blank in between,
 * for a tenth to a quarter of a second (2026-12-24).
 */
@Composable
private fun TallPicture(imageUrl: String, page: String, card: String?, onDrawn: () -> Unit, modifier: Modifier) {
    var arrived by remember(page) { mutableStateOf<String?>(null) }
    var settled by remember(page) { mutableStateOf<String?>(null) }
    LaunchedEffect(arrived) {
        val picture = arrived ?: return@LaunchedEffect
        if (settled != null || card != null) delay(PICTURE_COMES_MS)
        settled = picture
    }
    val context = LocalPlatformContext.current
    // The card's own cover until then, which is on the phone: a page whose tall picture nobody had asked for yet stood
    // for half a second in bare colour (user's recording, 2026-12-29).
    if (settled == null && card != null) {
        AsyncImage(
            model = remember(card) { ImageRequest.Builder(context).data(card.artworkAt(CARD_ART_PX)).crossfade(false).build() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onState = { if (it is AsyncImagePainter.State.Success) onDrawn() },
            modifier = modifier,
        )
    }
    // Each picture keeps its own place in the tree, so the old one is not loaded a second time to stay.
    listOfNotNull(settled?.takeIf { it != imageUrl }, imageUrl).forEach { url ->
        androidx.compose.runtime.key(url) {
            val overAnother = remember { settled != null }
            val came: (AsyncImagePainter.State) -> Unit = {
                // Or its small copy from memory, there in the first frame.
                if (it is AsyncImagePainter.State.Success || it is AsyncImagePainter.State.Loading && it.painter != null) {
                    onDrawn()
                    if (url == imageUrl) arrived = url
                }
            }
            // Usually on the phone already (CoversAhead.tall): it stands
            // in while the full picture downloads, without a fade where nothing is under it.
            val small = com.music.bitchord.data.apple.ReleaseLooks.smallTall(url)
            if (small != null) {
                AsyncImage(
                    model = remember(small) {
                        ImageRequest.Builder(context).data(small)
                            .placeholderMemoryCacheKey(com.music.bitchord.ui.CoversAhead.tallKey(small))
                            .apply { if (!overAnother && card == null) crossfade(false) }
                            .build()
                    },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onState = came,
                    modifier = modifier,
                )
            }
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onState = came,
                modifier = modifier,
            )
        }
    }
}

/**
 * Whether a page's own colour is the last word: Apple has [answered], and it is [read] and not still the empty page's. One that
 * is not read after a while is the empty page's in truth.
 */
internal fun pageColourSettled(answered: Boolean, read: Boolean, waited: Boolean): Boolean = answered && (read || waited)

private const val COLOUR_IS_LATE_MS = 1_500L

/** A little longer than a picture's own fade (120 ms, BitChordApplication): only then may the one under it go. */
private const val PICTURE_COMES_MS = 160L

/**
 * Musicify's uber collection backdrop: the 3:4 editorial image itself,
 * top-aligned and full-bleed, with its foot dissolved into the page colour and
 * a short toolbar scrim at the top.
 */
@Composable
private fun UberReleaseBackdrop(
    imageUrl: String?,
    fallbackImageUrl: String?,
    trackKey: String,
    palette: ArtworkPalette,
    motion: CanvasArtwork?,
    playing: Boolean,
    artworkColours: Boolean,
    listState: LazyListState,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    if (!artworkColours) {
        // Off is Auris's own mesh, not a recoloured Apple page: the cover's
        // colours drift under the header exactly as they do in the player,
        // then settle into the theme background where the rows begin.
        val mesh = rememberArtworkColors(fallbackImageUrl)
        Box(modifier) {
            MeshGradientBackground(
                palette = mesh,
                trackKey = trackKey,
                animated = false,
                blurRadius = 90.dp,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.30f),
                            0.55f to Color.Black.copy(alpha = 0.16f),
                            1f to palette.wash,
                        ),
                    ),
            )
        }
        return
    }
    val density = LocalDensity.current
    val heightPx = with(density) { height.toPx() }
    // The card's cover flies here and stays until something is drawn: see [CoverFlights].
    var drawn by remember(trackKey) { mutableStateOf(false) }
    val meshed = imageUrl == null
    Box(modifier.background(palette.wash).clipToBounds()) {
        // The image is part of the header, not a fixed wallpaper: it travels
        // up with the list and parks out of sight once the header has gone.
        // A fixed backdrop left the cover's own wordmark hanging over the
        // tracks after they had scrolled past it.
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .offset {
                    IntOffset(0, listState.headerTop(heightPx).roundToInt())
                }
                .flightWideHead { drawn || meshed },
        ) {
            // Musicify's uber header is the 3:4 editorial image. A library
            // playlist may have no editorial image — only its square cover,
            // whose artwork often has the title printed on it — so that case
            // falls back to the cover's colours as a mesh instead of blowing
            // the square up and printing the title twice.
            if (imageUrl != null) {
                val header = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                TallPicture(imageUrl, trackKey, card = fallbackImageUrl, onDrawn = { drawn = true }, header)
            } else {
                val mesh = rememberArtworkColors(fallbackImageUrl)
                MeshGradientBackground(
                    palette = mesh,
                    trackKey = trackKey,
                    animated = false,
                    blurRadius = 90.dp,
                    modifier = Modifier.fillMaxSize(),
                )
                // Apple's playlist wash keeps the cover's brightness; the
                // dark album scrim would turn the same colours into teal mud.
                // Only the foot fades into the page, where the rows begin.
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.32f to Color.Transparent,
                                0.68f to palette.wash.copy(alpha = 0.22f),
                                1f to palette.wash,
                            ),
                        ),
                )
            }
            // The uber layout's TextureView covers the 3:4 editorial image,
            // not the whole page: see
            // epoxy_layout_collection_page_uber_header.
            val landed = com.music.bitchord.ui.motion.pageLanded(trackKey, clipFrom())
            if (motion != null && !landed) ClipOpening(motion, null)
            motion?.takeIf { landed }?.let { clip ->
                CanvasArtworkPlayer(
                    canvas = clip,
                    isPlaying = playing,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f),
                )
            }
            // No toolbar shade: Apple's page shows the editorial frame at full
            // brightness to the top edge (2026-12-13, user, Viral Pop side by
            // side); the buttons carry their own glass.
            // extend_color_gradient: 250dp, the artwork's colour carried into
            // the track list instead of a hard edge. It ends on the page's
            // own colour so the join is invisible.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(250.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to palette.wash,
                        ),
                    ),
            )
        }
    }
}

/**
 * Apple's release-page backdrop: the artwork reduced to four luminous mesh
 * colours, then dimmed enough for white type and a long track list.
 *
 * A still mesh rather than the player's drifting one. The page is a reading
 * surface; the colours should be the record's, not a second animation under
 * the list.
 */
@Composable
private fun AppleReleaseBackdrop(
    imageUrl: String?,
    trackKey: String,
    palette: ArtworkPalette,
    artworkColours: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!artworkColours) {
        Box(
            modifier.background(
                Brush.verticalGradient(
                    0f to palette.background,
                    1f to palette.wash,
                ),
            ),
        )
        return
    }
    // Apple's non-uber collection page is the flat artworkBGColor; the only
    // light on it is the header's own contrast glow and cover shadow, drawn
    // by AppleReleaseHeader. No blurred sleeve.
    Box(modifier.background(palette.wash))
}

/**
 * Everything on a detail page that is colour rather than words: the artwork,
 * with its foot dissolved into the solid [ArtworkPalette.wash] the page is
 * painted in.
 *
 * A layer of its own so the list can be scrolled over it rather than carry it.
 * It follows the scroll instead of being scrolled: the list owns the gesture
 * and reserves the room, and the picture is offset to follow whatever the list
 * did with item zero. Read in a placement block, so a scroll moves it without
 * recomposing anything.
 *
 * The join used to be hidden by a live blur laid across it, re-run on every
 * frame of every scroll. A blurred copy of the sleeve does the same job here
 * drawn once: nothing about it changes as the page moves, so it is rasterised
 * on the first frame and only composited after that.
 */
@Composable
private fun PageBackground(
    page: DetailPage,
    palette: ArtworkPalette,
    canvas: CanvasArtwork?,
    artHeight: Dp,
    listState: LazyListState,
    heroUrl: String? = null,
    modifier: Modifier = Modifier,
) {
    val part = if (page.type == BrowseType.ARTIST && (com.music.bitchord.ui.components.LocalBigScreen.current || com.music.bitchord.ui.theme.isLowAndWide())) WideHeaderPart else Alignment.Center
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    // The picture has no arrival of its own: the page grows and fades in as one
    // piece, and a second fade in here left a grey block where the picture
    // belongs for a quarter of a second after the text beside it.
    // Not under a canvas: a still blurred over the foot of a moving clip would
    // freeze the bottom of the video into the wrong picture.
    val softenFoot = canvas == null && !reduceDynamicBlur &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val art = heroUrl ?: page.thumbnailUrl.artworkAt(HEADER_ART_PX)
    // The picture on screen. An artist's page opens on the small photo of the
    // row it came from and Apple's wide one follows: the first stays up until
    // the second is there to cover it. It used to go blank in between, for up
    // to a second.
    var settledArt by remember(page.browseId) { mutableStateOf<String?>(null) }
    var arrivedArt by remember(page.browseId) { mutableStateOf<String?>(null) }
    // Any picture at all, the card's own too: the card's cover flies here and stays until then.
    var drawn by remember(page.browseId) { mutableStateOf(false) }
    LaunchedEffect(arrivedArt) {
        val picture = arrivedArt ?: return@LaunchedEffect
        delay(PICTURE_COMES_MS)
        settledArt = picture
    }
    // The clip only runs while the header it belongs to is on screen. Once the
    // track list has carried the artwork away the decoder is looping a picture
    // nobody can see, which is exactly the kind of always-on work that keeps a
    // slow phone warm while the user reads a track list.
    val density = LocalDensity.current
    val artHeightPx = with(density) { artHeight.toPx() }
    // An artist's picture runs on under the name and the buttons as its own
    // reflection, as in Apple Music. Any other page ends in a plain fade.
    val reflected = page.type == BrowseType.ARTIST && !reduceDynamicBlur &&
        com.music.bitchord.ui.components.headerReflectionSupported
    val headerEndPx = if (reflected) {
        artHeightPx * com.music.bitchord.ui.components.HeaderReflectionGeometry.SOLID
    } else {
        artHeightPx
    }
    val picture = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val headerVisible by remember(artHeightPx, headerEndPx) {
        derivedStateOf { listState.headerTop(artHeightPx) + headerEndPx > 0f }
    }

    Box(modifier.clipToBounds()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(artHeight)
                .offset { IntOffset(0, listState.headerTop(artHeight.toPx()).roundToInt()) }
                // The flight outside: its picture is taken along, and the reflection is still made from it.
                .then(if (page.type == BrowseType.ARTIST) Modifier.flightWideHead { drawn } else Modifier)
                .then(if (reflected) Modifier.recordHeaderPicture(picture) else Modifier),
        ) {
            val before = settledArt?.takeIf { it != art }
            // A page nobody opened before: a small copy of the picture, a
            // twentieth of the bytes, stands there while the full one loads.
            val quick = remember(art) { headerPreview(art) }.takeIf { before == null && settledArt != art }
            if (before == null) {
                // An artist's empty header is the page itself: a lighter block
                // here ended in a hard edge where its reflection begins.
                Box(Modifier.matchParentSize().background(if (reflected) palette.wash else palette.elevated))
                if (page.type == BrowseType.ARTIST && settledArt == null) {
                    AsyncImage(
                        model = page.thumbnailUrl.artworkAt(CARD_ART_PX),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = part,
                        onState = { if (it is AsyncImagePainter.State.Success) drawn = true },
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
            if (quick != null) {
                AsyncImage(
                    model = quick,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = part,
                    onState = {
                        if (it is AsyncImagePainter.State.Success) {
                            com.music.bitchord.data.TransitionLog.note { "header preview in, from ${it.result.dataSource}" }
                            drawn = true
                        }
                    },
                    modifier = Modifier.matchParentSize(),
                )
            }
            if (before != null) {
                AsyncImage(
                    model = before,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = part,
                    modifier = Modifier.matchParentSize(),
                )
            }
            AsyncImage(
                model = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                    alignment = part,
                onState = {
                    if (it is AsyncImagePainter.State.Success) {
                        com.music.bitchord.data.TransitionLog.note { "header picture in, from ${it.result.dataSource}" }
                        arrivedArt = art
                        drawn = true
                    }
                },
                modifier = Modifier.matchParentSize(),
            )

            // Above the still art but below the scrim, so the scrim that
            // settles the header into the page still sits over it. It follows
            // the header's visibility rather than the page's: paused once
            // scrolled away and resumed when it comes back.
            canvas?.let { clip ->
                HeaderClip(
                    clip = clip,
                    landed = com.music.bitchord.ui.motion.pageLanded(page.browseId, clipFrom()),
                    isPlaying = headerVisible,
                    modifier = Modifier.matchParentSize(),
                )
            }

            // The same sleeve, blurred and faded in over the lower half, so the
            // picture loses its detail before it loses its colour — a merge
            // rather than a fade to a flat tint. The same request as the sharp
            // copy, so it is a memory-cache hit and lands on the same frame.
            if (softenFoot && !reflected) {
                AsyncImage(
                    model = settledArt ?: art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = part,
                    modifier = Modifier
                        .matchParentSize()
                        // Offscreen so the mask cuts the blurred result rather
                        // than each draw beneath it.
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(SOFT_FOOT_MASK, blendMode = BlendMode.DstIn)
                        }
                        // Rectangle keeps the edges clamped to the picture's own
                        // colour rather than fading to transparent at the foot.
                        .blur(SOFT_FOOT_BLUR, BlurredEdgeTreatment.Rectangle),
                )
            }

            // Ends on the page colour at full strength, so there is no edge
            // left where the artwork stops. Eased rather than run straight: a
            // gradient that changes slope at a stop shows a line at that stop,
            // however close the colours either side of it are.
            if (!reflected) Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.45f to Color.Transparent,
                            0.65f to palette.wash.copy(alpha = 0.30f),
                            0.82f to palette.wash.copy(alpha = 0.72f),
                            0.94f to palette.wash.copy(alpha = 0.95f),
                            1.00f to palette.wash,
                        ),
                    ),
            )
        }
        // The reflection reaches past the picture, so it has a layer of its own
        // that travels with it. The page's colour comes in over both.
        if (reflected) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(with(density) { headerEndPx.toDp() })
                    .offset { IntOffset(0, listState.headerTop(artHeight.toPx()).roundToInt()) }
                    .flightRest(),
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Box(Modifier.matchParentSize().layout { measurable, constraints ->
                        val width = constraints.maxWidth
                        val from = com.music.bitchord.ui.components.HeaderReflectionGeometry
                            .top(width.toFloat(), artHeightPx).roundToInt()
                        val shown = measurable.measure(
                            Constraints.fixed(width, (constraints.maxHeight - from).coerceAtLeast(0)),
                        )
                        layout(width, constraints.maxHeight) { shown.place(0, from) }
                    }) {
                        com.music.bitchord.ui.components.HeaderReflection(picture, artHeightPx, Modifier.matchParentSize())
                    }
                }
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                1f to palette.wash,
                                startY = artHeightPx * com.music.bitchord.ui.components.HeaderReflectionGeometry.FADE_FROM,
                                endY = headerEndPx,
                            ),
                        ),
                )
            }
        }
    }
}

/** Buttons of a page whose songs could not be read: there is nothing they could do. */
private fun Modifier.restingWhen(failed: Boolean): Modifier =
    if (!failed) this else alpha(0.3f).clearAndSetSemantics {}

/**
 * Where the top of the artwork currently is.
 *
 * The list is the one being scrolled; the background only has to agree with it.
 * While the header is item zero and on screen, how far it has been scrolled off
 * the top is exactly the offset the picture behind it needs. Once it isn't,
 * there is nothing to agree with, and the picture parks two artwork-heights up
 * — far enough that no part of it comes back down.
 */
private fun LazyListState.headerTop(artHeightPx: Float): Float =
    if (firstVisibleItemIndex == 0) -firstVisibleItemScrollOffset.toFloat() else -artHeightPx * 2f

/** Where the blurred copy starts to show and where it has fully taken over. */
private val SOFT_FOOT_MASK = Brush.verticalGradient(
    0.35f to Color.Transparent,
    0.75f to Color.Black,
)

/**
 * Wide enough that no shapes survive where the blurred copy is at full
 * strength — a blur that leaves them reads as a blurred photograph, and a
 * blurred photograph next to a flat colour is still two surfaces.
 */
private val SOFT_FOOT_BLUR = 48.dp

/**
 * Shuffle • Play • Star — the artist page's action row, as Apple Music lays
 * it out: a large Play circle with a small glass circle either side.
 *
 * The star is the page's existing subscribe toggle. Where the page offers none
 * (a guest) an empty slot of the same size keeps Play in the middle.
 */
@Composable
private fun ActionRow(
    palette: ArtworkPalette,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    bottomSpace: Dp = 22.dp,
    /** The artist header's subscribe state, or null where it isn't offered. */
    subscription: SubscriptionState? = null,
    onToggleSubscription: (() -> Unit)? = null,
    /** Apple's fill for the Play circle; null gives it the page's type colour: white, or black on a page still in the light theme. */
    playColor: Color? = null,
    /** An artist's name and life, behind the button before Play; Shuffle goes after it then. */
    about: Pair<String, String>? = null,
) {
    var reading by remember(about) { mutableStateOf(false) }
    if (about != null) AppleNotesSheet(reading, { reading = it }, about.first, about.second)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HEADER_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(ARTIST_ACTION_GAP, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (about != null) CircleIconButton(
            icon = InfoLetter,
            contentDescription = stringResource(R.string.about_artist),
            palette = palette,
            onClick = { reading = true },
            size = ARTIST_SIDE_BUTTON,
            lightFill = true,
        ) else CircleIconButton(
            icon = BitChordIcons.Shuffle,
            contentDescription = stringResource(R.string.shuffle),
            palette = palette,
            onClick = onShuffle,
            haptic = Haptic.Resume,
            size = ARTIST_SIDE_BUTTON,
            lightFill = true,
        )

        PlayPill(
            onClick = onPlay,
            iconOnly = true,
            size = ARTIST_PLAY_BUTTON,
            iconScale = ARTIST_PLAY_ICON_SCALE,
            containerColor = playColor ?: palette.onBackground.copy(alpha = 1f),
            cutout = true,
        )

        if (subscription != null) {
            CircleIconButton(
                icon = if (subscription.subscribed) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                contentDescription = stringResource(
                    if (subscription.subscribed) R.string.unsubscribe else R.string.subscribe,
                ),
                palette = palette,
                onClick = { onToggleSubscription?.invoke() },
                haptic = if (subscription.subscribed) Haptic.ToggleOff else Haptic.ToggleOn,
                size = ARTIST_SIDE_BUTTON,
                lightFill = true,
            )
        } else if (about != null) {
            CircleIconButton(
                icon = BitChordIcons.Shuffle,
                contentDescription = stringResource(R.string.shuffle),
                palette = palette,
                onClick = onShuffle,
                haptic = Haptic.Resume,
                size = ARTIST_SIDE_BUTTON,
                lightFill = true,
            )
        } else {
            Spacer(Modifier.size(ARTIST_SIDE_BUTTON))
        }
    }
    Spacer(Modifier.height(bottomSpace))
}

/**
 * The prominent Play control that anchors the action row. Releases and the
 * artist page both use its icon-only circle; the labeled pill is the default.
 * Both use a fixed white surface with black content so the primary action
 * survives every palette.
 */
@Composable
private fun PlayPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 32.dp,
    iconOnly: Boolean = false,
    size: Dp = 50.dp,
    iconScale: Float = 0.44f,
    containerColor: Color = Color.White,
    /** Punch the triangle out of the circle, so the page shows through it, as Apple's does. */
    cutout: Boolean = false,
) {
    // Black on the light fills Apple picks, white on the rare dark one.
    val contentColor = if (containerColor.luminance() > 0.35f) Color.Black else Color.White
    // Resume rather than a flat tap: this button starts a queue, and the rising
    // pair says so.
    val haptics = rememberHaptics()
    val playLabel = stringResource(R.string.play)
    if (iconOnly && cutout) {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .clickable {
                    haptics.play(Haptic.Resume)
                    onClick()
                }
                // Offscreen so the clear below cuts the circle drawn under it,
                // not whatever the page has behind.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawCircle(containerColor)
                    val box = this.size.minDimension * iconScale
                    val unit = box / 24f
                    val origin = Offset((this.size.width - box) / 2f, (this.size.height - box) / 2f)
                    val triangle = androidx.compose.ui.graphics.Path().apply {
                        moveTo(origin.x + 6.8f * unit, origin.y + 4.8f * unit)
                        lineTo(origin.x + 19.2f * unit, origin.y + 12f * unit)
                        lineTo(origin.x + 6.8f * unit, origin.y + 19.2f * unit)
                        close()
                    }
                    drawPath(triangle, Color.Black, blendMode = BlendMode.Clear)
                    // The same round-joined pen the icon is drawn with.
                    drawPath(
                        triangle,
                        Color.Black,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 2f * unit,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            join = androidx.compose.ui.graphics.StrokeJoin.Round,
                        ),
                        blendMode = BlendMode.Clear,
                    )
                }
                .semantics { contentDescription = playLabel },
        )
        return
    }
    Row(
        modifier = modifier
            .then(if (iconOnly) Modifier.size(size) else Modifier.height(size))
            .clip(CircleShape)
            .background(containerColor)
            .clickable {
                haptics.play(Haptic.Resume)
                onClick()
            }
            .then(if (iconOnly) Modifier else Modifier.padding(horizontal = horizontalPadding)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = BitChordIcons.Play,
            contentDescription = if (iconOnly) stringResource(R.string.play) else null,
            tint = contentColor,
            modifier = Modifier.size(if (iconOnly) size * iconScale else 18.dp),
        )
        if (!iconOnly) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.play),
                style = MaterialTheme.typography.titleMedium,
                color = contentColor,
            )
        }
    }
}

/**
 * Small circular icon-only button — used for Shuffle and Download flanking the
 * Play pill. Translucent glassy fill, accent-coloured icon.
 */
@Composable
private fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    haptic: Haptic = Haptic.Tap,
    size: Dp = 50.dp,
    /** Whiter veil in place of the dark glass — the artist page's Apple look. */
    lightFill: Boolean = false,
) {
    val haptics = rememberHaptics()
    Box(
        modifier = Modifier
            .size(size)
            .then(
                if (lightFill) {
                    Modifier
                        .clip(CircleShape)
                        .background(palette.onBackground.copy(alpha = LIGHT_FILL_ALPHA), CircleShape)
                        .border(1.dp, palette.onBackground.copy(alpha = TOP_RELEASE_EDGE_ALPHA), CircleShape)
                } else {
                    Modifier.lightweightLiquidGlass(
                        shape = CircleShape,
                        fallbackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    )
                },
            )
            .clickable {
                haptics.play(haptic)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(size * 0.44f),
        )
    }
}

/** "1.2M subscribers" and "3.4M monthly listeners", off the artist header. */
@Composable
private fun ArtistStatsRow(
    subscriberCountText: String?,
    monthlyListenerCount: String?,
    palette: ArtworkPalette,
) {
    // Stacked and left-aligned with the text under it, since this now sits in
    // the About section rather than across the header.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        // YouTube's own count text already reads "1.2M subscribers" in full,
        // so only the number is kept and the label re-said in the app's own
        // words — the one way to fit both stats on one line on a narrow
        // screen without either wrapping into two.
        subscriberCountText?.let {
            StatChip(
                icon = Icons.Rounded.Person,
                text = stringResource(R.string.subscribers, it.substringBefore(' ')),
                palette = palette,
            )
        }
        monthlyListenerCount?.let {
            StatChip(
                icon = Icons.Rounded.GraphicEq,
                text = stringResource(R.string.monthly_listeners, it.substringBefore(' ')),
                palette = palette,
            )
        }
    }
}

/**
 * The artist header's counts and overflow: YouTube's subscriber and listener
 * figures on the left, a menu on the right. The menu is the artist page's whole
 * answer to "what else can I do here" — jump to a discography shelf, or hide
 * the act from the rest of the app.
 */
@Composable
private fun ArtistMetaRow(
    page: DetailPage,
    palette: ArtworkPalette,
    albumsShelf: HomeShelf?,
    singlesShelf: HomeShelf?,
    spotifyStats: SpotifyArtistStats?,
    onOpenShelf: (HomeShelf) -> Unit,
    onHideArtist: (() -> Unit)?,
    onStation: (() -> Unit)?,
    onShare: (() -> Unit)?,
) {
    if (page.subscriberCountText == null && page.monthlyListenerCount == null &&
        albumsShelf == null && singlesShelf == null && onHideArtist == null &&
        spotifyStats == null
    ) return

    Box(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = ARTIST_CONTENT_GUTTER, end = 56.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            spotifyStats?.let { stats ->
                StatChip(
                    icon = Icons.Rounded.GraphicEq,
                    text = stringResource(
                        R.string.spotify_monthly_listeners,
                        compactCount(stats.monthlyListeners),
                    ),
                    palette = palette,
                )
                stats.followers?.let { followers ->
                    StatChip(
                        icon = Icons.Rounded.Person,
                        text = stringResource(
                            R.string.spotify_followers,
                            compactCount(followers),
                        ),
                        palette = palette,
                    )
                }
            }
            ArtistStatsRow(
                subscriberCountText = page.subscriberCountText,
                monthlyListenerCount = page.monthlyListenerCount,
                palette = palette,
            )
        }
        // An Apple artist's menu is in the bar.
        if (page.appleCatalogue) return@Box
        val albumsLabel = stringResource(R.string.albums)
        val singlesLabel = stringResource(R.string.singles_eps)
        val hideLabel = stringResource(R.string.hide_artist)
        val stationLabel = stringResource(R.string.play_station)
        val shareLabel = stringResource(R.string.share)
        MenuAnchor(
            options = listOfNotNull(
                onStation?.let { AnchoredMenu.Option(stationLabel, Icons.Rounded.Radio, onClick = it) },
                albumsShelf?.let { shelf -> AnchoredMenu.Option(albumsLabel, Icons.Rounded.Album) { onOpenShelf(shelf) } },
                singlesShelf?.let { shelf -> AnchoredMenu.Option(singlesLabel, Icons.Rounded.MusicNote) { onOpenShelf(shelf) } },
                onShare?.let { AnchoredMenu.Option(shareLabel, Icons.Rounded.Share, onClick = it) },
                onHideArtist?.let { AnchoredMenu.Option(hideLabel, Icons.Rounded.VisibilityOff, onClick = it) },
            ),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = ARTIST_CONTENT_GUTTER),
        ) { open ->
            IconButton(onClick = open) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.more),
                    tint = palette.onBackgroundVariant,
                )
            }
        }
    }
}

/**
 * Whether an Apple page without songs is one whose songs are on their way: its head and
 * its songs come as separate answers. Apple states no count for a playlist of the
 * listener's own, and a new one, still empty, stood under loading rows for ever.
 */
internal fun DetailPage.songsStillComing(): Boolean = appleCatalogue &&
    (trackCount?.let { it > 0 } ?: !browseId.startsWith(com.music.bitchord.data.apple.AppleSources.PAGE_PREFIX + "p."))

/** The card a music video among the songs opens as: the same page as from a shelf. */
private fun Song.asMusicVideoCard() = ShelfItem(
    title = title,
    subtitle = artist,
    thumbnailUrl = thumbnailUrl,
    videoId = null,
    browseId = com.music.bitchord.data.apple.AppleSources.MUSIC_VIDEO_PREFIX + videoId.substringAfterLast(':'),
)

/** "1.2M" / "850K" — the same shape Spotify itself uses. */
private fun compactCount(value: Long): String {
    fun scaled(divisor: Long, suffix: String): String {
        val unit = value.toDouble() / divisor
        val text = if (unit >= 10) {
            unit.roundToLong().toString()
        } else {
            String.format(Locale.US, "%.1f", unit).removeSuffix(".0")
        }
        return text + suffix
    }
    return when {
        value >= 1_000_000_000 -> scaled(1_000_000_000, "B")
        value >= 1_000_000 -> scaled(1_000_000, "M")
        value >= 1_000 -> scaled(1_000, "K")
        else -> value.toString()
    }
}

@Composable
private fun StatChip(icon: ImageVector, text: String, palette: ArtworkPalette) {    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .lightweightLiquidGlass(
                shape = CircleShape,
                fallbackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.onBackgroundVariant,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = palette.onBackgroundVariant,
        )
    }
}

/**
 * YouTube's own editorial note for a release or an artist, collapsed to a
 * few lines with a tap to read the rest — the same "About" block Apple
 * Music and YouTube Music itself show under the header.
 *
 * Whether there's anything to expand is only knowable once the text has
 * been laid out at the collapsed line count, so the "More" toggle is held
 * back until that measurement says the clipped text actually lost
 * something — otherwise a two-line bio would show a toggle with nothing
 * behind it to reveal.
 */
@Composable
private fun AboutSection(
    title: String,
    text: String?,
    palette: ArtworkPalette,
    horizontalPadding: Dp = ABOUT_GUTTER,
    /** Drawn under the text. */
    stats: (@Composable () -> Unit)? = null,
) {
    var expanded by remember(text) { mutableStateOf(false) }
    var clipped by remember(text) { mutableStateOf(false) }
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.onBackground,
            modifier = Modifier.padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 2.dp,
                bottom = 6.dp,
            ),
        )
        if (text != null) Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            fontWeight = FontWeight.Medium,
            color = palette.onBackgroundVariant,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result -> if (!expanded) clipped = result.hasVisualOverflow },
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
                .padding(horizontal = horizontalPadding)
                .let { m -> if (clipped || expanded) m.clickable { expanded = !expanded } else m },
        )
        if (clipped || expanded) {
            Text(
                text = stringResource(if (expanded) R.string.less else R.string.more),
                style = MaterialTheme.typography.labelLarge,
                color = palette.accent,
                modifier = Modifier
                    .padding(horizontal = horizontalPadding, vertical = 4.dp)
                    .clickable { expanded = !expanded },
            )
        }
        if (stats != null) {
            Spacer(Modifier.height(if (text != null) 12.dp else 4.dp))
            stats()
        }
    }
}

@Composable
private fun SectionHeading(
    title: String,
    palette: ArtworkPalette,
    onShowAll: (() -> Unit)? = null,
    horizontalPadding: Dp = PAGE_GUTTER,
    /** Apple's way: an arrow beside the title, and the whole line opens the rest. */
    chevron: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (chevron && onShowAll != null) Modifier.clickable(onClick = onShowAll) else Modifier)
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 10.dp,
                bottom = 8.dp,
            ),
        horizontalArrangement = if (chevron) Arrangement.Start else Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = com.music.bitchord.ui.components.appleTitle(title),
            style = MaterialTheme.typography.headlineMedium,
            color = palette.onBackground,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (onShowAll != null && chevron) {
            Icon(
                imageVector = BitChordIcons.ChevronRight,
                contentDescription = stringResource(R.string.show_all),
                tint = palette.appleQuiet(),
                modifier = Modifier.padding(start = 2.dp).size(24.dp),
            )
        } else if (onShowAll != null) {
            Text(
                text = stringResource(R.string.show_all),
                style = MaterialTheme.typography.titleSmall,
                color = palette.accent,
                modifier = Modifier
                    .clickable(onClick = onShowAll)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}

/** Compact row used inside the artist song grid; no swipe, to keep the
 *  horizontal pager's gestures unambiguous. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactSongRow(
    song: Song,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    downloadedTint: Color? = null,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp)) {
            AsyncImage(
                model = song.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .thumbnailBorder(RoundedCornerShape(7.dp))
                    .background(palette.elevated),
            )
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            ExplicitSongTitle(
                song = song,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) palette.accent else palette.onBackground,
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (downloadedTint != null) {
            DownloadedBadge(song.videoId, downloadedTint)
        }
        RowMoreButton(onClick = onLongPress, tint = palette.onBackgroundVariant)
    }
}

/**
 * A row under "Suggested" — a track YouTube offers to round the playlist
 * out but that was never added. [onAdd] is the point of the row, so it gets
 * the trailing spot a track already on the playlist spends on "more"; the
 * long-press sheet is still one gesture away for anything else.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SuggestedSongRow(
    song: Song,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onAdd: () -> Unit,
    downloadedTint: Color? = null,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .padding(horizontal = PAGE_GUTTER, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp)) {
            AsyncImage(
                model = song.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .thumbnailBorder(RoundedCornerShape(8.dp))
                    .background(palette.elevated),
            )
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            ExplicitSongTitle(
                song = song,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) palette.accent else palette.onBackground,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (downloadedTint != null) {
            DownloadedBadge(song.videoId, downloadedTint)
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(palette.accent.copy(alpha = 0.16f))
                .clickable(onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = stringResource(R.string.add_to_playlist),
                tint = palette.accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * The newest release on an artist's shelves — an album, or a single or EP that
 * came out after it. Playlists, videos and related artists share these shelves
 * and are skipped: only an `MPRE…` browse id is a release.
 *
 * Newest by the year in the card's subtitle, which is all a shelf item says
 * about when. Ties and releases with no year keep YouTube's own order, which
 * lists albums first.
 */
private fun List<HomeShelf>.topRelease(): ShelfItem? =
    firstOrNull { it.layout == LATEST_RELEASE_VIEW }?.items?.firstOrNull() ?: asSequence()
        .flatMap { it.items.asSequence() }
        .filter { it.browseId?.startsWith("MPRE") == true }
        .withIndex()
        .maxWithOrNull(
            compareBy<IndexedValue<ShelfItem>> { it.value.releaseYear() ?: 0 }
                .thenByDescending { it.index },
        )?.value

/**
 * Whether a row's albums say their year instead of the artist: one artist is
 * on every card, alone or with others ("Drake & 21 Savage"), so naming them
 * tells nothing.
 */
private fun HomeShelf.showsYears(artist: String?): Boolean {
    val albums = items.filter { it.editorialType == "album" || it.editorialType == "albums" }
    if (albums.isEmpty() || albums.size != items.size || albums.none { it.year != null }) return false
    val shared = albums.map { it.subtitle.creditedNames() }.reduce { common, names -> common intersect names }
    return shared.isNotEmpty() && (albums.size > 1 || artist.orEmpty().creditedNames().any { it in shared })
}

private fun String.creditedNames(): Set<String> =
    lowercase().split(',', '&').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

private fun ShelfItem.cardSubtitle(years: Boolean): String =
    if (years) year?.toString() ?: subtitle else subtitle

/** "6 Jun 2025", as Apple dates an artist's newest release. */
private fun ShelfItem.releaseDay(): String? = releaseDate?.let { date ->
    runCatching {
        java.time.LocalDate.parse(date).format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
    }.getOrDefault(date)
}

private val RELEASE_YEAR = Regex("""\b(19|20)\d{2}\b""")

private fun ShelfItem.releaseYear(): Int? =
    RELEASE_YEAR.find(subtitle)?.value?.toIntOrNull()

/** "Recent Single" and "Recent EP" where the card says so, otherwise "Recent Album". */
@androidx.annotation.StringRes
private fun ShelfItem.recentLabel(): Int {
    val kind = subtitle.lowercase()
    return when {
        kind.contains("single") -> R.string.recent_single
        Regex("""\bep\b""").containsMatchIn(kind) -> R.string.recent_ep
        else -> R.string.recent_album
    }
}

/**
 * The artist page's top-release card: sleeve, what it is and when, and its
 * title, in a rounded glass panel the width of the page.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopReleaseCard(
    item: ShelfItem,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    /** Whether the album is in the library; null while that is still being read. */
    saved: Boolean?,
    /** Null hides the button. */
    onToggleSaved: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(28.dp)
    val coverShape = RoundedCornerShape(12.dp)
    val haptics = rememberHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ARTIST_CONTENT_GUTTER)
            .padding(bottom = 22.dp)
            // A light veil rather than the dark glass: Apple's containers read
            // slightly white against the page, and a dark panel reads as a hole.
            .clip(shape)
            .background(palette.onBackground.copy(alpha = LIGHT_FILL_ALPHA), shape)
            .border(1.dp, palette.onBackground.copy(alpha = TOP_RELEASE_EDGE_ALPHA), shape)
            .clip(shape)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress, ahead = item)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
            contentDescription = null,
            modifier = Modifier
                .size(88.dp)
                .clip(coverShape)
                .flightCover(coverShape)
                .border(1.dp, palette.onBackground.copy(alpha = TOP_RELEASE_COVER_EDGE_ALPHA), coverShape)
                .background(palette.elevated),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.releaseDay() ?: item.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleLarge,
                color = palette.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.trackCount?.takeIf { it > 0 }
                    ?.let { pluralStringResource(R.plurals.song_count_plural, it, it) }
                    ?: stringResource(item.recentLabel()),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackgroundVariant,
                maxLines = 1,
            )
        }
        if (onToggleSaved != null && saved != null) {
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.onBackground.copy(alpha = LIGHT_FILL_ALPHA), CircleShape)
                    .border(1.dp, palette.onBackground.copy(alpha = TOP_RELEASE_EDGE_ALPHA), CircleShape)
                    .clickable {
                        haptics.play(if (saved) Haptic.ToggleOff else Haptic.ToggleOn)
                        onToggleSaved()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (saved) Icons.Rounded.Check else Icons.Rounded.Add,
                    contentDescription = stringResource(
                        if (saved) R.string.remove_from_library else R.string.add_to_library,
                    ),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/** [TopReleaseCard] as the first of three columns: its cover large, its name under it. */
@Composable
private fun ReleaseBesideSongs(
    item: ShelfItem,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    saved: Boolean?,
    onToggleSaved: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val shape = RoundedCornerShape(18.dp)
    val coverShape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .padding(start = ARTIST_CONTENT_GUTTER)
            .clip(shape)
            .background(palette.onBackground.copy(alpha = LIGHT_FILL_ALPHA), shape)
            .border(1.dp, palette.onBackground.copy(alpha = TOP_RELEASE_EDGE_ALPHA), shape)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress, ahead = item)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            AsyncImage(
                model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
                contentDescription = null,
                modifier = Modifier
                    .size(148.dp)
                    .clip(coverShape)
                    .flightCover(coverShape)
                    .border(1.dp, palette.onBackground.copy(alpha = TOP_RELEASE_COVER_EDGE_ALPHA), coverShape)
                    .background(palette.elevated),
            )
            Spacer(Modifier.weight(1f))
            if (onToggleSaved != null && saved != null) Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.onBackground.copy(alpha = LIGHT_FILL_ALPHA), CircleShape)
                    .border(1.dp, palette.onBackground.copy(alpha = TOP_RELEASE_EDGE_ALPHA), CircleShape)
                    .clickable {
                        haptics.play(if (saved) Haptic.ToggleOff else Haptic.ToggleOn)
                        onToggleSaved()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (saved) Icons.Rounded.Check else Icons.Rounded.Add,
                    contentDescription = stringResource(if (saved) R.string.remove_from_library else R.string.add_to_library),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = item.releaseDay() ?: item.subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = item.trackCount?.takeIf { it > 0 }
                ?.let { pluralStringResource(R.plurals.song_count_plural, it, it) }
                ?: stringResource(item.recentLabel()),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onBackgroundVariant,
            maxLines = 1,
        )
    }
}

/** The white veil under Apple-style containers and their buttons. */
private const val LIGHT_FILL_ALPHA = 0.07f

/** Brighter than the default 0.15 hairlines, as on Apple Music's own card. */
private const val TOP_RELEASE_EDGE_ALPHA = 0.10f
private const val TOP_RELEASE_COVER_EDGE_ALPHA = 0.215f

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SectionCard(
    item: ShelfItem,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    onLongPress: (() -> Unit)? = null,
    subtitle: String = item.subtitle,
) {
    val artist = item.isArtistCard()
    val corner = if (artist) CircleShape else RoundedCornerShape(10.dp)
    Column(
        horizontalAlignment = if (artist) Alignment.CenterHorizontally else Alignment.Start,
        modifier = modifier
            .longPressMenuClickable(
                onClick = onClick,
                onLongClick = onLongPress,
                ahead = item,
                // Some Apple uploaded videos have no public URL. They remain
                // visible, but an item with no destination is not a live button.
                enabled = item.hasDestination,
            ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(if (item.isWide()) 16f / 9f else 1f)
                .clip(corner)
                .thumbnailBorder(corner)
                .background(palette.elevated),
        ) {
            AsyncImage(
                model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // A row opened whole moves as the row itself does.
            com.music.bitchord.ui.components.AppleMotionArtwork(
                url = item.motionArtworkUrl,
                previewUrl = item.motionPreviewUrl,
                modifier = Modifier.matchParentSize(),
                appleAnimates = item.motionInLists,
            )
        }
        Spacer(Modifier.height(8.dp))
        val apple = com.music.bitchord.ui.components.AppleChrome.active
        com.music.bitchord.ui.components.ExplicitTitleText(
            text = item.title,
            explicit = item.explicit,
            style = if (apple) {
                MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp)
            } else {
                MaterialTheme.typography.titleMedium
            },
            color = palette.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = if (apple) {
                MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = palette.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A shelf of songs opened whole: one row a song, in Apple's order, played as a list. */
@Composable
private fun ShelfSongListPage(
    shelf: HomeShelf,
    palette: ArtworkPalette,
    currentSong: Song?,
    isPlaying: Boolean,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    downloadedTint: Color?,
    contentPadding: PaddingValues,
) {
    val songs = remember(shelf.items) {
        shelf.items.map { item ->
            Song(
                videoId = item.videoId.orEmpty(),
                title = item.title,
                artist = com.music.bitchord.data.innertube.InnertubeParser.artistFromSubtitle(item.subtitle),
                albumName = item.albumName,
                thumbnailUrl = item.thumbnailUrl,
            )
        }
    }
    val keys = rememberShelfKeys(shelf.items)
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(palette.background),
        contentPadding = contentPadding.ends(
            start = PAGE_GUTTER,
            end = PAGE_GUTTER,
        ),
    ) {
        item(key = "opened-shelf:title", contentType = "title") {
            Box(Modifier.height(topBarContentPadding() + 4.dp)) { OpenedShelfTitle(shelf.title, palette.onBackground) }
        }
        itemsIndexed(songs, key = { index, _ -> keys[index] }, contentType = { _, _ -> "song" }) { index, song ->
            val current = song.isSameTrackAs(currentSong)
            CompactSongRow(
                song = song,
                palette = palette,
                onClick = { onSongClick(songs, index) },
                onLongPress = { onSongLongPress(song) },
                downloadedTint = downloadedTint,
                isCurrent = current,
                isPlaying = current && isPlaying,
            )
        }
    }
}

@Composable
private fun ArtistShelfGridPage(
    shelf: HomeShelf,
    palette: ArtworkPalette,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    preserveOrder: Boolean = false,
) {
    val gridState = rememberLazyGridState()
    // Release date is the order a discography is normally read in: newest
    // first. Chronological is the same list the other way round, which is the
    // order a career is usually read in. Popularity keeps Spotify's own
    // ranking where it gave one, and the catalogue's order everywhere else.
    var sort by rememberSaveable(shelf.title) { mutableStateOf(ShelfSort.RELEASE_DATE) }
    val items = remember(shelf.items, sort, preserveOrder) {
        if (preserveOrder) shelf.items else shelf.items.sortedForShelf(sort)
    }
    val keys = rememberShelfKeys(items)
    val years = remember(shelf.items) { shelf.showsYears(null) }
    BoxWithConstraints(modifier.fillMaxSize().background(palette.background)) {
        val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2)
        Column(Modifier.fillMaxSize()) {
            if (preserveOrder) {
                // Apple has already ranked an editorial shelf. Sorting its
                // year-less cards alphabetically would destroy that order.
                Spacer(Modifier.height(topBarContentPadding()))
            } else {
                ShelfSortRow(palette = palette, selected = sort, onSelect = { sort = it })
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(grid.columns),
                state = gridState,
                contentPadding = contentPadding.ends(
                    top = 4.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = PAGE_GUTTER),
            ) {
                gridItemsIndexed(
                    items,
                    key = { index, _ -> keys[index] },
                    contentType = { _, _ -> LazyContent.CARD },
                ) { _, item ->
                    SectionCard(
                        item = item,
                        palette = palette,
                        onClick = { onItemClick(item) },
                        onLongPress = onItemLongPress?.let { { it(item) } },
                        modifier = Modifier.fillMaxWidth(),
                        subtitle = item.cardSubtitle(years),
                    )
                }
            }
        }
        OpenedShelfTitle(shelf.title, palette.onBackground)
    }
}

/** The name of a row opened whole, centred between the bar's buttons as Apple's is. */
@Composable
private fun OpenedShelfTitle(title: String, color: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = com.music.bitchord.ui.components.topWindowInset() + com.music.bitchord.ui.components.topButtonsDrop())
            .height(com.music.bitchord.ui.components.TopBarContentHeight),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = com.music.bitchord.ui.components.appleTitle(title),
            color = color,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 104.dp),
        )
    }
}

/** The orders a discography shelf can be read in. */
private enum class ShelfSort { RELEASE_DATE, CHRONOLOGICAL, TITLE, POPULARITY }

@Composable
private fun ShelfSortRow(
    palette: ArtworkPalette,
    selected: ShelfSort,
    onSelect: (ShelfSort) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = PAGE_GUTTER,
                end = PAGE_GUTTER,
                top = topBarContentPadding() + 6.dp,
                bottom = 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuAnchor(
            ShelfSort.entries.map { option ->
                AnchoredMenu.Option(option.localizedLabel(), selected = option == selected) { onSelect(option) }
            },
        ) { open ->
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.elevated)
                    .clickable(onClick = open)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = selected.localizedLabel(),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.onBackground,
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.Sort,
                    contentDescription = stringResource(R.string.sort_music),
                    tint = palette.onBackgroundVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ShelfSort.localizedLabel(): String = stringResource(
    when (this) {
        ShelfSort.RELEASE_DATE -> R.string.sort_release_date
        ShelfSort.CHRONOLOGICAL -> R.string.sort_chronological
        ShelfSort.TITLE -> R.string.sort_title_ascending
        ShelfSort.POPULARITY -> R.string.sort_popularity
    },
)

/**
 * The shelf in the order the listener asked for.
 *
 * A card with no stated year sinks to the end of both date orders rather than
 * claiming to be the oldest or the newest thing on the page; a card with no
 * popularity rank keeps the catalogue's order and sits after the ranked ones.
 */
private fun List<ShelfItem>.sortedForShelf(sort: ShelfSort): List<ShelfItem> {
    val byTitle = compareBy<ShelfItem, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
    val year: (ShelfItem) -> Int? = { it.year ?: it.releaseYear() }
    return when (sort) {
        ShelfSort.RELEASE_DATE -> sortedWith(
            compareByDescending<ShelfItem> { year(it) ?: Int.MIN_VALUE }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
        )
        ShelfSort.CHRONOLOGICAL -> sortedWith(
            compareBy<ShelfItem> { year(it) ?: Int.MAX_VALUE }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
        )
        ShelfSort.TITLE -> sortedWith(byTitle)
        ShelfSort.POPULARITY -> sortedWith(compareBy { it.popularity ?: Int.MAX_VALUE })
    }
}

/**
 * Splits the one subtitle a browse row hands over — "Album • Travis Scott •
 * 2023", or sometimes just "Travis Scott" — into the credit line and the
 * metadata line the header shows separately.
 *
 * Everything is optional, because every caller supplies a different amount of
 * it: the player knows an album's artist but not its year, search knows both,
 * and a home card frequently knows neither.
 */
@Composable
private fun DetailPage.headerLines(trackCount: Int, playtime: String? = null): Pair<String, String> {
    val parts = subtitle.split("•", "·").map { it.trim() }.filter { it.isNotEmpty() }
    val year = parts.lastOrNull { it.length == 4 && it.all(Char::isDigit) }
    val kind = parts.firstOrNull { it.lowercase(Locale.ROOT) in KIND_WORDS }
    val credit = parts.filter { it != year && it != kind }.joinToString(", ")
    val meta = listOfNotNull(
        kind ?: type.localizedLabel(),
        year,
        trackCount.takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.track_count_plural, it, it)
        },
        playtime,
    ).joinToString(" • ").uppercase(Locale.getDefault())
    return credit to meta
}

/** Subtitle words that name what a page *is* rather than who made it. */
private val KIND_WORDS = setOf(
    "album", "single", "ep", "playlist", "artist", "podcast", "episode", "song", "video",
)

@Composable
private fun BrowseType.localizedLabel(): String? = when (this) {
        BrowseType.ALBUM -> stringResource(R.string.album)
        BrowseType.PLAYLIST -> stringResource(R.string.playlist)
        BrowseType.ARTIST -> stringResource(R.string.artist)
        BrowseType.PODCAST -> stringResource(R.string.podcasts)
        BrowseType.OTHER -> null
    }

/**
 * How long the page of [total] songs plays for — "41 min", "1h 25m" — summed over the rows on it. Nothing while
 * more than a few of them are without a time: a playlist from Spotify said "57 tracks, 1 hr 43 min" for as long as
 * its songs were being looked up, and 4 hr 19 min after it (2026-12-30).
 */
@Composable
private fun List<Song>.playtime(total: Int): String? {
    val minutes = (sumOf { it.durationMillis() } / 60_000).toInt()
    return if (minutes <= 0 || !timesKnown(count { it.durationMillis() > 0 }, total)) null else durationText(LocalContext.current, minutes)
}

/** One song in twenty may be without a time for good. */
internal fun timesKnown(known: Int, total: Int): Boolean = known * 20 >= total * 19


/**
 * A square page header's motion artwork, at the header's own size.
 *
 * Without a size the clip player forced the highest rendition (H.264 1080p at
 * about 10 Mbps, ~5 MB before the first 4 s segment could play), so an opened
 * page sat on its still cover for seconds on mobile data. At the header's
 * size it uses the list rule, the same rendition the page's card prefetched
 * (see CanvasCache.prefetchOpening), and starts from those bytes when the
 * card was on screen. The full player is kept, rather than the list one:
 * it fades and scales with the page, a clip on a surface of its own does not.
 */
@androidx.compose.runtime.Composable
private fun HeaderClip(
    clip: com.music.bitchord.data.canvas.CanvasArtwork,
    landed: Boolean,
    isPlaying: Boolean,
    modifier: Modifier,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val px = with(androidx.compose.ui.platform.LocalDensity.current) {
            maxOf(maxWidth, maxHeight).roundToPx()
        }
        com.music.bitchord.data.canvas.CanvasCache.headerPx = headerClipPx(px)
        if (!landed) return@BoxWithConstraints ClipOpening(clip, headerClipPx(px))
        androidx.compose.runtime.key(clip.url, clip.fallbackUrl) {
            com.music.bitchord.ui.player.AndroidCanvasArtworkPlayer(
                canvas = clip,
                isPlaying = isPlaying,
                modifier = Modifier.matchParentSize(),
                maxVideoPx = headerClipPx(px),
            )
        }
    }
}


/** From where on a page is near enough to its place for its clip: at once where the clip waits ready, else when nothing moves. */
@Composable
private fun clipFrom(): Float =
    if (com.music.bitchord.ui.motion.LocalPageTier.current == com.music.bitchord.ui.motion.PageTier.FLAGSHIP) 0.035f else 0.01f

/**
 * Gets a header's clip ready while its page is still opening: it moves as the page comes to stand. A phone that has nothing to
 * spare for a second player in that moment only fetches the clip's beginning.
 */
@Composable
private fun ClipOpening(clip: com.music.bitchord.data.canvas.CanvasArtwork, maxVideoPx: Int?) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ahead = com.music.bitchord.ui.motion.LocalPageTier.current == com.music.bitchord.ui.motion.PageTier.FLAGSHIP
    androidx.compose.runtime.DisposableEffect(clip.url, maxVideoPx) {
        val cache = com.music.bitchord.data.canvas.CanvasCache
        if (ahead) com.music.bitchord.ui.player.ClipAhead.make(context, clip, maxVideoPx)
        else cache.prefetchOpening(clip.url, maxVideoPx ?: cache.PLAYER_CLIP_PX)
        onDispose { if (ahead) com.music.bitchord.ui.player.ClipAhead.putAway(clip.url) else cache.handOver(clip.url) }
    }
}

/** The list clips' size rule (ApplePageHeader.listClipPx), so renditions match. */
private fun headerClipPx(px: Int): Int = (px * 5 / 4).coerceIn(360, 1080)

/** A song of the page while its playlist is rearranged: the same row, only to be moved. */
@Composable
private fun ArrangedSongRow(song: Song, page: DetailPage, palette: ArtworkPalette, downloadedTint: Color?) {
    val apple = page.appleCatalogue
    SongRow(
        song = if (song.thumbnailUrl != null) song else song.copy(thumbnailUrl = page.thumbnailUrl),
        onClick = {},
        onLongPress = {},
        rowBackground = Color.Transparent,
        subtitleColor = if (apple) palette.appleQuiet() else palette.onBackgroundVariant,
        downloadedTint = downloadedTint,
        titleStyle = if (apple) {
            MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp)
        } else {
            MaterialTheme.typography.titleMedium
        },
        subtitleStyle = if (apple) {
            MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)
        } else {
            MaterialTheme.typography.bodyMedium
        },
        artSize = if (apple) 48.dp else 52.dp,
        rowVerticalPadding = 4.dp,
        showDuration = false,
        artGap = if (apple) 12.dp else 14.dp,
        // At the very place the playlist's own rows have, or they would jump when it is rearranged.
        measure = if (apple) SongRowMeasure(gutter = APPLE_LIST_GUTTER, lineGap = 0.5.dp) else SongRowMeasure(),
    )
}

/** A release date as Apple writes it under an album: "24 September 1991". */
private fun writtenOut(date: String): String = runCatching {
    java.time.LocalDate.parse(date.take(10)).format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault()))
}.getOrDefault(date.take(10))

/** About as long as a page takes to slide in. */
private const val PAGE_ARRIVAL_MS = 450L

/** How long a page takes to come up out of the empty one it opened as. */
private const val PAGE_VEIL_MS = 220

private val HEADER_SIZE = Regex("""/(\d+)x(\d+)([a-zA-Z.-]*\.(?:jpg|jpeg|png|webp))$""")

/** The same Apple picture 320 px wide, or null when it is not Apple's or is small already. */
internal fun headerPreview(url: String?): String? {
    if (url == null || !url.contains("mzstatic.com")) return null
    val size = HEADER_SIZE.find(url) ?: return null
    val (w, h, rest) = size.destructured
    val width = w.toInt()
    if (width <= 640) return null
    return url.substring(0, size.range.first) + "/320x${(h.toInt() * 320 / width).coerceAtLeast(1)}$rest"
}

/** The rows a page starts with. */
private const val OPENING_ROWS = 2

/** The longest the rest of a list waits for its page to stand still. */
private const val OPENING_ROWS_WAIT_MS = 700L

/** The grey rows that stand in for a release's songs. */
private const val OPENING_SKELETON = 8

/** As many as a screen shows under a header: then the rest at once. */
private const val OPENING_ROWS_ENOUGH = 12

/**
 * How many rows a list may draw: a few in its first frame, more in each one after, then all of them.
 *
 * Every row on the screen used to be built in the one frame the page started to
 * move in, which held that frame for 30 to 50 ms, and later all but four in the
 * third frame (17 to 20 ms, 2026-12-23). Now no single frame carries them: the
 * last row a screen shows is there after about six, while the page is still faint.
 * A list that opens scrolled down, as on the way back to it, gets them all at once.
 *
 * The rest waits until the page stands still or is scrolled: with the whole list there, rows beyond the
 * screen are made ready too (see `pageListState`), and that work ran into the page's own movement (S22).
 */
@Composable
internal fun firstFramesOf(
    ready: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
): Int {
    var allowed by remember(ready) {
        mutableStateOf(
            if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) OPENING_ROWS else Int.MAX_VALUE,
        )
    }
    val settled = remember { mutableStateOf(false) }
    WatchPageSettled(settled)
    // A row takes the S22 6 ms to build, and a frame of its has 11.
    val aFrame = if (com.music.bitchord.ui.motion.LocalPageTier.current == com.music.bitchord.ui.motion.PageTier.FLAGSHIP) 2 else 1
    LaunchedEffect(ready) {
        while (allowed < OPENING_ROWS_ENOUGH) {
            androidx.compose.runtime.withFrameNanos { }
            allowed += aFrame
        }
        kotlinx.coroutines.withTimeoutOrNull(OPENING_ROWS_WAIT_MS) {
            androidx.compose.runtime.snapshotFlow { settled.value || listState.isScrollInProgress }.first { it }
        }
        allowed = Int.MAX_VALUE
    }
    return allowed
}

/**
 * A row that is built while its page opens comes in softly from the moment it is there: they are built a few a frame, and the
 * lower ones stood there all at once, one under the other (S22, 2026-12-30). A row that is scrolled to later just stands.
 */
@Composable
private fun rowComes(opening: Int): Modifier {
    val late = remember { opening != Int.MAX_VALUE }
    if (!late) return Modifier
    val shown = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, androidx.compose.animation.core.tween(140)) }
    return Modifier.graphicsLayer { alpha = shown.value }
}

/** On its own, so that a page is not composed again when it comes to rest and when it starts to leave. */
@Composable
private fun WatchPageSettled(into: androidx.compose.runtime.MutableState<Boolean>) {
    val settled = com.music.bitchord.ui.LocalPageSettled.current
    androidx.compose.runtime.SideEffect { into.value = settled }
}
