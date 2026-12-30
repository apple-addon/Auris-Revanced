package com.music.bitchord.ui.screens

import com.music.bitchord.ui.motion.titleHead
import com.music.bitchord.ui.motion.titleFrom
import com.music.bitchord.ui.motion.rememberTitleWords
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.EditorialHero
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.RowMoreButton
import com.music.bitchord.ui.components.SHELF_CARD_WIDTH
import com.music.bitchord.ui.components.SearchPlayingBars
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.components.topBarContentPadding
import com.music.bitchord.ui.components.trackColumnWidth
import com.music.bitchord.ui.theme.ArtworkPalette

private const val SONGS_PER_GENRE_COLUMN = 4

/**
 * Musicify's editorial header: header_b_artwork when the page has a hero,
 * header_b_common when it does not.
 *
 * The image is 1.56 wide, followed by a 64dp square inset at its foot, then
 * the 34sp title and 20sp subtitle. The old carousel of 1.65 cards was a
 * different page.
 */
@Composable
internal fun EditorialGenreHeader(
    title: String,
    heroes: List<EditorialHero>,
    palette: ArtworkPalette,
    onItemClick: (ShelfItem) -> Unit,
    curatorBannerUrl: String? = null,
    curatorLogoUrl: String? = null,
    curatorLogoColor: String? = null,
    description: String? = null,
) {
    if (heroes.isEmpty() && (curatorBannerUrl != null || curatorLogoUrl != null)) {
        CuratorHeader(
            title = title,
            bannerUrl = curatorBannerUrl,
            logoUrl = curatorLogoUrl,
            logoColor = curatorLogoColor,
            description = description,
            palette = palette,
        )
        return
    }
    if (com.music.bitchord.ui.components.AppleChrome.active && heroes.isNotEmpty()) {
        // Apple Music 7.0.3's apple-curator page, as drawn on the device: the
        // short name as a 34sp large title, then the whole row of feature
        // cards — eyebrow, title, subtitle over 1.5 art with its note.
        Column(Modifier.fillMaxWidth()) {
            val words = rememberTitleWords()
            Text(
                text = title,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 34.sp,
                    lineHeight = 40.sp,
                    letterSpacing = 0.sp,
                ),
                color = palette.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(
                    start = PAGE_GUTTER,
                    end = PAGE_GUTTER,
                    top = topBarContentPadding() + 16.dp,
                    bottom = 32.dp,
                ).titleHead(words),
                onTextLayout = words.read,
            )
            com.music.bitchord.ui.screens.AppleGenreFeatureCards(
                items = heroes.map { hero ->
                    hero.item.copy(
                        badge = hero.badge,
                        description = "",
                        footerTitle = hero.description,
                        footerArtworkUrl = hero.item.footerArtworkUrl,
                    )
                },
                onItemClick = onItemClick,
            )
            Spacer(Modifier.height(8.dp))
        }
        return
    }
    val hero = heroes.firstOrNull()
    Column(Modifier.fillMaxWidth()) {
        if (hero != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
            ) {
                AsyncImage(
                    model = (hero.item.heroArtworkUrl ?: hero.item.thumbnailUrl)?.artworkAt(CARD_ART_PX),
                    contentDescription = hero.item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.56f)
                        .clickable(
                            enabled = hero.item.hasDestination,
                        ) { onItemClick(hero.item) },
                )
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0.55f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.55f),
                            ),
                        ),
                )
                val subArt = hero.item.thumbnailUrl
                if (subArt != null) {
                    AsyncImage(
                        model = subArt.artworkAt(CARD_ART_PX),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, bottom = 16.dp)
                            .size(64.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(palette.elevated),
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = if (hero == null) topBarContentPadding() + 16.dp else 16.dp,
                    bottom = 8.dp,
                ),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                val words = rememberTitleWords()
                Text(
                    text = title,
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp,
                        lineHeight = 38.sp,
                        letterSpacing = (-0.6).sp,
                    ),
                    color = palette.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.heightIn(min = 78.dp).titleHead(words),
                    onTextLayout = words.read,
                )
                val subtitle = hero?.description?.takeIf { it.isNotBlank() }
                    ?: hero?.badge?.takeIf { it.isNotBlank() }
                    ?: ""
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp),
                        color = palette.onBackgroundVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Apple's curator header (Musicify `applecurator`): the curator's wide banner,
 * its brand logo in a circle on the banner's lower left, then the name and
 * the editorial note, clamped to three lines with MORE.
 */
@Composable
private fun CuratorHeader(
    title: String,
    bannerUrl: String?,
    logoUrl: String?,
    logoColor: String?,
    description: String?,
    palette: ArtworkPalette,
) {
    val logoBackground = remember(logoColor) {
        logoColor?.removePrefix("#")?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
    }
    Column(Modifier.fillMaxWidth()) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .aspectRatio(CURATOR_BANNER_RATIO)
                .background(logoBackground ?: palette.elevated),
        ) {
            if (bannerUrl != null) {
                AsyncImage(
                    model = bannerUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (logoUrl != null) {
                val diameter = maxWidth * 0.23f
                AsyncImage(
                    model = logoUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        // 20dp from the start and from the banner's foot.
                        .padding(start = PAGE_GUTTER, bottom = 20.dp)
                        .size(diameter)
                        .clip(CircleShape)
                        .background(logoBackground ?: palette.elevated)
                        .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                )
            }
        }
        val words = rememberTitleWords()
        Text(
            text = title,
            style = MaterialTheme.typography.displayLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                lineHeight = 38.sp,
                letterSpacing = (-0.6).sp,
            ),
            color = palette.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 20.dp).titleHead(words),
            onTextLayout = words.read,
        )
        if (!description.isNullOrBlank()) {
            var expanded by remember(description) { mutableStateOf(false) }
            var overflows by remember(description) { mutableStateOf(false) }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 8.dp)
                    .clickable(enabled = overflows || expanded) { expanded = !expanded },
            ) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 22.sp),
                    color = palette.onBackground.copy(alpha = 0.92f),
                    maxLines = if (expanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Clip,
                    onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
                )
                if (overflows && !expanded) {
                    Row(Modifier.align(Alignment.BottomEnd)) {
                        Box(
                            Modifier
                                .width(36.dp)
                                .height(22.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color.Transparent, MaterialTheme.colorScheme.background),
                                    ),
                                ),
                        )
                        Text(
                            text = com.music.bitchord.words.stringResource(com.music.bitchord.R.string.notes_more),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                            ),
                            color = palette.onBackground,
                            modifier = Modifier.background(MaterialTheme.colorScheme.background).padding(start = 4.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

/** Apple's curator banner, measured on the device: 1.56 wide to 1 tall. */
private const val CURATOR_BANNER_RATIO = 1.56f

/** One genre shelf: paged track rows, circular artists, or catalogue cards. */
@Composable
internal fun EditorialGenreShelf(
    shelf: HomeShelf,
    palette: ArtworkPalette,
    currentSong: Song?,
    isPlaying: Boolean,
    onItemClick: (ShelfItem) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    /** Null where Apple's heading opens nothing: a radio show's rows. */
    onShowAll: (() -> Unit)?,
    /** Card rows: a curator's playlists are a two-row grid on Apple's page. */
    cardRows: Int = 1,
) {
    val songShelf = shelf.items.isNotEmpty() && shelf.items.all { it.videoId != null }
    val apple = com.music.bitchord.ui.components.AppleChrome.active
    Column(Modifier.padding(top = if (apple) com.music.bitchord.ui.components.AppleTokens.CarouselBottom else 24.dp)) {
        if (apple) {
            // Apple's section header: the chevron follows the title.
            com.music.bitchord.ui.components.AppleSectionHeader(
                title = shelf.title,
                showDivider = false,
                onSeeAll = onShowAll,
            )
        } else Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = onShowAll != null) { onShowAll?.invoke() }
                .padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val words = rememberTitleWords()
            Text(
                text = com.music.bitchord.ui.components.appleTitle(shelf.title),
                style = MaterialTheme.typography.headlineMedium,
                color = palette.onBackground,
                modifier = (if (cardRows > 1) Modifier else Modifier.weight(1f)).titleFrom(words),
                onTextLayout = words.read,
            )
            Text(
                text = "›",
                style = MaterialTheme.typography.headlineMedium,
                color = palette.onBackgroundVariant,
                modifier = if (cardRows > 1) Modifier.padding(start = 6.dp) else Modifier,
            )
        }
        if (songShelf) {
            EditorialGenreSongs(
                items = shelf.items,
                palette = palette,
                currentSong = currentSong,
                isPlaying = isPlaying,
                onItemClick = onItemClick,
                onSongLongPress = onSongLongPress,
            )
        } else if (cardRows > 1) {
            val columns = remember(shelf.items, cardRows) { shelf.items.chunked(cardRows) }
            LazyRow(
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(if (apple) 12.dp else 14.dp),
            ) {
                itemsIndexed(
                    items = columns,
                    key = { index, column -> "$index:${column.firstOrNull()?.browseId}" },
                ) { _, column ->
                    Column(verticalArrangement = Arrangement.spacedBy(if (apple) 12.dp else 18.dp)) {
                        column.forEach { item ->
                            EditorialGenreCard(
                                item = item,
                                palette = palette,
                                onClick = { onItemClick(item) },
                                onLongPress = onItemLongPress?.let { { it(item) } },
                            )
                        }
                    }
                }
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(if (apple) 12.dp else 14.dp),
            ) {
                itemsIndexed(
                    items = shelf.items,
                    key = { index, item -> "$index:${item.browseId}:${item.title}" },
                ) { _, item ->
                    EditorialGenreCard(
                        item = item,
                        palette = palette,
                        onClick = { onItemClick(item) },
                        onLongPress = onItemLongPress?.let { { it(item) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorialGenreSongs(
    items: List<ShelfItem>,
    palette: ArtworkPalette,
    currentSong: Song?,
    isPlaying: Boolean,
    onItemClick: (ShelfItem) -> Unit,
    onSongLongPress: (Song) -> Unit,
) {
    val columns = remember(items) { items.chunked(SONGS_PER_GENRE_COLUMN) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columnWidth = trackColumnWidth(maxWidth)
        LazyRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(
                items = columns,
                key = { index, column -> "$index:${column.firstOrNull()?.videoId}" },
            ) { _, column ->
                Column(Modifier.width(columnWidth)) {
                    column.forEach { item ->
                        EditorialGenreSongRow(
                            item = item,
                            palette = palette,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                            onClick = { onItemClick(item) },
                            onLongPress = onSongLongPress,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialGenreSongRow(
    item: ShelfItem,
    palette: ArtworkPalette,
    currentSong: Song?,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongPress: (Song) -> Unit,
) {
    val videoId = item.videoId ?: return
    val song = remember(item) {
        Song(
            videoId = videoId,
            title = item.title,
            artist = item.subtitle,
            thumbnailUrl = item.thumbnailUrl,
        )
    }
    val current = currentSong?.videoId == videoId
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(
                onClick = onClick,
                onLongClick = { onLongPress(song) },
            )
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp)) {
            AsyncImage(
                model = item.thumbnailUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(6.dp))
                    .thumbnailBorder(RoundedCornerShape(6.dp))
                    .background(palette.elevated),
            )
            if (current && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (current) palette.accent else palette.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        RowMoreButton(
            onClick = { onLongPress(song) },
            tint = palette.onBackgroundVariant,
        )
    }
}

@Composable
private fun EditorialGenreCard(
    item: ShelfItem,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
) {
    val artist = item.browseId?.startsWith("apple:artist:") == true
    val video = item.externalUrl != null || item.isWide()
    val shape = if (artist) CircleShape else RoundedCornerShape(10.dp)
    // Apple's lockup on these pages, measured on the device: 152dp cards,
    // the title and subtitle in regular 15sp, 5dp under the art.
    val apple = com.music.bitchord.ui.components.AppleChrome.active
    val cardWidth = if (apple) com.music.bitchord.ui.components.AppleTokens.ShelfCardWidth else SHELF_CARD_WIDTH
    Column(
        modifier = Modifier
            // Apple draws video bricks at 16:9, the same size on every page.
            .width(if (video) com.music.bitchord.ui.components.AppleTokens.VideoCardWidth else cardWidth)
            .longPressMenuClickable(
                onClick = onClick,
                onLongClick = onLongPress,
                enabled = item.hasDestination,
                ahead = item,
            ),
        horizontalAlignment = if (artist) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(if (video) 16f / 9f else 1f)
                .clip(shape)
                .thumbnailBorder(shape)
                .background(palette.elevated),
        ) {
            AsyncImage(
                model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // A genre page's albums and playlists animate like every other
            // Apple list card, under the same Animated cover art setting.
            if (!artist && !video) {
                com.music.bitchord.ui.components.AppleMotionArtwork(
                    url = item.motionArtworkUrl,
                    previewUrl = item.motionPreviewUrl,
                    modifier = Modifier.matchParentSize(),
                    appleAnimates = item.motionInLists,
                )
            }
        }
        Spacer(Modifier.height(if (apple) 5.dp else 8.dp))
        Text(
            text = item.title,
            style = if (apple) {
                MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Normal,
                )
            } else {
                MaterialTheme.typography.titleMedium
            },
            color = palette.onBackground,
            maxLines = if (artist) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (artist) TextAlign.Center else TextAlign.Start,
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                style = if (apple) {
                    MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Normal,
                )
                } else {
                    MaterialTheme.typography.bodyMedium
                },
                color = palette.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (artist) TextAlign.Center else TextAlign.Start,
            )
        }
    }
}
