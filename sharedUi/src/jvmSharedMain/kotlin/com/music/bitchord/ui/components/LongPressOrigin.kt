package com.music.bitchord.ui.components

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import com.music.bitchord.ui.motion.pressFeedback
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalGraphicsContext
import com.music.bitchord.ui.motion.AppMotion
import com.music.bitchord.ui.motion.rememberMotionMode
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.settings.MotionMode
import kotlinx.coroutines.launch

/**
 * One held row or card: where it sat on screen, and what it looked like.
 *
 * The picture is taken from the item's own drawing, so the menu it lifts
 * into shows exactly the thing that was held — a grid tile as a grid tile, a
 * search row as a search row — rather than a second, generic rendition of
 * the same song. It arrives a frame after the hold, which is why it is state.
 */
@Stable
class HeldItem internal constructor(
    /** The item's bounds in window coordinates. */
    val bounds: Rect,
) {
    /** Where the ⋮ on the item was tapped, across the window; null for an item that was held. */
    var buttonX: Float? = null
        internal set

    var image: ImageBitmap? by mutableStateOf(null)
        internal set

    /**
     * The colour the item stands on, read from its copy's corners — what
     * the menu it lifts into is painted in. Null until read, or when the
     * corners disagree too much to call one colour.
     */
    var tint: androidx.compose.ui.graphics.Color? by mutableStateOf(null)
        internal set
}

/** The shared colour of an image's four corner areas, or null. */
private fun cornerTint(image: ImageBitmap): androidx.compose.ui.graphics.Color? {
    val w = image.width
    val h = image.height
    if (w < 12 || h < 12) return null
    val inset = 4
    val points = listOf(inset to inset, w - 1 - inset to inset, inset to h - 1 - inset, w - 1 - inset to h - 1 - inset)
    val pixel = IntArray(1)
    val colours = points.map { (x, y) ->
        image.readPixels(pixel, startX = x, startY = y, width = 1, height = 1)
        pixel[0]
    }
    val r = colours.map { (it shr 16) and 0xFF }
    val g = colours.map { (it shr 8) and 0xFF }
    val b = colours.map { it and 0xFF }
    if (listOf(r, g, b).any { (it.maxOrNull() ?: 0) - (it.minOrNull() ?: 0) > 24 }) return null
    return androidx.compose.ui.graphics.Color(r.average().toInt(), g.average().toInt(), b.average().toInt())
}

/**
 * The last hold, for a menu that wants to lift the held item out of its list
 * rather than slide a sheet up from the bottom.
 *
 * A hold records its item itself. The ⋮ on a row opens the same menu through
 * the same callback, and lifts the row it sits in the same way: the row under
 * the finger notes itself on the way down ([touchedBy]), and [consume] lifts it
 * when nothing was held. A button outside any item (a page's own ⋮) has no item
 * to lift; its menu hangs from [touchPoint] instead.
 *
 * A single slot rather than state threaded through every list: only one item
 * can be held at a time, and the host reads it in the same call stack the hold
 * fired in. The timestamp is the guard against a hold whose host never asked —
 * Downloads' multi-select, or the desktop build — being claimed later by an
 * unrelated tap on a ⋮.
 */
object LongPressOrigin {
    private var held: HeldItem? = null
    private var recordedAt = 0L

    internal fun record(item: HeldItem) {
        held = item
        recordedAt = System.nanoTime()
    }

    private var lift: (() -> HeldItem?)? = null
    private var touchedAt = 0L
    private var touchX = -1f
    private var touchY = -1f

    /** Every finger coming down on the window, before anything in it hears of it. */
    fun touchDown(x: Float, y: Float) {
        lift = null
        touchX = x
        touchY = y
        touchedAt = System.nanoTime()
    }

    /** The item that finger came down on; the innermost one speaks last. */
    internal fun touchedBy(liftItem: () -> HeldItem?) {
        lift = liftItem
    }

    /** Where the last touch was, in window pixels, or null when it is an old one. */
    fun touchPoint(): Pair<Float, Float>? =
        (touchX to touchY).takeIf { touchX >= 0f && System.nanoTime() - touchedAt < TOUCH_NANOS }

    /** The item this opening is about: the one held, else the one the tapped ⋮ sits in. */
    fun consume(): HeldItem? {
        val item = held?.takeIf { System.nanoTime() - recordedAt < FRESH_NANOS }
            ?: lift?.takeIf { System.nanoTime() - touchedAt < TOUCH_NANOS }?.invoke()?.also { it.buttonX = touchX }
        held = null
        lift = null
        return item
    }

    private const val FRESH_NANOS = 500_000_000L
    private const val TOUCH_NANOS = 3_000_000_000L
}

/**
 * Makes the page a card opens ready while the card is on screen: its tall picture, its songs. It runs in the card's own
 * scope and ends with it, so a card that only flew past in a fling asks for nothing.
 */
val LocalPagesAhead = staticCompositionLocalOf<(suspend (ShelfItem) -> Unit)?> { null }

/**
 * [combinedClickable] that also tells [LongPressOrigin] what was held.
 *
 * Nothing is paid until a hold actually lands: the coordinates are kept by
 * reference, and the item's drawing is recorded once, on the frame after the
 * hold, into a layer that is turned into a bitmap and released. The recording
 * sits inside the click's own ripple, so the picture is of the item and not of
 * the press highlight over it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.longPressMenuClickable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    enabled: Boolean = true,
    /** What it opens, for a card: made ready while the card is on screen, see [LocalPagesAhead]. */
    ahead: ShelfItem? = null,
): Modifier {
    if (ahead?.browseId != null) {
        val ready = LocalPagesAhead.current
        if (ready != null) LaunchedEffect(ahead.browseId) { ready(ahead) }
    }
    val capture = remember { HoldCapture() }
    val graphicsContext = LocalGraphicsContext.current
    val copyWindow = rememberWindowPixelCopier()
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val motionMode = rememberMotionMode()
    val press by animateFloatAsState(
        targetValue = if (pressed && motionMode != MotionMode.OFF) 1f else 0f,
        animationSpec = AppMotion.tween(motionMode, fullMs = 140, reducedMs = 90),
        label = "heldItemPress",
    )
    val liftItem: () -> HeldItem? = {
        capture.coordinates?.takeIf { it.isAttached }?.let { coordinates ->
            // Where it is now, whole: these coordinates sit outside the
            // press scale below, and a place kept from when it was laid
            // out was wrong once the page had scrolled under it.
            val at = coordinates.positionInWindow()
            val item = HeldItem(
                Rect(at.x, at.y, at.x + coordinates.size.width, at.y + coordinates.size.height),
            )
            // A moving cover goes back to its still before the copy is
            // taken in the coming frame; its video would leave a hole in
            // it. The menu takes over holding it, if one opens.
            val still = Any()
            com.music.bitchord.ui.MotionCovers.hold(still)
            scope.launch {
                try {
                    kotlinx.coroutines.delay(STILL_FOR_COPY_MS)
                } finally {
                    com.music.bitchord.ui.MotionCovers.release(still)
                }
            }
            capture.pending = item
            capture.requests++
            item
        }
    }
    val longClick = onLongClick?.let { held ->
        {
            liftItem()?.let(LongPressOrigin::record)
            held()
        }
    }
    val currentLift by rememberUpdatedState(liftItem)
    return this
        .onPlaced { capture.coordinates = it }
        .graphicsLayer {
            val scale = 1f - (1f - AppMotion.PRESS_SCALE) * press
            scaleX = scale
            scaleY = scale
        }
        // Heard before the ⋮ inside it, and never taken from it.
        .then(
            if (onLongClick == null) {
                Modifier
            } else {
                Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        LongPressOrigin.touchedBy { currentLift() }
                    }
                }
            },
        )
        .combinedClickable(
            enabled = enabled,
            onClick = onClick,
            onLongClick = longClick,
            interactionSource = interactionSource,
            indication = LocalIndication.current,
        )
        .drawWithContent {
            drawContent()
            // Reading the counter is what subscribes this draw to a hold;
            // nothing state-backed is written back from inside the draw.
            val request = capture.requests
            if (request == capture.handled) return@drawWithContent
            capture.handled = request
            val item = capture.pending ?: return@drawWithContent
            capture.pending = null
            val layer = graphicsContext.createGraphicsLayer()
            layer.record { this@drawWithContent.drawContent() }
            // Where the item stands on screen right now: its rest bounds
            // shrunk about their centre by the press scale.
            val pressScale = 1f - (1f - AppMotion.PRESS_SCALE) * press
            val shown = item.bounds.let { b ->
                val dx = b.width * (1f - pressScale) / 2f
                val dy = b.height * (1f - pressScale) / 2f
                Rect(b.left + dx, b.top + dy, b.right - dx, b.bottom - dy)
            }
            scope.launch {
                try {
                    val recorded = layer.toImageBitmap()
                    // A moving cover plays on its own surface, which a
                    // recorded layer leaves as a hole: the lifted copy would
                    // show the dimmed page through it. Lay the recording over
                    // what the screen itself shows there, so the hole holds
                    // the video's current frame.
                    val screen = if (item.bounds.width.toInt() in (recorded.width - 2)..(recorded.width + 2) &&
                        item.bounds.height.toInt() in (recorded.height - 2)..(recorded.height + 2)
                    ) {
                        // The whole item as the screen shows it (its page colour
                        // behind a row, a cover's video frame), the recording on top.
                        copyWindow(shown, recorded, listOf(shown))
                    } else {
                        null
                    }
                    val shownImage = screen ?: recorded
                    item.tint = runCatching { cornerTint(shownImage) }.getOrNull()
                    item.image = shownImage
                } finally {
                    graphicsContext.releaseGraphicsLayer(layer)
                }
            }
        }
}

/** Long enough for the copy to be taken and the menu to be up. */
private const val STILL_FOR_COPY_MS = 500L

private class HoldCapture {
    var coordinates: LayoutCoordinates? = null
    var pending: HeldItem? = null
    /** Read while drawing, so bumping it is what asks for a frame to record. */
    var requests by mutableIntStateOf(0)
    var handled = 0
}

/** A tile that only opens something: it sinks a little under the finger, as the cards with a menu do. */
@Composable
fun Modifier.tileClickable(shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return pressFeedback(source, com.music.bitchord.ui.motion.PressSize.ROW)
        .clip(shape)
        .clickable(interactionSource = source, indication = LocalIndication.current, onClick = onClick)
}
