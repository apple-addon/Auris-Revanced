package com.music.bitchord.ui.player

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.music.bitchord.sharedui.resources.*
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.Haptics
import kotlinx.coroutines.flow.first

/**
 * The player's own end of the docking into the mini player, for whichever
 * shape it takes: where it sits on screen, the fade, and the artwork drawn
 * over that fade — see [PlayerDock].
 */
internal fun Modifier.playerDockHost(
    dock: PlayerDock?,
    dockFrame: DockFrame,
    dockT: () -> Float,
    docking: () -> Boolean,
    dockFade: () -> Float,
    sleeveLayer: GraphicsLayer,
    creditsLayer: GraphicsLayer,
): Modifier {
    return this
        .then(
            if (dock != null) {
                Modifier.onGloballyPositioned { coordinates ->
                    dockFrame.host = coordinates
                    // Where the player would be fully open, on screen: its
                    // position now, less the sheet's offset that placed it
                    // there. Constant for the life of the sheet, and that
                    // plus the offset of any later frame is where the
                    // player is in that frame.
                    //
                    // Measured once, and again only if the player's size
                    // changes: this is called on every frame the sheet
                    // moves, with the same answer each time. Measuring it
                    // each time also walked the artwork back and forth by a
                    // pixel, the sheet rounding its offset its own way.
                    //
                    // Except once more with the player up and still. Taken on
                    // the open's first frames, it is read while the panel is
                    // still narrow and climbing, and came out a few pixels off
                    // (left and up): every close then parked the cover that
                    // much above the bar's own for as long as the panel stood
                    // on it, and the cover jumped down as the bar took over.
                    val offset = dock.placedOffset() ?: return@onGloballyPositioned
                    val atRest = offset == 0f && dock.openFraction() >= 1f
                    if (dockFrame.anchor != null && dockFrame.anchorFor == coordinates.size &&
                        (dockFrame.anchorAtRest || !atRest)
                    ) {
                        return@onGloballyPositioned
                    }
                    dockFrame.anchorFor = coordinates.size
                    dockFrame.anchorAtRest = atRest
                    dockFrame.anchor = coordinates.positionOnScreen() - Offset(0f, offset)
                    if (!dock.attached) dock.attached = true
                }
            } else {
                Modifier
            },
        )
        // Outside the fade below, so the artwork is the one thing on the
        // player that doesn't fade on its way to the bar. Drawn on top of
        // everything while it travels, as the one thing still moving.
        .drawWithContent {
            drawContent()
            if (docking()) {
                translate(dockFrame.portalLeft, dockFrame.portalTop) {
                    val portalScale = dockFrame.portalScale
                    scale(portalScale, portalScale, pivot = Offset.Zero) { drawLayer(sleeveLayer) }
                }
                // ...and then the title and the artist, where they stand: the band the artwork's lower edge crosses is
                // theirs. They used to fly into the bar, onto a title that was already there: for a fifth of a second the
                // song was named twice, a few pixels apart, and the cover lay on its first letters (2026-12-28).
                val shown = namesStay(dockT())
                if (shown > 0f && dockFrame.creditsKnown) {
                    creditsLayer.alpha = shown
                    // As recorded, which is as small as the head of the words and the queue has them already. Made smaller
                    // here once more, they grew with a jerk as the player came to rest.
                    translate(dockFrame.creditsLeft, dockFrame.creditsTop) { drawLayer(creditsLayer) }
                }
            }
        }
        // The rest of the player goes by the panel's own colour coming over it, not by growing thin: a thin layer of the
        // whole window is painted beside the screen first and then onto it, in every frame of the slide.
        .drawWithContent {
            val fade = if (docking()) dockFade() else 1f
            when {
                // Nothing of it is to be seen, but it goes on being drawn, into nothing: the cover and the names above are
                // recorded from inside it.
                fade <= 0f -> clipRect(0f, 0f, 0f, 0f) { this@drawWithContent.drawContent() }
                fade < 1f && dock != null && dock.panelFill() >= 1f -> {
                    drawContent()
                    drawRect(dock.floor, alpha = 1f - fade)
                }
                else -> drawContent()
            }
        }
        .graphicsLayer {
            // Only where the panel is still glass, and its colour would hide what is seen through it.
            val fade = if (docking() && dock != null && dock.panelFill() < 1f) dockFade() else 1f
            alpha = if (fade <= 0f) 1f else fade
        }
}

/**
 * What one frame of docking into the mini player worked out — see
 * [PlayerDock]. Written while the sleeve is laid out and read further down
 * the same frame, by the tile inside the sleeve and by the player's draw; plain
 * fields rather than state, because nothing should recompose or re-lay out for
 * them — the sheet's offset already drives every frame that reads them.
 */
internal class DockFrame {
    /**
     * Where the player sits on screen with the sheet fully open. State, the
     * one field here that is: it arrives a frame after the sheet first lays
     * out, and the frame it arrives in has to hear about it.
     */
    var anchor: Offset? by mutableStateOf(null)
    /** The player's size [anchor] was measured at. */
    var anchorFor = IntSize.Zero
    /** Whether [anchor] was measured with the player fully up and still. */
    var anchorAtRest = false
    /** The mini player's cover, in the sleeve's box. */
    var miniInBox: Rect? = null
    /** How far down the player is placed this frame: see [PlayerDock.placedOffset]. */
    var offset = 0f
    /** How far down it is on its way, between two pixels as it may be: the cover flies by this one. */
    var slide = 0f
    /** How much of that the artwork rides — see `dockRide`. */
    var ride = 0f
    /** The sleeve as laid out, in the same box. */
    var sleeve: Rect = Rect.Zero
    /**
     * The sleeve's corner as a shape, made again only when its radius moves:
     * both of the sleeve's clipping layers ask for it, on every frame of any
     * transition, and an unchanged radius needs no new shape.
     */
    private var cornerRadius = Dp.Unspecified
    private var corner: Shape = RectangleShape
    fun cornerShape(radius: Dp): Shape {
        if (radius != cornerRadius) {
            cornerRadius = radius
            corner = RoundedCornerShape(radius)
        }
        return corner
    }
    /** Where the sleeve's pixels land in the player, for drawing it on top. */
    var portalLeft = 0f
    var portalTop = 0f
    /**
     * Where the player's own title and artist are, in the player's box.
     *
     * Written while the credits are laid out and read by the draw that flies
     * them into the mini player. A recorded layer carries no placement of its
     * own, which is the same reason [portalLeft] and [portalTop] exist for
     * the sleeve.
     */
    var creditsLeft = 0f
    var creditsTop = 0f
    /** Whether the credits have been placed at least once. */
    var creditsKnown = false
    /**
     * How much smaller than laid out the sleeve is drawn there. Always 1 for
     * the portrait sleeve, which is re-laid out at its size each frame; the
     * landscape one keeps its layout and is scaled down onto the cover.
     */
    var portalScale = 1f
    /** The player itself, for placing the landscape sleeve within it. */
    var host: LayoutCoordinates? = null
    /** The landscape sleeve, as last placed. */
    var landscapeArt: LayoutCoordinates? = null
}

/**
 * Horizontal fling skips tracks; the artwork follows the finger through
 * [motion] so the gesture has something to hold on to.
 *
 * Stands down while the pipeline or cast dialog is up or a panel's list is
 * scrolling, and answers [onBlockedControl] instead of skipping while a party
 * host has locked the controls.
 */
internal fun Modifier.skipSwipeGesture(
    pipelineOpen: Boolean,
    castOpen: Boolean,
    panelScrolling: Boolean,
    controlsLocked: Boolean,
    swipeThreshold: Float,
    haptics: Haptics,
    onBlockedControl: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    motion: TrackChangeMotion,
    /**
     * The system's back-gesture zones at either side, in px. A drag that
     * starts in one is the back gesture, never a skip: the portrait player
     * hangs this on the whole screen, and a swipe in from the left edge to go
     * back used to restart the song or jump to the previous one as well.
     */
    edgeLeftPx: Float = 0f,
    edgeRightPx: Float = 0f,
): Modifier = pointerInput(pipelineOpen, castOpen, panelScrolling, controlsLocked, edgeLeftPx, edgeRightPx) {
        if (pipelineOpen || castOpen || panelScrolling) return@pointerInput
        // The drag start lands a touch slop past the finger's first point, so
        // the zones are widened by it.
        val slop = viewConfiguration.touchSlop
        // True for a drag that began in a back-gesture zone: it is followed no
        // further, so nothing moves and nothing skips.
        var ignored = false
        var total = 0f
        // One per gesture block, fed the changes the detector already hands
        // over: the release's speed is what lets a quick flick skip.
        val velocity = VelocityTracker()
        val flingVelocity = SWIPE_FLING_DP_PER_S.dp.toPx()
        // Whether this block holds the art. The detector doesn't call
        // onDragCancel when the block itself is cancelled — a key changing
        // mid-drag, or the gesture leaving the screen — so the hold is let go
        // of on the way out instead of leaving the art under a finger that has
        // gone.
        var holding = false
        // When the finger last moved sideways, so a release after a pause
        // isn't read as the flick that came before it.
        var lastMoveNanos = 0L
        try {
            detectHorizontalDragGestures(
                onDragStart = { start ->
                    ignored = (edgeLeftPx > 0f && start.x < edgeLeftPx + slop) ||
                        (edgeRightPx > 0f && start.x > size.width - edgeRightPx - slop)
                    if (ignored) return@detectHorizontalDragGestures
                    total = 0f
                    velocity.resetTracking()
                    holding = true
                    motion.dragStart()
                },
                onDragCancel = {
                    if (ignored) return@detectHorizontalDragGestures
                    holding = false
                    motion.springBack()
                },
                onDragEnd = {
                    if (ignored) return@detectHorizontalDragGestures
                    holding = false
                    val speed = releaseVelocity(
                        velocity = velocity.calculateVelocity().x,
                        sinceLastMoveMs = (System.nanoTime() - lastMoveNanos) / 1_000_000L,
                    )
                    val thrown = com.music.bitchord.ui.motion.MotionSpec.thrown(speed, MAX_THROW_WIDTHS * size.width)
                    val direction = trackSwipeDirection(
                        total = total,
                        velocity = speed,
                        threshold = swipeThreshold,
                        flingVelocity = flingVelocity,
                    )
                    when {
                        // Still tracks the finger and still springs back, so the
                        // sleeve does not feel dead — it just says why it did not
                        // move on.
                        controlsLocked -> {
                            if (direction != 0) onBlockedControl()
                            motion.springBack(thrown)
                        }
                        // Nowhere to go: back it comes, as for a short drag.
                        direction == 1 && !motion.hasNext -> motion.springBack(thrown)
                        // The same two buzzes the transport glyphs give, so swiping
                        // the sleeve and tapping skip feel like one gesture with two
                        // spellings. The art leaves before the call, so it is already
                        // moving the frame the finger lifts.
                        direction == 1 -> {
                            haptics.play(Haptic.SkipNext)
                            motion.commit(1, thrown)
                            onNext()
                        }
                        direction == -1 -> {
                            haptics.play(Haptic.SkipPrevious)
                            motion.commit(-1, thrown)
                            onPrevious()
                        }
                        else -> motion.springBack(thrown)
                    }
                },
                onHorizontalDrag = { change, delta ->
                    if (ignored) return@detectHorizontalDragGestures
                    total += delta
                    velocity.addPointerInputChange(change)
                    lastMoveNanos = System.nanoTime()
                    motion.drag(total, swipeThreshold)
                },
            )
        } finally {
            if (holding) motion.springBack()
        }
    }

/** The fastest a cover is thrown, in widths a second: faster than this the eye sees only that it is gone. */
private const val MAX_THROW_WIDTHS = 12f
