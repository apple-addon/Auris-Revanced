package com.music.bitchord.ui.components

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.music.bitchord.R
import com.music.bitchord.data.apple.AppleTvEpisode
import com.music.bitchord.data.apple.AppleTvMovieDetail
import com.music.bitchord.data.apple.TvArt
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.durationText
import com.music.bitchord.ui.inLine
import com.music.bitchord.ui.screens.TvBadge
import com.music.bitchord.ui.screens.TvLook
import com.music.bitchord.ui.screens.TvPlayButton
import com.music.bitchord.ui.screens.TvProgress
import com.music.bitchord.ui.screens.TvSaveButton
import com.music.bitchord.ui.screens.TvTitleArt
import com.music.bitchord.ui.theme.windowHeightDp
import com.music.bitchord.ui.uiText
import com.music.bitchord.words.stringResource

/**
 * The top of a film's or a series' page: Apple's tall picture with the drawn name, the kind, Play and Add on it, as its TV app
 * has it. Titles without such a picture (Apple Music's own films, an addon that does not send it) keep the wide picture with
 * everything under it. Which of the two is settled as the page opens, so that nothing on it moves when its answer comes.
 */
@Composable
internal fun TitleTop(
    id: String,
    title: String,
    artworkUrl: String?,
    detail: AppleTvMovieDetail?,
    /** Under a wide picture: "Action · 2025 · 2 hr 35 min · A". */
    info: String,
    /** Under the words of a tall one: "2 seasons" or how long the film is. */
    length: String,
    onPlay: (() -> Unit)?,
    playText: String,
    isSaved: Boolean,
    onToggleSaved: (() -> Unit)?,
    about: String,
    /** The words and facts under Play are all here: see [WholePart]. */
    whole: Boolean = true,
) {
    // Apple Music's own films have one picture, a standing poster, always two by three. (TV+ ids begin with letters.)
    if (id.isNotEmpty() && id.all(Char::isDigit)) {
        PosterTop(title, artworkUrl) {
            TitleHeading(title = title, info = info)
            TitleBadges(detail)
            TitleActions(onPlay = onPlay, isSaved = isSaved, onToggleSaved = onToggleSaved, playText = playText)
            TitleAbout(about)
        }
        return
    }
    val context = LocalContext.current
    val known = remember(id) { TvArt.of(id) }
    val tall = remember(id) {
        id.startsWith("umc.") && (known?.heroURL ?: detail?.heroURL) != null ||
            id.startsWith("umc.") && detail == null && TvArt.hasPosters(context)
    }
    if (!tall) {
        TitleHero(artworkUrl = artworkUrl, title = title)
        TitleHeading(title = title, info = info)
        TitleBadges(detail)
        TitleActions(onPlay = onPlay, isSaved = isSaved, onToggleSaved = onToggleSaved, playText = playText)
        TitleAbout(about)
        return
    }
    val width = windowWidth()
    val wide = width >= 600.dp
    val part = if (wide) TvLook.WidePart else Alignment.TopCenter
    val clip = rememberTvPreview(id)
    val wholeAtOnce = remember(id) { whole }
    val hero = if (wide) detail?.heroWideURL ?: known?.heroWideURL else detail?.heroURL ?: known?.heroURL
    // The poster that stands until the tall picture is here carries the name itself: the drawn one comes with the picture.
    var heroHere by remember(id) { mutableStateOf(wide || hero == null || known?.posterURL == null) }
    val named = androidx.compose.animation.core.animateFloatAsState(
        if (heroHere) 1f else 0f, androidx.compose.animation.core.tween(260), label = "name",
    )
    val logo = if (detail?.logoURL != null) Triple(detail.logoURL, detail.logoWidth, detail.logoHeight)
    else Triple(known?.logoURL, known?.logoWidth ?: 0, known?.logoHeight ?: 0)
    Box(Modifier.fillMaxWidth().height(TvLook.hero(width, windowHeightDp()))) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // It ends in the page's own colours, not at an edge.
                    drawRect(
                        Brush.verticalGradient(0.62f to Color.Black, 1f to Color.Transparent),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            // What the row or the stage had, until the page's own picture is here.
            AsyncImage(
                model = (if (wide) known?.heroWideURL else known?.posterURL) ?: artworkUrl?.artworkAt(1280),
                contentDescription = null, contentScale = ContentScale.Crop, alignment = part,
                modifier = Modifier.fillMaxSize(),
            )
            if (hero != null) AsyncImage(
                model = remember(hero) { ImageRequest.Builder(context).data(hero).crossfade(260).build() },
                contentDescription = null, contentScale = ContentScale.Crop, alignment = part,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { heroHere = true }, onError = { heroHere = true },
            )
            TvPreview(
                url = if (wide) detail?.previewWideURL ?: known?.previewWideURL else detail?.previewTallURL ?: known?.previewTallURL,
                state = clip, stands = true, alignment = part, modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.34f), 0.18f to Color.Transparent, 0.46f to Color.Transparent,
                    0.78f to Color.Black.copy(alpha = 0.46f), 1f to Color.Transparent,
                ),
            ),
        )
        Column(
            modifier = Modifier
                .align(if (wide) Alignment.BottomStart else Alignment.BottomCenter)
                .padding(horizontal = PAGE_GUTTER)
                .padding(bottom = 10.dp),
            horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            val badge = detail?.caption.orEmpty().ifBlank { known?.badge.orEmpty() }
            if (badge.isNotBlank() && TvLook.roomForBadge()) {
                TvBadge(badge)
                Spacer(Modifier.height(16.dp))
            }
            Box(Modifier.graphicsLayer { alpha = named.value }) {
                TvTitleArt(
                    title, logo.first, logo.second, logo.third, most = 290.dp, high = 72.dp,
                    align = if (wide) Alignment.BottomStart else Alignment.BottomCenter,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = detail?.genres?.take(3)?.inLine()?.takeIf { it.isNotBlank() } ?: known?.genre.orEmpty(),
                color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                onPlay?.let { TvPlayButton(playText, it, Modifier.widthIn(min = 200.dp, max = 270.dp)) }
                onToggleSaved?.let { TvSaveButton(isSaved, it) }
            }
        }
        TvPreviewSound(clip, Modifier.align(Alignment.TopEnd).padding(top = statusBarTop() + 14.dp, end = 14.dp))
    }
    if (!whole) return
    val here = remember { androidx.compose.animation.core.Animatable(if (wholeAtOnce) 1f else 0f) }
    LaunchedEffect(Unit) { here.animateTo(1f, androidx.compose.animation.core.tween(170)) }
    Column(Modifier.graphicsLayer { alpha = here.value }) {
        TitleMore(about)
        TitleFacts(listOfNotNull(detail?.year, length, detail?.rating).filter { it.isNotBlank() }.inLine(), detail?.badges.orEmpty())
    }
}

/**
 * A standing poster over a film's page: as wide as the window and from its upper edge on. Cut into a lying frame it had lost
 * everybody's head (the user's picture, 2026-12-30). In a wide window it stands whole beside the words.
 */
@Composable
private fun PosterTop(title: String, poster: String?, words: @Composable () -> Unit) {
    val width = windowWidth()
    val high = windowHeightDp()
    val picture = poster?.artworkAt(1600)
    if (width >= 600.dp) {
        val shape = RoundedCornerShape(TvLook.CardCorner)
        Row(
            Modifier.fillMaxWidth().padding(start = PAGE_GUTTER, top = statusBarTop() + 68.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = picture, contentDescription = title, contentScale = ContentScale.Crop,
                modifier = Modifier
                    .height((high * 0.62f).coerceIn(180.dp, 440.dp))
                    .aspectRatio(TvLook.POSTER_SHAPE)
                    .clip(shape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .thumbnailBorder(shape),
            )
            Column(Modifier.weight(1f)) { words() }
        }
        return
    }
    Box(Modifier.fillMaxWidth().height(minOf(width / TvLook.POSTER_SHAPE, high * 0.62f))) {
        AsyncImage(
            model = picture, contentDescription = title, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // Late: many posters have words near their foot.
                    drawRect(Brush.verticalGradient(0.86f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.34f), 0.16f to Color.Transparent)))
    }
    words()
}

/**
 * A title's page and its close button. The button stays where it is however far the page was read, as on Apple's, and what is
 * read goes out under a shade: it ran through the clock (2026-12-30).
 */
@Composable
internal fun TitleFrame(
    /** How far the page was scrolled, in pixels. */
    scrolled: () -> Int,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val top = statusBarTop()
    val ramp = with(LocalDensity.current) { 48.dp.toPx() }
    Box(Modifier.fillMaxSize()) {
        content()
        Box(
            Modifier
                .fillMaxWidth()
                .height(top + 30.dp)
                .graphicsLayer { alpha = (scrolled() / ramp).coerceIn(0f, 1f) }
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.86f), 0.5f to Color.Black.copy(alpha = 0.66f), 1f to Color.Transparent,
                    ),
                ),
        )
        IconButton(
            onClick = LocalTitleClose.current ?: onDismiss,
            modifier = Modifier
                .padding(top = top)
                .padding(10.dp)
                .background(Color(0x8F2A2A2E), RoundedCornerShape(50)),
        ) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.close), tint = Color.White)
        }
    }
}

/** How far a list was scrolled, as [TitleFrame] asks: past its first item it is far enough. */
internal fun androidx.compose.foundation.lazy.LazyListState.scrolledPx(): Int =
    if (firstVisibleItemIndex > 0) Int.MAX_VALUE else firstVisibleItemScrollOffset

/** Two lines, and all of it on a tap. */
@Composable
internal fun TitleMore(text: String) {
    if (text.isBlank()) return
    var open by remember(text) { mutableStateOf(false) }
    var cut by remember(text) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = cut || open) { open = !open }
            .animateContentSize()
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 14.dp),
    ) {
        Text(
            text = text,
            color = Color.White.copy(alpha = 0.86f), fontSize = 15.sp, lineHeight = 20.sp,
            maxLines = if (open) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!open) cut = it.hasVisualOverflow },
        )
        if (cut && !open) Text(
            text = stringResource(R.string.more), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.End),
        )
    }
}

/** "2020 · 4 seasons · A", then 4K, Dolby Vision, CC… */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TitleFacts(facts: String, badges: List<String>) {
    if (facts.isBlank() && badges.isEmpty()) return
    FlowRow(
        Modifier.fillMaxWidth().padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (facts.isNotBlank()) Text(facts, color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp)
        badges.forEach { badge ->
            Text(
                badge, color = Color.White.copy(alpha = 0.8f), fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }
    }
}

/**
 * One episode, as Apple's cards are: the picture, and its lower part gone soft under the words. The soft part is the same
 * picture a few pixels wide, so it costs nothing to draw and looks the same on every Android.
 */
@Composable
internal fun TvEpisodeCard(episode: AppleTvEpisode, seen: Float, onClick: () -> Unit) {
    val shape = RoundedCornerShape(TvLook.CardCorner)
    val grows = LocalDensity.current.fontScale.coerceIn(1f, 1.7f)
    Box(
        Modifier
            .width(TvLook.ContinueWidth)
            .height((124 + 102 * grows).dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.10f))
            .thumbnailBorder(shape)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = episode.artworkURL?.artworkAt(24), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)))
        AsyncImage(
            model = episode.artworkURL, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0.62f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
        )
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            episode.episodeNumber?.let {
                Text(
                    uiText("Episode %1\$s", it.toString()).uppercase(), color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                )
            }
            Text(
                episode.title.ifBlank { uiText("Episode") }, color = Color.White, fontSize = 15.sp, lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (episode.description.isNotBlank()) Text(
                episode.description, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, lineHeight = 17.sp,
                maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp),
            )
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White.copy(alpha = 0.86f), modifier = Modifier.size(16.dp))
                if (seen > 0f) TvProgress(seen, Modifier.padding(start = 4.dp, end = 4.dp).width(40.dp))
                val minutes = (episode.durationMs / 60_000L).toInt()
                if (minutes > 0) Text(
                    durationText(LocalContext.current, minutes), color = Color.White.copy(alpha = 0.86f), fontSize = 13.sp,
                    maxLines = 1, modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
    }
}
