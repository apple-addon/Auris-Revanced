package com.music.bitchord.ui.components

import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/**
 * The strip the tab bar alone needs, above the gesture inset. Generous on
 * purpose: the ramp below spends most of its run at an alpha too low to see,
 * and that long invisible lead-in is what hides where the layer begins.
 */
private val FADE_HEIGHT = 180.dp

/**
 * Taller once the mini player is stacked on top of the tab bar — by the 56dp
 * the pill-shaped bar now stands, plus the 8dp gap above it and the run the
 * ramp wants over both.
 */
private val FADE_HEIGHT_WITH_MINI_PLAYER = 254.dp

/**
 * How many colour stops the ramp is cut into.
 *
 * A two-stop gradient is interpolated linearly in the shader, which is both the
 * wrong curve and — across a strip this tall in a near-flat colour — enough of
 * a straight line through the low alphas to band visibly on an 8-bit display.
 * Sampling the curve at intervals hands the shader short spans to interpolate
 * across instead, and the banding goes with them.
 */

/**
 * The floor the floating bars sit on: the page's own colour, faded in from
 * nothing at the top to solid at the very bottom.
 *
 * Flat colour rather than glass, deliberately. A blur here has to sample the
 * feed scrolling under it, and what it costs is paid on every frame of that
 * scroll; a gradient costs one shader over a fixed rect. The bars themselves
 * still carry glass, so the frosted look survives where it is actually read —
 * on the pill and the mini player, against a floor that is only ever a wash of
 * the colour already behind them.
 *
 * The ramp is the feathering. The top edge is fully transparent, which is what
 * keeps the strip from reading as a rectangle stuck over the feed, and the side
 * edges run to the screen edges, so they have no seam of their own to soften.
 *
 * Unlike the blur it replaced, this stays on under Reduce dynamic blur: it is
 * not a blur, it costs nothing to leave in, and with the bars filled solid it
 * is the only thing keeping content from running out from under them.
 */
@Composable
fun BottomFadeScrim(
    modifier: Modifier = Modifier,
    withMiniPlayer: Boolean = false,
    /**
     * The colour to fade in — whatever the page is painting at the foot of the
     * screen. The theme's background on a tab, and on a detail page the tint
     * its wash has settled into down here rather than the wash itself.
     */
    pageColor: Color = MaterialTheme.colorScheme.background,
    /**
     * The page's colour this frame, read while drawing — a page mid-fade is
     * followed without recomposing anything. Null falls back to [pageColor].
     */
    livePageColor: () -> Color? = { null },
) {
    // The gesture bar sits below the tab pill and wants covering too, so it is
    // added on rather than being part of the fade's own run.
    val inset = floatingBarInsets.asPaddingValues().calculateBottomPadding()
    val height by animateDpAsState(
        targetValue = inset + if (withMiniPlayer) FADE_HEIGHT_WITH_MINI_PLAYER else FADE_HEIGHT,
        // Matches the beat the mini player takes to appear, so the floor grows
        // with it instead of snapping ahead of it.
        animationSpec = tween(220),
        label = "bottomScrimHeight",
    )

    // A cubic ease-in rather than a straight ramp: the alpha then holds under
    // a few percent for the first half of the strip, which is what stops the
    // eye from finding the line where the layer starts.
    // The ramp lives in an alpha-only bitmap, drawn in the page's colour.
    // Its alpha carries a little random noise: where the strip lies over the
    // same colour (a page's own fill) blending a colour with itself shows
    // nothing at all, and where it lies over something else (black over the
    // grey cards in Settings) the noise breaks up the 8-bit steps that would
    // otherwise show as bands. Platform dithering is not used: its ordered
    // pattern drew faint lines even over a flat page.
    val ramp = remember { RampCache() }
    val paint = remember { android.graphics.Paint() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .drawBehind {
                val h = size.height.toInt()
                if (h <= 0) return@drawBehind
                val shader = ramp.shaderFor(h)
                val colour = livePageColor() ?: pageColor
                paint.shader = shader
                paint.color = colour.copy(alpha = 1f).toArgb()
                paint.alpha = (colour.alpha * 255).toInt()
                drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
            },
    )
}

/** The noisy ramp, rebuilt only when the strip's height in pixels changes. */
private class RampCache {
    private var height = -1
    private var shader: android.graphics.BitmapShader? = null

    fun shaderFor(h: Int): android.graphics.BitmapShader {
        shader?.takeIf { height == h }?.let { return it }
        val width = 128
        val bitmap = android.graphics.Bitmap.createBitmap(width, h, android.graphics.Bitmap.Config.ALPHA_8)
        val random = java.util.Random(7)
        val pixels = ByteArray(width * h)
        for (y in 0 until h) {
            // A cubic ease-in: the alpha holds under a few percent for the
            // first half of the strip, which hides where the layer starts.
            val base = EaseInCubic.transform(y / (h - 1f).coerceAtLeast(1f)) * 255f
            for (x in 0 until width) {
                // Triangular noise of about ±3 alpha steps, fading out at
                // the ends so the strip still starts at 0 and ends at 255.
                val noise = (random.nextFloat() - random.nextFloat()) * 3f * minOf(1f, base / 6f, (255f - base) / 6f)
                pixels[y * width + x] = (base + noise + 0.5f).toInt().coerceIn(0, 255).toByte()
            }
        }
        bitmap.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(pixels))
        height = h
        return android.graphics.BitmapShader(
            bitmap,
            android.graphics.Shader.TileMode.REPEAT,
            android.graphics.Shader.TileMode.CLAMP,
        ).also { shader = it }
    }
}

/**
 * How far above the floating bars the page stops taking touches. A tap that
 * just misses the top of the mini player belongs to it, not to whatever row
 * the feed happens to have scrolled under there.
 */
private val TAP_GUARD_MARGIN = 8.dp

/**
 * A dead strip across the foot of the screen, as tall as the floating bars
 * plus [TAP_GUARD_MARGIN], so a thumb that misses a tab or the mini player
 * lands on nothing rather than on a song or an album passing under the bars —
 * which played it, or opened it, out of a tap meant for the bar.
 *
 * Drawn after the page and before the bars, so the bars still take their own
 * touches and the page gets none here. As wide as the bars, gaps included: the space
 * beside the pill and between the bars is where a near miss lands. No wider: on a phone
 * held sideways the bars are a pill in the middle, and with the whole strip caught the
 * lower two fifths of every page neither scrolled nor took a tap (2026-12-25). Scrolls
 * started on the strip are swallowed too — the page scrolls from anywhere
 * above it — which is how a tab bar behaves on iOS as well.
 *
 * Only the bottom: the fade at the top, over the status bar, guards nothing.
 *
 * [barsHeight] is read in layout only. The glass bar changes height on every
 * frame of its fold, and read in composition that would recompose the whole
 * app root along with it.
 */
@Composable
internal fun FloatingBarsTapGuard(
    barsHeight: () -> Int,
    modifier: Modifier = Modifier,
    barsWidth: androidx.compose.ui.unit.Dp = FLOATING_BAR_MAX_WIDTH,
    /** On a big screen the bars do not stand in the middle together: what they take, and the air behind them. Read in layout. */
    places: (() -> com.music.bitchord.ui.bigscreen.BarsGuard?)? = null,
) {
    Box(
        modifier = modifier
            .layout { measurable, constraints ->
                val bars = barsHeight()
                val height = if (bars <= 0) 0 else (bars + TAP_GUARD_MARGIN.roundToPx())
                val at = places?.invoke()
                val placeable = measurable.measure(
                    Constraints.fixed(
                        width = tapGuardWidth(constraints.maxWidth, (at?.width ?: (barsWidth + TAP_GUARD_MARGIN * 2)).roundToPx()),
                        height = height.coerceAtMost(constraints.maxHeight),
                    ),
                )
                if (at == null) layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                else layout(constraints.maxWidth, placeable.height) {
                    placeable.placeRelative((constraints.maxWidth - placeable.width - at.toEnd.roundToPx()).coerceAtLeast(0), 0)
                }
            }
            .pointerInput(Unit) {
                // Being hit at all is what keeps the page underneath from
                // being hit. Consumed as well, so nothing above it in the tree
                // reads a tap out of it either.
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
    )
}

/** The guard's width: the screen's in portrait, the bars' and a margin sideways. */
internal fun tapGuardWidth(screen: Int, bars: Int): Int = minOf(screen, bars)
