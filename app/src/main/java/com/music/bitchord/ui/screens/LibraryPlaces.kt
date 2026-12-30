package com.music.bitchord.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.apple.AppleTvPlusItem
import com.music.bitchord.data.apple.AppleTvPlusPage
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.SavedVideoKind
import com.music.bitchord.ui.appText
import com.music.bitchord.ui.components.AppleLargeTitle
import com.music.bitchord.ui.components.AppleSectionHeader
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.components.windowWidth
import com.music.bitchord.ui.inLine
import com.music.bitchord.ui.inOrder
import com.music.bitchord.ui.motion.rememberTitleWords
import com.music.bitchord.ui.motion.titleFrom
import com.music.bitchord.ui.savedVideoKind
import com.music.bitchord.ui.theme.windowHeightDp
import com.music.bitchord.ui.uiText

// The Library's own places: Radio, Saved Videos and Extras. Each used to be a bare list of names, every one with the same
// television before it, or an empty page with a search field over nothing. They show what is in them now.

/** 13 dp of it are the next heading's own. */
private val RowBottom = 22.dp

@Composable
private fun PlaceList(
    title: String,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(state = listState, modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "place:title") { AppleLargeTitle(title = title, topPadding = 2.dp, bottomPadding = 10.dp, subPage = true) }
        content()
    }
}

/** One card of a place: its picture, and its name under it. */
@Composable
private fun PlaceCard(item: ShelfItem, width: Dp, shape: Float, onClick: () -> Unit, onHold: (() -> Unit)?, corner: Dp = 10.dp) {
    val round = RoundedCornerShape(corner)
    Column(Modifier.width(width).longPressMenuClickable(onClick = onClick, onLongClick = onHold, ahead = item)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(shape).clip(round).background(MaterialTheme.colorScheme.surfaceVariant).thumbnailBorder(round),
        ) {
            AsyncImage(
                model = item.thumbnailUrl?.artworkAt(if (shape > 1f) 720 else 480),
                contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            item.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (item.subtitle.isNotBlank()) Text(
            item.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun <T> PlaceRow(items: List<T>, key: (T) -> Any, onSeeAll: (() -> Unit)?, title: String, card: @Composable (T) -> Unit) =
    Column(Modifier.fillMaxWidth()) {
        AppleSectionHeader(title = title, onSeeAll = onSeeAll)
        LazyRow(contentPadding = PaddingValues(horizontal = PAGE_GUTTER), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { key(it) }) { card(it) }
        }
        Spacer(Modifier.height(RowBottom))
    }

/**
 * Nothing here yet: what belongs here, drawn as three cards, in words, and the way to it.
 */
@Composable
internal fun PlaceEmpty(icon: ImageVector, tint: Color, text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER + 14.dp, vertical = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(width = 168.dp, height = 112.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val card = Size(72.dp.toPx(), 92.dp.toPx())
                val round = CornerRadius(13.dp.toPx())
                val at = Offset((size.width - card.width) / 2, (size.height - card.height) / 2)
                listOf(-13f to -38.dp.toPx(), 13f to 38.dp.toPx()).forEach { (turn, aside) ->
                    rotate(turn, Offset(center.x + aside, center.y + card.height / 2)) {
                        drawRoundRect(tint.copy(alpha = 0.24f), at + Offset(aside, 4.dp.toPx()), card, round)
                    }
                }
                drawRoundRect(Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.62f)), at, at + Offset(card.width, card.height)), at, card, round)
            }
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(22.dp))
        Text(
            text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp),
        )
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier.heightIn(min = 44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onBackground)
                    .clickable(onClick = onAction).padding(horizontal = 26.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    action, color = MaterialTheme.colorScheme.background, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

internal val RadioTint = Color(0xFFE8476A)
internal val VideoTint = Color(0xFF7C6CF0)

/** Films stand up, everything filmed for a screen lies. */
private val SavedVideoKind.stands: Boolean get() = this == SavedVideoKind.MOVIES || this == SavedVideoKind.DOCUMENTARIES

/** Library > Saved Videos: what was saved, a row for each kind that has something. */
@Composable
internal fun SavedVideosPage(
    title: String,
    saved: List<ShelfItem>,
    onKind: (SavedVideoKind) -> Unit,
    onItem: (ShelfItem) -> Unit,
    onHold: (ShelfItem) -> Unit,
    onExplore: () -> Unit,
    listState: LazyListState,
    contentPadding: PaddingValues,
) {
    val kinds = remember(saved) { saved.groupBy { savedVideoKind(it) } }
    val window = windowWidth()
    PlaceList(title, listState, contentPadding) {
        if (saved.isEmpty()) {
            item(key = "saved:none") {
                PlaceEmpty(
                    Icons.Rounded.Movie, VideoTint, uiText("Films, shows and videos you add to your library appear here."),
                    uiText("Explore"), onExplore,
                )
            }
            return@PlaceList
        }
        SavedVideoKind.entries.forEach { kind ->
            val mine = kinds[kind].orEmpty()
            if (mine.isNotEmpty()) item(key = "saved:${kind.key}") {
                PlaceRow(mine.take(20), { it.browseId ?: it.title }, { onKind(kind) }, uiText(kind.label)) { item ->
                    PlaceCard(
                        item, if (kind.stands) TvLook.poster(window) else 220.dp, if (kind.stands) TvLook.POSTER_SHAPE else 16f / 9f,
                        onClick = { onItem(item) }, onHold = { onHold(item) },
                    )
                }
            }
        }
    }
}

/** Library > Radio: the stations, shows and interviews starred in the player; before the first one, Apple's live stations. */
@Composable
internal fun RadioPlacePage(
    page: DetailPage,
    live: List<ShelfItem>,
    onItem: (ShelfItem) -> Unit,
    onHold: ((ShelfItem) -> Unit)?,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier,
) = PlaceList(page.title, listState, contentPadding, modifier) {
    val rows = page.sections.filter { it.items.isNotEmpty() }
    if (rows.isEmpty()) item(key = "radio:none") {
        PlaceEmpty(Icons.Rounded.Radio, RadioTint, appText("Radio stations, shows and interviews you star in the player appear here."))
    }
    items(rows, key = { "radio:${it.title}" }) { row ->
        PlaceRow(row.items, { it.stationId ?: it.title }, null, row.title) { item ->
            PlaceCard(item, 160.dp, 1f, { onItem(item) }, onHold?.let { { it(item) } }, corner = 11.dp)
        }
    }
    if (rows.none { row -> row.items.any { it.isLive } } && live.isNotEmpty()) item(key = "radio:live") {
        PlaceRow(live, { it.stationId ?: it.title }, null, appText("Live Stations")) { item ->
            PlaceCard(item, 160.dp, 1f, { onItem(item) }, null, corner = 11.dp)
        }
    }
}

/** What Extras shows of one catalogue: its place in Library, its name, and its first titles (null while they are read). */
internal class ExtrasRow(val id: String, val title: String, val films: List<ShelfItem>?)

/** Library > Extras: Apple TV+ and Apple Music's own films, a look into each. */
@Composable
internal fun ExtrasPage(
    title: String,
    tvPlus: AppleTvPlusPage?,
    rows: List<ExtrasRow>,
    onOpen: (String) -> Unit,
    onTitle: (AppleTvPlusItem) -> Unit,
    onFilm: (ShelfItem) -> Unit,
    listState: LazyListState,
    contentPadding: PaddingValues,
    searchBar: @Composable () -> Unit,
    /** While searching: the results, in place of everything else. */
    results: (LazyListScope.() -> Unit)?,
) {
    val window = windowWidth()
    LearnTvArt(tvPlus)
    val series = remember(tvPlus) {
        tvPlus?.shelves?.asSequence()?.filterNot { it.isStage() }?.flatMap { it.items }
            ?.filter { it.kind == "show" && it.playable && it.id.isNotBlank() }?.distinctBy { it.id }?.take(14)?.toList().orEmpty()
    }
    PlaceList(title, listState, contentPadding) {
        item(key = "extras:search") { searchBar() }
        if (results != null) {
            results()
            return@PlaceList
        }
        item(key = "extras:tvplus") { TvPlusDoor(tvPlus) { onOpen("tvplus") } }
        if (series.isNotEmpty()) item(key = "extras:tv-shows") {
            val posters = series.havePosters()
            PlaceRow(series, { it.id }, { onOpen("tv-shows") }, uiText("TV Shows")) { show ->
                if (posters) TvPoster(show, { onTitle(show) }, null, Modifier.width(TvLook.poster(window)))
                else PlaceCard(
                    remember(show) { ShelfItem(show.title, show.subtitle, show.wideArtworkURL ?: show.artworkURL, null, null) },
                    220.dp, 16f / 9f, { onTitle(show) }, null,
                )
            }
        }
        items(rows.filter { it.films == null || it.films.isNotEmpty() }, key = { "extras:${it.id}" }) { row ->
            val width = TvLook.poster(window)
            val films = row.films
            if (films != null) PlaceRow(films, { it.browseId ?: it.title }, { onOpen(row.id) }, row.title) { film ->
                PlaceCard(film, width, TvLook.POSTER_SHAPE, { onFilm(film) }, null)
            } else PlaceRow((0..3).toList(), { it }, { onOpen(row.id) }, row.title) {
                // As high as the films will be, so that nothing under them moves when they come.
                PlaceCard(ShelfItem(" ", " ", null, null, null), width, TvLook.POSTER_SHAPE, {}, null)
            }
        }
    }
}

/** The way into Apple TV+: what stands across the top of it today. */
@Composable
private fun TvPlusDoor(page: AppleTvPlusPage?, onOpen: () -> Unit) {
    val top = page?.stage?.items?.firstOrNull() ?: page?.shelves?.firstOrNull { it.items.isNotEmpty() }?.items?.firstOrNull()
    val round = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 6.dp)
            .fillMaxWidth()
            // Across a wide window it is a band: as high as wide it filled the page.
            .then(
                if (windowWidth() >= 600.dp) Modifier.height((windowHeightDp() * 0.42f).coerceIn(180.dp, 340.dp))
                else Modifier.aspectRatio(16f / 9f),
            )
            .clip(round)
            .background(Color(0xFF17171A))
            .thumbnailBorder(round)
            .clickable(onClick = onOpen),
    ) {
        if (top != null) AsyncImage(
            // The picture without the film's name on it: the name lay under ours.
            model = top.heroWideURL ?: top.wideArtworkURL ?: top.artworkURL, contentDescription = null,
            contentScale = ContentScale.Crop, alignment = TvLook.WidePart, modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.34f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.86f)),
            ),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 13.dp)) {
            val words = rememberTitleWords()
            Text(
                "Apple TV+".inOrder(), color = Color.White, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, softWrap = false,
                modifier = Modifier.titleFrom(words), onTextLayout = words.read,
            )
            val names = remember(page) {
                (listOfNotNull(page?.stage) + page?.shelves.orEmpty()).flatMap { it.items }.map { it.title }.distinct().take(3)
            }
            if (names.isNotEmpty()) Text(
                names.inLine(), color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
