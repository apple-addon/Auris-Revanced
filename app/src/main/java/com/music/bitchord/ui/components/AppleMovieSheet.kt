package com.music.bitchord.ui.components

import androidx.compose.runtime.mutableStateOf
import com.music.bitchord.ui.screens.havePosters
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.text.style.TextDirection
import com.music.bitchord.ui.inLine
import androidx.compose.ui.platform.LocalContext
import com.music.bitchord.ui.durationText
import com.music.bitchord.R
import com.music.bitchord.words.stringResource
import com.music.bitchord.ui.uiText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.onSizeChanged
import dev.chrisbanes.haze.hazeSource
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.rememberArtworkColors

/**
 * One film (Apple TV or an Apple Music film, concert or documentary)
 * before it starts: a page, as Apple's apps open these, not a jump straight
 * into the player. An Apple TV film adds its info line, cast and crew and
 * related titles once [detail] loads; a music film shows what its row carried.
 */
@Composable
fun AppleMovieSheet(
    item: ShelfItem,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    /** Whether the title is in Library's Movies and videos. */
    isSaved: Boolean = false,
    onToggleSaved: (() -> Unit)? = null,
    /** It was begun on this phone, and Play goes on there. */
    begun: Boolean = false,
    /** An Apple TV film's own page (cast, related…); null until it loads, or for a music film. */
    detail: com.music.bitchord.data.apple.AppleTvMovieDetail? = null,
    /** A related show or film was tapped. */
    onOpenRelated: ((com.music.bitchord.data.apple.AppleTvPlusItem) -> Unit)? = null,
    /** A trailer or bonus clip was tapped, by its id. */
    onPlayExtra: (String) -> Unit = {},
    /** Someone in the cast, or a collection, was tapped. */
    onOpenList: (TvListTarget) -> Unit = {},
) {
    TitleWindow(onDismiss) {
        // A related film takes the place of this one as a page does; it was another film from one picture to the next.
        TitleSwap(item to detail, key = { it.first.browseId ?: it.first.title }) { (item, detail) -> TitleBackdrop(artworkUrl = item.thumbnailUrl, key = item.browseId ?: item.title, onDismiss = onDismiss) {
            // A TV+ film's words, facts and rows come with its page's answer; what the card knew of them was shorter and pushed
            // everything down when the rest came. A music film has only what its row carried.
            val whole = rememberWhole(item.browseId.orEmpty(), detail != null || !item.browseId.orEmpty().contains("umc."), 2_500L)
            // A related film opens at its top, not where this one was.
            val read = androidx.compose.runtime.key(item.browseId) { rememberScrollState() }
            TitleFrame({ read.value }, onDismiss) { Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(read)
                    .padding(bottom = 32.dp),
            ) {
                val length = detail?.let { runtimeText(it.durationMs) }.orEmpty()
                TitleTop(
                    id = item.browseId.orEmpty().removePrefix(com.music.bitchord.data.apple.AppleSources.TV_MOVIE_PREFIX),
                    title = item.title,
                    artworkUrl = item.thumbnailUrl,
                    detail = detail,
                    info = detail?.let { titleInfoLine(it, extra = length) }?.takeIf { it.isNotBlank() } ?: item.subtitle,
                    length = length,
                    onPlay = onPlay,
                    playText = uiText(if (begun) "Resume" else "Play"),
                    isSaved = isSaved,
                    onToggleSaved = onToggleSaved,
                    about = detail?.description?.takeIf { it.isNotBlank() } ?: item.description,
                    whole = whole,
                )
                WholePart(whole) {
                    TitleExtraRows(detail, onPlayExtra)
                    TitleRelatedRow(detail?.related.orEmpty(), onOpenRelated)
                    TitleCastRow(detail?.people.orEmpty(), onOpenList)
                    TitleCollections(detail, onOpenList)
                    TitleInformation(detail)
                }
            } }
        } }
    }
}

/**
 * The title's colours, blurred, behind the whole page, darkening downwards.
 *
 * With [onDismiss], pulling down from the top of the page moves the whole
 * page with the finger and closes it past a fifth of the height or on a
 * downward flick; less springs back. Scrolling the page is untouched: only
 * the pull the list has left over at its top moves the page.
 */
@Composable
internal fun TitleBackdrop(
    artworkUrl: String?,
    key: String,
    onDismiss: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    // The colours of the first picture this title came with: its page's own answer brings another address of the same art, and
    // the background went clear and came again, with the page under it to be seen (30 Dec 2026).
    var first by remember(key) { mutableStateOf(artworkUrl) }
    if (first == null && artworkUrl != null) first = artworkUrl
    val mesh = rememberArtworkColors(first)
    // The page is what the video's mini bar blurs (its frosted glass),
    // as the app's own screen is for its bar.
    val pageHaze = remember { dev.chrisbanes.haze.HazeState() }
    val videoActive by VideoSession.active.collectAsState()
    val videoStage by VideoSession.stage.collectAsState()
    val miniVideo = videoActive.takeIf { videoStage == VideoSession.Stage.MINI }
    val pull = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val currentDismiss by androidx.compose.runtime.rememberUpdatedState(onDismiss)
    var heightPx by remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    val connection = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(
                available: androidx.compose.ui.geometry.Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
            ): androidx.compose.ui.geometry.Offset {
                // Pulled down and now going back up: the page returns first.
                if (pull.value <= 0f || available.y >= 0f) return androidx.compose.ui.geometry.Offset.Zero
                val used = maxOf(available.y, -pull.value)
                scope.launch { pull.snapTo(pull.value + used) }
                return androidx.compose.ui.geometry.Offset(0f, used)
            }

            override fun onPostScroll(
                consumed: androidx.compose.ui.geometry.Offset,
                available: androidx.compose.ui.geometry.Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
            ): androidx.compose.ui.geometry.Offset {
                if (currentDismiss == null || available.y <= 0f ||
                    source != androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput
                ) return androidx.compose.ui.geometry.Offset.Zero
                scope.launch { pull.snapTo(pull.value + available.y) }
                return androidx.compose.ui.geometry.Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                if (pull.value <= 0f) return androidx.compose.ui.unit.Velocity.Zero
                val dismiss = currentDismiss
                if (dismiss != null && (pull.value > heightPx * 0.2f || available.y > 1800f)) {
                    pull.animateTo(heightPx, androidx.compose.animation.core.tween(180))
                    dismiss()
                } else {
                    pull.animateTo(0f, androidx.compose.animation.core.spring())
                }
                return available
            }
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
            .graphicsLayer { translationY = pull.value }
            .background(TITLE_FLOOR)
            .nestedScroll(connection),
    ) {
        Box(Modifier.fillMaxSize().hazeSource(pageHaze)) {
            MeshGradientBackground(
                palette = mesh,
                modifier = Modifier.fillMaxSize(),
                trackKey = key,
                animated = false,
                blurRadius = 80.dp,
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.10f),
                            0.55f to Color.Black.copy(alpha = 0.32f),
                            1f to Color.Black.copy(alpha = 0.58f),
                        ),
                    ),
            )
            // With the bar showing, the page ends above it, so its last
            // episode can still be scrolled into view.
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(bottom = if (miniVideo != null) 96.dp else 0.dp),
            ) { content() }
        }
        // A video folded down from this page keeps playing in the bar here:
        // the page is a window over the app, which would hide the app's own
        // bar, and the point of folding it is to pick another episode.
        if (miniVideo != null) {
            VideoMiniPlayer(
                session = miniVideo,
                hazeState = pageHaze,
                dock = null,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

/**
 * The 16:9 picture across the top, fading into the page, with the close button.
 *
 * It starts below the status bar, so the clock and battery never sit on the
 * picture (Apple's tv logo in its corner was under them). The strip above
 * shows [TitleBackdrop]'s blur of the same colours, and the picture's top
 * edge fades into it, so the page still reads as one surface edge to edge.
 */
/**
 * The status bar's height. These pages are windows of their own, and inside
 * one Android can report no status bar inset at all, which put the cover
 * under the clock; the phone's own status bar height is the floor.
 */
@Composable
internal fun statusBarTop(): androidx.compose.ui.unit.Dp {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val inset = androidx.compose.foundation.layout.WindowInsets.Companion.statusBars.getTop(density)
    val system = remember(context) {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        if (id > 0) context.resources.getDimensionPixelSize(id) else 0
    }
    return with(density) { maxOf(inset, system).toDp() }
}

@Composable
internal fun TitleHero(artworkUrl: String?, title: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = statusBarTop())
            .then(
                // Sideways a full 16:9 picture leaves no room for the title and Play.
                with(androidx.compose.ui.platform.LocalConfiguration.current) {
                    if (screenWidthDp * 9f / 16f > screenHeightDp * 0.5f) Modifier.height((screenHeightDp * 0.4f).dp) else Modifier.aspectRatio(16f / 9f)
                },
            ),
    ) {
        AsyncImage(
            model = artworkUrl?.artworkAt(1280),
            contentDescription = title,
            contentScale = ContentScale.Crop,
            alignment = com.music.bitchord.ui.screens.TvLook.Faces,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.10f to Color.Black,
                            // Goes over into the page behind it. It used to fade to
                            // black, or to white in light mode, and break off
                            // against the page's own colour.
                            0.45f to Color.Black,
                            1f to Color.Transparent,
                        ),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                    )
                },
        )
    }
}

/** The large title and the info line under it. */
@Composable
internal fun TitleHeading(title: String, info: String) {
    Column(Modifier.padding(horizontal = PAGE_GUTTER)) {
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.displayLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                lineHeight = 38.sp,
                letterSpacing = (-0.6).sp,
            ),
            color = Color.White,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (info.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = info,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp),
                color = Color.White.copy(alpha = 0.82f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Play, and Add to Library / In Library. */
@Composable
internal fun TitleActions(
    onPlay: (() -> Unit)?,
    isSaved: Boolean,
    onToggleSaved: (() -> Unit)?,
    playText: String = uiText("Play"),
) {
    if (onPlay == null && onToggleSaved == null) return
    // Large text needs the second one a line of its own.
    FlowRow(
        modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        onPlay?.let { play ->
            Box(
                modifier = Modifier
                    .widthIn(min = 160.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .clickable(onClick = play),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = playText,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = Color.Black,
                    )
                }
            }
        }
        // Saved titles are what Library's Movies and videos lists.
        onToggleSaved?.let { toggle ->
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.18f))
                    .clickable(onClick = toggle)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Icon(
                        if (isSaved) Icons.Rounded.Check else Icons.Rounded.Add,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (isSaved) uiText("In library") else uiText("Add to library"),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** The title's description. */
@Composable
internal fun TitleAbout(text: String) {
    if (text.isBlank()) return
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium.copy(
            fontSize = 15.sp,
            lineHeight = 20.sp,
            textDirection = TextDirection.Content,
        ),
        color = Color.White.copy(alpha = 0.82f),
        modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 18.dp),
    )
}

/** "Cast & Crew": round photos with name and part. */
@Composable
internal fun TitleCastRow(
    people: List<com.music.bitchord.data.apple.AppleTvPerson>,
    onOpenList: (TvListTarget) -> Unit,
) {
    if (people.isEmpty()) return
    Column {
        TitleSectionTitle(uiText("Cast & Crew"))
        LazyRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(people, key = { it.id.ifBlank { it.name } + it.role }) { person ->
                Column(
                    Modifier
                        .width(97.dp)
                        .clickable(enabled = person.id.startsWith("umc.cpc.")) {
                            onOpenList(TvListTarget.Person(person.id, person.name, person.imageURL))
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(97.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (person.imageURL != null) {
                            AsyncImage(
                                model = person.imageURL,
                                contentDescription = person.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(
                                person.name.split(' ').mapNotNull { it.firstOrNull() }.take(2).joinToString(""),
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 22.sp,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        person.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    if (person.role.isNotBlank()) {
                        Text(
                            person.role,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/** "Related": other shows and films, each opening its own page. */
@Composable
internal fun TitleRelatedRow(
    related: List<com.music.bitchord.data.apple.AppleTvPlusItem>,
    onOpen: ((com.music.bitchord.data.apple.AppleTvPlusItem) -> Unit)?,
) {
    if (related.isEmpty()) return
    Column {
        TitleSectionTitle(uiText("Related"))
        LazyRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (related.havePosters()) items(related, key = { it.kind + it.id }) { title ->
                com.music.bitchord.ui.screens.TvPoster(
                    title, onClick = { onOpen?.invoke(title) }, onLongClick = null,
                    modifier = Modifier.width(com.music.bitchord.ui.screens.TvLook.poster(windowWidth())),
                )
            } else items(related, key = { it.kind + it.id }) { title ->
                Column(
                    Modifier
                        .width(240.dp)
                        .clickable(enabled = onOpen != null) { onOpen?.invoke(title) },
                ) {
                    AsyncImage(
                        model = title.wideArtworkURL ?: title.artworkURL,
                        contentDescription = title.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.10f)),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        title.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (title.subtitle.isNotBlank()) {
                        Text(
                            title.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun TitleSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 22.sp),
        color = Color.White,
        modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 28.dp, bottom = 12.dp),
    )
}

/** The line under a title's facts: what is new, and 4K, Dolby Vision, CC… as Apple marks it. */
@Composable
internal fun TitleBadges(detail: com.music.bitchord.data.apple.AppleTvMovieDetail?) {
    if (detail == null || detail.caption.isBlank() && detail.badges.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER).padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (detail.caption.isNotBlank()) {
            Text(detail.caption, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            detail.badges.forEach { badge ->
                Text(
                    badge,
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier
                        .background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(3.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** "Trailers" and "Bonus Content": 16:9 stills that play when tapped. */
@Composable
internal fun TitleExtraRows(
    detail: com.music.bitchord.data.apple.AppleTvMovieDetail?,
    onPlay: (String) -> Unit,
) {
    detail?.extras.orEmpty().forEach { row ->
        Column {
            TitleSectionTitle(uiText(row.title))
            LazyRow(
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(row.items, key = { it.id }) { clip ->
                    val shape = RoundedCornerShape(12.dp)
                    Box(
                        Modifier.width(234.dp).height(166.dp).clip(shape).background(Color.White.copy(alpha = 0.10f))
                            .thumbnailBorder(shape).clickable { onPlay(clip.id) },
                    ) {
                        AsyncImage(
                            model = clip.artworkURL, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(0.42f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f)),
                            ),
                        )
                        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                clip.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White.copy(alpha = 0.86f), modifier = Modifier.size(16.dp))
                                Text(
                                    clipLength(clip.durationMs), color = Color.White.copy(alpha = 0.86f), fontSize = 13.sp,
                                    modifier = Modifier.padding(start = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun clipLength(durationMs: Long): String {
    val seconds = durationMs / 1000
    return if (seconds <= 0) "" else "%d:%02d".format(seconds / 60, seconds % 60)
}

/** "Information": who made it, where it is from, and its languages. */
@Composable
internal fun TitleInformation(detail: com.music.bitchord.data.apple.AppleTvMovieDetail?) {
    val info = detail?.info.orEmpty()
    if (info.isEmpty()) return
    Column {
        TitleSectionTitle(uiText("Information"))
        Column(
            Modifier.padding(horizontal = PAGE_GUTTER),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            info.forEach { fact ->
                Column {
                    Text(
                        fact.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        fact.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.6f),
                    )
                }
            }
        }
    }
}

/** "Action · 2025 · 2 hr 35 min · A", as Apple's page heads a title. */
@Composable
internal fun titleInfoLine(detail: com.music.bitchord.data.apple.AppleTvMovieDetail, extra: String = ""): String =
    listOf(detail.genres.firstOrNull().orEmpty(), detail.year, extra, detail.rating)
        .filter { it.isNotBlank() }
        .inLine()

@Composable
private fun runtimeText(durationMs: Long): String {
    val minutes = (durationMs / 60_000).toInt()
    return if (minutes <= 0) "" else durationText(LocalContext.current, minutes)
}
