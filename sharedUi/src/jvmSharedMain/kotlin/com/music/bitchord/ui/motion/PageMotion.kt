package com.music.bitchord.ui.motion

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.music.bitchord.data.settings.MotionMode
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How much a page change may cost: see [resolvePageTier]. */
enum class PageTier {
    /** Full motion on a screen faster than 60 Hz: both pages move, corners, a shade. */
    FLAGSHIP,

    /** Everything else: one moving page, quicker, and no spare buffer for the fade. */
    BUDGET,
}

/** [fastestHz] is the fastest the screen can do, not what it runs at now: a resting screen idles at 60. */
fun resolvePageTier(mode: MotionMode, fastestHz: Float): PageTier =
    if (mode == MotionMode.FULL && fastestHz > 61f) PageTier.FLAGSHIP else PageTier.BUDGET

/** The device's tier, provided at the app's root. */
val LocalPageTier = staticCompositionLocalOf { PageTier.BUDGET }

/**
 * Pages open with depth rather than from the side ("A Zoom", chosen 2026-12-24): the new page
 * grows to full size as it dissolves in, and the one behind steps back into shade. Back runs the
 * same way in reverse.
 *
 * One number says where a page stands, its *place*: 0 is on screen, 1 is closed in front of the
 * screen (not opened yet, or gone back), -1 is behind another page. Position, size and strength are
 * all worked out from it, so Back can turn a page round anywhere and keep its speed.
 */
object PageZoom {
    /** From here on an opening page is there to be touched. */
    private const val SOLID_AT = 0.35f

    /** A tap this early in a page's opening was meant for the page before it. */
    internal const val TAPS_FROM = 0.03f

    /**
     * Whether a finger goes through a page at [place]. One that leaves lets everything through from the first
     * moment: it stays on top until its movement ends, long after the eye has lost it, and it took every tap in
     * that time. Back from an album and a quick tap on a playlist played the album's song (2026-12-24).
     */
    fun letsThrough(place: Float, leaving: Boolean): Boolean =
        if (leaving) abs(place) < 1f else place > SOLID_AT

    private const val OVER_FROM = 0.92f
    private const val OVER_FROM_BUDGET = 0.96f
    private const val UNDER_TO = 0.96f
    private const val SHADE_DARK = 0.45f
    private const val SHADE_LIGHT = 0.20f

    /** A page's corners as it opens, and under a Back swipe; hidden by the screen's own at rest. */
    internal const val OPEN_CORNER = 28f
    internal const val PULL_CORNER = 32f
    internal const val PULL_SHRINK = 0.1f

    /** Close enough to stop: a tenth of a pixel of size on the largest phone. */
    const val AT_REST = 0.002f

    private fun stiffness(responseSeconds: Float): Float {
        val omega = (2.0 * kotlin.math.PI / responseSeconds).toFloat()
        return omega * omega
    }

    /** The bare spring. For a movement turned round half way, whose pages are built already. */
    fun spring(mode: MotionMode, tier: PageTier): FiniteAnimationSpec<Float> = MotionSpec.spring(
        mode,
        stiffness = if (tier == PageTier.FLAGSHIP) FLAGSHIP_STIFFNESS else BUDGET_STIFFNESS,
        dampingRatio = 1f,
        visibilityThreshold = AT_REST,
    )

    /** The spring, held back by a slow frame (a page's first one) instead of leaping over it. */
    fun opening(mode: MotionMode, tier: PageTier): FiniteAnimationSpec<Float> =
        frameSafe(spring(mode, tier), if (tier == PageTier.FLAGSHIP) FLAGSHIP_STEP else BUDGET_STEP)

    /** The most a page moves on in one frame: a little over one frame of the slowest screen in its tier (90 and 60 Hz). */
    private const val FLAGSHIP_STEP = 12_000_000L
    private const val BUDGET_STEP = 17_000_000L

    private val FLAGSHIP_STIFFNESS = stiffness(0.36f)
    private val BUDGET_STIFFNESS = stiffness(0.26f)

    /** How solid a page is, [open] from 0 to 1. Solid early, so two pages are only seen together for a few frames. */
    fun strength(open: Float, tier: PageTier): Float =
        if (tier == PageTier.FLAGSHIP) ramp(open, 0.10f, 0.40f) else ramp(open, 0.05f, 0.50f)

    /** The size of a page at [place]. */
    fun scale(place: Float, tier: PageTier): Float = when {
        place > 0f -> 1f - (1f - if (tier == PageTier.FLAGSHIP) OVER_FROM else OVER_FROM_BUDGET) * place
        tier == PageTier.FLAGSHIP -> 1f + (1f - UNDER_TO) * place
        else -> 1f
    }

    /** How dark a page behind another gets. The budget tier leaves it alone. */
    fun shade(place: Float, tier: PageTier, light: Boolean): Float =
        if (place >= 0f || tier != PageTier.FLAGSHIP) 0f
        else (if (light) SHADE_LIGHT else SHADE_DARK) * ramp(-place, 0f, 0.6f)

    private fun ramp(value: Float, from: Float, to: Float): Float = ((value - from) / (to - from)).coerceIn(0f, 1f)
}

/** An offset between two places, one of which may be put [AWAY] for the fingers: as it is drawn. */
fun Offset.asDrawn(): Offset = when {
    x > AWAY / 2 -> Offset(x - AWAY, y)
    x < -AWAY / 2 -> Offset(x + AWAY, y)
    else -> this
}

/** How far away a page is put for the fingers. A power of two, so that drawing it back loses nothing. */
internal const val AWAY = 16_384f

/**
 * Lets touches through to what lies behind while [through] says so. Nothing moves on the screen: for the
 * fingers it is far off, and it is drawn back where it was.
 */
fun Modifier.letsTouchesThrough(through: () -> Boolean): Modifier = this
    .drawWithContent {
        if (through()) {
            translate(left = -AWAY) { this@drawWithContent.drawContent() }
        } else {
            drawContent()
        }
    }
    .graphicsLayer { translationX = if (through()) AWAY else 0f }

/**
 * Ignores a tap that lands while a page is still opening: the second tap of a double tap on a card
 * played the song that had just appeared under it. A drag that starts then is a drag.
 */
fun Modifier.ignoresEarlyTaps(place: () -> Float): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (place() <= PageZoom.TAPS_FROM) return@awaitEachGesture
        var far = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) far = true
            if (!far && change.changedToUp()) change.consume()
        } while (change.pressed)
    }
}

/**
 * Draws a page where [place] says it stands. [pull] is a Back swipe that has it by the edge, 0 to 1.
 * Read in the layer only: nothing recomposes, is laid out or is drawn again while a page moves.
 *
 * A moving page is a picture of itself: painted once, and only what changes on it is painted again. Without
 * that, two whole pages were painted in every frame at each new size (POCO, 2026-12-23: graphics time for an
 * album opening 4 ms before the zoom, 8 with it). The S22 gains most: 11 late frames an opening with the
 * strength put into each thing drawn instead, 6 with the picture. At rest there is none, and none of its memory.
 */
fun Modifier.pageZoom(
    tier: PageTier,
    pull: () -> Float = { 0f },
    /** Whether the page in front is being pulled away, so that this one shows beside it. */
    uncovered: () -> Boolean = { true },
    /** Whether it is on its way out, to either side. */
    leaving: () -> Boolean = { false },
    place: () -> Float,
): Modifier = letsTouchesThrough { PageZoom.letsThrough(place(), leaving()) }.graphicsLayer {
    val at = place()
    val pulled = pull().coerceIn(0f, 1f)
    if (at == 0f && pulled == 0f) return@graphicsLayer
    // Behind a page that is solid already: the weaker chips are spared drawing the screen twice.
    if (tier == PageTier.BUDGET && at < 0f && PageZoom.strength(-at, tier) >= 1f && !uncovered()) {
        alpha = 0f
        return@graphicsLayer
    }
    val size = PageZoom.scale(at, tier) * (1f - PageZoom.PULL_SHRINK * pulled)
    scaleX = size
    scaleY = size
    compositingStrategy = CompositingStrategy.Offscreen
    if (at > 0f) alpha = PageZoom.strength(1f - at, tier)
    val corner = max(
        if (at > 0f && tier == PageTier.FLAGSHIP) PageZoom.OPEN_CORNER * at else 0f,
        PageZoom.PULL_CORNER * pulled,
    )
    if (corner > 0f) {
        shape = RoundedCornerShape(corner.dp)
        clip = true
    }
}

/** The shade over a page that has gone behind another. A layer of its own, so the page is not drawn again for it. */
@Composable
fun PageShade(tier: PageTier, light: Boolean, modifier: Modifier = Modifier, place: () -> Float) {
    if (tier != PageTier.FLAGSHIP) return
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer { alpha = PageZoom.shade(place(), tier, light) }
            .background(Color.Black),
    )
}

/**
 * The place of a page inside an `AnimatedContent`, which keeps both pages while they move.
 * [back] says which way the change under way goes.
 */
@Composable
fun Transition<EnterExitState>.pagePlace(mode: MotionMode, tier: PageTier, back: () -> Boolean): State<Float> {
    val last = remember { arrayOfNulls<State<Float>>(1) }
    return animateFloat(
        transitionSpec = {
            // Turned round half way, a transition only carries the speed over on a plain spring.
            val moving = Snapshot.withoutReadObservation {
                last[0]?.value?.let { it != 0f && abs(it) != 1f } == true
            }
            if (moving) PageZoom.spring(mode, tier) else PageZoom.opening(mode, tier)
        },
        label = "pagePlace",
    ) { state ->
        when {
            mode == MotionMode.OFF || state == EnterExitState.Visible -> 0f
            state == EnterExitState.PreEnter -> if (back()) -1f else 1f
            else -> if (back()) 1f else -1f
        }
    }.also { last[0] = it }
}

/** Two pages in one `AnimatedContent`: both are kept while they move themselves ([pagePlace]), the one in front on top. */
fun pageStack(back: Boolean): ContentTransform =
    (EnterTransition.None togetherWith ExitTransition.None).apply { targetContentZIndex = if (back) -1f else 1f }

/** Contents that change places inside a page: the old goes, the new comes up, nothing moves. */
fun contentSwap(mode: MotionMode, tier: PageTier): ContentTransform = if (mode == MotionMode.OFF) {
    EnterTransition.None togetherWith ExitTransition.None
} else {
    val out = 60
    fadeIn(tween(if (tier == PageTier.FLAGSHIP) 150 else 90, delayMillis = out)) togetherWith fadeOut(tween(out))
}

/** The place of a page that opens over everything by itself, without an `AnimatedContent`. */
@Stable
class PagePlace(private val scope: CoroutineScope) {
    private val at = Animatable(1f)

    /** See [PageZoom]. Read it in a layer. */
    val value: Float get() = at.value

    /** Moves on from where it is, at the speed it has. [end] runs once it is there, not if it is turned round. */
    fun go(open: Boolean, mode: MotionMode, tier: PageTier, end: () -> Unit = {}): Job {
        // From the scope and not from an effect: an effect started again drops the speed.
        val speed = at.velocity
        return scope.launch {
            at.landOn(if (open) 0f else 1f, PageZoom.opening(mode, tier), PageZoom.AT_REST, speed)
            end()
        }
    }
}

@Composable
fun rememberPagePlace(): PagePlace {
    val scope = rememberCoroutineScope()
    return remember { PagePlace(scope) }
}

/**
 * A page as it stands at rest, for whoever measures something on it while it is still growing or behind
 * another page: a cover flying to its place would land where the smaller page had it.
 */
@Stable
class PageRest {
    /** The page's own box, outside its zoom. */
    var box: LayoutCoordinates? = null

    /** The size it is drawn at now. */
    var scale: () -> Float = { 1f }

    /** Where [found], somewhere on this page, is in the window once the page is full size. */
    fun inWindow(found: LayoutCoordinates): Rect = whereDrawn(found).let { if (it.left > AWAY / 2) it.translate(-AWAY, 0f) else it }

    private fun whereDrawn(found: LayoutCoordinates): Rect {
        val size = found.size.toSize()
        val outer = box?.takeIf { it.isAttached }
        val now = scale()
        if (outer == null || now == 1f || now <= 0f) return Rect(found.positionInWindow(), size)
        val seen = outer.localPositionOf(found, Offset.Zero)
        return Rect(outer.positionInWindow() + atRest(seen, outer.size.toSize(), now), size)
    }
}

/** Undoes a zoom about the middle of a page of [page] size. */
internal fun atRest(seen: Offset, page: Size, scale: Float): Offset {
    val middle = Offset(page.width / 2f, page.height / 2f)
    return middle + (seen - middle) / scale
}

val LocalPageRest = staticCompositionLocalOf<PageRest?> { null }
