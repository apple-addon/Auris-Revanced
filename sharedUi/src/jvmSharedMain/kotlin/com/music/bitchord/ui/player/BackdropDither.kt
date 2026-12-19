package com.music.bitchord.ui.player

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.random.Random

/**
 * Breaks up the 8-bit steps a small blurred texture shows when it is
 * stretched across a whole screen.
 *
 * Apple draws its backdrop with a dithering Paint (`new Paint(7)`: the
 * DITHER flag is set); Compose's drawImage has no such flag. The same
 * effect here: a fixed tile of noise at ±2 levels in 255, white or black
 * at 2/255 alpha, so a smooth gradient's bands become grain the eye
 * averages away. The colour is not changed: the mean shift is under one
 * level. One tiled rect per frame.
 */
private const val TILE = 64
private const val LEVEL = 2f / 255f

private val ditherTile: ImageBitmap by lazy {
    val image = ImageBitmap(TILE, TILE)
    val canvas = Canvas(image)
    val paint = Paint().apply {
        isAntiAlias = false
        blendMode = BlendMode.Src
    }
    val white = Color.White.copy(alpha = LEVEL)
    val black = Color.Black.copy(alpha = LEVEL)
    // Fixed seed: the same grain on every launch, never a shimmer.
    val random = Random(0x5EED)
    for (y in 0 until TILE) {
        for (x in 0 until TILE) {
            paint.color = if (random.nextBoolean()) white else black
            canvas.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, paint)
        }
    }
    image
}

private val ditherBrush: ShaderBrush by lazy {
    ShaderBrush(ImageShader(ditherTile, TileMode.Repeated, TileMode.Repeated))
}

/** Over a backdrop that is already drawn; [alpha] follows the backdrop's own. */
internal fun DrawScope.drawBackdropDither(alpha: Float = 1f) {
    if (alpha <= 0.01f) return
    drawRect(ditherBrush, Offset.Zero, Size(size.width, size.height), alpha = alpha)
}
