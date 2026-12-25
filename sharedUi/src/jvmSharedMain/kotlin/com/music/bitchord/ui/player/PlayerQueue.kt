package com.music.bitchord.ui.player

import com.music.bitchord.sharedui.resources.*
import com.music.bitchord.ui.components.ExplicitSongTitle

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.alpha
import kotlin.math.abs
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Velocity
import coil3.compose.AsyncImage
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.autoplaySectionStart
import com.music.bitchord.ui.motion.AppMotion
import com.music.bitchord.ui.motion.rememberMotionMode
import com.music.bitchord.data.settings.MotionMode
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Swallows whatever scroll the queue list itself didn't use. The player is a
 * ModalBottomSheet, and the sheet's own nested-scroll handler reads that
 * leftover as "drag me down" — so scrolling the queue would slide the player
 * away. Consuming it here keeps the gesture inside the list.
 *
 * A downward *fling* has to be caught in the pre-phase, before the sheet sees
 * it, but only at the top of the list — otherwise the queue could never fling.
 */
internal fun keepScrollInList(listState: LazyListState) = object : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = available

    override suspend fun onPreFling(available: Velocity): Velocity =
        if (available.y > 0f && !listState.canScrollBackward) available else Velocity.Zero

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
}

/**
 * How a queue row moves when the running order changes under it.
 *
 * Placement only — the fades are off deliberately. A row Compose treats as
 * removed or inserted goes on being drawn at the slot it used to hold for as
 * long as it takes to fade, and a queue row's background is transparent: the
 * fading copy and whichever row is sliding through that slot both draw their
 * title and artist into the same few pixels, which reads as one song's name
 * printed over another's rather than as anything moving. Without the fades a
 * row that leaves is gone the moment it leaves, so movement is the only thing
 * left to see.
 *
 * Bounded rather than the default spring for a related reason: every track
 * change moves the section boundary — see [autoplaySectionStart] — so the
 * newly current row and the AutoPlay heading trade places, and a low-stiffness
 * spring is still visibly settling that trade long after the track changed.
 */
private fun LazyItemScope.queueMotion(motionMode: MotionMode): Modifier =
    if (motionMode == MotionMode.OFF) {
        Modifier
    } else {
        Modifier.animateItem(
            fadeInSpec = null,
            fadeOutSpec = null,
            placementSpec = AppMotion.tween(motionMode, fullMs = 200, reducedMs = 140),
        )
    }

/**
 * Softens the list where it meets the header and the scrubber.
 *
 * [bottomClear] keeps a strip at the foot of the list entirely clear, with the
 * fade ending above it — room for controls floated over the list. Read in the
 * draw phase, so animating it redraws this layer and nothing else.
 */
internal fun Modifier.fadingEdges(bottomClear: () -> Dp = { 0.dp }, top: Boolean = true): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val fade = 28.dp.toPx()
        val clear = bottomClear().toPx().coerceIn(0f, size.height)
        if (top) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startY = 0f,
                    endY = fade,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
        // Clamped past its end, so the gradient's transparent tail is what
        // clears the strip below it — one draw either way.
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Black, Color.Transparent),
                startY = size.height - clear - fade,
                endY = size.height - clear,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

/** Shuffle, repeat and autoplay, for the pills at the head of [InlineQueue]. */
@androidx.compose.runtime.Immutable
internal class QueueModes(
    val shuffleEnabled: Boolean,
    val repeatMode: Int,
    val onToggleShuffle: () -> Unit,
    val onCycleRepeat: () -> Unit,
    val onToggleAutoplay: () -> Unit,
)

/** One track in [InlineQueue], and where it sits in the player's timeline. */
private data class QueueTrack(val timelineIndex: Int, val song: Song, val key: String)

/** The groups a queue row can be dragged within; a drag never leaves its own. */
private enum class QueueSection { USER, CONTEXT, AUTOPLAY }

/** The queue as [InlineQueue] lists it: what's playing, then each section in running order. */
private class QueueTracks(
    val nowPlaying: QueueTrack?,
    val user: List<QueueTrack>,
    val context: List<QueueTrack>,
    val autoplay: List<QueueTrack>,
) {
    operator fun get(section: QueueSection): List<QueueTrack> = when (section) {
        QueueSection.USER -> user
        QueueSection.CONTEXT -> context
        QueueSection.AUTOPLAY -> autoplay
    }

    companion object {
        val EMPTY = QueueTracks(null, emptyList(), emptyList(), emptyList())
    }
}

private fun splitQueue(queue: List<Song>, currentIndex: Int): QueueTracks {
    if (currentIndex !in queue.indices) return QueueTracks.EMPTY
    // Keyed by the entry's own id, so a row keeps its identity through a reorder.
    // Entries without one (a party's tracks, a queue restored from before ids
    // existed) fall back to the song plus how many times it has come up so far
    // — never its position, which changes on every swap and would end the drag.
    val seen = HashMap<String, Int>()
    val occurrence = IntArray(queue.size) { i ->
        val id = queue[i].videoId
        seen.getOrDefault(id, 0).also { seen[id] = it + 1 }
    }
    fun track(index: Int, prefix: String): QueueTrack {
        val song = queue[index]
        return QueueTrack(index, song, prefix + "_" + (song.queueEntryId ?: "${song.videoId}#${occurrence[index]}"))
    }
    val user = ArrayList<QueueTrack>()
    val context = ArrayList<QueueTrack>()
    val autoplay = ArrayList<QueueTrack>()
    for (index in currentIndex + 1 until queue.size) {
        when (queue[index].queueTier) {
            QueueTier.USER_QUEUE -> user += track(index, "user")
            QueueTier.CONTEXT -> context += track(index, "context")
            QueueTier.AUTOPLAY -> autoplay += track(index, "autoplay")
        }
    }
    return QueueTracks(track(currentIndex, "np"), user, context, autoplay)
}

/** The live queue, in the player itself. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun InlineQueue(
    queue: List<Song>,
    currentIndex: Int,
    autoplayEnabled: Boolean,
    /**
     * Read-only: the party's running order is the host's while this is set, so
     * the queue is here to be looked at and scrolled, not worked.
     */
    controlsLocked: Boolean,
    onJumpTo: (Int) -> Unit,
    onPlayHistory: (Song) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onClear: () -> Unit,
    onScrollingChange: (Boolean) -> Unit = {},
    onDragActiveChange: (Boolean) -> Unit = {},
    /** Phone only: let queue scrolling dismiss/restore the lower half player. */
    collapsePlayerOnScroll: Boolean = false,
    onRevealPlayer: () -> Unit = {},
    onHidePlayer: () -> Unit = {},
    /**
     * Opens the queue's search, where this platform has one.
     *
     * Null hides the row: a platform with no catalogue behind it would only be
     * able to offer a screen that answers nothing.
     */
    onOpenSearch: (() -> Unit)? = null,
    /** Null leaves the pills out: a player with no shuffle of its own. */
    modes: QueueModes? = null,
    /** The playing row's bars dance while this is true and hold still while paused. */
    isPlaying: Boolean = true,
    /**
     * Whether the queue is on screen. Each time it comes up it opens on what
     * plays next, as Apple's does, wherever it was left (the pane stays
     * composed while hidden, and so did its scroll; 2026-12-15, user).
     */
    shown: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val motionMode = rememberMotionMode()
    val history by PlayerPlatform.host.queueHistory.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect(onScrollingChange)
    }
    val bounceScope = androidx.compose.runtime.rememberCoroutineScope()
    val edges = remember(listState) { QueueEdgeBounce(listState, bounceScope) }
    edges.enabled = motionMode != MotionMode.OFF
    val controlsOnScroll = rememberPlayerControlsOnScroll(
        enabled = collapsePlayerOnScroll,
        onReveal = onRevealPlayer,
        onHide = onHidePlayer,
    )
    val tracks = remember(queue, currentIndex) { splitQueue(queue, currentIndex) }
    val drag = rememberQueueDrag(listState, tracks, onMove, onDragActiveChange)
    val nowPlaying = tracks.nowPlaying
    val contextSong = tracks.context.firstOrNull()?.song
    val contextTitle = contextSong?.playbackSource?.takeIf { it.isNotBlank() }
        ?: contextSong?.albumName?.takeIf { it.isNotBlank() }
        ?: nowPlaying?.song?.playbackSource?.takeIf { it.isNotBlank() }
        ?: nowPlaying?.song?.albumName?.takeIf { it.isNotBlank() }

    // History, as Apple's queue keeps it: what played before this track,
    // oldest first, so the last thing heard sits right above the current row.
    // Clear hides what is there now from the queue only; the app-wide
    // Recently Played list it comes from is the listener's, not the queue's.
    val currentId = queue.getOrNull(currentIndex)?.videoId
    LaunchedEffect(currentId) {
        // Playing a song again is a new play: it may come back into history.
        if (currentId != null) QueueHistoryCleared.ids.remove(currentId)
    }
    val previousPlays = remember(history, currentId, QueueHistoryCleared.ids.size) {
        history
            .filterNot { it.videoId == currentId || it.videoId in QueueHistoryCleared.ids }
            .take(QUEUE_HISTORY_ROWS)
            .reversed()
    }
    // Where the current row is in the list: after the History heading and
    // its rows.
    val currentItemIndex = if (previousPlays.isEmpty()) 0 else previousPlays.size + 1
    // Apple's queue opens on what plays next — "Continue Playing" (or "Next
    // in Queue") at the top, the playing song and history above it, a pull
    // away. The playing song is already in the panel's header (2026-12-15,
    // user: ours opened on the playing row and the songs to come were below
    // the fold).
    // Anything below the playing row counts, the AutoPlay heading included:
    // with AutoPlay on and its songs still loading, the queue opens on that
    // heading, not on the playing row (2026-12-15, user).
    val hasUpcoming = tracks.user.isNotEmpty() || tracks.context.isNotEmpty() ||
        tracks.autoplay.isNotEmpty() || autoplayEnabled
    val openAt = if (nowPlaying != null && hasUpcoming) currentItemIndex + 1 else currentItemIndex

    // There on a track change, and when the songs to come first arrive (an
    // Autoplay list loads a moment after the track starts) — snapped the
    // first time, animated after — but never mid-drag, which would pull the
    // list from under the finger.
    // No room is added under the list, as in Apple Music (its list is only
    // padded by the controls' height): the scroll to [openAt] stops at the
    // list's end, so a short list shows the playing row above what is next
    // and the list can never be scrolled off into empty space (2026-12-15).
    var hasScrolledOnce by remember { mutableStateOf(false) }
    // Also when the songs to come are replaced (AutoPlay's provider changed,
    // its first suggestions arrived): the list must not be left showing the
    // playing row and history.
    val upcomingHead = tracks.user.firstOrNull()?.key ?: tracks.context.firstOrNull()?.key
        ?: tracks.autoplay.firstOrNull()?.key
    LaunchedEffect(shown) {
        edges.reset()
        if (shown && drag.held == null && nowPlaying != null) {
            listState.scrollToItem(openAt)
        }
    }
    val seed = nowPlaying?.song
    LaunchedEffect(shown, autoplayEnabled, seed?.videoId) {
        if (shown && autoplayEnabled && seed != null) {
            kotlinx.coroutines.delay(400)
            PlayerPlatform.host.readySuggestions(seed)
        }
    }
    LaunchedEffect(currentIndex, openAt, hasUpcoming, upcomingHead, motionMode) {
        val away = listState.firstVisibleItemIndex != openAt || listState.firstVisibleItemScrollOffset != 0
        if (drag.held == null && nowPlaying != null && away) {
            if (hasScrolledOnce && motionMode != MotionMode.OFF) {
                listState.animateScrollToItem(openAt)
            } else {
                listState.scrollToItem(openAt)
                hasScrolledOnce = true
            }
        }
    }

    Column(modifier.fillMaxWidth()) {
        // Apple's head of the queue: shuffle, repeat and autoplay as three
        // pills. The title row it replaced said "Queue" over a queue.
        if (modes != null) {
            QueueModePills(
                shuffleEnabled = modes.shuffleEnabled,
                repeatMode = modes.repeatMode,
                autoplayEnabled = autoplayEnabled,
                onToggleShuffle = modes.onToggleShuffle,
                onCycleRepeat = modes.onCycleRepeat,
                onToggleAutoplay = modes.onToggleAutoplay,
                locked = controlsLocked,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
        }
        // The way into the search, at the head of the queue where the queue
        // begins: the listener is looking at what plays next, and this is how
        // they change it. Hidden while a party's host owns the order — there
        // is nothing for the guest to add to.
        if (onOpenSearch != null && !controlsLocked) {
            QueueSearchBar(
                onClick = onOpenSearch,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .bleedHorizontally(PLAYER_GUTTER)
                // No fades: Apple's queue cuts its rows cleanly, under the
                // pinned heading at the top (see [queueWall]) and at the foot;
                // the blurred edges looked wrong there (2026-12-15, user).
                .clipToBounds(),
        ) {
            LazyColumn(
                state = listState,
                // [edges] is the bounce here, the same at both ends.
                overscrollEffect = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationY = edges.offset }
                    // Without this the sheet treats the list's leftover scroll as a
                    // drag on itself and slides the whole player away.
                    .nestedScroll(edges)
                    .then(if (collapsePlayerOnScroll) Modifier.nestedScroll(controlsOnScroll) else Modifier),
                contentPadding = PaddingValues(horizontal = PLAYER_GUTTER),
            ) {
                if (previousPlays.isNotEmpty()) {
                    // Pinned without a ground of its own: [queueWall] clips the
                    // rows at its foot, so none scrolls through its text.
                    stickyHeader(key = "history-heading") {
                        QueueHeading(
                            title = stringResource(Res.string.queue_history),
                            modifier = Modifier.queuePin(listState, edges, "history-heading").padding(top = 8.dp, bottom = 6.dp),
                        ) {
                            QueueClearButton(MaterialTheme.typography.labelLarge, locked = false) {
                                QueueHistoryCleared.ids.addAll(previousPlays.map { it.videoId })
                            }
                        }
                    }
                    items(previousPlays, key = { song -> "history:${song.videoId}" }) { song ->
                        InlineQueueRow(
                            song = song,
                            isCurrent = false,
                            onClick = { onPlayHistory(song) },
                            onRemove = {},
                            locked = controlsLocked,
                            played = true,
                            modifier = queueMotion(motionMode).queueWall(listState, edges, "history:${song.videoId}"),
                        )
                    }
                }
                if (nowPlaying != null) {
                    // The current track, lit, between what has played and
                    // what will: Apple's queue has no "Now Playing" heading.
                    item(key = nowPlaying.key) {
                        // Apple's playing row: a full-width darker band from
                        // edge to edge of the player, not a rounded card
                        // inside the gutters. The row's contents stay on the
                        // same lines as the rows around it.
                        InlineQueueRow(
                            song = nowPlaying.song,
                            isCurrent = true,
                            isPlaying = isPlaying,
                            onClick = { onJumpTo(nowPlaying.timelineIndex) },
                            onRemove = { onRemove(nowPlaying.timelineIndex) },
                            locked = controlsLocked,
                            modifier = queueMotion(motionMode)
                                .queueWall(listState, edges, nowPlaying.key)
                                .bleedHorizontally(PLAYER_GUTTER)
                                .background(Color.Black.copy(alpha = QUEUE_CURRENT_ALPHA))
                                .padding(horizontal = PLAYER_GUTTER),
                        )
                    }
                }
                if (tracks.user.isNotEmpty()) {
                    stickyHeader(key = "header-user-queue") {
                        QueueHeading(
                            title = stringResource(Res.string.next_in_queue),
                            modifier = Modifier.queuePin(listState, edges, "header-user-queue").padding(top = 16.dp, bottom = 6.dp).then(queueMotion(motionMode)),
                        ) {
                            QueueClearButton(MaterialTheme.typography.labelLarge, controlsLocked, onClear)
                        }
                    }
                    queueSection(tracks.user, QueueSection.USER, drag, controlsLocked, onJumpTo, onRemove, motionMode, listState, edges)
                }
                // "Continue Playing", from the collection the track came
                // from; with none (a song from search), the similar music
                // autoplay brings is what continues, under the same heading.
                val autoplayContinues = tracks.context.isEmpty() && tracks.autoplay.isNotEmpty()
                if (tracks.context.isNotEmpty() || autoplayContinues) {
                    stickyHeader(key = "header-context") {
                        QueueHeading(
                            title = stringResource(Res.string.queue_continue_playing),
                            subtitle = when {
                                autoplayContinues -> stringResource(Res.string.queue_autoplaying_similar)
                                contextTitle != null -> stringResource(Res.string.queue_from, contextTitle)
                                else -> null
                            },
                            modifier = Modifier.queuePin(listState, edges, "header-context").padding(top = 16.dp, bottom = 6.dp).then(queueMotion(motionMode)),
                        ) {
                            if (autoplayContinues) SuggestionProviderMenu(locked = controlsLocked)
                        }
                    }
                }
                if (tracks.context.isNotEmpty()) {
                    queueSection(tracks.context, QueueSection.CONTEXT, drag, controlsLocked, onJumpTo, onRemove, motionMode, listState, edges)
                }
                if (autoplayContinues) {
                    queueSection(tracks.autoplay, QueueSection.AUTOPLAY, drag, controlsLocked, onJumpTo, onRemove, motionMode, listState, edges)
                } else if (autoplayEnabled || tracks.autoplay.isNotEmpty()) {
                    stickyHeader(key = "autoplay-heading") {
                        AutoplayHeading(hasTracks = tracks.autoplay.isNotEmpty(), modifier = Modifier.queuePin(listState, edges, "autoplay-heading").then(queueMotion(motionMode))) {
                            SuggestionProviderMenu(locked = controlsLocked)
                        }
                    }
                    queueSection(tracks.autoplay, QueueSection.AUTOPLAY, drag, controlsLocked, onJumpTo, onRemove, motionMode, listState, edges)
                }
            }
            // The held row, drawn over the list where the finger is. Positioned
            // from the finger alone, so nothing the list does underneath — a
            // swap, a relayout, a scroll — can move it.
            drag.held?.let { held ->
                val lift = remember(held.key) { Animatable(if (motionMode == MotionMode.OFF) 1f else 0f) }
                LaunchedEffect(held.key, motionMode) {
                    if (motionMode == MotionMode.OFF) {
                        lift.snapTo(1f)
                    } else {
                        lift.animateTo(1f, AppMotion.tween(motionMode, fullMs = 120, reducedMs = 90))
                    }
                }
                Box(Modifier.matchParentSize().padding(horizontal = PLAYER_GUTTER)) {
                    InlineQueueRow(
                        song = held.song,
                        isCurrent = false,
                        onClick = {},
                        onRemove = {},
                        draggable = true,
                        lifted = true,
                        modifier = Modifier
                            .offset { IntOffset(0, drag.heldTop.roundToInt()) }
                            .graphicsLayer {
                                alpha = 0.75f + 0.25f * lift.value
                                val scale = 1f + 0.02f * lift.value
                                scaleX = scale
                                scaleY = scale
                            },
                    )
                }
            }
        }
    }
}

/**
 * One section's rows. The row being dragged stays in the list as an invisible
 * stand-in: it keeps the gesture and trades slots with its neighbours, which
 * slide aside, while the copy the user sees is drawn over the list by
 * [InlineQueue].
 */
private fun LazyListScope.queueSection(
    rows: List<QueueTrack>,
    section: QueueSection,
    drag: QueueDrag,
    locked: Boolean,
    onJumpTo: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    motionMode: MotionMode,
    listState: LazyListState,
    edges: QueueEdgeBounce,
) {
    items(rows, key = { it.key }) { track ->
        val held = drag.held?.key == track.key
        if (held) {
            // Scrolled far enough to be disposed, the row takes its gesture
            // with it and neither drag-end callback runs — end the drag here.
            DisposableEffect(Unit) { onDispose { drag.end(track.key) } }
        }
        InlineQueueRow(
            song = track.song,
            isCurrent = false,
            onClick = { onJumpTo(track.timelineIndex) },
            onRemove = { onRemove(track.timelineIndex) },
            locked = locked,
            draggable = !locked,
            onDragStart = { drag.start(track.key, section) },
            onDrag = drag::drag,
            onDragEnd = { drag.end(track.key) },
            modifier = if (held) Modifier.alpha(0f) else queueMotion(motionMode).queueWall(listState, edges, track.key),
        )
    }
}

private val QUEUE_HEADER_KEYS = setOf("history-heading", "header-user-queue", "header-context", "autoplay-heading")

/** Keeps a pinned heading still while the rows bounce at the foot. Read in draw. */
private fun Modifier.queuePin(listState: LazyListState, edges: QueueEdgeBounce, key: Any): Modifier = graphicsLayer {
    val info = listState.layoutInfo
    val header = info.visibleItemsInfo.firstOrNull { it.key == key }
    translationY = if (header == null) 0f else edges.pinShift(info, header, QUEUE_HEADER_KEYS)
}

/**
 * Apple's queue "wall": a row scrolling up ends at the bottom of the heading
 * pinned above it instead of passing under it, drawn cut along that line
 * (2026-12-15, user). Read in draw: scrolling redraws, it does not recompose.
 */
private fun Modifier.queueWall(listState: LazyListState, edges: QueueEdgeBounce, key: Any): Modifier = drawWithContent {
    val info = listState.layoutInfo
    val row = info.visibleItemsInfo.firstOrNull { it.key == key }
    if (row == null) {
        drawContent()
        return@drawWithContent
    }
    var wall = Float.NEGATIVE_INFINITY
    for (item in info.visibleItemsInfo) {
        if (item.index < row.index && item.key in QUEUE_HEADER_KEYS) {
            wall = maxOf(wall, item.offset + item.size + edges.pinShift(info, item, QUEUE_HEADER_KEYS))
        }
    }
    val cut = wall - row.offset
    when {
        cut <= 0f -> drawContent()
        cut < size.height -> clipRect(top = cut) { this@drawWithContent.drawContent() }
        else -> Unit
    }
}

@Composable
private fun QueueHeading(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

/**
 * Songs taken out of the queue's History by its Clear, for as long as the app
 * runs. A song leaves this set the moment it plays again.
 */
internal object QueueHistoryCleared {
    val ids = androidx.compose.runtime.mutableStateListOf<String>()
}

/** How many past plays the queue lists above the current row. */
private const val QUEUE_HISTORY_ROWS = 20

/** The current row's highlight: a faint tile, as Apple's queue lights it. */
private const val QUEUE_CURRENT_ALPHA = 0.16f

@Composable
private fun QueueClearButton(style: TextStyle, locked: Boolean, onClear: () -> Unit) {
    Text(
        text = stringResource(Res.string.clear),
        style = style,
        color = Color.White.copy(alpha = if (locked) 0.25f else 0.75f),
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .clickable(enabled = !locked, onClick = onClear)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun AutoplayHeading(
    hasTracks: Boolean,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            BitChordIcons.Infinity,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.75f),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.autoplay),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
            Text(
                text = stringResource(
                    if (hasTracks) Res.string.autoplay_queue_description else Res.string.autoplay_empty_description,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.55f),
            )
        }
        trailing()
    }
}

/**
 * How far in from either end of the queue a held row starts scrolling the list,
 * and how fast it scrolls once it is all the way at the edge.
 *
 * The zone is a shade deeper than the 28.dp the list fades out over, so the
 * list is already moving by the time the row begins to disappear into the fade
 * rather than only once it has. The speed at the edge is about six rows a
 * second: quick enough to cross a long queue without waiting on it, slow
 * enough to still read the titles going past and stop on the right one.
 */
private val QUEUE_EDGE_SCROLL_ZONE = 40.dp
private val QUEUE_EDGE_SCROLL_SPEED = 340.dp

/**
 * The pace, in pixels a second, to scroll a list at while a row occupying
 * [top] to [bottom] is held in a viewport spanning [viewportStart] to
 * [viewportEnd] — negative towards the start of the list, positive towards its
 * end, and zero while the row is clear of both edges.
 *
 * Ramped by how far into the [zone] the row has reached, so how fast the queue
 * goes by stays the user's to choose — but from a fifth of [speed] rather than
 * from nothing, since a row just inside the zone should visibly move the list
 * instead of creeping a pixel a second until it is pushed further. A viewport
 * too short to hold the row clear of both edges at once scrolls neither way,
 * rather than picking one arbitrarily and running away with it.
 */
fun edgeScrollSpeed(
    top: Float,
    bottom: Float,
    viewportStart: Int,
    viewportEnd: Int,
    zone: Float,
    speed: Float,
): Float {
    if (zone <= 0f) return 0f
    val intoStart = (viewportStart + zone) - top
    val intoEnd = bottom - (viewportEnd - zone)
    val reach = when {
        intoStart > 0f && intoEnd <= 0f -> -intoStart
        intoEnd > 0f && intoStart <= 0f -> intoEnd
        else -> return 0f
    }
    val ramp = speed * (0.2f + 0.8f * (abs(reach) / zone).coerceAtMost(1f))
    return if (reach < 0f) -ramp else ramp
}

@Composable
private fun rememberQueueDrag(
    listState: LazyListState,
    tracks: QueueTracks,
    onMove: (Int, Int) -> Unit,
    onActiveChange: (Boolean) -> Unit,
): QueueDrag {
    val drag = remember(listState) { QueueDrag(listState) }
    drag.tracks = tracks
    drag.onMove = onMove
    drag.onActiveChange = onActiveChange
    with(LocalDensity.current) {
        drag.edgeZone = QUEUE_EDGE_SCROLL_ZONE.toPx()
        drag.edgeSpeed = QUEUE_EDGE_SCROLL_SPEED.toPx()
    }
    // Held near either edge, the row scrolls the list under itself. The finger
    // stays put, so each frame's scroll is settled as if the list had moved and
    // the row hadn't — it swaps through the rows going past on the same terms.
    val direction = drag.autoScrollDir
    LaunchedEffect(drag, direction) {
        if (direction == 0) return@LaunchedEffect
        listState.scroll {
            var previous = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                // A dropped frame paid back in full lands as a lurch, so it isn't.
                val seconds = ((now - previous) / 1_000_000_000f).coerceAtMost(1f / 30f)
                previous = now
                // Nowhere left to scroll: let go of the list rather than spin.
                if (scrollBy(drag.autoScrollSpeed * seconds) == 0f) break
                drag.scrolled()
            }
        }
    }
    return drag
}

/**
 * The one drag [InlineQueue] can have at a time.
 *
 * Everything turns on [heldCenter], where the finger holds the row's centre in
 * the list's viewport. Only the finger moves it. Swaps are read off the live
 * layout against it, each sent to the player the moment the row crosses a
 * neighbour, and the row itself is drawn at [heldTop] by an overlay — never
 * from its own slot, which jumps a whole row the frame a swap lands.
 */
private class QueueDrag(private val listState: LazyListState) {
    var tracks = QueueTracks.EMPTY
    var onMove: (Int, Int) -> Unit = { _, _ -> }

    /** See [PartySync.beginQueueDrag]: a jam hears about the reorder once, on drop. */
    var onActiveChange: (Boolean) -> Unit = {}

    /** [QUEUE_EDGE_SCROLL_ZONE] and [QUEUE_EDGE_SCROLL_SPEED], in pixels. */
    var edgeZone = 0f
    var edgeSpeed = 0f

    /** The row being moved; null at rest. */
    var held by mutableStateOf<QueueTrack?>(null)
        private set

    /** Where the held row is drawn: its top in the viewport, kept on screen. */
    var heldTop by mutableFloatStateOf(0f)
        private set

    /** -1, 0 or 1 — state, because it starts and stops the scroll loop. */
    var autoScrollDir by mutableIntStateOf(0)
        private set

    /** Signed, px a second. Not state: only the loop reads it, once a frame. */
    var autoScrollSpeed = 0f
        private set

    private var section = QueueSection.USER
    private var heldCenter = 0f
    private var heldSize = 0

    /** Where the last swap sent will put the row, until the list shows it there. */
    private var awaiting: Int? = null

    // QueueTracks replaces its immutable row lists after a move. Reuse each
    // list's membership/index maps for every pointer event before that happens.
    private var indexedRows: List<QueueTrack>? = null
    private var indexedKeys: Set<String> = emptySet()
    private var indexedTimeline: Map<String, Int> = emptyMap()

    private fun ensureRowIndex(rows: List<QueueTrack>) {
        if (indexedRows === rows) return
        indexedRows = rows
        indexedKeys = rows.mapTo(HashSet()) { it.key }
        indexedTimeline = HashMap<String, Int>(rows.size).also { timeline ->
            rows.forEach { track -> timeline.putIfAbsent(track.key, track.timelineIndex) }
        }
    }

    fun start(key: String, section: QueueSection) {
        val track = tracks[section].firstOrNull { it.key == key } ?: return
        val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        this.section = section
        heldSize = item.size
        heldCenter = item.offset + item.size / 2f
        heldTop = item.offset.toFloat()
        awaiting = null
        held = track
        onActiveChange(true)
    }

    fun drag(deltaY: Float) = settle(deltaY)

    fun scrolled() = settle(0f)

    fun end(key: String) {
        if (held?.key != key) return
        held = null
        awaiting = null
        setAutoScroll(0f)
        onActiveChange(false)
    }

    private fun settle(deltaY: Float) {
        val key = held?.key ?: return
        val rows = tracks[section]
        ensureRowIndex(rows)
        val info = listState.layoutInfo
        val items = info.visibleItemsInfo
        val half = heldSize / 2f

        // Stopped at the ends of its own section where those are on screen,
        // rather than running on past them into rows it can't trade with.
        var center = heldCenter + deltaY
        rows.firstOrNull()?.let { first ->
            items.firstOrNull { it.key == first.key }?.let { center = center.coerceAtLeast(it.offset + half) }
        }
        rows.lastOrNull()?.let { last ->
            items.firstOrNull { it.key == last.key }?.let { center = center.coerceAtMost(it.offset + it.size - half) }
        }
        heldCenter = center
        val top = center - half
        val minTop = info.viewportStartOffset.toFloat()
        heldTop = top.coerceIn(minTop, (info.viewportEndOffset - heldSize).toFloat().coerceAtLeast(minTop))

        // Its slot is out of view: nothing to swap against until the list brings it back.
        val dragged = items.firstOrNull { it.key == key } ?: return setAutoScroll(0f)
        aimAutoScroll(top, key, rows)

        // A swap already sent but not laid out yet — deciding another off the
        // old layout would send the same one twice.
        awaiting?.let {
            if (dragged.index != it) return
            awaiting = null
        }
        var target: LazyListItemInfo? = null
        var targetDistance = Float.POSITIVE_INFINITY
        for (item in items) {
            if (item.key == key || item.key !in indexedKeys) continue
            val distance = abs(item.offset + item.size / 2f - center)
            if (distance < targetDistance) {
                target = item
                targetDistance = distance
            }
        }
        val nearest = target ?: return
        // Half a row of overlap per swap, so a row isn't traded back and forth
        // over a single pixel of travel.
        if (abs(center - (nearest.offset + nearest.size / 2f)) > nearest.size / 2f) return
        // LazyColumn keeps its place by the key of its first visible row; move
        // that row while there's list above it and the whole list follows it
        // along by a row. Waiting a few frames for the scroll to bring in the
        // next row up avoids it.
        if (nearest.index == listState.firstVisibleItemIndex && listState.canScrollBackward) return
        val from = indexedTimeline[key] ?: return
        val to = indexedTimeline[nearest.key] ?: return
        onMove(from, to)
        awaiting = nearest.index
    }

    /** Only while there's a row that way to trade with, and list left to scroll. */
    private fun aimAutoScroll(top: Float, key: String, rows: List<QueueTrack>) {
        val info = listState.layoutInfo
        val speed = edgeScrollSpeed(
            top = top,
            bottom = top + heldSize,
            viewportStart = info.viewportStartOffset,
            viewportEnd = info.viewportEndOffset,
            zone = edgeZone,
            speed = edgeSpeed,
        )
        val blocked = when {
            speed < 0f -> rows.firstOrNull()?.key == key || !listState.canScrollBackward
            speed > 0f -> rows.lastOrNull()?.key == key || !listState.canScrollForward
            else -> true
        }
        setAutoScroll(if (blocked) 0f else speed)
    }

    private fun setAutoScroll(speed: Float) {
        autoScrollSpeed = speed
        val direction = when {
            speed > 0f -> 1
            speed < 0f -> -1
            else -> 0
        }
        if (autoScrollDir != direction) autoScrollDir = direction
    }
}


/** Apple's queue cover: 48 points beside a two-line title (2026-12-15, user). */
private val QUEUE_ART = 48.dp

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun InlineQueueRow(
    song: Song,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    /** @see InlineQueue */
    locked: Boolean = false,
    /** A History row: a tap plays it again, and there is nothing to swipe away. */
    played: Boolean = false,
    /** Shows the handle; drags on it go to the callbacks below. */
    draggable: Boolean = false,
    /** The copy drawn under the finger while the row is being moved. */
    lifted: Boolean = false,
    onDragStart: () -> Unit = {},
    onDrag: (Float) -> Unit = {},
    onDragEnd: () -> Unit = {},
) {
    // Apple's queue has no remove button on its rows: a row is swiped left to
    // remove it, which leaves the right edge to the reorder handle.
    if (locked || lifted || played) {
        InlineQueueRowContent(
            song, isCurrent, onClick, modifier, isPlaying, locked, draggable, lifted,
            onDragStart, onDrag, onDragEnd,
        )
        return
    }
    val currentOnRemove by androidx.compose.runtime.rememberUpdatedState(onRemove)
    val swipe = androidx.compose.material3.rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == androidx.compose.material3.SwipeToDismissBoxValue.EndToStart) {
                currentOnRemove()
                true
            } else {
                false
            }
        },
        positionalThreshold = { distance -> distance * 0.4f },
    )
    androidx.compose.material3.SwipeToDismissBox(
        state = swipe,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            // Only what the row has uncovered: at rest nothing shows behind it.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val offset = runCatching { swipe.requireOffset() }.getOrDefault(0f)
                        if (offset < 0f) {
                            clipRect(left = size.width + offset, top = 0f, right = size.width, bottom = size.height) {
                                this@drawWithContent.drawContent()
                            }
                        }
                    }
                    .background(Color(0xFFE5484D))
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = stringResource(Res.string.remove_from_queue),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
        },
    ) {
        InlineQueueRowContent(
            song, isCurrent, onClick, Modifier, isPlaying, locked, draggable, lifted,
            onDragStart, onDrag, onDragEnd,
        )
    }
}

@Composable
private fun InlineQueueRowContent(
    song: Song,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    isPlaying: Boolean,
    locked: Boolean,
    draggable: Boolean,
    lifted: Boolean,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (lifted) Color.White.copy(alpha = 0.06f) else Color.Transparent)
            // Disabled rather than ignored: a tap that ripples and then does
            // nothing reads as the app having missed it.
            .clickable(enabled = !locked, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = rememberRemoteArtworkUrl(song),
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier
                .size(QUEUE_ART)
                .clip(RoundedCornerShape(6.dp))
                .thumbnailBorder(RoundedCornerShape(6.dp))
                .background(Color.White.copy(alpha = 0.08f)),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            ExplicitSongTitle(
                song = song,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) Color.White else Color.White.copy(alpha = 0.92f),
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.55f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isCurrent) {
            // The playlists' dancing bars: moving while it plays, held
            // where they stopped while paused.
            val nowPlaying = stringResource(Res.string.now_playing)
            com.music.bitchord.ui.components.AppleDancingBars(
                color = Color.White,
                playing = isPlaying,
                modifier = Modifier.padding(start = 8.dp).semantics { contentDescription = nowPlaying },
            )
            Spacer(Modifier.width(8.dp))
        }
        if (draggable) {
            // Apple's reorder handle: at the row's right edge.
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { onDragStart() },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() },
                            onDrag = { change, amount ->
                                change.consume()
                                onDrag(amount.y)
                            },
                        )
                    },
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    Icons.Rounded.DragHandle,
                    contentDescription = stringResource(Res.string.drag_to_reorder),
                    tint = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}


/**
 * Beside "Continue Playing" while AutoPlay is what continues: who suggests the
 * songs — YouTube Music, Spotify or Apple Music. A pick replaces the songs
 * waiting there at once (2026-12-15, user).
 */
@Composable
private fun SuggestionProviderMenu(locked: Boolean) {
    val host = PlayerPlatform.host
    val flow = host.suggestionProvider ?: return
    val current by flow.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.12f))
                .clickable(enabled = !locked) { open = true }
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                suggestionProviderLabel(current),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
            )
            Icon(
                Icons.Rounded.ArrowDropDown,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.size(20.dp),
            )
        }
        androidx.compose.material3.DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(20.dp),
            containerColor = Color(0xFF2C2C2E),
        ) {
            com.music.bitchord.data.settings.MusicProvider.entries.forEach { provider ->
                val allowed = host.suggestionProviderAllowed(provider)
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        Text(
                            suggestionProviderLabel(provider),
                            color = Color.White.copy(alpha = if (allowed) 1f else 0.38f),
                        )
                    },
                    trailingIcon = if (provider == current) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White) }
                    } else null,
                    enabled = allowed,
                    onClick = {
                        open = false
                        if (provider != current) host.setSuggestionProvider(provider)
                    },
                )
            }
        }
    }
}

private fun suggestionProviderLabel(provider: com.music.bitchord.data.settings.MusicProvider): String =
    when (provider) {
        com.music.bitchord.data.settings.MusicProvider.YOUTUBE -> "YouTube Music"
        com.music.bitchord.data.settings.MusicProvider.SPOTIFY -> "Spotify"
        com.music.bitchord.data.settings.MusicProvider.APPLE -> "Apple Music"
    }
