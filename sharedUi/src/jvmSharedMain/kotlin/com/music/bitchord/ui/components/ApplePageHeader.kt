package com.music.bitchord.ui.components

import kotlinx.coroutines.sync.withLock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.ui.player.PlayerPlatform
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.ui.player.CanvasArtworkPlayer
import com.music.bitchord.ui.icons.BitChordIcons
import org.jetbrains.compose.resources.stringResource
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.see_all

/**
 * Apple's top-level page header.
 *
 * The reference app draws this at 34sp bold, autosizing down to 32sp, with a
 * 40dp profile disc on Home. It is deliberately not the 22sp Material
 * headline the first Apple shell used: the size is what makes Home, New,
 * Radio and Library read as Apple pages rather than as lists with a title.
 */
@Composable
fun AppleLargeTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    avatarUrl: String? = null,
    avatarInitials: String? = null,
    onAvatarClick: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
    topPadding: Dp = 16.dp,
    bottomPadding: Dp = 7.dp,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = topPadding, bottom = bottomPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 34.sp,
                    letterSpacing = 0.sp, // Apple sets no tracking (SystemFont40dp)
                    lineHeight = 38.sp,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onAvatarClick != null || avatarUrl != null || avatarInitials != null) {
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(enabled = onAvatarClick != null) { onAvatarClick?.invoke() },
                contentAlignment = Alignment.Center,
            ) {
                if (avatarUrl != null) {
                    AsyncImage(
                        model = avatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                } else if (!avatarInitials.isNullOrBlank()) {
                    Text(
                        text = avatarInitials.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        if (onMore != null) {
            Spacer(Modifier.width(8.dp))
            // Apple's overflow control is a 40dp disc, the same size as the
            // profile disc beside it, not a bare 48dp icon button.
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(onClick = onMore),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/**
 * Apple's section heading over a shelf.
 *
 * Apple Music 7.0.3 (measured on the device): the chevron follows the title
 * text, two no-break spaces after it (`header_title_textview` reads
 * "Recently Played\u00a0\u00a0"), not at the far end of the row. Only a
 * heading with somewhere to go gets one.
 */
@Composable
fun AppleSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    onSeeAll: (() -> Unit)? = null,
    // Apple's shelves are separated by spacing, not hairlines. Kept as a
    // parameter for the few list surfaces that still want one.
    showDivider: Boolean = false,
    topPadding: Dp = AppleTokens.SectionTitleTop,
    bottomPadding: Dp = AppleTokens.SectionTitleBottom,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (showDivider) {
            androidx.compose.material3.HorizontalDivider(
                modifier = Modifier.padding(horizontal = PAGE_GUTTER),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onSeeAll != null) {
                        Modifier.clickable(onClick = onSeeAll)
                    } else {
                        Modifier
                    },
                )
                .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = topPadding, bottom = bottomPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = AppleTokens.ShelfTitleSize,
                    fontWeight = FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (onSeeAll != null) {
                ShelfChevron()
            }
        }
    }
}

/**
 * Apple's Library category row: name at the left, an icon-sized disclosure at
 * the right, on a hairline.
 */
@Composable
fun AppleLibraryCategoryRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit,
    trailing: String? = null,
    glyph: org.jetbrains.compose.resources.DrawableResource? = null,
) {
    // Apple's library3 section list: a 40dp glyph in the label colour, 5dp
    // (link_list_glyph_margin_horizontal), then Title2 regular with 10dp
    // above and below; the divider starts under the label.
    val hasIcon = icon != null || glyph != null
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(AppleTokens.LibraryRowHeight)
                .clickable(onClick = onClick)
                .padding(horizontal = PAGE_GUTTER),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (glyph != null) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    // Intrinsic size, as Apple draws it: 40dp link glyphs, 24dp pin.
                    Icon(
                        painter = org.jetbrains.compose.resources.painterResource(glyph),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Spacer(Modifier.width(5.dp))
            } else if (icon != null) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = label,
                // Title2, 20sp, regular weight.
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = AppleTokens.SectionTitleSize,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (trailing != null) {
                Text(
                    text = trailing,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        androidx.compose.material3.HorizontalDivider(
            modifier = Modifier.padding(
                start = if (hasIcon) PAGE_GUTTER + 45.dp else PAGE_GUTTER,
                end = PAGE_GUTTER,
            ),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
    }
}


/**
 * Apple's looping motion artwork over a still card, when the row carries one.
 *
 * [prominent] is a large hero or editorial card: the only kind Apple Music
 * itself animates in a list. Whether either kind plays is the listener's
 * [AnimatedArtwork][com.music.bitchord.ui.player.AnimatedArtwork] choice.
 */
@Composable
fun AppleMotionArtwork(
    url: String?,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    appleAnimates: Boolean = false,
    /**
     * Apple's still of this very clip (its previewFrame). When the card is
     * going to move, it is drawn over the card's own art straight away, so
     * the clip starting, stopping or starting again changes nothing on
     * screen: the cover is often a different picture from the clip, and the
     * swap between the two was the jump, the text appearing or vanishing,
     * and the apparent resize.
     */
    previewUrl: String? = null,
    /**
     * The clip's own width / height, to lay it out at that shape pinned to
     * the top of the card rather than centre-cropped to the card. Apple's
     * showcase card (about 1.45:1) plays the square cut this way: the title
     * along the top stays whole, and the bottom is what is cut. Centred,
     * the title was sliced through. 0 fills the card, centred.
     */
    videoAspect: Float = 0f,
) {
    if (url.isNullOrBlank()) return
    val mode by PlayerPlatform.host.settings.animatedArtwork.collectAsStateWithLifecycle()
    if (!mode.playsInList(prominent, appleAnimates)) return
    // The still and the clip share one frame: the card, or the clip's own
    // shape pinned to the card's top. Either way they line up exactly.
    // Always the card's own size. A clip pinned to the top is cropped
    // inside the player (CROP_TOP), never laid out taller than the card:
    // an oversized SurfaceView spilled past the card's clip onto the row
    // below. The still is cropped the same way, so the two line up.
    val frame: Modifier = Modifier.fillMaxSize()
    if (!previewUrl.isNullOrBlank()) {
        Box(modifier.clipToBounds()) {
            coil3.compose.AsyncImage(
                model = coil3.request.ImageRequest.Builder(coil3.compose.LocalPlatformContext.current)
                    .data(previewUrl)
                    .build(),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = frame,
            )
        }
    }
    // A card has to stay on screen a moment before its clip starts. Each clip
    // is a player and a decoder built on the main thread, and a fling past a
    // shelf used to build and tear one down for every card it crossed; that
    // was a good share of the stutter while scrolling Home.
    val token = androidx.compose.runtime.remember(url) { Any() }
    var settled by androidx.compose.runtime.remember(url) { androidx.compose.runtime.mutableStateOf(false) }
    val pageSettled = androidx.compose.runtime.rememberUpdatedState(com.music.bitchord.ui.LocalPageSettled.current)
    // How much of the card is on screen, in coarse steps (see [visibilityLevel])
    // so a scroll does not recompose it every frame. A card peeking in at the
    // edge of a carousel used to take the one hero slot first, and the card
    // in the middle stayed still until the peeking one was gone (2026-12-09
    // recording: A-List Pop still for ~5 s).
    var visible by androidx.compose.runtime.remember(url) { androidx.compose.runtime.mutableIntStateOf(0) }
    var clipPx by androidx.compose.runtime.remember(url) { androidx.compose.runtime.mutableIntStateOf(0) }
    // The clip's opening is fetched as soon as any of the card shows (the
    // next hero peeking in included), so it starts from local bytes.
    androidx.compose.runtime.LaunchedEffect(url, clipPx, visible > 0) {
        if (clipPx > 0 && visible > 0) PlayerPlatform.host.prefetchMotionClip(url, clipPx)
    }
    androidx.compose.runtime.LaunchedEffect(url, mode) {
        kotlinx.coroutines.delay(MOTION_SETTLE_MS)
        // Not while the page is still sliding in, either: arriving back on
        // Home built every tile's player in the frames the slide needed.
        androidx.compose.runtime.snapshotFlow { pageSettled.value }.first { it }
        // Nor while the page is still moving: building a player, a decoder
        // and a surface is main-thread work, and done mid-fling it was the
        // remaining long frames in a scroll.
        androidx.compose.runtime.snapshotFlow { com.music.bitchord.ui.ScrollActivity.active }
            .first { !it }
        try {
            while (true) {
                androidx.compose.runtime.snapshotFlow { visible }.first { it >= VISIBLE_START }
                // "Like Apple" plays one hero and a couple of list covers at
                // once, as Apple does. Each clip is a decoder plus a surface,
                // and every new video frame redraws the whole window; four
                // clips out of phase kept Home redrawing at the panel's full
                // 120 Hz. "All animated" is not limited: it is the mode that
                // asks for every clip.
                if (mode == com.music.bitchord.ui.player.AnimatedArtwork.APPLE) {
                    (if (prominent) HeroClipBudget else ListClipBudget).acquire(token)
                }
                if (visible >= VISIBLE_START) {
                    // One tile at a time, a few frames apart, rather than
                    // every tile on the page in the same frame.
                    MotionStarts.awaitTurn()
                    settled = true
                    androidx.compose.runtime.snapshotFlow { visible }.first { it <= VISIBLE_STOP }
                    settled = false
                }
                ListClipBudget.release(token)
                HeroClipBudget.release(token)
            }
        } finally {
            ListClipBudget.release(token)
            HeroClipBudget.release(token)
        }
    }
    androidx.compose.runtime.DisposableEffect(token) {
        onDispose {
            ListClipBudget.release(token)
            HeroClipBudget.release(token)
        }
    }
    // Gone, not just hidden, from the moment its page starts to leave. A clip
    // is a SurfaceView, and a SurfaceView on a sliding page is moved by the
    // compositor once a frame, a binder call each: a page of moving covers
    // spent a quarter of every frame of the slide on that. The still card
    // under the clip is what shows during a slide anyway; the player goes
    // without waiting (see ListClipReleases) and comes back once its page
    // is the one on screen again.
    //
    // One tile a frame, not every tile in the frame the page starts to move:
    // taking a SurfaceView down costs the main thread about 7 ms, and a page
    // of them together was most of a 70 ms first frame.
    var stopped by androidx.compose.runtime.remember(url) { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(url) {
        androidx.compose.runtime.snapshotFlow { pageSettled.value }.collect { onScreen ->
            if (onScreen) {
                stopped = false
            } else {
                MotionStops.awaitTurn()
                stopped = true
            }
        }
    }
    Box(
        modifier.onGloballyPositioned { coords ->
            val size = coords.size
            if (size.width <= 0 || size.height <= 0) return@onGloballyPositioned
            val shown = coords.boundsInWindow()
            val fraction = (shown.width * shown.height) / (size.width.toFloat() * size.height)
            val level = visibilityLevel(fraction)
            if (level != visible) visible = level
            val px = listClipPx(maxOf(size.width, size.height))
            if (px != clipPx) clipPx = px
        },
    ) {
        if (settled && !stopped && clipPx > 0) Box(Modifier.matchParentSize().clipToBounds()) {
            CanvasArtworkPlayer(
                canvas = CanvasArtwork(url = url),
                // Plays on through a scroll, as Apple's do: holding the frame
                // while a list moved read as the cover going still. The clip
                // is on a SurfaceView, composited by the system, so its frames
                // cost the scroll nothing.
                isPlaying = true,
                modifier = frame,
                contentMode = if (videoAspect > 0f) {
                    com.music.bitchord.ui.player.CanvasContentMode.CROP_TOP
                } else {
                    com.music.bitchord.ui.player.CanvasContentMode.CROP
                },
                // A little over the card's own size, so it stays sharp. The
                // prefetch above asked for this same size.
                maxVideoPx = clipPx,
            )
        }
    }
}

/** 0 off screen, 1 a sliver, 2 under 60 %, 3 at least 60 % of the card shown. */
private fun visibilityLevel(fraction: Float): Int = when {
    fraction >= 0.6f -> 3
    fraction >= 0.4f -> 2
    fraction > 0f -> 1
    else -> 0
}

/**
 * Start at 60 % shown, stop only once the card is gone. Stopping at a sliver
 * took a clip down as it neared the edge of a carousel and built it again on
 * the way back, which is the still-then-moving flicker a swipe caused.
 */
private const val VISIBLE_START = 3
private const val VISIBLE_STOP = 0

private fun listClipPx(cardPx: Int): Int = (cardPx * 5 / 4).coerceIn(LIST_CLIP_MIN_PX, LIST_CLIP_MAX_PX)


// Was 400 ms; the page-slide and scroll checks are what keep flings smooth,
// and with the opening prefetched a clip now starts as soon as it may.
private const val MOTION_SETTLE_MS = 150L

/** Spaces list clips' starts out; see [AppleMotionArtwork]. */
private object MotionStarts {
    private val lock = kotlinx.coroutines.sync.Mutex()
    private var lastStart = 0L

    suspend fun awaitTurn() = lock.withLock {
        val wait = lastStart + MOTION_START_GAP_MS - System.nanoTime() / 1_000_000L
        if (wait > 0) kotlinx.coroutines.delay(wait)
        lastStart = System.nanoTime() / 1_000_000L
    }
}

/** About three frames at 120 Hz between two clips starting. */
private const val MOTION_START_GAP_MS = 32L

/** Spaces list clips' teardowns out; see [AppleMotionArtwork]. */
private object MotionStops {
    private val lock = kotlinx.coroutines.sync.Mutex()
    private var lastStop = 0L

    suspend fun awaitTurn() = lock.withLock {
        val wait = lastStop + MOTION_STOP_GAP_MS - System.nanoTime() / 1_000_000L
        if (wait > 0) kotlinx.coroutines.delay(wait)
        lastStop = System.nanoTime() / 1_000_000L
    }
}

/** About a frame at 120 Hz between two clips stopping. */
private const val MOTION_STOP_GAP_MS = 9L
/** Clips allowed to play at once; the rest wait on their still art. */
private open class ClipBudget(private val max: Int) {
    private val holders = androidx.compose.runtime.mutableStateListOf<Any>()

    /** Suspends until a slot is free. Runs on the main thread, so the check and add cannot interleave. */
    suspend fun acquire(token: Any) {
        while (token !in holders) {
            if (holders.size < max) {
                holders.add(token)
            } else {
                androidx.compose.runtime.snapshotFlow { holders.size }.first { it < max }
            }
        }
    }

    fun release(token: Any) {
        holders.remove(token)
    }
}

private object ListClipBudget : ClipBudget(max = 2)
private object HeroClipBudget : ClipBudget(max = 1)
private const val LIST_CLIP_MIN_PX = 360
private const val LIST_CLIP_MAX_PX = 1080

/** Apple's small red LIVE tag on a station or live showcase card. */
@Composable
fun AppleLiveBadge(modifier: Modifier = Modifier) {
    Text(
        text = "LIVE",
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = Color.White,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFFFA233B))
            .padding(horizontal = 6.dp, vertical = 3.dp),
    )
}

/** Whether [AppleMotionArtwork] would play [url] here, under the current setting. */
@Composable
fun appleMotionPlays(url: String?, prominent: Boolean = false, appleAnimates: Boolean = false): Boolean {
    val mode by PlayerPlatform.host.settings.animatedArtwork.collectAsStateWithLifecycle()
    return !url.isNullOrBlank() && mode.playsInList(prominent, appleAnimates)
}

/** The chevron after a shelf's title: 6dp from the last letter and as tall as its capitals. */
@Composable
internal fun ShelfChevron() {
    Icon(
        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        // The glyph fills a third of its own square, so the square is drawn
        // past its slot rather than pushing the chevron away from the title.
        modifier = Modifier.size(width = 20.dp, height = 24.dp).requiredSize(32.dp),
    )
}
