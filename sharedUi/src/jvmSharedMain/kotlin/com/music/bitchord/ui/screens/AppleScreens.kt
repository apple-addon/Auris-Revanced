package com.music.bitchord.ui.screens

import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawWithContent
import com.music.bitchord.data.model.artworkCutTo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import com.music.bitchord.ui.components.besideMenuButton
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.sentencesInOrder
import com.music.bitchord.ui.components.ExplicitTitleText

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.luminance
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.AppleEditorialElement
import com.music.bitchord.data.model.AppleEditorialLink
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HEADER_ART_PX
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.AppleTokens
import com.music.bitchord.ui.components.AppleLargeTitle
import com.music.bitchord.ui.components.AppleSectionHeader
import com.music.bitchord.ui.components.AppleMotionArtwork
import com.music.bitchord.ui.components.AppleLiveBadge
import com.music.bitchord.ui.components.LazyContent
import com.music.bitchord.ui.components.uniqueKeys
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.PullToRefresh
import com.music.bitchord.ui.components.feedSkeleton
import com.music.bitchord.ui.components.verticalShelfPassThrough
import com.music.bitchord.ui.words.stringResource
import com.music.bitchord.sharedui.resources.*

/**
 * Apple's Home page: every Listen Now group in Apple's own order.
 *
 * A group marked as a feature row keeps all of its large cards; ordinary
 * groups remain horizontal shelves. No item is consumed as a decorative hero
 * and then omitted from the page. Apple Home is refreshable in 7.0.3, so the
 * page keeps the same pull gesture as the reference.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppleHomeScreen(
    state: UiState<List<HomeShelf>>,
    listState: LazyListState,
    currentSong: Song?,
    isPlaying: Boolean,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    onShelfHeaderClick: ((HomeShelf) -> Unit)? = null,
    onRetry: () -> Unit,
    refreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    pullState: PullToRefreshState = rememberPullToRefreshState(),
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    title: String? = null,
    avatarUrl: String? = null,
    avatarInitials: String? = null,
    onAvatarClick: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
) {
    // Apple's Home is refreshable in 7.0.3 (`listen_now_refresh_layout`).
    // A reload keeps the last valid page in the ViewModel until Apple supplies
    // a complete replacement.
    val opening = rememberOpeningShelves((state as? UiState.Success)?.data?.size ?: 0, listState)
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
                item(key = "apple:title") {
                    AppleLargeTitle(
                        title = title,
                        modifier = Modifier.besideMenuButton(),
                        topPadding = 0.dp,
                        bottomPadding = 13.dp,
                        avatarUrl = avatarUrl,
                        avatarInitials = avatarInitials,
                        onAvatarClick = onAvatarClick,
                        onMore = onMore,
                    )
                }
            }
            when (val page = state) {
                is UiState.Loading -> feedSkeleton(firstIsHero = false)
                is UiState.Error -> item(key = "apple:error") {
                    MessageState(
                        message = page.message,
                        actionLabel = stringResource(Res.string.retry),
                        onAction = onRetry,
                    )
                }
                is UiState.Success -> {
                    page.data.forEachIndexed { index, shelf ->
                        if (index >= opening.given) return@forEachIndexed
                        appleHomeShelf(
                            index = index,
                            shelf = shelf,
                            onItemClick = onItemClick,
                            onItemLongPress = onItemLongPress,
                            onShelfHeaderClick = onShelfHeaderClick,
                        )
                    }
                }
            }
        }
    }
}

/** How many of Home's shelves are due; see [rememberOpeningShelves]. */
internal class OpeningShelves(whole: Boolean) {
    var given by mutableIntStateOf(if (whole) Int.MAX_VALUE else 1)
        private set

    /** Lets the next shelf in; false once the rest may come together. */
    fun advance(): Boolean {
        if (given < ON_SCREEN) given++ else given = Int.MAX_VALUE
        return given != Int.MAX_VALUE
    }

    companion object {
        /** More shelves than fit on a phone's screen. */
        const val ON_SCREEN = 5

        /** Home has been drawn since the app started. */
        internal var done = false
    }
}

/**
 * Home's shelves on the first showing after the app starts: from the top down,
 * one a frame. All that fit the screen used to be built in one frame, 80 to
 * 110 ms on a budget phone (S22, 2026-12-23). Coming back to Home, or opening
 * it scrolled down, draws it whole as ever.
 */
@Composable
private fun rememberOpeningShelves(shelves: Int, listState: LazyListState): OpeningShelves {
    val opening = remember {
        OpeningShelves(
            whole = OpeningShelves.done || listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0,
        )
    }
    LaunchedEffect(shelves > 0) {
        if (shelves > 0) {
            OpeningShelves.done = true
            while (opening.given != Int.MAX_VALUE) {
                withFrameNanos { }
                opening.advance()
            }
        }
    }
    return opening
}

/** A vertical song shelf belongs to the page's outer list, not to one eagerly composed shelf item. */
private fun LazyListScope.appleHomeShelf(
    index: Int,
    shelf: HomeShelf,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    onShelfHeaderClick: ((HomeShelf) -> Unit)?,
) {
    val shelfKey = "apple:shelf:$index:${shelf.title}"
    val songList = shelf.layout != "hero" && shelf.layout != "concert" &&
        shelf.items.isNotEmpty() && shelf.items.all { it.videoId != null }
    if (songList) {
        item(key = shelfKey, contentType = LazyContent.HEADER) {
            AppleShelfHeading(shelf = shelf, onShelfHeaderClick = onShelfHeaderClick)
        }
        val keys = uniqueKeys(shelf.items) { it.videoId ?: it.title }
        itemsIndexed(
            items = shelf.items,
            key = { itemIndex, _ -> "$shelfKey:song:${keys[itemIndex]}" },
            contentType = { _, _ -> LazyContent.SONG_ROW },
        ) { _, item ->
            AppleSongRow(item = item, shelfTitle = shelf.title, onItemClick = onItemClick, onItemLongPress = onItemLongPress)
        }
        item(key = "$shelfKey:gap") { Spacer(Modifier.height(AppleTokens.ShelfBottom)) }
        return
    }
    item(
        key = shelfKey,
        contentType = if (shelf.layout == "hero" || shelf.layout == "superhero") LazyContent.HERO_SHELF else LazyContent.SHELF,
    ) {
      Column(Modifier.fillMaxWidth()) {
        when (shelf.layout) {
            "hero" -> AppleHeroCarousel(
                shelf = shelf,
                onItemClick = onItemClick,
                onItemLongPress = onItemLongPress,
            )
            "superhero" -> AppleSuperHeroShelf(
                shelf = shelf,
                onItemClick = onItemClick,
                onItemLongPress = onItemLongPress,
            )
            // Carries its own gap: dismissed, it leaves no space behind.
            "concert" -> AppleConcertShelf(
                shelf = shelf,
                onItemClick = onItemClick,
            )
            else -> AppleShelfCarousel(
                shelf = shelf,
                onItemClick = onItemClick,
                onItemLongPress = onItemLongPress,
                onShelfHeaderClick = onShelfHeaderClick,
            )
        }
        when (shelf.layout) {
            "concert" -> Unit
            "hero", "superhero" -> Spacer(Modifier.height(AppleTokens.ShelfBottom))
            else -> Spacer(Modifier.height(AppleTokens.CarouselBottom))
        }
      }
    }
}

/**
 * Apple's super hero shelf (MusicSuperHeroShelf, "Best of 2026" on Home), as
 * Musicify's ListenNowEpoxyController.buildSuperHero and
 * super_hero_container_a.xml draw it on a phone: one card the width of the
 * page, endMargin in each side (20dp on a phone), corner_radius_xl 14dp, 3:4
 * (listen_now_is_super_hero_tall, super_hero_aspect_ratio 0.75) in the tall
 * clip or its preview frame; a 175dp legibility gradient at the foot
 * (transparent, 30 % then 40 % black); the note in Subhead 15sp white,
 * centred, three lines at most, 12dp in and 13dp up.
 *
 * On a wide window it lies on its side (values-sw600dp: 2.44, the wide picture, the note on 60 % of the width and
 * 27dp up). In the phone's shape it was two screens high on a tablet (2026-12-29, user: "see this big poster").
 */
@Composable
private fun AppleSuperHeroShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    val item = shelf.items.firstOrNull() ?: return
    Column(Modifier.fillMaxWidth()) {
        AppleSectionHeader(title = shelf.title, showDivider = false)
        // endMargin: 20dp at w360dp and up, which is PAGE_GUTTER.
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER)) {
            val window = with(LocalDensity.current) { androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp() }
            val aspect = superHeroAspect(maxWidth, window)
            val wide = aspect > 1f
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspect)
                    .clip(RoundedCornerShape(14.dp))
                    .thumbnailBorder(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .longPressMenuClickable(
                        onClick = { onItemClick(item, shelf.title) },
                        onLongClick = onItemLongPress?.let { { it(item) } },
                        enabled = item.hasDestination,
                        ahead = item,
                    ),
            ) {
                val note = item.description.ifBlank { item.subtitle }
                when {
                    !wide -> {
                        SuperHeroPoster(item, Modifier.matchParentSize())
                        SuperHeroNote(note, lines = 3, width = 1f, up = 13.dp)
                    }
                    item.heroWideArtworkUrl != null -> {
                        AsyncImage(
                            model = item.heroWideArtworkUrl?.artworkCutTo(1600, (1600 / aspect).toInt()),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        SuperHeroNote(note, lines = 3, width = 0.6f, up = 27.dp)
                    }
                    else -> SuperHeroBeside(item, shelf.title, note)
                }
            }
        }
    }
}

/** [colour] dark enough to read white words on: its hue stays. */
internal fun deepened(colour: Color): Color {
    val bright = colour.luminance()
    return if (bright <= 0.16f) colour else lerp(colour, Color.Black, (1f - 0.16f / bright).coerceIn(0f, 0.75f))
}

/** Width to height of the super hero card: Apple's 3:4 on a phone, 2.44 from 600dp on, and flatter where even that would not
 *  leave the heading above it on the screen (a phone on its side). */
internal fun superHeroAspect(width: Dp, window: Dp): Float =
    if (width < 560.dp) 0.75f else maxOf(2.44f, width / (window * 0.66f))

/** The tall picture and what moves in it. */
@Composable
private fun SuperHeroPoster(item: ShelfItem, modifier: Modifier) = Box(modifier) {
    AsyncImage(
        model = (item.heroArtworkUrl ?: item.thumbnailUrl)?.artworkAt(HEADER_ART_PX),
        contentDescription = item.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
    AppleMotionArtwork(
        url = item.motionTallUrl ?: item.motionArtworkUrl,
        previewUrl = if (item.motionTallUrl != null) item.motionTallPreviewUrl else item.motionPreviewUrl,
        modifier = Modifier.matchParentSize(),
        appleAnimates = item.motionInLists,
        prominent = true,
    )
}

@Composable
private fun BoxScope.SuperHeroNote(note: String, lines: Int, width: Float, up: Dp) {
    if (note.isBlank()) return
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(175.dp)
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.5f to Color.Black.copy(alpha = 0.30f),
                    1f to Color.Black.copy(alpha = 0.40f),
                ),
            ),
    )
    Text(
        text = note,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
        color = Color.White,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth(width)
            .padding(start = 12.dp, end = 12.dp, bottom = up),
    )
}

/**
 * The wide card of a release Apple has no wide picture for: cut to that shape the tall one was a pair of eyes. It stands whole
 * at the end of the card, on its own colours, and the words beside it.
 */
@Composable
private fun SuperHeroBeside(item: ShelfItem, heading: String, note: String) {
    val art = item.heroArtworkUrl ?: item.thumbnailUrl
    val edge = com.music.bitchord.ui.theme.rememberArtworkBottomRowColor(art)
        ?: com.music.bitchord.ui.theme.parseAppleHexColor(item.artworkBgColor)
    // Deep enough for white words, whatever the picture's colour.
    val fill by androidx.compose.animation.animateColorAsState(
        targetValue = edge?.let { deepened(it) } ?: Color(0xFF26262B),
        animationSpec = androidx.compose.animation.core.tween(220),
        label = "superHeroFill",
    )
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.horizontalGradient(listOf(lerp(fill, Color.Black, 0.28f), fill))) })
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val room = maxHeight
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(horizontal = if (room > 300.dp) 36.dp else 22.dp)) {
                if (item.badge.isNotBlank()) Text(
                    text = item.badge,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = Color.White.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // The heading over the card often is the release's own name: once is enough.
                val named = item.title.isNotBlank() && !item.title.equals(heading, ignoreCase = true)
                if (named) Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (note.isNotBlank()) Text(
                    text = note,
                    style = MaterialTheme.typography.bodyLarge.let {
                        if (named) it else it.copy(fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.Medium)
                    },
                    color = Color.White.copy(alpha = if (named) 0.8f else 0.95f),
                    maxLines = if (room > 300.dp) 5 else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = if (named) 8.dp else 0.dp),
                )
            }
            // It has no edge of its own: its start melts into the colour it stands on.
            SuperHeroPoster(
                item,
                Modifier.fillMaxHeight().aspectRatio(0.75f).drawWithContent {
                    drawContent()
                    val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                    val soft = size.width * 0.34f
                    drawRect(
                        Brush.horizontalGradient(
                            0f to fill, 0.4f to fill.copy(alpha = 0.62f), 1f to fill.copy(alpha = 0f),
                            startX = if (rtl) size.width else 0f, endX = if (rtl) size.width - soft else soft,
                        ),
                    )
                },
            )
        }
    }
}

/**
 * The New page, in Apple's own shape.
 *
 * Apple's New tab keeps the ordered editorial elements and their own layout
 * hints: feature cards, track pages, compact or expanded shelves, videos and
 * real directory links. No group is reconstructed from a catalogue search.
 *
 * The content comes from Apple's catalogue through the installed manifest,
 * independently of the recommendation source used by Home.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppleBrowseScreen(
    state: UiState<List<HomeShelf>>,
    listState: LazyListState,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    /** Apple's ordered elements; legacy flat shelves are mapped into these. */
    elements: List<AppleEditorialElement>,
    onLinkClick: (AppleEditorialLink) -> Unit = { },
    /**
     * Tapping a group's heading. The chevron after the title says the row is
     * a way into the whole group, so the heading has to answer a tap.
     */
    onShelfHeaderClick: ((HomeShelf) -> Unit)? = null,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    title: String? = null,
) {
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
                item(key = "apple-browse:title") {
                    // Over the big cards' small capitals Apple leaves 46dp from the title's middle.
                    AppleLargeTitle(title = title, modifier = Modifier.besideMenuButton(), topPadding = 0.dp, bottomPadding = 20.dp)
                }
            }
            when (val page = state) {
                is UiState.Loading -> feedSkeleton(firstIsHero = false)
                is UiState.Error -> item(key = "apple-browse:error") {
                    MessageState(
                        message = page.message,
                        actionLabel = stringResource(Res.string.retry),
                        onAction = onRetry,
                    )
                }
                is UiState.Success -> {
                    itemsIndexed(
                        elements,
                        key = { index, element -> "apple-browse:element:$index:${element.id}" },
                    ) { _, element ->
                        AppleNewEditorialElement(
                            element = element,
                            onItemClick = onItemClick,
                            onItemLongPress = onItemLongPress,
                            onShelfHeaderClick = { shelf -> onShelfHeaderClick?.invoke(shelf) },
                            onLinkClick = onLinkClick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppleShelfHeading(
    shelf: HomeShelf,
    onShelfHeaderClick: ((HomeShelf) -> Unit)?,
) {
    AppleSectionHeader(
        title = shelf.title,
        onSeeAll = onShelfHeaderClick?.takeIf { shelf.hasSeeAll != false }?.let { { it(shelf) } },
    )
}

/** One song in a vertical shelf, kept as an item of the page's own lazy list. */
@Composable
private fun AppleSongRow(
    item: ShelfItem,
    shelfTitle: String,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(
                onClick = { onItemClick(item, shelfTitle) },
                onLongClick = onItemLongPress?.takeUnless { item.unavailable }?.let { { it(item) } },
            )
            // Apple's grey for a song the account's country does not have, as on an album page.
            .then(if (item.unavailable) Modifier.alpha(0.3f) else Modifier)
            .padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(AppleTokens.CornerSmall))
                .thumbnailBorder(RoundedCornerShape(AppleTokens.CornerSmall))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (item.thumbnailUrl != null) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            ExplicitTitleText(
                text = item.title,
                explicit = item.explicit,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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

/**
 * One group of Apple's, as its own row.
 *
 * A heading over a horizontal run of square cards — the shape every group
 * on Apple's own page has. The heading carries the chevron Apple's headings
 * carry, because the row is a way into the group and not a dead end.
 */
@Composable
private fun AppleShelfCarousel(
    shelf: HomeShelf,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    onShelfHeaderClick: ((HomeShelf) -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        AppleShelfHeading(shelf = shelf, onShelfHeaderClick = onShelfHeaderClick)
        // A row of videos keeps its pictures' shape, as on New and Radio.
        val videoRow = remember(shelf.items) {
            shelf.items.isNotEmpty() && shelf.items.all { it.editorialType.lowercase() in VIDEO_TYPES }
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth().verticalShelfPassThrough(),
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(AppleTokens.ShelfCardGutter),
        ) {
            itemsIndexed(
                shelf.items,
                key = { index, item -> "apple:card:$index:${item.videoId ?: item.title}" },
            ) { _, item ->
                // The grey stands in only until the cover arrives: painted
                // under a loaded cover it was a layer of overdraw on every
                // card of every frame (see [fillUntilLoaded]).
                val cardLoaded = remember(item.thumbnailUrl) { mutableStateOf(false) }
                Column(
                    // The whole card opens, its title and artist included.
                    modifier = Modifier
                        .width(if (videoRow) AppleTokens.VideoCardWidth else AppleTokens.ShelfCardWidth)
                        .longPressMenuClickable(
                            onClick = { onItemClick(item, shelf.title) },
                            onLongClick = onItemLongPress?.let { { it(item) } },
                            enabled = item.hasDestination,
                            ahead = item,
                        ),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(if (videoRow) 16f / 9f else 1f)
                            .clip(RoundedCornerShape(AppleTokens.CornerMedium))
                            .thumbnailBorder(RoundedCornerShape(AppleTokens.CornerMedium))
                            .fillUntilLoaded(MaterialTheme.colorScheme.surfaceVariant) { cardLoaded.value },
                    ) {
                        AsyncImage(
                            model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            onSuccess = { cardLoaded.value = true },
                        )
                        AppleMotionArtwork(
                            url = item.motionArtworkUrl,
                            previewUrl = item.motionPreviewUrl,
                            modifier = Modifier.matchParentSize(),
                            appleAnimates = item.motionInLists,
                        )
                        if (item.isLive) {
                            AppleLiveBadge(
                                Modifier.align(Alignment.TopStart).padding(8.dp),
                            )
                        }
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
        }
    }
}

/**
 * The run of large cards at the head of the page.
 *
 * Apple's own page opens with portrait cards: the cover, the title over it
 * and the artist under it. They are a run rather than one card, because the
 * page leads with several of the listener's own things.
 */
@Composable
private fun AppleHeroCarousel(
    shelf: HomeShelf,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    Column(Modifier.fillMaxWidth()) {
        AppleSectionHeader(
            title = shelf.title,
            showDivider = false,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth().verticalShelfPassThrough(),
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(12.5.dp),
        ) {
            itemsIndexed(
                shelf.items,
                key = { index, item -> "apple:hero:$index:${item.videoId ?: item.browseId ?: item.title}" },
            ) { _, item ->
                // A square cover is laid on its own colour fill, which covers
                // the card; tall art covers it once loaded. Either way the grey
                // is only for the moment before (see [fillUntilLoaded]).
                val heroLoaded = remember(item.heroArtworkUrl) { mutableStateOf(item.heroArtworkUrl == null) }
                Box(
                    modifier = Modifier
                        .width(AppleTokens.HomeHeroWidth)
                        .aspectRatio(AppleTokens.HeroAspect)
                        .clip(RoundedCornerShape(AppleTokens.HeroCorner))
                        .thumbnailBorder(RoundedCornerShape(AppleTokens.HeroCorner))
                        .fillUntilLoaded(MaterialTheme.colorScheme.surfaceVariant) { heroLoaded.value }
                        .longPressMenuClickable(
                            onClick = { onItemClick(item, shelf.title) },
                            onLongClick = onItemLongPress?.let { { it(item) } },
                            enabled = item.hasDestination,
                            ahead = item,
                        ),
                ) {
                    val tallArt = item.heroArtworkUrl
                    if (tallArt != null) {
                        AsyncImage(
                            model = tallArt.artworkAt(HEADER_ART_PX),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            onSuccess = { heroLoaded.value = true },
                        )
                    } else {
                        // No designed portrait art (a personal mix, a
                        // station): Apple lays the square cover across the
                        // top, whole, on the cover's own colour, and the
                        // text sits on that colour below it. Cropping the
                        // square to 3:4 zoomed it a third and cut its
                        // corners, the Apple Music mark included.
                        // The fill is the cover's own bottom edge, read from
                        // its pixels, so the card is one continuous surface.
                        // Apple's bgColor (the cover's average) only stands in
                        // until that's read: under a photo on a coloured
                        // ground it left a visible seam.
                        val edge = com.music.bitchord.ui.theme.rememberArtworkBottomRowColor(item.thumbnailUrl)
                        val fallback = com.music.bitchord.ui.theme.parseAppleHexColor(item.artworkBgColor)
                            ?: MaterialTheme.colorScheme.surfaceVariant
                        val fill by androidx.compose.animation.animateColorAsState(
                            targetValue = edge ?: fallback,
                            animationSpec = androidx.compose.animation.core.tween(220),
                            label = "heroFill",
                        )
                        Box(Modifier.fillMaxSize().background(fill))
                        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                            val side = maxWidth
                            AsyncImage(
                                model = item.thumbnailUrl?.artworkAt(HEADER_ART_PX),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.align(Alignment.TopCenter).size(side),
                            )
                            // Soften the cover's last rows into the fill, so
                            // an edge that isn't one flat colour still blends.
                            Box(
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = side - 28.dp)
                                    .fillMaxWidth()
                                    .height(28.dp)
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, fill))),
                            )
                        }
                    }
                    AppleMotionArtwork(
                        url = item.motionTallUrl ?: item.motionArtworkUrl,
                        previewUrl = if (item.motionTallUrl != null) item.motionTallPreviewUrl else item.motionPreviewUrl,
                        modifier = Modifier.matchParentSize(),
                        appleAnimates = item.motionInLists,
                        prominent = true,
                    )
                    if (item.isLive) {
                        AppleLiveBadge(Modifier.align(Alignment.TopStart).padding(10.dp))
                    }
                    // Designed tall art runs under the text, so it gets the
                    // scrim. A square cover carried on in its own colour
                    // doesn't: Apple sets the text straight on that colour.
                    if (tallArt != null) {
                        // Only the lower 45%, where the gradient is not
                        // transparent: the same scrim, without painting the
                        // top half of every card a second time for nothing.
                        Box(
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .fillMaxHeight(0.45f)
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        1f to Color.Black.copy(alpha = 0.72f),
                                    ),
                                ),
                        )
                    }
                    // Apple's power_swoosh_container_a (w360dp): eyebrow and
                    // subtitle Footnote 13sp at 45% / 80% white, the title
                    // SubheadEmphasized 15sp medium; 16dp in, 14dp up.
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    ) {
                        if (item.badge.isNotBlank()) {
                            Text(
                                text = item.badge,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                color = Color.White.copy(alpha = 0.45f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(bottom = 1.dp),
                            )
                        }
                        // Playlists Made for You, Replay: the art carries the
                        // name, so the card only says who is in it.
                        if (item.cardNote.isNotBlank()) {
                            Text(
                                text = item.cardNote,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 18.sp),
                                color = Color.White,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            ExplicitTitleText(
                                text = item.title,
                                explicit = item.explicit,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                ),
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.description.isNotBlank()) {
                                Text(
                                    text = item.description.sentencesInOrder(),
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                    color = Color.White.copy(alpha = 0.8f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Apple Music 7.0.3's Concerts banner (layout/concerts_tooltip_layout.xml,
 * ListenNowEpoxyController.buildConcertTooltip): a 24dp-corner card on
 * action_banner_background_color, the music-note ticket glyph (64dp, in
 * secondary_label_color) beside a BodyEmphasized title and Subhead text, a
 * close button in the corner, and the action as a full-width key_color pill.
 */
@Composable
private fun AppleConcertShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem, String) -> Unit,
) {
    var dismissed by androidx.compose.runtime.saveable.rememberSaveable(shelf.title) {
        androidx.compose.runtime.mutableStateOf(false)
    }
    if (dismissed) return
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val fill = if (dark) Color(0x52787880) else Color(0x14747480)
    val secondary = if (dark) Color(0x99EBEBF5) else Color(0x993C3C43)
    val quaternary = if (dark) Color(0x29EBEBF5) else Color(0x2E3C3C43)
    Column(Modifier.fillMaxWidth()) {
        AppleSectionHeader(title = shelf.title, showDivider = false)
        shelf.items.forEach { item ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PAGE_GUTTER)
                    .clip(RoundedCornerShape(24.dp))
                    .background(fill),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Icon(
                            painter = org.jetbrains.compose.resources.painterResource(
                                com.music.bitchord.sharedui.resources.Res.drawable.apple_concerts_ticket,
                            ),
                            contentDescription = null,
                            tint = secondary,
                            modifier = Modifier.size(64.dp),
                        )
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(start = 11.dp, end = 24.dp),
                        ) {
                            ExplicitTitleText(
                                text = item.title,
                                explicit = item.explicit,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            val desc = item.description.ifBlank { item.subtitle }
                            if (desc.isNotBlank()) {
                                Text(
                                    text = desc,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                    color = secondary,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                    if (item.badge.isNotBlank()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .padding(top = 22.dp)
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(percent = 50))
                                .background(com.music.bitchord.ui.components.LocalAppleKeyColor.current)
                                .clickable(enabled = item.hasDestination) { onItemClick(item, shelf.title) },
                        ) {
                            Text(
                                text = item.badge,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }
                androidx.compose.material3.Icon(
                    painter = org.jetbrains.compose.resources.painterResource(
                        com.music.bitchord.sharedui.resources.Res.drawable.apple_tooltip_close,
                    ),
                    contentDescription = stringResource(Res.string.close),
                    tint = quaternary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clickable { dismissed = true }
                        .padding(horizontal = 13.dp, vertical = 11.dp),
                )
            }
        }
        Spacer(Modifier.height(AppleTokens.ShelfBottom))
    }
}

/**
 * A card's placeholder fill, painted only until its cover has loaded. A plain
 * `background` stays under the cover for good: one more full layer of every
 * card on every frame, and on a budget GPU (Adreno 610) the cards were the
 * parts of Home still drawn four times over.
 */
private fun Modifier.fillUntilLoaded(color: Color, loaded: () -> Boolean): Modifier =
    drawBehind { if (!loaded()) drawRect(color) }
