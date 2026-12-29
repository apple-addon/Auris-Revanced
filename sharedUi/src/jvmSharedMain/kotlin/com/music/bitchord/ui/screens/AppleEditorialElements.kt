package com.music.bitchord.ui.screens

import com.music.bitchord.ui.words.stringResource
import com.music.bitchord.sharedui.resources.*
import com.music.bitchord.data.model.artworkCutTo
import com.music.bitchord.ui.theme.AppleCollectionScheme
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.artworkThreeByTwo
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.components.ExplicitTitleText

import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.AppleEditorialElement
import com.music.bitchord.data.model.AppleEditorialLink
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HEADER_ART_PX
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.AppleTokens
import com.music.bitchord.ui.components.AppleMotionArtwork
import com.music.bitchord.ui.components.AppleLiveBadge
import com.music.bitchord.ui.components.AppleSectionHeader
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.components.verticalShelfPassThrough

/** One New element, with the same controller kind and display style Apple sent. */
@Composable
fun AppleNewEditorialElement(
    element: AppleEditorialElement,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    onShelfHeaderClick: (HomeShelf) -> Unit,
    onLinkClick: (AppleEditorialLink) -> Unit,
) {
    // Home's space between groups, so the tabs keep one rhythm.
    Column(Modifier.fillMaxWidth()) {
        AppleNewEditorialElementBody(element, onItemClick, onItemLongPress, onShelfHeaderClick, onLinkClick)
        // Apple's next heading is 48dp below the big cards and 55 below a row's words, to its middle.
        Spacer(Modifier.height(if (element.kind == "316") NEW_HERO_BOTTOM else NEW_SHELF_BOTTOM))
    }
}

@Composable
private fun AppleNewEditorialElementBody(
    element: AppleEditorialElement,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    onShelfHeaderClick: (HomeShelf) -> Unit,
    onLinkClick: (AppleEditorialLink) -> Unit,
) {
    when (element.kind) {
        "316" -> AppleEditorialHeroes(element.items, element.title, onItemClick, onItemLongPress)
        "391", "405" -> AppleEditorialLinks(element.title, element.links, onLinkClick)
        "327" -> Column(Modifier.fillMaxWidth()) {
            AppleEditorialHeader(element, onShelfHeaderClick)
            AppleEditorialTrackPages(element.items, element.title, onItemClick, onItemLongPress)
        }
        else -> Column(Modifier.fillMaxWidth()) {
            AppleEditorialHeader(element, onShelfHeaderClick)
            if (element.displayStyle == "expanded") {
                if (element.isEpisodeShelf) {
                    AppleEpisodePages(element.items, element.title, onItemClick, onItemLongPress)
                } else {
                    AppleNewExpandedPages(element.items, element.title, onItemClick, onItemLongPress)
                }
            } else {
                AppleEditorialCards(
                    items = element.items,
                    shelfTitle = element.title,
                    onItemClick = onItemClick,
                    onItemLongPress = onItemLongPress,
                    videoCards = true,
                )
            }
        }
    }
}

/**
 * One element of Apple's multi-room destination — a room, grouping or chart
 * opened from Search or New. Musicify's `MultiRoomEpoxyController` puts a
 * hairline from the page gutter to the edge before every shelf, then the
 * `header_section_a` heading: a one-lockup shelf is Apple's full-width
 * feature card (`swiping_feature_b_catalog`, no chevron), and a multi-card
 * shelf is the horizontal run of 152dp cards (`swiping_grid_a_catalog_only`).
 */
@Composable
fun AppleRoomEditorialElement(
    element: AppleEditorialElement,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    onShelfHeaderClick: (HomeShelf) -> Unit,
    onLinkClick: (AppleEditorialLink) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        // multi-room-shelf-divider: start endMargin (20dp on a phone), end 0.
        HorizontalDivider(
            modifier = Modifier.padding(start = PAGE_GUTTER),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = ROOM_DIVIDER_ALPHA),
        )
        when (element.kind) {
            "316" -> {
                AppleEditorialHeroes(element.items, element.title, onItemClick, onItemLongPress)
                Spacer(Modifier.height(AppleTokens.CarouselBottom))
            }
            "391", "405" -> {
                AppleEditorialLinks(element.title, element.links, onLinkClick)
                Spacer(Modifier.height(AppleTokens.CarouselBottom))
            }
            "327" -> {
                AppleRoomShelfHeading(element, showChevron = element.items.isNotEmpty(), onShelfHeaderClick)
                AppleEditorialTrackPages(element.items, element.title, onItemClick, onItemLongPress)
                Spacer(Modifier.height(AppleTokens.CarouselBottom))
            }
            else -> {
                val feature = element.usesRoomFeatureCard()
                AppleRoomShelfHeading(
                    element,
                    showChevron = !feature && element.items.isNotEmpty(),
                    onShelfHeaderClick = onShelfHeaderClick,
                )
                when {
                    element.displayStyle == "expanded" && element.isEpisodeShelf -> {
                        AppleEpisodePages(element.items, element.title, onItemClick, onItemLongPress)
                        Spacer(Modifier.height(AppleTokens.CarouselBottom))
                    }
                    element.displayStyle == "expanded" -> {
                        AppleNewExpandedPages(element.items, element.title, onItemClick, onItemLongPress)
                        Spacer(Modifier.height(AppleTokens.CarouselBottom))
                    }
                    feature -> AppleRoomFeatureCard(
                        item = element.items.single(),
                        shelfTitle = element.title,
                        onItemClick = onItemClick,
                        onItemLongPress = onItemLongPress,
                    )
                    else -> AppleRoomCardShelf(
                        items = element.items,
                        shelfTitle = element.title,
                        onItemClick = onItemClick,
                        onItemLongPress = onItemLongPress,
                    )
                }
            }
        }
    }
}

/**
 * Whether a room shelf is Apple's one full-width feature card rather than a
 * card carousel. One lockup with a destination (`Wedding Party`'s single
 * playlist) uses `swiping_feature_b_catalog`; special elements keep their own
 * layouts.
 */
internal fun AppleEditorialElement.usesRoomFeatureCard(): Boolean =
    displayStyle != "expanded" &&
        links.isEmpty() &&
        kind !in ROOM_NON_CARD_KINDS &&
        items.size == 1 &&
        items.single().let { it.videoId == null && !it.isEpisode }

private val ROOM_NON_CARD_KINDS = setOf("316", "327", "391", "405")

private const val ROOM_DIVIDER_ALPHA = 0.2f

/** `swiping_grid_a_catalog_only`: 428px on the 1080px reference phone (152dp). */
private val ROOM_SHELF_CARD_WIDTH = 152.dp

/** `swiping_feature_b_catalog`'s horizontalMarginOverride: default_padding 16dp. */
private val ROOM_FEATURE_MARGIN = 16.dp

/** `standard_swoosh_subtitle_margin_bottom`: 12dp under either card kind. */
private val ROOM_CARD_BOTTOM = 12.dp

/** `standard_swoosh_title_margin_top`: 7dp from art to title. */
private val ROOM_CAPTION_GAP = 7.dp

@Composable
private fun AppleRoomShelfHeading(
    element: AppleEditorialElement,
    showChevron: Boolean,
    onShelfHeaderClick: (HomeShelf) -> Unit,
) {
    val shelf = remember(element.id, element.title, element.items, element.roomId) {
        HomeShelf(title = element.title, items = element.items, roomId = element.roomId)
    }
    AppleEditorialHeading(
        title = element.title,
        onSeeAll = if (showChevron) {
            { onShelfHeaderClick(shelf) }
        } else {
            null
        },
        titleSize = AppleTokens.SectionTitleSize,
    )
}

@Composable
private fun AppleRoomFeatureCard(
    item: ShelfItem,
    shelfTitle: String,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    val video = item.editorialType.lowercase() in VIDEO_TYPES
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = ROOM_FEATURE_MARGIN, end = ROOM_FEATURE_MARGIN, bottom = ROOM_CARD_BOTTOM)
            .longPressMenuClickable(
                onClick = { onItemClick(item, shelfTitle) },
                onLongClick = onItemLongPress?.let { { it(item) } },
                enabled = item.hasDestination,
                ahead = item,
            ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(if (video) 16f / 9f else 1f)
                .clip(RoundedCornerShape(AppleTokens.CornerLarge))
                .thumbnailBorder(RoundedCornerShape(AppleTokens.CornerLarge))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            AppleMotionArtwork(
                url = item.motionArtworkUrl,
                previewUrl = item.motionPreviewUrl,
                modifier = Modifier.matchParentSize(),
                appleAnimates = item.motionInLists,
            )
            if (item.isLive) {
                AppleLiveBadge(Modifier.align(Alignment.TopStart).padding(10.dp))
            }
        }
        Spacer(Modifier.height(ROOM_CAPTION_GAP))
        AppleRoomCardText(item, subtitleMaxLines = 2)
    }
}

@Composable
private fun AppleRoomCardShelf(
    items: List<ShelfItem>,
    shelfTitle: String,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    val videoShelf = items.isNotEmpty() && items.all { it.editorialType.lowercase() in VIDEO_TYPES }
    val cardsState = androidx.compose.foundation.lazy.rememberLazyListState()
    Column(Modifier.fillMaxWidth()) {
        LazyRow(
            state = cardsState,
            flingBehavior = com.music.bitchord.ui.components.rememberShelfFlingBehavior(
                cardsState,
                com.music.bitchord.ui.components.ShelfSnap.Item,
            ),
            modifier = Modifier.fillMaxWidth().verticalShelfPassThrough(),
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(AppleTokens.ShelfCardGutter),
        ) {
            itemsIndexed(
                items,
                key = { index, item -> "room-card:$index:${item.browseId ?: item.videoId ?: item.title}" },
            ) { _, item ->
                AppleRoomShelfCard(
                    item = item,
                    shelfTitle = shelfTitle,
                    onItemClick = onItemClick,
                    onItemLongPress = onItemLongPress,
                    videoCard = videoShelf,
                    modifier = Modifier.width(if (videoShelf) AppleTokens.VideoCardWidth else ROOM_SHELF_CARD_WIDTH),
                )
            }
        }
        Spacer(Modifier.height(ROOM_CARD_BOTTOM))
    }
}

@Composable
private fun AppleRoomShelfCard(
    item: ShelfItem,
    shelfTitle: String,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    videoCard: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.longPressMenuClickable(
            onClick = { onItemClick(item, shelfTitle) },
            onLongClick = onItemLongPress?.let { { it(item) } },
            enabled = item.hasDestination,
            ahead = item,
        ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(if (videoCard) 16f / 9f else 1f)
                .clip(RoundedCornerShape(AppleTokens.CornerMedium))
                .thumbnailBorder(RoundedCornerShape(AppleTokens.CornerMedium))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            AppleMotionArtwork(
                url = item.motionArtworkUrl,
                previewUrl = item.motionPreviewUrl,
                modifier = Modifier.matchParentSize(),
                appleAnimates = item.motionInLists,
            )
            if (item.isLive) {
                AppleLiveBadge(Modifier.align(Alignment.TopStart).padding(6.dp))
            }
        }
        Spacer(Modifier.height(ROOM_CAPTION_GAP))
        AppleRoomCardText(item, subtitleMaxLines = 1)
    }
}

@Composable
private fun AppleRoomCardText(item: ShelfItem, subtitleMaxLines: Int) {
    ExplicitTitleText(
        text = item.title,
        explicit = item.explicit,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = AppleTokens.SubheadSize),
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (item.subtitle.isNotBlank()) {
        Text(
            text = item.subtitle,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = AppleTokens.SubheadSize),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = subtitleMaxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One Radio element; its cards stay square, including its video lockups. */
@Composable
fun AppleRadioEditorialElement(
    element: AppleEditorialElement,
    onItemClick: (ShelfItem, String) -> Unit,
    onLinkClick: (AppleEditorialLink) -> Unit,
    onSeeAll: ((AppleEditorialElement) -> Unit)? = null,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
) {
    if (element.items.isEmpty() && element.links.isEmpty()) return
    // As on Home and New; Radio's groups used to sit right under each other.
    Column(Modifier.fillMaxWidth()) {
        AppleRadioEditorialElementBody(element, onItemClick, onLinkClick, onSeeAll, onItemLongPress)
        // The six stations have no words under them: the next heading stands closer.
        Spacer(Modifier.height(if (element.kind == "316") 9.dp else AppleTokens.CarouselBottom))
    }
}

@Composable
private fun AppleRadioEditorialElementBody(
    element: AppleEditorialElement,
    onItemClick: (ShelfItem, String) -> Unit,
    onLinkClick: (AppleEditorialLink) -> Unit,
    onSeeAll: ((AppleEditorialElement) -> Unit)?,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    when (element.kind) {
        "316" -> AppleRadioLogoWall(element, onItemClick, onItemLongPress)
        "391" -> AppleEditorialLinks(element.title, element.links, onLinkClick)
        "488" -> AppleRadioOnAir(element, onItemClick, onItemLongPress)
        else -> Column(Modifier.fillMaxWidth()) {
            AppleEditorialHeading(
                title = element.title,
                onSeeAll = onSeeAll?.let { { it(element) } },
            )
            if (element.displayStyle == "expanded") {
                if (element.isEpisodeShelf) {
                    AppleEpisodePages(element.items, element.title, onItemClick, onItemLongPress)
                } else {
                    AppleRadioExpandedPages(element.items, element.title, onItemClick, onItemLongPress)
                }
            } else if (element.kind == "327") {
                AppleEditorialTrackPages(element.items, element.title, onItemClick, onItemLongPress)
            } else {
                // A row whose lockups are all video is a video row, even on
                // Radio: Apple gives those the 16:9 card, not the square
                // album/session card.
                val videoRow = element.items.isNotEmpty() &&
                    element.items.all { it.editorialType.lowercase() in VIDEO_TYPES }
                AppleEditorialCards(
                    items = element.items,
                    shelfTitle = element.title,
                    onItemClick = onItemClick,
                    onItemLongPress = onItemLongPress,
                    videoCards = videoRow,
                )
            }
        }
    }
}

@Composable
private fun AppleEditorialHeader(
    element: AppleEditorialElement,
    onClick: (HomeShelf) -> Unit,
) {
    AppleSectionHeader(
        title = element.title,
        onSeeAll = { onClick(HomeShelf(title = element.title, items = element.items, roomId = element.roomId)) },
    )
}

@Composable
internal fun AppleEditorialHeading(
    title: String,
    onSeeAll: (() -> Unit)? = null,
    titleSize: TextUnit = AppleTokens.ShelfTitleSize,
) {
    if (title.isBlank()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = onSeeAll != null) { onSeeAll?.invoke() }
            .padding(
                start = PAGE_GUTTER,
                end = PAGE_GUTTER,
                top = AppleTokens.SectionTitleTop,
                bottom = AppleTokens.SectionTitleBottom,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = titleSize,
                fontWeight = FontWeight.Bold,
            ),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (onSeeAll != null) {
            com.music.bitchord.ui.components.ShelfChevron()
        }
    }
}

/**
 * New's feature cards, as Musicify draws them (showcase_hero_list_view.xml):
 * an eyebrow, then a title and a grey tagline both in Title2 — 20sp, regular
 * weight, one line each — above a 1.4545 artwork, with Apple's 13sp footnote
 * laid over the bottom of the art.
 */
/**
 * Apple's feature-card row at the top of a genre (apple-curator) page: the
 * same showcase cell as New's, the hero's note laid over its art and the
 * release's own cover in the corner.
 */
@Composable
fun AppleGenreFeatureCards(
    items: List<ShelfItem>,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
) {
    AppleEditorialHeroes(
        items = items,
        shelfTitle = "",
        onItemClick = { item, _ -> onItemClick(item) },
        onItemLongPress = onItemLongPress,
    )
}

/** Between a big card's small capitals and its title. */
private val EYEBROW_GAP = 2.dp

private val NEW_HERO_BOTTOM = 21.dp
private val NEW_SHELF_BOTTOM = 20.dp

/**
 * The grey line under a big card's title, by Apple's own rule (Musicify `getHeroViewSubTitle`): whose
 * album or playlist it is, and of a radio show its name. It used to be the description first, which
 * the picture under it says again.
 */
internal fun ShelfItem.heroSecondLine(): String {
    val said = description.takeIf { it.isNotBlank() && it != footerTitle }
    return when (editorialType.lowercase().removeSuffix("s")) {
        "album", "playlist", "song", "music-video", "uploaded-video", "music-movie" -> subtitle.ifBlank { said.orEmpty() }
        "station" -> said ?: showName.ifBlank { subtitle.takeIf { it != footerTitle }.orEmpty() }
        else -> description.ifBlank { subtitle }
    }
}

/** The small cover in a big card's corner: of a release or a song, never of a playlist or a station. */
internal fun ShelfItem.heroCover(): String? = footerArtworkUrl?.takeIf {
    it.isNotBlank() && editorialType.lowercase().removeSuffix("s") in setOf("album", "song", "music-video", "uploaded-video", "music-movie")
}

@Composable
private fun AppleEditorialHeroes(
    items: List<ShelfItem>,
    shelfTitle: String,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    val eyebrowStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = AppleTokens.EyebrowSize,
        fontWeight = FontWeight.SemiBold,
    )
    // Title2: regular weight. A bold title wrapping to two lines on one card
    // made the whole row reserve that height, a gap above every other image.
    val titleStyle = MaterialTheme.typography.titleLarge.copy(
        fontSize = 20.6.sp,
        fontWeight = FontWeight.Normal,
    )
    val underStyle = titleStyle
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val cardWidth = with(LocalDensity.current) {
        (minOf(window.width, window.height).toDp() * AppleTokens.FeatureCardShare).coerceIn(280.dp, 420.dp)
    }
    // Apple's showcase cell gives its text a flexible area over an image
    // pinned to the bottom, so every image in the row starts on one line
    // however many lines a card's title takes. The tallest text block is
    // measured up front, for every card, and each card reserves that much:
    // a card scrolled in later can never push the row's images down.
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val textBlock = remember(items, density, eyebrowStyle, titleStyle, underStyle, cardWidth) {
        val width = with(density) { cardWidth.roundToPx() }
        val constraints = Constraints(maxWidth = width)
        fun lines(text: String, style: TextStyle, maxLines: Int): Int =
            if (text.isBlank()) 0
            else measurer.measure(text, style, TextOverflow.Ellipsis, maxLines = maxLines, constraints = constraints).size.height
        val tallest = items.maxOfOrNull { item ->
            lines(item.badge.uppercase(), eyebrowStyle, 1) +
                lines(item.designTag.ifBlank { item.title }, titleStyle, 1) +
                lines(item.heroSecondLine(), underStyle, 1)
        } ?: 0
        with(density) { tallest.toDp() + EYEBROW_GAP }
    }
    // Snaps a card at a time onto the page's 20dp edge, as Apple's does;
    // free-scrolling left it resting a few dp off wherever the finger let go.
    val heroState = androidx.compose.foundation.lazy.rememberLazyListState()
    LazyRow(
        state = heroState,
        flingBehavior = com.music.bitchord.ui.components.rememberShelfFlingBehavior(
            heroState, com.music.bitchord.ui.components.ShelfSnap.OneItemPerFling,
        ),
        modifier = Modifier.fillMaxWidth().verticalShelfPassThrough(),
        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(items, key = { index, item -> "editorial-hero:$index:${item.browseId ?: item.title}" }) { _, item ->
            Column(
                // The words above the picture open the card too.
                Modifier
                    .width(cardWidth)
                    .longPressMenuClickable(
                        onClick = { onItemClick(item, shelfTitle) },
                        onLongClick = onItemLongPress?.let { { it(item) } },
                        enabled = item.hasDestination,
                        ahead = item,
                    ),
            ) {
                Column(Modifier.height(textBlock)) {
                    if (item.badge.isNotBlank()) {
                        Text(
                            text = item.badge.uppercase(),
                            style = eyebrowStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(EYEBROW_GAP))
                    // Too long for its line it ends with its last whole word, as Apple's, and no dots.
                    Text(
                        text = item.designTag.ifBlank { item.title },
                        style = titleStyle,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                    )
                    val under = item.heroSecondLine()
                    if (under.isNotBlank()) {
                        Text(
                            text = under,
                            style = underStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                        )
                    }
                }
                // Measured on Apple's: 24dp from the middle of the second line to the image.
                Spacer(Modifier.height(11.5.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        // default_showcase_aspect_ratio = 1.4545.
                        .aspectRatio(AppleTokens.FeatureAspect)
                        .clip(RoundedCornerShape(AppleTokens.CornerLarge))
                        .thumbnailBorder(RoundedCornerShape(AppleTokens.CornerLarge))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    AsyncImage(
                        model = (item.heroArtworkUrl ?: item.thumbnailUrl)?.artworkAt(HEADER_ART_PX)?.artworkThreeByTwo(),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (item.isLive) {
                        AppleLiveBadge(Modifier.align(Alignment.TopStart).padding(10.dp))
                    }
                    val cover = item.heroCover()
                    if (item.footerTitle.isNotBlank() || cover != null) {
                        Box(
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(96.dp)
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        1f to Color.Black.copy(alpha = 0.78f),
                                    ),
                                ),
                        )
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            // Measured on Apple's: 12dp in, the text's last line 10dp up.
                            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 12.dp),
                        ) {
                            Text(
                                text = item.footerTitle,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.3.sp, lineHeight = 18.sp),
                                color = Color.White,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(bottom = 10.dp),
                            )
                            // The release itself, where the picture is of something else.
                            if (cover != null) {
                                Spacer(Modifier.width(16.dp))
                                AsyncImage(
                                    model = cover.artworkAt(ROW_ART_PX),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .padding(bottom = 12.dp)
                                        .size(58.dp)
                                        .clip(RoundedCornerShape(AppleTokens.CornerSmall))
                                        .thumbnailBorder(RoundedCornerShape(AppleTokens.CornerSmall))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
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
 * Apple's track swoosh: four rows in each horizontal page.
 *
 * Musicify V2's swiping_chart_item_a2: a 48dp cover with 4dp above and below,
 * the text 16dp after it, a hairline between rows that starts where the text
 * does, and the song menu (ic_actionitem_more) at the end.
 */
@Composable
private fun AppleEditorialTrackPages(
    items: List<ShelfItem>,
    shelfTitle: String,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
) {
    val divider = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    LazyRow(
        modifier = Modifier.fillMaxWidth().verticalShelfPassThrough(),
        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(items.chunked(4), key = { index, _ -> "track-page:$index" }) { _, page ->
            Column(Modifier.width(AppleTokens.FeatureCardWidth)) {
                page.forEachIndexed { row, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .longPressMenuClickable(
                                onClick = { onItemClick(item, shelfTitle) },
                                onLongClick = onItemLongPress?.takeUnless { item.unavailable }?.let { { it(item) } },
                                enabled = item.hasDestination,
                                ahead = item,
                            )
                            // Apple's grey for a song the account's country does not have, as on an album page.
                            .then(if (item.unavailable) Modifier.alpha(0.3f) else Modifier),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .padding(vertical = 4.dp)
                                .size(48.dp)
                                .clip(RoundedCornerShape(AppleTokens.CornerSmall))
                                .thumbnailBorder(RoundedCornerShape(AppleTokens.CornerSmall))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        Spacer(Modifier.width(12.dp))
                        Box(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                    ExplicitTitleText(
                                        text = item.title,
                                        explicit = item.explicit,
                                        style = MaterialTheme.typography.bodyLarge,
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
                                if (onItemLongPress != null && !item.unavailable) {
                                    androidx.compose.material3.IconButton(
                                        onClick = { onItemLongPress(item) },
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        androidx.compose.material3.Icon(
                                            imageVector = androidx.compose.material.icons.Icons.Rounded.MoreVert,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                            if (row > 0) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopStart)
                                        .fillMaxWidth()
                                        .height(0.5.dp)
                                        .background(divider),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** New's expanded swoosh: two columns by two rows on every page. */
@Composable
private fun AppleNewExpandedPages(
    items: List<ShelfItem>,
    shelfTitle: String,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth().verticalShelfPassThrough(),
        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(items.chunked(4), key = { index, _ -> "new-expanded:$index" }) { _, page ->
            Column(
                Modifier.width(AppleTokens.FeatureCardWidth),
                // stacked_grid_f ends each card with grid_bottom_padding.
                verticalArrangement = Arrangement.spacedBy(AppleTokens.GridBottomPadding),
            ) {
                page.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { item ->
                            AppleEditorialCard(
                                item = item,
                                shelfTitle = shelfTitle,
                                onItemClick = onItemClick,
                                onItemLongPress = onItemLongPress,
                                videoCard = false,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** An expanded shelf of radio episodes, which Apple lists rather than tiles. */
private val AppleEditorialElement.isEpisodeShelf: Boolean
    get() = items.isNotEmpty() && items.all { it.isEpisode }

/**
 * New Radio Episodes as Apple draws it: three rows to a page, each the cover,
 * the show, the episode and what it is about, with the menu at the end and a
 * hairline under the text. Measured on Apple Music on the S24 FE.
 */
@Composable
private fun AppleEpisodePages(
    items: List<ShelfItem>,
    shelfTitle: String,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    val pagesState = androidx.compose.foundation.lazy.rememberLazyListState()
    LazyRow(
        state = pagesState,
        flingBehavior = com.music.bitchord.ui.components.rememberShelfFlingBehavior(
            pagesState, com.music.bitchord.ui.components.ShelfSnap.Item,
        ),
        modifier = Modifier.fillMaxWidth().verticalShelfPassThrough(),
        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(items.chunked(3), key = { index, _ -> "episodes:$index" }) { _, page ->
            Column(Modifier.width(AppleTokens.FeatureCardWidth).padding(end = 8.dp)) {
                page.forEachIndexed { index, item ->
                    AppleEpisodeRow(
                        item = item,
                        onClick = { onItemClick(item, shelfTitle) },
                        onMenu = onItemLongPress?.let { { it(item) } },
                        divider = index < page.lastIndex,
                    )
                }
            }
        }
    }
}

/** One episode, in a shelf's page of three or in the full list behind its heading. */
@Composable
fun AppleEpisodeRow(item: ShelfItem, onClick: () -> Unit, onMenu: (() -> Unit)?, divider: Boolean) {
    Column {
        AppleEpisodeRowBody(item, onClick, onMenu)
        if (divider) {
            Box(
                Modifier
                    .padding(start = AppleTokens.EpisodeArt + 12.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)),
            )
        }
    }
}

@Composable
private fun AppleEpisodeRowBody(item: ShelfItem, onClick: () -> Unit, onMenu: (() -> Unit)?) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(onClick = onClick, onLongClick = onMenu, enabled = item.hasDestination, ahead = item)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(AppleTokens.EpisodeArt)
                .clip(RoundedCornerShape(AppleTokens.CornerSmall))
                .thumbnailBorder(RoundedCornerShape(AppleTokens.CornerSmall))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            AppleMotionArtwork(
                url = item.motionArtworkUrl,
                previewUrl = item.motionPreviewUrl,
                modifier = Modifier.matchParentSize(),
                appleAnimates = item.motionInLists,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (item.showName.isNotBlank()) {
                Text(
                    text = item.showName,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = AppleTokens.EyebrowSize,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AppleEpisodeTitle(item)
            // Before Apple's copy reaches the phone, when it aired.
            val about = item.description.ifBlank { item.subtitle }
            if (about.isNotBlank()) {
                Text(
                    text = about,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 20.sp),
                    color = secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onMenu != null) {
            Box(
                Modifier
                    .size(width = 28.dp, height = 48.dp)
                    .clickable(onClick = onMenu),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = null,
                    tint = secondary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/** An episode's title over up to two lines, Apple's E after the last word of the last one. */
@Composable
private fun AppleEpisodeTitle(item: ShelfItem) {
    var lines by remember(item.title) {
        androidx.compose.runtime.mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null)
    }
    Box {
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = AppleTokens.BodySize, lineHeight = 21.sp),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { lines = it },
            modifier = Modifier.padding(end = if (item.explicit) 19.dp else 0.dp),
        )
        if (item.explicit) {
            com.music.bitchord.ui.components.ExplicitMark(
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.offset {
                    val text = lines ?: return@offset androidx.compose.ui.unit.IntOffset.Zero
                    val last = text.lineCount - 1
                    val middle = (text.getLineTop(last) + text.getLineBottom(last)) / 2f
                    androidx.compose.ui.unit.IntOffset(
                        (text.getLineRight(last) + 5.dp.toPx()).toInt(),
                        (middle - 7.dp.toPx()).toInt(),
                    )
                },
            )
        }
    }
}

/** Radio's expanded swoosh: one column of three rows on every page. */
@Composable
private fun AppleRadioExpandedPages(
    items: List<ShelfItem>,
    shelfTitle: String,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth().verticalShelfPassThrough(),
        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(items.chunked(3), key = { index, _ -> "radio-expanded:$index" }) { _, page ->
            Column(Modifier.width(AppleTokens.FeatureCardWidth)) {
                page.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .longPressMenuClickable(
                                onClick = { onItemClick(item, shelfTitle) },
                                onLongClick = onItemLongPress?.let { { it(item) } },
                                enabled = item.hasDestination,
                                ahead = item,
                            )
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(96.dp)
                                .clip(RoundedCornerShape(AppleTokens.CornerMedium))
                                .thumbnailBorder(RoundedCornerShape(AppleTokens.CornerMedium))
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
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (item.explicit) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "E",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                    )
                                }
                            }
                            val blurb = item.description.ifBlank { item.subtitle }
                            if (blurb.isNotBlank()) {
                                Text(
                                    text = blurb,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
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

@Composable
private fun AppleEditorialCards(
    items: List<ShelfItem>,
    shelfTitle: String,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    videoCards: Boolean,
) {
    // A shelf is one shape. Mixing 16:9 videos with square albums made the
    // row look ragged; Apple keeps every card in a row the same size.
    val videoShelf = videoCards && items.isNotEmpty() &&
        items.all { it.editorialType.lowercase() in VIDEO_TYPES }
    val cardsState = androidx.compose.foundation.lazy.rememberLazyListState()
    LazyRow(
        state = cardsState,
        flingBehavior = com.music.bitchord.ui.components.rememberShelfFlingBehavior(
            cardsState, com.music.bitchord.ui.components.ShelfSnap.Item,
        ),
        modifier = Modifier.fillMaxWidth().verticalShelfPassThrough(),
        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(AppleTokens.ShelfCardGutter),
    ) {
        itemsIndexed(items, key = { index, item -> "editorial-card:$index:${item.browseId ?: item.title}" }) { _, item ->
            AppleEditorialCard(
                item = item,
                shelfTitle = shelfTitle,
                onItemClick = onItemClick,
                onItemLongPress = onItemLongPress,
                videoCard = videoShelf,
                modifier = Modifier.width(if (videoShelf) AppleTokens.VideoCardWidth else AppleTokens.ShelfCardWidth),
            )
        }
    }
}

@Composable
private fun AppleEditorialCard(
    item: ShelfItem,
    shelfTitle: String,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    videoCard: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        // The whole card opens, its title and artist included.
        modifier.longPressMenuClickable(
            onClick = { onItemClick(item, shelfTitle) },
            onLongClick = onItemLongPress?.let { { it(item) } },
            enabled = item.hasDestination,
            ahead = item,
        ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(if (videoCard) 16f / 9f else 1f)
                .clip(RoundedCornerShape(AppleTokens.CornerMedium))
                .thumbnailBorder(RoundedCornerShape(AppleTokens.CornerMedium))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            AppleMotionArtwork(
                url = item.motionArtworkUrl,
                previewUrl = item.motionPreviewUrl,
                modifier = Modifier.matchParentSize(),
                appleAnimates = item.motionInLists,
            )
            if (item.isLive) {
                AppleLiveBadge(Modifier.align(Alignment.TopStart).padding(6.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        AppleCardText(item)
    }
}

@Composable
private fun AppleCardText(item: ShelfItem) {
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

@Composable
private fun AppleEditorialLinks(
    title: String,
    links: List<AppleEditorialLink>,
    onClick: (AppleEditorialLink) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        AppleEditorialHeading(title)
        links.forEach { link ->
            Text(
                text = link.label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onClick(link) }
                    .padding(horizontal = PAGE_GUTTER, vertical = 13.dp),
            )
        }
    }
}

/** Radio's top wall: Apple's own six live stations, three across. */
@Composable
private fun AppleRadioLogoWall(
    element: AppleEditorialElement,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    Column(Modifier.fillMaxWidth()) {
        AppleEditorialHeading(element.title)
        val columns = com.music.bitchord.ui.components.WideGrid.stations(com.music.bitchord.ui.components.windowWidth())
        element.items.chunked(columns).forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PAGE_GUTTER, vertical = 9.5.dp),
                horizontalArrangement = Arrangement.spacedBy(AppleTokens.GridGutter),
            ) {
                row.forEach { item ->
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(AppleTokens.LiveTileRadius))
                            .background(Color.White)
                            .longPressMenuClickable(
                                onClick = { onItemClick(item, element.title) },
                                onLongClick = onItemLongPress?.let { { it(item) } },
                                enabled = item.hasDestination,
                                ahead = item,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(
                            model = item.thumbnailUrl?.artworkAt(CARD_ART_PX),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** So many letters fit on one line of a card of "On Air Now". */
private const val ONE_ON_AIR_LINE = 36

/**
 * Kind 488: "On Air Now". Measured on Apple Music 7.0.3 (S24 FE): a 316dp
 * tile, the station art at 3:2 (888x592px) and the show in a footer under
 * it: the time line, the name at 17sp, two lines of description.
 */
@Composable
private fun AppleRadioOnAir(
    element: AppleEditorialElement,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    Column(Modifier.fillMaxWidth()) {
        AppleEditorialHeading(element.title)
        // The cards end at one height, whether a show has a line to say of itself or two.
        val twoLines = remember(element.items) { element.items.any { it.description.ifBlank { it.subtitle }.length > ONE_ON_AIR_LINE } }
        LazyRow(
            modifier = Modifier.fillMaxWidth().verticalShelfPassThrough(),
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(element.items, key = { index, item -> "on-air:$index:${item.stationId ?: item.title}" }) { _, item ->
                // The card wears the colour of the show that is on, as Apple's does.
                // Apple names no colour for a show: it is read off the show's picture.
                val showArt = item.heroArtworkUrl?.takeIf { item.isLive }
                val showPalette = com.music.bitchord.ui.theme.rememberArtworkPalette(imageUrl = showArt?.artworkAt(ROW_ART_PX), artPx = ROW_ART_PX)
                val fill = if (showArt != null) showPalette.wash else pageColour(item.pageBackgroundColor)
                val ink = if (fill == null) MaterialTheme.colorScheme.onBackground else if (AppleCollectionScheme.takesWhiteType(fill)) Color.White else Color.Black
                val quiet = if (fill == null) MaterialTheme.colorScheme.onSurfaceVariant else ink.copy(alpha = 0.7f)
                Column(
                    Modifier
                        .width(AppleTokens.OnAirCardWidth)
                        .clip(RoundedCornerShape(AppleTokens.LiveTileRadius))
                        .background(fill ?: MaterialTheme.colorScheme.surfaceVariant)
                        .longPressMenuClickable(
                                onClick = { onItemClick(item, element.title) },
                                onLongClick = onItemLongPress?.let { { it(item) } },
                                enabled = item.hasDestination,
                                ahead = item,
                            ),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.5f)
                            .background(Color.White),
                    ) {
                        AsyncImage(
                            // The show's own picture where Apple has one, else the station's.
                            model = showArt?.artworkCutTo(1200, 800) ?: (item.heroArtworkUrl ?: item.thumbnailUrl)?.artworkAt(HEADER_ART_PX),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        if (item.badge.isNotBlank()) {
                            Text(
                                text = item.badge,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = AppleTokens.FootnoteSize,
                                ),
                                color = quiet,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        ExplicitTitleText(
                            text = item.title,
                            explicit = item.explicit,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 17.sp,
                                lineHeight = 21.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val under = item.description.ifBlank { item.subtitle }
                        if (twoLines || under.isNotBlank()) {
                            Text(
                                text = under,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = AppleTokens.SubheadSize,
                                ),
                                color = quiet,
                                minLines = if (twoLines) 2 else 1,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        item.stationId?.takeIf { item.isLive }?.let { station ->
                            val schedule = stringResource(Res.string.radio_schedule)
                            // What is on next; the day's schedule behind it.
                            Text(
                                text = item.nextLine.ifBlank { schedule },
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = AppleTokens.SubheadSize,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = if (fill == null) MaterialTheme.colorScheme.primary else ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clickable {
                                        onItemClick(
                                            ShelfItem(
                                                title = schedule, subtitle = "", thumbnailUrl = null, videoId = null,
                                                browseId = com.music.bitchord.data.model.APPLE_SCHEDULE_PREFIX + station,
                                            ),
                                            element.title,
                                        )
                                    }
                                    .padding(top = 8.dp, bottom = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** "#2c172c" as a colour, or null for what is none. */
private fun pageColour(hex: String?): Color? =
    hex?.removePrefix("#")?.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }

/** Whether a tap or a hold on this card has anything to act on; stations count. */
val ShelfItem.hasDestination: Boolean
    get() = videoId != null || browseId != null || externalUrl != null || stationId != null

internal val VIDEO_TYPES = setOf(
    "music-video", "music-videos",
    "video-extra", "video-extras",
    "uploaded-video", "uploaded-videos",
    "music-movie", "music-movies",
)
