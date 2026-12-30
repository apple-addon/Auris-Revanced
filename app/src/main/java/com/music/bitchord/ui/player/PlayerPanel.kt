package com.music.bitchord.ui.player

// Internal Appix player panel module. a sibling fork of
// BitChord: the mini player's pill and the full player as one panel.

import androidx.compose.ui.graphics.drawOutline
import com.music.bitchord.ui.components.atFullSpeed
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.components.GLASS_EDGE_COLOR
import com.music.bitchord.ui.components.GLASS_EDGE_WIDTH
import com.music.bitchord.ui.components.barGlass
import com.music.bitchord.ui.components.barSheen
import com.music.bitchord.ui.components.miniPlayerGestures
import com.music.bitchord.ui.components.optimizedHazeEffect
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlin.math.roundToInt

/** Up to this much of the open fraction the mini row is still on the panel. */
/** As far as this the bar can still be touched in the panel that grows out of it. */
private const val BAR_TOUCHED_UNTIL = 0.3f

private const val MINI_ROW_UNTIL = 0.2f

/**
 * The same two, in a light theme. The pill there is pale and the player is
 * dark, so there is no middle that matches either: the less of the drag spent
 * between them, the less of it is a muddy grey with the pill's dark text
 * half-visible on it.
 */
private const val MINI_ROW_UNTIL_LIGHT = 0.1f
private const val PANEL_FILL_UNTIL_LIGHT = 0.1f
private const val PANEL_FILL_UNTIL_DARK = 0.2f

/** The plain bar's frost blurs the page anew at every size the panel has: only as it lands. */
private const val PANEL_FILL_UNTIL_FROST = 0.08f

/**
 * Where the pill's row starts to come in on the way down, and where it is
 * whole. It used to wait for [MINI_ROW_UNTIL], by which point the player had
 * faded out (its content is gone by 0.15 open), so for a stretch of every
 * close the panel was an empty dark box with only the flying cover in it,
 * and the title and buttons then popped in: the "refresh" (2026-12-12). Now
 * the row crosses with the player instead.
 */

/** The rounding the panel's top corners keep on the way up, as a sheet's do. */
internal const val PANEL_SHEET_CORNER_DP = 22f

/** The panel's radius, following its progress — read at draw, never composed. */
private class PanelCorner(private val dock: PlayerDock) : CornerSize {
    override fun toPx(shapeSize: Size, density: Density): Float =
        dock.panelCornerPx(PANEL_SHEET_CORNER_DP * density.density)
}

/** The upper part of a page, down to [px]. */
internal class DownTo(private val px: Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: Density,
    ) = androidx.compose.ui.graphics.Outline.Rectangle(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, px))
}

/** What the mini player's pill is made of, so the panel can be made of it too. */
internal enum class PanelPillMaterial {
    /** The liquid glass bar's docked player. */
    Glass,

    /** The plain mini player, frosted over the page. */
    Frost,

    /** The plain mini player under "reduce dynamic blur": a solid surface. */
    Solid,
}

/**
 * The mini player's pill and the full player as ONE surface, in the app's own
 * window — not a sheet in a window of its own.
 *
 * The container is a single shape in the pill's material, whose size and
 * corners follow [PlayerDock.panelBounds]. What stands in the pill flies to
 * its place in the player ([DockSlot]) and the rest of the player fades in; the
 * real pill underneath stands aside while this is up (see
 * [PlayerDock.panelStands]), so there is never a second panel to see. As it
 * opens a plain fill comes in over the material and the material is dropped
 * once that is opaque — the moment its blur stops costing anything.
 *
 * Without a [dock] ("reduce animation") it is just the player, full window.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
internal fun PlayerPanel(
    dock: PlayerDock?,
    motion: PlayerSheetMotion?,
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean,
    controlsLocked: Boolean,
    onBlockedControl: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    scrimAlpha: Float,
    material: PanelPillMaterial,
    hazeState: HazeState,
    onLaidOut: (IntSize) -> Unit,
    modifier: Modifier = Modifier,
    /** Drawn above the panel, unclipped — the ⋯ menu. */
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    // State, not a plain holder: the player is laid out at this size, and a
    // change of it (the phone turned on its side with the player open) has to
    // lay the player out again. Held in an array it was read once, and a
    // player opened in portrait stayed a 1080 x 2340 portrait in landscape —
    // drawn down the left of the screen with the rest of it black.
    val full = remember { mutableStateOf(IntSize.Zero) }
    // Whatever takes the panel away, the pill comes back with it.
    DisposableEffect(dock) {
        onDispose { dock?.panelGone() }
    }
    val shape = remember(dock) {
        RoundedCornerShape(if (dock != null) PanelCorner(dock) else CornerSize(0.dp))
    }
    val covered by remember(dock) {
        derivedStateOf { dock != null && dock.attached && dock.openFraction() >= 1f }
    }
    val lightTheme = MaterialTheme.colorScheme.background.let {
        (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) > 0.5f
    }
    val rowUntil = if (lightTheme) MINI_ROW_UNTIL_LIGHT else MINI_ROW_UNTIL
    val fillUntil = when {
        material == PanelPillMaterial.Frost -> PANEL_FILL_UNTIL_FROST
        lightTheme -> PANEL_FILL_UNTIL_LIGHT
        else -> PANEL_FILL_UNTIL_DARK
    }
    val barTouched by remember(dock) { derivedStateOf { dock != null && dock.openFraction() < BAR_TOUCHED_UNTIL } }
    val materialNeeded by remember(dock, fillUntil) {
        derivedStateOf { dock != null && dock.panelFill(fillUntil) < 1f }
    }
    // The pill under the panel is a shade of the page it floats over, and the
    // panel leaves and lands in that same shade.
    val barPage = com.music.bitchord.ui.components.LocalBarPageFill.current
    val surfaceColor = if (barPage.isSpecified) {
        com.music.bitchord.ui.theme.AppleCollectionScheme.barSurface(barPage)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val surface = when {
        dock == null || covered || !materialNeeded -> Modifier
        material == PanelPillMaterial.Glass -> Modifier.barGlass(shape)
        material == PanelPillMaterial.Frost -> Modifier
            .clip(shape)
            .optimizedHazeEffect(state = hazeState, style = HazeMaterials.thin(surfaceColor))
            .barSheen(shape)
            .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
        else -> Modifier
            .background(surfaceColor, shape)
            .barSheen(shape)
            .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
    }

    // The bar keeps its cover until the sheet has actually moved: see
    // [PlayerDock.trackMovement].
    androidx.compose.runtime.LaunchedEffect(dock) { dock?.trackMovement() }
    val moving by remember(motion) { derivedStateOf { motion?.holding == true } }
    Box(
        modifier
            .fillMaxSize()
            .atFullSpeed(moving)
            // Not before it moves: until then the bar is seen, see [PlayerDock.panelStands].
            .graphicsLayer { alpha = if (dock == null) 1f else if (dock.panelStands) dock.panelFade else 0f }
            .onSizeChanged {
                full.value = it
                onLaidOut(it)
            }
            .onGloballyPositioned { dock?.panelPlaced(it) }
            .drawBehind {
                if (dock == null) return@drawBehind
                val open = dock.openFraction()
                // Not under a portrait player that is fully up: its own
                // background is opaque, and a full-screen blend behind it
                // would be paid on every frame for nothing anyone can see.
                if (open > 0f && !(open >= 1f && dock.attached)) {
                    val seen = dock.pageSeenDown(PANEL_SHEET_CORNER_DP * density) ?: size.height
                    drawRect(Color.Black.copy(alpha = scrimAlpha * open), size = Size(size.width, seen))
                }
            },
    ) {
        Box(
            (if (dock != null) Modifier.panelBounds(dock) else Modifier.fillMaxSize())
                .then(surface)
                // The panel is the touch target wherever it stands, so a tap
                // on a part of the player that has no control of its own
                // never falls through to the page underneath.
                .pointerInput(Unit) {
                    awaitEachGesture { awaitFirstDown(requireUnconsumed = false) }
                }
                .then(if (motion != null) Modifier.playerPullDown(motion) else Modifier),
        ) {
            if (dock != null && !covered) {
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = dock.panelFill(fillUntil) }
                        .drawBehind { drawOutline(shape.createOutline(size, layoutDirection, this), dock.floorNow()) },
                )
            }
            Box(Modifier.fillMaxSize().clip(shape)) {
                Box(
                    (if (dock != null) Modifier.windowSized(dock) { full.value } else Modifier.fillMaxSize())
                        .graphicsLayer {
                            // Once the player takes part in the docking it fades
                            // itself (and flies its cover and credits outside
                            // that fade), so the panel must not.
                            alpha = if (dock == null || dock.attached) {
                                1f
                            } else {
                                (dock.openFraction() / rowUntil).coerceIn(0f, 1f)
                            }
                        },
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.music.bitchord.ui.components.LocalBarPageFill provides Color.Unspecified,
                    ) { content() }
                }
                // Where the bar is, for as long as the panel is no taller than a few of it: a tap brings the player back up
                // and a swipe skips, as on the bar. What stands there is on its way: see [DockSlot].
                if (dock != null && barTouched) dock.miniPillInWindow()?.let { pill ->
                    val density = LocalDensity.current
                    BarTouch(
                        controlsLocked = controlsLocked,
                        onBlockedControl = onBlockedControl,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        motion = motion,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset {
                                val panel = dock.panelBounds(Size(full.value.width.toFloat(), full.value.height.toFloat()))
                                IntOffset(
                                    (pill.left - panel.left).roundToInt().coerceAtLeast(0),
                                    (pill.top - panel.top).roundToInt().coerceAtLeast(0),
                                )
                            }
                            .size(with(density) { pill.size.toDpSize() }),
                    )
                }
            }
        }
        overlay()
    }
}

/** The container's place this frame: size and position come from the dock. */
private fun Modifier.panelBounds(dock: PlayerDock): Modifier = layout { measurable, constraints ->
    val window = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
    val rect = dock.panelBounds(window)
    val width = rect.width.roundToInt().coerceAtLeast(1)
    val height = rect.height.roundToInt().coerceAtLeast(1)
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(constraints.maxWidth, constraints.maxHeight) {
        // Exactly where the pill is, fraction and all: snapped to whole
        // pixels the panel's rim was drawn up to half a pixel off the bar's,
        // and the bar's rim looked brighter the moment it took over
        // (2026-12-13). The fraction is the pill's and stays the same all the
        // way down: see `panelRect`.
        val x = kotlin.math.floor(rect.left)
        val y = kotlin.math.floor(rect.top)
        placeable.placeWithLayer(x.toInt(), y.toInt()) {
            translationX = rect.left - x
            translationY = rect.top - y
        }
    }
}

/**
 * The full player, laid out at the whole window's size whatever the panel is,
 * and put back where the window's left edge is — so the panel reveals it
 * instead of squeezing it.
 */
private fun Modifier.windowSized(dock: PlayerDock, full: () -> IntSize): Modifier =
    layout { measurable, constraints ->
        val size = full().takeIf { it.width > 0 && it.height > 0 }
            ?: IntSize(constraints.maxWidth, constraints.maxHeight)
        val placeable = measurable.measure(Constraints.fixed(size.width, size.height))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val rect = dock.panelBounds(Size(size.width.toFloat(), size.height.toFloat()))
            // Undoes [panelBounds]'s placement exactly, its fraction too.
            val x = kotlin.math.floor(rect.left)
            placeable.placeWithLayer(-x.toInt(), 0) { translationX = -(rect.left - x) }
        }
    }

@Composable
private fun BarTouch(
    controlsLocked: Boolean,
    onBlockedControl: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    motion: PlayerSheetMotion?,
    modifier: Modifier,
) {
    val haptics = rememberHaptics()
    Box(
        modifier
            .miniPlayerGestures(
                pull = motion,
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
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { motion?.open() },
            ),
    )
}

/**
 * Drag the open player down to put it away — what the modal sheet used to do
 * for it. A drag nothing inside claims, and the pull a list leaves over when
 * it is already at its top, both move the panel through [PlayerSheetMotion]:
 * the same motion the pill's pull and every close run on.
 */
@Composable
internal fun Modifier.playerPullDown(motion: PlayerSheetMotion): Modifier {
    val connection = remember(motion) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Back up first: a pulled panel returns before the list scrolls again.
                if (!motion.pulling || available.y >= 0f) return Offset.Zero
                return Offset(0f, motion.pullBy(available.y))
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) {
                    return Offset.Zero
                }
                return Offset(0f, motion.pullBy(available.y))
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!motion.pulling) return Velocity.Zero
                motion.releasePull(available.y)
                return available
            }
        }
    }
    val dragState = rememberDraggableState { delta -> motion.pullBy(delta) }
    return this
        .nestedScroll(connection)
        .draggable(
            state = dragState,
            orientation = Orientation.Vertical,
            onDragStopped = { velocity -> motion.releasePull(velocity) },
        )
}
