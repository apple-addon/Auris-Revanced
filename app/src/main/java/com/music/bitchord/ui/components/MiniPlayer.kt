package com.music.bitchord.ui.components

import com.music.bitchord.ui.player.miniNames
import com.music.bitchord.ui.player.miniSlot
import com.music.bitchord.ui.player.DockSlot
import kotlinx.coroutines.delay
import com.music.bitchord.ui.player.PlaybackDirection
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.music.bitchord.ui.motion.pressFeedback
import com.music.bitchord.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import android.os.SystemClock.uptimeMillis
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.music.bitchord.words.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.MINI_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.sharedui.resources.Res as SharedRes
import com.music.bitchord.sharedui.resources.ic_player_next
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.player.PlayerDock
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The transport buttons' touch target. Material's default 48dp is what a bar
 * this slim is really made of, so it sets the height on its own.
 */
private val GLYPH_SLOT = 40.dp

/** Apple's corner_radius_s. */
private val APPLE_THUMB_CORNER = 5.dp

/**
 * The play and skip glyphs themselves.
 *
 * Deliberately grown inside [GLYPH_SLOT] rather than by growing the slot: the
 * slot is level with the 40dp artwork opposite it, and it is the taller of the
 * two that sets the row's height — so a bigger slot would make the whole bar
 * taller, which is not what a bigger glyph is being asked for. At 32 there is
 * still 4dp of clearance to the slot's edge on every side.
 */
private val GLYPH_SIZE = 32.dp

/** The spinner that stands in for the play glyph, kept in proportion to it. */
private val SPINNER_SIZE = 22.dp

/**
 * The gap between the two transport controls.
 *
 * Material asks for at least 8dp between adjacent touch targets, and these had
 * none: two [GLYPH_SLOT] boxes sharing an edge, so the boundary between "pause"
 * and "skip" was a line with nothing either side of it. What space there looked
 * to be was only the margin each glyph keeps inside its own slot, and a thumb
 * lands on a target's edge far more often than it lands on a glyph's.
 *
 * Taken from the title's width rather than the bar's height, so nothing above
 * or below it moves.
 */
private val TRANSPORT_GAP = 8.dp

/**
 * The mini player's cover and the row around it, as every pill that draws one
 * lays it out: [MiniPlayer], the glass bar's docked player ([GlassNowPlaying])
 * and the player panel's stand-in for either
 * ([com.music.bitchord.ui.player.PlayerPanel]) all read it from here. The panel's
 * copy is what the player's cover hands over to when it closes, so a figure
 * that differed between them showed as the cover jumping on landing.
 *
 * [Inline] is the glass bar folded beside its tab circles; [Expanded] is every
 * other pill. The shape is the shared [CircleShape], so recomposing a row —
 * every play/pause does — allocates nothing for it.
 *
 * The cover is a circle sitting on the centre of the pill's left end cap, so
 * the two curves run parallel with an even ring of glass between them. Where
 * the cap's centre is depends on the pill's height:
 *
 * - Inline, the cover (32 + 4 above and below) sets the height at 40, so the
 *   cap's radius is 20 and its centre is 20 in; a 4dp start pad puts the
 *   cover's centre there too, with a 4dp ring all round.
 * - Expanded, the pill has always been 60 tall: the title and artist lines
 *   (44) with 8 above and below. A 48dp cover padded 6 on the start, top and
 *   bottom keeps it at 60, now set by the cover, and sits on the centre of the
 *   radius-30 cap with a 6dp ring.
 *
 * [padStart] is the least the cover is inset by. A pill that ends up taller
 * than these figures — [GlassNavBar]'s folded row stretches its player to the
 * tab pill beside it, and a larger system font grows the expanded row — moves
 * the cover further in, through [miniArtPadding], so it stays on the cap's
 * centre and the ring stays even, just wider.
 *
 * The far end keeps its larger pad, since the transport there is square.
 */
internal enum class MiniArt(
    /** The cover's diameter. */
    val size: Dp,
    /** Row padding before the cover. */
    val padStart: Dp,
    /** Row padding after the transport. */
    val padEnd: Dp,
    /** Row padding above and below. */
    val padVertical: Dp,
    /** Between the cover and the title. */
    val gap: Dp,
) {
    Inline(size = 32.dp, padStart = 4.dp, padEnd = 8.dp, padVertical = 4.dp, gap = 12.dp),
    Expanded(size = 48.dp, padStart = 6.dp, padEnd = 12.dp, padVertical = 6.dp, gap = 10.dp),

    /**
     * Apple Music 7.0.3's mini player (layout/mini_player.xml): 48dp tall,
     * a 30dp thumbnail with corner_radius_s (5dp), 16dp padding each end,
     * the text 8dp after the thumbnail.
     */
    Apple(size = 30.dp, padStart = 16.dp, padEnd = 16.dp, padVertical = 9.dp, gap = 8.dp),
    ;

    val shape: Shape get() = if (this == Apple) RoundedCornerShape(APPLE_THUMB_CORNER) else CircleShape

    /**
     * The corner the player's cover lands on when it closes here: half the
     * cover, so the flight's corner blend ends on exactly this circle (or on
     * Apple's 5dp square).
     */
    val corner: Dp get() = if (this == Apple) APPLE_THUMB_CORNER else size / 2

    companion object {
        fun of(inline: Boolean): MiniArt = when {
            inline -> Inline
            com.music.bitchord.ui.components.AppleChrome.active -> Apple
            else -> Expanded
        }
    }
}

/**
 * [art]'s row padding, with the cover kept on the centre of the pill's end cap
 * however tall the pill turns out.
 *
 * The row is measured once, inset by [MiniArt.padStart]. Where the pill is
 * taller than that inset assumes — stretched by its parent (the stretch reaches
 * the row through `propagateMinConstraints`), or grown by a larger font — the
 * content is shifted in by the difference, taken from the end pad. Shifting
 * rather than re-measuring keeps it to one measure, and means the panel's copy
 * of the row, stretched to the pill's measured height, arrives at the same
 * offsets as the pill it stands in for.
 */
internal fun Modifier.miniArtPadding(art: MiniArt): Modifier = layout { measurable, constraints ->
    val start = art.padStart.roundToPx()
    val end = art.padEnd.roundToPx()
    val vertical = art.padVertical.roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = -(start + end), vertical = -2 * vertical))
    val width = constraints.constrainWidth(placeable.width + start + end)
    val height = constraints.constrainHeight(placeable.height + 2 * vertical)
    val shift = ((height - art.size.roundToPx()) / 2 - start).coerceIn(0, end)
    layout(width, height) { placeable.placeRelative(start + shift, vertical) }
}

/**
 * The bar's outline. Percent rather than a dp figure, so the corner stays
 * exactly half the height if the row's contents ever change it — which is what
 * keeps a pill a pill instead of a rounded rectangle. Same idiom as
 * [FloatingBottomBar] directly below it, so the two shapes are the same family.
 */
private val PillShape = RoundedCornerShape(percent = 50)

/** Distance that makes a horizontal drag an intentional track change. */
private val TRACK_SWIPE_THRESHOLD = 72.dp

/**
 * How much further a drag may go sideways than up and still be a pull. A
 * thumb swiping up from the bottom of the screen travels on an arc, and judged
 * level, 1:1, a good share of real pulls came out sideways — too short to skip
 * a track, so they did nothing at all. Steeper than about 34 degrees above
 * level is a pull.
 */
private const val PULL_BIAS = 1.5f

/**
 * The finger distance over which the bar's own rise slows to about half its
 * starting rate. It is the player that follows the finger; the bar gives a
 * little and then less, so the pull visibly takes hold of something before
 * the player has come up over it.
 */
private val PULL_LIFT_EASE = 72.dp

/** The bar's rise per pixel of finger as a pull starts. */
private const val PULL_LIFT_RATE = 0.5f

/**
 * How far the bar rises for [pulled] pixels of finger: [PULL_LIFT_RATE] of the
 * finger to begin with, slowing the further it goes — a rubber band with no
 * end to it, so the bar keeps creeping up for as long as the finger does
 * rather than meeting a ceiling. Its rate is RATE / sqrt(1 + pulled / ease).
 */
private fun pullLift(pulled: Float, ease: Float): Float =
    if (pulled <= 0f || ease <= 0f) {
        0f
    } else {
        PULL_LIFT_RATE * 2f * ease * (sqrt(1f + pulled / ease) - 1f)
    }

/**
 * Pulling the mini player up into the full player, the way the full player is
 * pulled back down into it: the player follows the finger the whole way, and
 * on release carries on to whichever end the gesture meant — open for a flick
 * upwards or for most of the way up, closed for anything less.
 *
 * Implemented by the host, which owns the player's sheet.
 */
interface MiniPlayerPull {
    /** The finger moved this far, in pixels — negative is upwards. */
    fun drag(delta: Float)

    /** The finger lifted, moving this fast in pixels a second. */
    fun release(velocity: Float)

    /** A finger rests on the bar: whatever a tap would open can be made ready. */
    fun touch() {}

    /** That finger did something else. */
    fun untouch() {}

    /** A finger came down on the bar, or left it again. */
    fun finger(down: Boolean) {}
}

/** How long a finger has to rest on the bar before the player is made ready: a swipe has moved off by then. */
private const val REST_BEFORE_READY_MS = 40L

/** Past this a finger is holding, not tapping. */
private const val TAP_AT_MOST_MS = 450L

/**
 * Both of the bar's drags, for both mini-player materials: sideways through
 * the queue — a left swipe advances, a right one goes back, matching the full
 * player's artwork — and up into the player through [pull].
 *
 * One detector rather than one per axis, so a gesture is decided once, by the
 * way it is heading as it passes the touch slop. Two detectors raced each
 * other to their own axis's slop, and the sideways one was asked first — see
 * [PULL_BIAS] for what that did to pulls. The tap to expand is left to the
 * clickable, and is cancelled by this consuming the drag, as it was before.
 *
 * Under a pull the bar itself rises with it, less and less ([pullLift]), so this goes
 * where the bar's own transforms start: the finger is read outside that lift,
 * so a rising bar doesn't take distance off the finger it is following.
 *
 * Track swipes wait until the finger lifts, so one long gesture never skips
 * more than one item.
 */
/** A pull shorter and quicker than these is a tap that moved: it opens the player. */
private val TAP_LIKE_PULL = 32.dp
private const val TAP_LIKE_PULL_MS = 300L

@Composable
internal fun Modifier.miniPlayerGestures(
    pull: MiniPlayerPull?,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    /** Listening in a party whose host holds the controls. Swipes say so instead of skipping. */
    locked: Boolean = false,
    onBlocked: () -> Unit = {},
): Modifier {
    // Playback state updates can recompose the bar while a finger is down.
    // Keep the gesture coroutine alive through those updates while still
    // dispatching to the latest controller callbacks when the drag finishes.
    val currentPull by rememberUpdatedState(pull)
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnPrevious by rememberUpdatedState(onPrevious)
    val currentLocked by rememberUpdatedState(locked)
    val currentOnBlocked by rememberUpdatedState(onBlocked)
    val scope = rememberCoroutineScope()
    // Read at draw only, in the layer below: a pull moves the bar without
    // recomposing it.
    val lift = remember { mutableFloatStateOf(0f) }
    val settle = remember { arrayOfNulls<Job>(1) }
    return pointerInput(Unit) {
        val trackThreshold = TRACK_SWIPE_THRESHOLD.toPx()
        val liftEase = PULL_LIFT_EASE.toPx()
        val tapPull = TAP_LIKE_PULL.toPx()
        val maxVelocity = viewConfiguration.maximumFlingVelocity
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val held = currentPull
            held?.finger(true)
            try {
            val pointer = down.id
            // Up to the slop: which way this is heading, or nothing at all.
            var start: PointerInputChange? = null
            var vertical = false
            // Not for the bar's own buttons, which take the touch for themselves.
            var ready = down.isConsumed || currentPull == null
            var made = false
            fun leave() { if (made) currentPull?.untouch() }
            while (start == null) {
                val event = if (ready && !made) awaitPointerEvent() else {
                    withTimeoutOrNull(if (made) TAP_AT_MOST_MS else REST_BEFORE_READY_MS) { awaitPointerEvent() }
                }
                if (event == null) {
                    if (!made) {
                        made = true
                        ready = true
                        currentPull?.touch()
                    } else {
                        leave()
                        made = false
                    }
                    continue
                }
                val change = event.changes.firstOrNull { it.id == pointer }
                    ?: run { leave(); return@awaitEachGesture }
                // Lifted inside the slop is a tap, and the tap is the clickable's.
                if (!change.pressed) {
                    // The click comes in this same event; if it does not, the player goes again.
                    if (made) scope.launch { delay(120); leave() }
                    return@awaitEachGesture
                }
                if (change.isConsumed) { leave(); return@awaitEachGesture }
                val moved = change.position - down.position
                if (moved.getDistance() < viewConfiguration.touchSlop) continue
                vertical = moved.y < 0f && abs(moved.x) < -moved.y * PULL_BIAS
                // Downwards has nothing to do on the bar, and nor has a pull
                // with no player to pull: left as they always were, a drag that
                // ends inside the bar still counts as its tap.
                if (!vertical && abs(moved.x) < abs(moved.y)) { leave(); return@awaitEachGesture }
                if (vertical && currentPull == null) return@awaitEachGesture
                if (!vertical) leave()
                change.consume()
                start = change
            }
            val slopped = start ?: return@awaitEachGesture

            if (!vertical) {
                var dragged = slopped.position.x - down.position.x
                // Read before consuming: a consumed change reports no movement.
                val finished = drag(pointer) { change ->
                    dragged += change.positionChange().x
                    change.consume()
                }
                if (!finished) return@awaitEachGesture
                val crossed = dragged <= -trackThreshold || dragged >= trackThreshold
                when {
                    currentLocked -> if (crossed) currentOnBlocked()
                    dragged <= -trackThreshold -> currentOnNext()
                    dragged >= trackThreshold -> currentOnPrevious()
                }
                return@awaitEachGesture
            }

            val target = currentPull ?: return@awaitEachGesture
            settle[0]?.cancel()
            val tracker = VelocityTracker()
            tracker.addPointerInputChange(down)
            tracker.addPointerInputChange(slopped)
            // The player gets all of it from the touch down, slop included, so
            // it starts out level with the finger. The bar starts from here,
            // from nothing: lifted by the slop as well, it jumped a few pixels
            // in one frame before it began to follow.
            target.drag(slopped.position.y - down.position.y)
            var pulled = 0f
            val finished = drag(pointer) { change ->
                val delta = change.positionChange().y
                change.consume()
                tracker.addPointerInputChange(change)
                pulled -= delta
                target.drag(delta)
                lift.floatValue = pullLift(pulled, liftEase)
            }
            // A tap whose finger drifted up past the slop is still a tap: a
            // short, quick "pull" fell short on release and the player sank
            // back, so the bar looked as if it had refused to open. Anything
            // that brief and that small opens, as the tap it was meant to be.
            val tapLike = finished && pulled < tapPull &&
                (uptimeMillis() - down.uptimeMillis) < TAP_LIKE_PULL_MS
            target.release(
                when {
                    tapLike -> -maxVelocity
                    finished -> tracker.calculateVelocity().y.coerceIn(-maxVelocity, maxVelocity)
                    else -> 0f
                },
            )
            // Let go, the bar springs home: under the player on its way up, or
            // in full view if the pull fell short and the player went back.
            val from = lift.floatValue
            settle[0] = scope.launch {
                animate(
                    initialValue = from,
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.65f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) { value, _ -> lift.floatValue = value }
            }
            } finally {
                held?.finger(false)
            }
        }
    }.graphicsLayer { translationY = -lift.floatValue }
}

/**
 * The mini player's cover as one end of the player opening and closing — see
 * [PlayerDock]. Shared by both mini-player materials.
 *
 * Reports where it is on being placed, and nothing more: the coordinates are
 * the same object for as long as the cover is on screen, and the player turns
 * them into a position only on the frames it is actually flying to them, so a
 * bar folding and unfolding on every scroll pays nothing for this.
 *
 * Stands aside while the player's own artwork is on its way to or from here.
 * Read at draw, off the sheet's offset — a layer property per frame of the
 * sheet's travel, never a recomposition of the bar.
 */
@Composable
internal fun Modifier.playerDockArt(dock: PlayerDock?, corner: Dp): Modifier {
    if (dock == null) return this
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(dock) {
        onDispose { placed[0]?.let(dock::releaseMiniArt) }
    }
    return this
        .onPlaced { coordinates ->
            placed[0] = coordinates
            dock.reportMiniArt(coordinates, corner)
        }
        .graphicsLayer { alpha = if (dock.coversMiniArt) 0f else 1f }
}

/**
 * The mini player's whole pill as where the player's panel grows from and
 * shrinks back into — see [PlayerDock.panelBounds]. Placed ahead of the pull
 * lift on purpose, so it reports the pill at rest rather than the bar rising
 * under the finger.
 *
 * Internal Appix player panel module.
 */
@Composable
internal fun Modifier.playerDockPill(dock: PlayerDock?): Modifier {
    if (dock == null) return this
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(dock) {
        onDispose { placed[0]?.let(dock::releaseMiniPill) }
    }
    return this
        .onPlaced { coordinates ->
            placed[0] = coordinates
            dock.reportMiniPill(coordinates)
        }
        // The player's panel is standing where this pill is: it is one surface
        // with it, so the pill stands aside rather than show under it.
        .graphicsLayer { alpha = if (dock.panelStands) 0f else 1f }
}

/** What each thing in the bar says of itself for its flight: how large it is drawn, beside the player's own. */
internal class MiniFlight(private val dock: PlayerDock?, private val density: androidx.compose.ui.unit.Density) {
    private fun type(style: androidx.compose.ui.text.TextStyle) = with(density) { style.fontSize.toPx() }
    @Composable fun title(style: androidx.compose.ui.text.TextStyle) = Modifier.miniSlot(dock, DockSlot.TITLE, type(style))
    @Composable fun artist(style: androidx.compose.ui.text.TextStyle) = Modifier.miniSlot(dock, DockSlot.ARTIST, type(style))
    @Composable fun mark() = icon(DockSlot.EXPLICIT, 12.dp)
    @Composable fun icon(slot: DockSlot, size: Dp) = Modifier.miniSlot(dock, slot, with(density) { size.toPx() })
    @Composable fun spinner(size: Dp) = icon(DockSlot.PLAY, size)

    /** Material's play and pause leave a third of their square empty, the player's own a tenth. */
    @Composable fun play(size: Dp) = icon(DockSlot.PLAY, size * 0.65f)

    /** As high as the player's arrows are at this size of theirs. */
    @Composable fun next(slot: DockSlot) = icon(slot, 26.5.dp)
}

@Composable
internal fun rememberMiniFlight(dock: PlayerDock?): MiniFlight {
    val density = androidx.compose.ui.platform.LocalDensity.current
    return remember(dock, density) { MiniFlight(dock, density) }
}

/** Frosted mini player that rides just above the floating tab bar. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun MiniPlayer(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean,
    hazeState: HazeState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    /** @see com.music.bitchord.data.listentogether.ListenTogether.State.controlsLocked */
    controlsLocked: Boolean = false,
    onBlockedControl: () -> Unit = {},
    /** Where the player's artwork lands when it closes into this bar. */
    dock: PlayerDock? = null,
    /** Dragging the bar up into the player. */
    pull: MiniPlayerPull? = null,
    modifier: Modifier = Modifier,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val shape = PillShape
    val art = MiniArt.of(inline = false)
    val apple = art == MiniArt.Apple
    // Apple: 32dp buttons (mini_player_button_size), 8dp apart.
    val glyphSlot = if (apple) 32.dp else GLYPH_SLOT
    val glyphSize = if (apple) 28.dp else GLYPH_SIZE
    val liveRadio = song.radioKind == "live"
    if (dock != null) com.music.bitchord.ui.player.PanelColourReady(song, dock)
    Box(
        modifier = modifier
            .padding(horizontal = BAR_GUTTER)
            .playerDockPill(dock)
            // Ahead of the surface, so a pull lifts the whole of it, frost and all.
            .miniPlayerGestures(
                pull = pull,
                onNext = {
                    haptics.play(Haptic.SkipNext)
                    onNext()
                },
                onPrevious = {
                    haptics.play(Haptic.SkipPrevious)
                    onPrevious()
                },
                locked = controlsLocked,
                onBlocked = onBlockedControl,
            )
            .clip(shape)
            .then(
                if (reduceDynamicBlur) {
                    Modifier.background(MaterialTheme.colorScheme.surface)
                } else {
                    Modifier.optimizedHazeEffect(
                        state = hazeState,
                        style = HazeMaterials.thin(MaterialTheme.colorScheme.surface),
                    )
                },
            )
            .barSheen(shape)
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), shape)
            // Deliberately silent: the whole bar is the target, so it catches
            // stray taps meant for the page behind it, and the sheet rising is
            // its own confirmation. The glyphs on it still buzz.
            .clickable(onClick = onExpand),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .miniArtPadding(art),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.foundation.layout.Box(
                Modifier
                    .size(art.size)
                    .playerDockArt(dock, art.corner)
                    .clip(art.shape)
                    .thumbnailBorder(art.shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                AsyncImage(
                    model = rememberMiniCover(song),
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
                MiniArtClip(song, isPlaying, Modifier.matchParentSize()) { dock?.coversMiniArt == true }
            }
            Spacer(Modifier.width(art.gap))
            // Apple: FootnoteEmphasized (13sp medium) over Caption1 (12sp).
            val titleStyle = if (apple) {
                MaterialTheme.typography.titleMedium.copy(
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                )
            } else {
                MaterialTheme.typography.titleMedium
            }
            val artistStyle = if (apple) {
                MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 16.sp)
            } else {
                MaterialTheme.typography.bodyMedium
            }
            val flight = rememberMiniFlight(dock)
            Column(Modifier.weight(1f).miniNames(dock)) {
                ExplicitSongTitle(
                    song = song,
                    style = titleStyle,
                    color = MaterialTheme.colorScheme.onBackground,
                    titleModifier = flight.title(titleStyle),
                    markModifier = flight.mark(),
                )
                Text(
                    text = song.artist,
                    modifier = flight.artist(artistStyle),
                    style = artistStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Play, then next, from left to right in every language, as in the player.
            PlaybackDirection {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isLoading) {
                        Box(Modifier.size(glyphSlot), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onBackground,
                                strokeWidth = 2.dp,
                                modifier = flight.spinner(SPINNER_SIZE).size(SPINNER_SIZE),
                            )
                        }
                    } else {
                        val playPress = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = {
                                haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                                onPlayPause()
                            },
                            modifier = Modifier.size(glyphSlot),
                            interactionSource = playPress,
                        ) {
                            MiniPlayPauseGlyph(
                                isPlaying = isPlaying,
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = flight.play(glyphSize).size(glyphSize).pressFeedback(playPress),
                                live = liveRadio,
                            )
                        }
                    }
                    Spacer(Modifier.width(if (apple) 8.dp else TRANSPORT_GAP))
                    // Faded and inert rather than removed while the host holds the
                    // controls, so the bar keeps its shape — see [controlsLocked].
                    val nextPress = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = {
                            haptics.play(Haptic.SkipNext)
                            onNext()
                        },
                        // Nothing to skip to on a live station: faded, as Apple's.
                        enabled = !controlsLocked && !liveRadio,
                        modifier = Modifier.size(glyphSlot),
                        interactionSource = nextPress,
                    ) {
                        Box(flight.next(DockSlot.NEXT).pressFeedback(nextPress)) {
                            MiniPlayerNextGlyph(
                                tint = MaterialTheme.colorScheme.onBackground
                                    .copy(alpha = if (controlsLocked || liveRadio) 0.3f else 1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The full player's skip-forward glyph, at the mini player's scale.
 *
 * Sized against the play glyph beside it the way the full player sizes it
 * against its own play button — about half as wide again and two thirds as
 * tall — and squashed by the same 0.85, so the two players' next buttons
 * read as one glyph at two sizes. Shared with the glass bar's docked player.
 */
@Composable
internal fun MiniPlayerNextGlyph(tint: Color) {
    Icon(
        painter = painterResource(SharedRes.drawable.ic_player_next),
        contentDescription = stringResource(R.string.widget_next),
        tint = tint,
        modifier = Modifier
            .size(NEXT_GLYPH_SIZE)
            .graphicsLayer { scaleY = 0.85f },
    )
}

/** Shared play/pause morph for every mini-player presentation. */
@Composable
internal fun MiniPlayPauseGlyph(
    isPlaying: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    /**
     * A live station stops rather than pauses, as in the full player: there
     * is no "where it was" to resume.
     */
    live: Boolean = false,
) {
    if (live && isPlaying) {
        Icon(
            imageVector = Icons.Rounded.Stop,
            contentDescription = stringResource(R.string.pause),
            tint = tint,
            modifier = modifier,
        )
        return
    }
    val motionMode by AppSettings.effectiveMotionMode.collectAsStateWithLifecycle()
    val pause by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = com.music.bitchord.ui.motion.MotionSpec.lively(motionMode),
        label = "miniTransportShape",
    )
    val transportLabel = stringResource(if (isPlaying) R.string.pause else R.string.play)
    Box(
        modifier = modifier.clearAndSetSemantics { contentDescription = transportLabel },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val scale = 1f + 0.16f * pause
                    scaleX = scale
                    scaleY = scale
                    alpha = (1f - pause).coerceIn(0f, 1f)
                },
        )
        Icon(
            imageVector = Icons.Rounded.Pause,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val scale = 0.84f + 0.16f * pause
                    scaleX = scale
                    scaleY = scale
                    alpha = pause.coerceIn(0f, 1f)
                },
        )
    }
}

private val NEXT_GLYPH_SIZE = 25.dp

/** The bar's cover, and the very copy the player opens with: see [com.music.bitchord.ui.player.miniCoverRequest]. */
@Composable
internal fun rememberMiniCover(song: Song): coil3.request.ImageRequest? {
    val url = rememberRemoteArtworkUrl(song)?.artworkAt(MINI_ART_PX) ?: return null
    val context = coil3.compose.LocalPlatformContext.current
    return androidx.compose.runtime.remember(url, context) { com.music.bitchord.ui.player.miniCoverRequest(context, url) }
}
