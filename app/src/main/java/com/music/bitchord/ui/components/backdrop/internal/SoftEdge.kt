package com.music.bitchord.ui.components.backdrop.internal

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawOutline
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Soft edges without a mask filter while the glass changes its size.
 *
 * Android keeps the blurred copy a mask filter makes, one for every size it has seen. The folding bar has a new
 * size on every frame, so each fold left about 40 of them in graphics memory: 740 MB on the POCO after an
 * evening (F-11 in docs/ANIMATION_BLUEPRINT.md).
 */

/** The spread of the blur Android makes of [radius]. */
internal fun blurSigma(radius: Float): Float = if (radius > 0f) 0.57735f * radius + 0.5f else 0f

private const val ROOT_TWO_PI = 2.5066283f

/** How much of a normal curve lies below [x] (Abramowitz and Stegun 26.2.17, error under 1e-7). */
internal fun belowNormal(x: Float): Float {
    if (x < 0f) return 1f - belowNormal(-x)
    val t = 1f / (1f + 0.2316419f * x)
    val tail = t * (0.31938153f + t * (-0.35656378f + t * (1.7814779f + t * (-1.8212559f + t * 1.3302744f))))
    return 1f - exp(-x * x / 2f) / ROOT_TWO_PI * tail
}

/** How strong a line of [halfWidth] is at [distance] from its middle once blurred by [sigma]. */
internal fun blurredLine(distance: Float, halfWidth: Float, sigma: Float): Float =
    belowNormal((halfWidth - distance) / sigma) - belowNormal((-halfWidth - distance) / sigma)

internal class SoftLine(val halfWidth: Float, val weight: Float)

/**
 * Sharp lines over each other, one pixel apart, whose [SoftLine.weight]s add up to a line of [halfWidth] blurred
 * by [sigma]. A pixel between two of them gets the value between, so no steps show.
 */
internal fun softLines(halfWidth: Float, sigma: Float): List<SoftLine> {
    if (halfWidth <= 0f) return emptyList()
    if (sigma <= 0f) return listOf(SoftLine(halfWidth, 1f))
    val reach = halfWidth + 2.5f * sigma
    val count = ceil(reach).toInt().coerceIn(1, 16)
    val step = reach / count
    var before = 0f
    return List(count) { i ->
        val edge = reach - i * step
        val here = blurredLine(edge - step / 2f, halfWidth, sigma)
        SoftLine(edge, here - before).also { before = here }
    }
}

/** The blurred shape of a shadow, small; [margin] is its soft border, in the shape's own pixels. */
internal class ShadowPicture(val image: ImageBitmap, val shape: Size, val margin: Float)

/**
 * Small pictures of blurred shapes, for a few fixed sizes, stretched to the size that is wanted. A shadow is so
 * soft that a tenth of its pixels already holds all of it.
 */
internal object ShadowPictures {
    private const val KEPT = 64
    private val kept = object : LinkedHashMap<Pair<Outline, Float>, ShadowPicture>(KEPT, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<Outline, Float>, ShadowPicture>) = size > KEPT
    }

    /** The nearest size there is a picture for, half a spread apart. */
    fun fixedSize(size: Size, sigma: Float): Size {
        val step = (sigma / 2f).coerceAtLeast(1f)
        fun near(x: Float) = (x / step).roundToInt().coerceAtLeast(1) * step
        return Size(near(size.width), near(size.height))
    }

    fun of(size: Size, sigma: Float, outlineOf: (Size) -> Outline): ShadowPicture {
        val shape = fixedSize(size, sigma)
        val outline = outlineOf(shape)
        return kept.getOrPut(outline to sigma) { draw(outline, shape, sigma) }
    }

    private fun draw(outline: Outline, shape: Size, sigma: Float): ShadowPicture {
        // Small enough that the blur is about four of its pixels wide.
        val shrink = (sigma / 4f).coerceAtLeast(1f)
        val margin = 3f * sigma
        val width = ceil((shape.width + 2f * margin) / shrink).toInt()
        val height = ceil((shape.height + 2f * margin) / shrink).toInt()
        val image = ImageBitmap(width, height, ImageBitmapConfig.Alpha8)
        val canvas = Canvas(image)
        canvas.scale(width / (shape.width + 2f * margin), height / (shape.height + 2f * margin))
        canvas.translate(margin, margin)
        // The blur's radius grows and shrinks with the canvas; the half pixel in blurSigma does not.
        canvas.drawOutline(outline, Paint().apply { blur((sigma - 0.5f * shrink).coerceAtLeast(0f) / 0.57735f) })
        return ShadowPicture(image, shape, margin)
    }
}
