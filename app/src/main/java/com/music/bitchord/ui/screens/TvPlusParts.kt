package com.music.bitchord.ui.screens

import androidx.compose.ui.platform.testTag
import com.music.bitchord.ui.utils.growsWithPull
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.apple.AppleTvPlusItem
import com.music.bitchord.data.apple.WatchedTitle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.MotionMode
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.components.windowWidth
import com.music.bitchord.ui.durationText
import com.music.bitchord.ui.inLine
import com.music.bitchord.ui.theme.windowHeightDp
import com.music.bitchord.ui.uiText
import com.music.bitchord.words.stringResource
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first

/** Apple's own TV app 3.2.0: the drawn names (300 x 60, 180 x 60 on a card) and Play (165 x 48 at least) are in its code, the rest is measured on it (S24 FE, 384 dp wide, 2026-12-30). */
internal object TvLook {
    val Gap = 12.dp
    /** A standing poster in a lying frame: the faces are in its upper part. A lying picture is not moved by this. */
    val Faces = androidx.compose.ui.BiasAlignment(0f, -0.62f)
    /** A picture four by three in a wide, low window: the faces are in its upper middle, not at its top. */
    val WidePart = androidx.compose.ui.BiasAlignment(0f, -0.45f)
    val PosterCorner = 10.dp
    val CardCorner = 12.dp
    /** The tall picture over the page: 631 of 384. */
    const val HERO_SHAPE = 631f / 384f
    /** And never more of the window than this: the next row looks out under it. */
    const val HERO_MOST = 0.76f
    /** "Make It a Movie Night": 344 to 405. */
    const val SHOWCASE_SHAPE = 344f / 405f
    val ContinueWidth = 234.dp
    const val CONTINUE_SHAPE = 234f / 166f
    const val POSTER_SHAPE = 2f / 3f

    /** Three posters across, and the beginning of a fourth. */
    fun poster(window: Dp): Dp = ((window - 56.dp) / 3.364f).coerceIn(84.dp, 132.dp)

    /** A phone on its side has the page's name and its buttons where the small sign would be. */
    @Composable
    fun roomForBadge(): Boolean = hero(windowWidth(), windowHeightDp()) >= 340.dp

    /** How high the picture over a page is in a window like this. */
    fun hero(width: Dp, height: Dp): Dp =
        if (width >= 600.dp) (height * 0.72f).coerceIn(280.dp, 640.dp)
        else minOf(width * HERO_SHAPE, height * HERO_MOST).coerceAtLeast(360.dp)
}

/** Whether a row has posters: titles without one are drawn from their wide picture then. */
internal fun List<AppleTvPlusItem>.havePosters(): Boolean = count { it.posterURL != null } * 2 > size

private val LowerShade = Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f))
private val RankShade = Brush.radialGradient(
    0f to Color.Black.copy(alpha = 0.62f), 1f to Color.Transparent, center = Offset.Zero, radius = 260f,
)

/** One title as its poster: nothing is written under it, its name is on the picture. */
@Composable
internal fun TvPoster(
    item: AppleTvPlusItem,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    rank: Int = 0,
) {
    val shape = RoundedCornerShape(TvLook.PosterCorner)
    Box(
        modifier
            .aspectRatio(TvLook.POSTER_SHAPE)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .thumbnailBorder(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics(mergeDescendants = true) {
                contentDescription = if (rank > 0) "$rank, ${item.title}" else item.title
            },
    ) {
        AsyncImage(
            model = item.posterURL ?: item.wideArtworkURL ?: item.artworkURL,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        val below = if (item.posterURL == null) item.title else item.note
        if (below.isNotBlank()) {
            Box(Modifier.fillMaxSize().background(LowerShade))
            Text(
                text = below,
                color = Color.White,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontWeight = if (item.posterURL == null) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 6.dp, vertical = 8.dp),
            )
        }
        if (rank > 0) TvRank(rank)
    }
}

/** The place in a chart, in the upper corner of the picture. */
@Composable
internal fun TvRank(rank: Int) = Box(Modifier.fillMaxSize().background(RankShade)) {
    Text(
        text = rank.toString(),
        color = Color.White.copy(alpha = 0.94f),
        fontSize = 26.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 9.dp, top = 5.dp),
    )
}

/** A category of Apple's, its name on the picture. */
@Composable
internal fun TvRoomPoster(title: String, art: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(TvLook.PosterCorner)
    Box(
        modifier
            .aspectRatio(TvLook.POSTER_SHAPE)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF3A3A42), Color(0xFF111114))))
            .thumbnailBorder(shape)
            .clickable(onClick = onClick),
    ) {
        if (art != null) {
            AsyncImage(art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(LowerShade))
        }
        Text(
            // Apple keeps the name in one piece with marks no eye sees; they break ours.
            text = title.replace("\uFEFF", "").replace('\u00A0', ' ').trim(),
            color = Color.White,
            fontSize = 15.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(9.dp),
        )
    }
}

/** A title's name as Apple draws it, in the room of [most] by [high]; written out where there is no such picture. */
@Composable
internal fun TvTitleArt(
    title: String,
    logo: String?,
    logoWidth: Int,
    logoHeight: Int,
    most: Dp,
    high: Dp,
    modifier: Modifier = Modifier,
    align: Alignment = Alignment.BottomCenter,
) {
    var failed by remember(logo) { mutableStateOf(false) }
    Box(modifier.widthIn(max = most).heightIn(min = high), contentAlignment = align) {
        if (logo != null && !failed && logoWidth > 0 && logoHeight > 0) {
            val scale = minOf(most.value / logoWidth, high.value / logoHeight)
            AsyncImage(
                model = logo,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                onError = { failed = true },
                modifier = Modifier.size((logoWidth * scale).dp, (logoHeight * scale).dp),
            )
        } else {
            Text(
                text = title,
                color = Color.White,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                letterSpacing = (-0.5).sp,
                fontWeight = FontWeight.Bold,
                textAlign = if (align == Alignment.BottomCenter) TextAlign.Center else TextAlign.Start,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** "TV Show · Drama · A" */
@Composable
internal fun AppleTvPlusItem.kindLine(): String =
    listOf(uiText(type), genre.ifBlank { subtitle.substringBefore(" · ") }, rating).filter { it.isNotBlank() }.distinct().inLine()

/** Play, as Apple's own: white, wide and round. */
@Composable
internal fun TvPlayButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            label, color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Beside it: into the library, or out of it. */
@Composable
internal fun TvSaveButton(saved: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(Color(0x99555558)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (saved) Icons.Rounded.Check else Icons.Rounded.Add,
            contentDescription = uiText(if (saved) "In library" else "Add to library"),
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** What the picture over the page can do. */
class TvStageDoings(
    val isSaved: (AppleTvPlusItem) -> Boolean = { false },
    val onSave: (AppleTvPlusItem) -> Unit = {},
    val onPlay: (AppleTvPlusItem) -> Unit = {},
)

/** Continue Watching, and what a card of it does. */
class TvWatching(
    val titles: List<WatchedTitle> = emptyList(),
    val onGoOn: (WatchedTitle) -> Unit = {},
    val onForget: (WatchedTitle) -> Unit = {},
)

/**
 * The titles Apple puts across the top of its page, one at a time. They follow each other every eight seconds while nobody
 * touches them and nothing lies over the page; with animations off they wait to be turned.
 */
@Composable
internal fun TvStage(
    items: List<AppleTvPlusItem>,
    does: TvStageDoings,
    pull: androidx.compose.foundation.OverscrollEffect? = null,
    onOpen: (AppleTvPlusItem) -> Unit,
) {
    val width = windowWidth()
    val wide = width >= 600.dp
    val pager = rememberPagerState { items.size }
    val motion by AppSettings.effectiveMotionMode.collectAsStateWithLifecycle()
    val stood = remember { mutableFloatStateOf(0f) }
    // Of the title that stands: while its clip plays, the pages wait and its dot fills with the clip.
    val clips = remember { mutableMapOf<String, com.music.bitchord.ui.components.TvPreviewState>() }
    TurnByItself(pager, items.size, motion == MotionMode.FULL, { items.getOrNull(pager.currentPage)?.let { clips[it.id]?.at } ?: -1f }) { stood.floatValue = it }
    val high = TvLook.hero(width, windowHeightDp())
    Box(Modifier.fillMaxWidth().growsWithPull(pull) { high.roundToPx() }.testTag("tv:stage")) {
        HorizontalPager(state = pager, beyondViewportPageCount = 1, key = { items[it].id }) { at ->
            StagePage(
                item = items[at],
                wide = wide,
                clip = clips.getOrPut(items[at].id) { com.music.bitchord.ui.components.TvPreviewState() },
                stands = pager.settledPage == at && !pager.isScrollInProgress,
                // The picture follows more slowly than its page: it lies behind the words.
                shift = { ((pager.currentPage - at) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f) },
                saved = does.isSaved(items[at]),
                onOpen = { onOpen(items[at]) },
                onPlay = { does.onPlay(items[at]) },
                onSave = { does.onSave(items[at]) },
            )
        }
        if (items.size > 1) {
            StageDots(
                count = items.size,
                at = { pager.currentPage + pager.currentPageOffsetFraction },
                stood = { stood.floatValue },
                modifier = Modifier.align(if (wide) Alignment.BottomStart else Alignment.BottomCenter)
                    .padding(start = if (wide) PAGE_GUTTER + 12.dp else 0.dp, bottom = 14.dp),
            )
        }
    }
}

private const val STAGE_STEPS = 64
private const val STAGE_STEP_MS = 125L

@Composable
private fun TurnByItself(pager: PagerState, count: Int, lively: Boolean, clip: () -> Float, stood: (Float) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val front by rememberUpdatedState(LocalWindowInfo.current.isWindowFocused)
    if (count < 2 || !lively) return
    LaunchedEffect(pager, count, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                stood(0f)
                snapshotFlow { pager.isScrollInProgress }.first { !it }
                var step = 0
                var seen = false
                while (step < STAGE_STEPS && !pager.isScrollInProgress) {
                    delay(STAGE_STEP_MS)
                    val played = clip()
                    if (played >= 0f) {
                        // Its clip is the time it stands; once that is over and the picture is back, the next one comes.
                        // One that never showed a picture was no clip: the title stands its eight seconds like any other.
                        if (played > 0f) seen = true
                        stood(maxOf(played, step / STAGE_STEPS.toFloat()))
                        continue
                    }
                    if (seen) break
                    if (front) step++
                    stood(step / STAGE_STEPS.toFloat())
                }
                if (pager.isScrollInProgress) continue
                try {
                    pager.animateScrollToPage((pager.currentPage + 1) % count, animationSpec = tween(620))
                } catch (_: CancellationException) {
                    // A finger took it over; the page itself going ends this too.
                    currentCoroutineContext().ensureActive()
                }
            }
        }
    }
}

private val StageShade = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.34f),
    0.20f to Color.Transparent,
    0.44f to Color.Transparent,
    0.72f to Color.Black.copy(alpha = 0.52f),
    1f to Color.Black.copy(alpha = 0.92f),
)

@Composable
private fun StagePage(
    item: AppleTvPlusItem,
    wide: Boolean,
    clip: com.music.bitchord.ui.components.TvPreviewState,
    stands: Boolean,
    shift: () -> Float,
    saved: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onSave: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Color(0xFF101012))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen),
    ) {
        AsyncImage(
            model = if (wide) item.heroWideURL ?: item.wideArtworkURL else item.heroURL ?: item.posterURL ?: item.wideArtworkURL,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = if (wide) TvLook.WidePart else Alignment.TopCenter,
            modifier = Modifier.fillMaxSize().graphicsLayer { translationX = shift() * size.width * 0.3f },
        )
        com.music.bitchord.ui.components.TvPreview(
            url = if (wide) item.previewWideURL else item.previewTallURL,
            state = clip, stands = stands, alignment = if (wide) TvLook.WidePart else Alignment.TopCenter,
            modifier = Modifier.fillMaxSize().graphicsLayer { translationX = shift() * size.width * 0.3f },
        )
        Box(Modifier.fillMaxSize().background(StageShade))
        Column(
            modifier = Modifier
                .align(if (wide) Alignment.BottomStart else Alignment.BottomCenter)
                .padding(horizontal = PAGE_GUTTER + if (wide) 12.dp else 0.dp)
                .padding(bottom = 44.dp)
                .graphicsLayer { alpha = (1f - abs(shift()) * 1.6f).coerceIn(0f, 1f) },
            horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            if (item.badge.isNotBlank() && TvLook.roomForBadge()) {
                TvBadge(item.badge)
                Spacer(Modifier.height(16.dp))
            }
            TvTitleArt(
                title = item.title, logo = item.logoURL, logoWidth = item.logoWidth, logoHeight = item.logoHeight,
                most = 300.dp, high = 60.dp, align = if (wide) Alignment.BottomStart else Alignment.BottomCenter,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                item.kindLine(), color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TvPlayButton(uiText("Play"), onPlay, Modifier.widthIn(min = 165.dp))
                TvSaveButton(saved, onSave)
            }
        }
    }
}

/** "New Season 31 Mar" */
@Composable
internal fun TvBadge(text: String) = Text(
    text = text,
    color = Color.White,
    fontSize = 13.sp,
    lineHeight = 16.sp,
    fontWeight = FontWeight.Medium,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier
        .background(Color(0x8F2A2A2E), RoundedCornerShape(7.dp))
        .padding(horizontal = 9.dp, vertical = 5.dp),
)

/** One dot a title; the one that stands is long and fills as its time goes. */
@Composable
private fun StageDots(count: Int, at: () -> Float, stood: () -> Float, modifier: Modifier) {
    Canvas(modifier.size(width = (26 + 18 * (count - 1)).dp, height = 8.dp).semantics { contentDescription = "" }) {
        val dot = 8.dp.toPx()
        val more = 18.dp.toPx()
        val gap = 10.dp.toPx()
        var x = 0f
        for (i in 0 until count) {
            val near = (1f - abs(at() - i)).coerceIn(0f, 1f)
            val w = dot + more * near
            drawRoundRect(Color.White.copy(alpha = 0.42f), Offset(x, 0f), Size(w, dot), CornerRadius(dot / 2))
            if (near > 0f) {
                val filled = dot + (w - dot) * stood()
                drawRoundRect(Color.White.copy(alpha = near), Offset(x, 0f), Size(filled, dot), CornerRadius(dot / 2))
            }
            x += w + gap
        }
    }
}

/** A large card of a row Apple shows one at a time. */
@Composable
internal fun TvShowcase(item: AppleTvPlusItem, onClick: () -> Unit, onLongClick: (() -> Unit)?, modifier: Modifier) {
    val shape = RoundedCornerShape(TvLook.CardCorner)
    Box(
        modifier
            .aspectRatio(TvLook.SHOWCASE_SHAPE)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .thumbnailBorder(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        AsyncImage(
            model = item.heroURL ?: item.posterURL ?: item.wideArtworkURL,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(LowerShade))
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
            TvTitleArt(
                item.title, item.logoURL, item.logoWidth, item.logoHeight, most = 180.dp, high = 60.dp,
                align = Alignment.BottomStart,
            )
            Spacer(Modifier.height(10.dp))
            Text(item.kindLine(), color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp, maxLines = 1)
        }
    }
}

/** One title begun: a tap goes on where it stopped. */
@Composable
internal fun TvContinueCard(title: WatchedTitle, onClick: () -> Unit, onForget: () -> Unit) {
    val shape = RoundedCornerShape(TvLook.CardCorner)
    Box(
        Modifier
            .width(TvLook.ContinueWidth)
            .aspectRatio(TvLook.CONTINUE_SHAPE)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .thumbnailBorder(shape)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            title.artworkURL, contentDescription = null, contentScale = ContentScale.Crop, alignment = TvLook.Faces, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(LowerShade))
        Box(
            Modifier.align(Alignment.TopEnd).size(48.dp).clickable(onClick = onForget),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(26.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, stringResource(R.string.remove), tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                title.showTitle.ifBlank { title.title }, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White.copy(alpha = 0.86f), modifier = Modifier.size(16.dp))
                if (title.positionMs > 0L) {
                    Spacer(Modifier.width(4.dp))
                    TvProgress(title.part, Modifier.width(40.dp))
                }
                Spacer(Modifier.width(8.dp))
                val left = title.minutesLeft.takeIf { title.positionMs > 0L && it > 0 }
                    ?.let { uiText("%1\$s left", durationText(LocalContext.current, it)) }
                Text(
                    listOfNotNull(episodeMark(title.season, title.episode), left).inLine(),
                    color = Color.White.copy(alpha = 0.86f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** "S1 E3" */
internal fun episodeMark(season: Int?, episode: Int?): String? =
    if (season != null && episode != null) "S$season E$episode" else null

/** How much of a title was seen. */
@Composable
internal fun TvProgress(part: Float, modifier: Modifier) = Canvas(modifier.height(4.dp)) {
    val round = CornerRadius(size.height / 2)
    drawRoundRect(Color.White.copy(alpha = 0.34f), cornerRadius = round)
    drawRoundRect(Color.White, size = Size((size.width * part).coerceAtLeast(size.height), size.height), cornerRadius = round)
}

/** A picture that stays until the one after it is there: between the kept page's and today's the place went black. */
@Composable
internal fun StandingPicture(url: String?, alignment: Alignment, modifier: Modifier = Modifier.fillMaxSize()) {
    var under by remember { mutableStateOf<String?>(null) }
    var here by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(here) {
        if (here == null) return@LaunchedEffect
        // The new one comes up over it.
        delay(400L)
        under = here
    }
    if (under != null && under != url) AsyncImage(under, contentDescription = null, contentScale = ContentScale.Crop, alignment = alignment, modifier = modifier)
    androidx.compose.runtime.key(url) {
        AsyncImage(
            url, contentDescription = null, contentScale = ContentScale.Crop, alignment = alignment, modifier = modifier,
            onSuccess = { here = url },
        )
    }
}
