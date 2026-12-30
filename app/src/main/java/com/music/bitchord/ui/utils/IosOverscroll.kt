/*
 * Adapted from Convx's IosOverscroll.kt (GPL-3.0):
 * https://github.com/cosmictaserdev-creator/Convx
 */
package com.music.bitchord.ui.utils

import kotlin.math.ceil
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private const val rubberBandConstant = 0.55f
/** Top overscroll sits under the header inset; keep it visibly lighter than the foot. */
private const val topOverscrollResponse = 0.55f
private const val fallbackContainerPx = 2_000f
private const val maxBounceVelocity = 10_000f
private const val highVelocityThreshold = 5_000f
// Stiffer than UIKit's feel-alike values were: the bounce reads the same, but
// settles in about a quarter of a second instead of half of one or more.
private const val normalBounceStiffness = 420f
private const val fastBounceStiffness = 260f

/**
 * Converts raw pull distance to UIKit's self-limiting rubber-band curve.
 */
private fun rubberBand(rawDistance: Float, containerPx: Float): Float {
    val dimension = containerPx.takeIf { it > 0f } ?: fallbackContainerPx
    val distance = abs(rawDistance)
    val banded = (1f - 1f / (distance * rubberBandConstant / dimension + 1f)) *
        dimension / rubberBandConstant
    return banded * sign(rawDistance)
}

/** Direction-aware band; top pull is reduced without touching the bottom pull. */
internal fun overscrollTranslation(rawDistance: Float, containerPx: Float): Float {
    val banded = rubberBand(rawDistance, containerPx)
    return if (rawDistance > 0f) banded * topOverscrollResponse else banded
}

/** Reverse touch wins immediately over an in-flight or held bounce. */
internal fun releasesOverscrollBounce(current: Float, delta: Float): Boolean =
    current != 0f && delta != 0f && sign(current) != sign(delta)

/** A wide, shorter-than-viewport scroll container is a horizontal row. */
internal fun isHorizontalScrollContainer(
    placeableWidth: Int,
    placeableHeight: Int,
    maxWidth: Int,
    maxHeight: Int,
    widthBounded: Boolean,
    heightBounded: Boolean,
): Boolean {
    // Horizontal rows are measured with unbounded height inside a LazyColumn.
    if (!heightBounded) return true
    val fillsWidth = !widthBounded || placeableWidth >= maxWidth - 1
    val fillsHeight = placeableHeight >= maxHeight - 1
    return fillsWidth && !fillsHeight
}

/** How far down a page is held under its own top. */
internal interface PagePull {
    val pulledPx: Float
}

/** [PagePull.pulledPx] of a list's own effect: `rememberOverscrollEffect()`, given to the list as well. */
internal fun OverscrollEffect?.pulledPx(): Float = (this as? PagePull)?.pulledPx ?: 0f

/**
 * A picture that begins a page at the very top of the window, [height] high. Pulled down, the page takes everything along, and
 * over the picture there was a black gap (the user's film, 2026-12-30): it grows into that gap instead, its upper edge stays.
 */
internal fun Modifier.growsWithPull(pull: OverscrollEffect?, height: Density.(width: Int) -> Int): Modifier =
    layout { measurable, constraints ->
        val rest = height(constraints.maxWidth)
        val more = ceil(pull.pulledPx()).toInt()
        val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, rest + more))
        layout(placeable.width, rest) { placeable.place(0, -more) }
    }

/** What stays where it is while the page under it is pulled: a name beside the buttons, which do not move either. */
internal fun Modifier.heldAgainst(pull: OverscrollEffect?): Modifier = graphicsLayer { translationY = -pull.pulledPx() }

/**
 * An iOS-style overscroll effect for Compose scroll containers.
 *
 * It replaces Android's stretch/glow with a UIScrollView-like rubber band during a
 * drag, then critically damps the content back to its resting position on release.
 */
private class IosOverscrollEffect(private val scope: CoroutineScope) : OverscrollEffect, PagePull {
    override val pulledPx: Float get() = overscrollTranslation(rawPullY.floatValue, containerHeightPx).coerceAtLeast(0f)

    private val rawPullX = mutableFloatStateOf(0f)
    private val rawPullY = mutableFloatStateOf(0f)
    private var settleXJob: Job? = null
    private var settleYJob: Job? = null
    private var containerWidthPx = 0f
    private var containerHeightPx = 0f
    /** Horizontal shelves must never hold a vertical leftover from the page. */
    private var horizontalOnly = false

    /** True while a bounce is animating back on its own, after the finger left. */
    private var settling = false

    /**
     * Only a pull the finger is holding counts as in progress.
     *
     * Compose starts a drag immediately, and swallows the tap, on any list
     * whose overscroll is in progress. Counting the settle-back too meant
     * nothing on a page could be tapped until the bounce had finished.
     */
    override val isInProgress: Boolean
        get() = !settling && (rawPullX.floatValue != 0f || rawPullY.floatValue != 0f)

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset,
    ): Offset {
        // A horizontal shelf has no vertical range. Never keep Y here: it is
        // the parent LazyColumn's gesture, not this row's bounce.
        if (horizontalOnly) rawPullY.floatValue = 0f
        // Opposite touch is a navigation command, not payment for the bounce:
        // cancel the animation and hand the full delta to the list immediately.
        if (source == NestedScrollSource.UserInput) {
            // A finger back on the list takes over any bounce still settling.
            if (settling) {
                settleXJob?.cancel()
                settleYJob?.cancel()
                settleXJob = null
                settleYJob = null
                settling = false
            }
            if (releasesOverscrollBounce(rawPullX.floatValue, delta.x)) {
                settleXJob?.cancel()
                settleXJob = null
                rawPullX.floatValue = 0f
            }
            if (!horizontalOnly && releasesOverscrollBounce(rawPullY.floatValue, delta.y)) {
                settleYJob?.cancel()
                settleYJob = null
                rawPullY.floatValue = 0f
            }
        }
        val paidX = payDown(rawPullX, delta.x)
        val paidY = if (horizontalOnly) 0f else payDown(rawPullY, delta.y)
        val remaining = Offset(delta.x - paidX, delta.y - paidY)
        val consumed = performScroll(remaining)
        val leftover = remaining - consumed

        // Absorb only touch deltas. Fling leftovers must be returned so Compose
        // cancels its decay and gives their velocity to applyToFling below.
        var stretchedX = 0f
        var stretchedY = 0f
        if (source == NestedScrollSource.UserInput) {
            if (leftover.x != 0f) {
                rawPullX.floatValue += leftover.x
                stretchedX = leftover.x
            }
            if (!horizontalOnly && leftover.y != 0f) {
                rawPullY.floatValue += leftover.y
                stretchedY = leftover.y
            }
        }
        return Offset(consumed.x + paidX + stretchedX, consumed.y + paidY + stretchedY)
    }

    override suspend fun applyToFling(
        velocity: Velocity,
        performFling: suspend (Velocity) -> Velocity,
    ) {
        val consumed = performFling(velocity)
        val leftover = velocity - consumed
        val pulled = rawPullX.floatValue != 0f || rawPullY.floatValue != 0f
        if (!pulled && leftover == Velocity.Zero) return

        // The bounce runs on its own, not inside the fling. A fling that
        // waited for it kept the list "scrolling" for the whole settle, and a
        // scrolling list eats the first tap to stop itself.
        settleXJob?.cancel()
        settleYJob?.cancel()
        settling = true
        val x = scope.launch { settle(rawPullX, leftover.x) }
        val y = if (!horizontalOnly) scope.launch { settle(rawPullY, leftover.y) } else null
        settleXJob = x
        settleYJob = y
        scope.launch {
            x.join()
            y?.join()
            if (settleXJob === x && settleYJob === y) {
                settleXJob = null
                settleYJob = null
                settling = false
            }
        }
    }

    private fun payDown(pull: MutableFloatState, delta: Float): Float {
        val current = pull.floatValue
        if (current == 0f || delta == 0f || sign(current) == sign(delta)) return 0f
        val target = current + delta
        val next = if (sign(target) != sign(current)) 0f else target
        pull.floatValue = next
        return next - current
    }

    private suspend fun settle(pull: MutableFloatState, leftoverVelocity: Float) {
        if (pull.floatValue == 0f && leftoverVelocity == 0f) return
        val velocity = leftoverVelocity.coerceIn(-maxBounceVelocity, maxBounceVelocity)
        animate(
            initialValue = pull.floatValue,
            targetValue = 0f,
            initialVelocity = velocity,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = if (abs(velocity) > highVelocityThreshold) {
                    fastBounceStiffness
                } else {
                    normalBounceStiffness
                },
            ),
        ) { value, _ -> pull.floatValue = value }
    }

    override val node: DelegatableNode = IosOverscrollNode(
        offsetX = { rubberBand(rawPullX.floatValue, containerWidthPx) },
        offsetY = { overscrollTranslation(rawPullY.floatValue, containerHeightPx) },
        onMeasured = { width, height, horizontal ->
            containerWidthPx = width
            containerHeightPx = height
            horizontalOnly = horizontal
        },
    )
}

private class IosOverscrollNode(
    private val offsetX: () -> Float,
    private val offsetY: () -> Float,
    private val onMeasured: (Float, Float, Boolean) -> Unit,
) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        val width = (if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width).toFloat()
        val height = (if (constraints.hasBoundedHeight) constraints.maxHeight else placeable.height).toFloat()
        onMeasured(
            width,
            height,
            isHorizontalScrollContainer(
                placeableWidth = placeable.width,
                placeableHeight = placeable.height,
                maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width,
                maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight else placeable.height,
                widthBounded = constraints.hasBoundedWidth,
                heightBounded = constraints.hasBoundedHeight,
            ),
        )
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                translationX = offsetX()
                translationY = offsetY()
            }
        }
    }
}

private class IosOverscrollFactory(
    private val density: Density,
    private val scope: CoroutineScope,
) : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = IosOverscrollEffect(scope)

    override fun equals(other: Any?): Boolean =
        other is IosOverscrollFactory && other.density == density && other.scope === scope

    override fun hashCode(): Int = 31 * density.hashCode() + scope.hashCode()
}

/** Provides iOS-style rubber-band overscroll to every descendant scroll container. */
@Composable
fun rememberIosOverscrollFactory(): OverscrollFactory {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    return remember(density, scope) { IosOverscrollFactory(density, scope) }
}
