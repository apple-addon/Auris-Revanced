package com.music.bitchord.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex

/**
 * The scrim across the top of the portrait player.
 *
 * The down chevron and the "Playing from…" caption that used to live here are
 * gone: the player is closed by dragging it down, and the source is already
 * named by the queue and the track menu. What remains is the shade that keeps
 * the status icons readable over a bright sleeve, and the strip's own place
 * above the artwork.
 */
@Composable
internal fun PlayerTopStrip(
    height: Dp,
    statusBarTop: Dp,
    playerHeight: () -> Int,
) {
    // The top of the screen is always shaded, whatever the cover: 40% black
    // at the very top, gone by 14% of the screen. It is the same treatment on
    // every cover, so the player does not flicker brighter when the album
    // changes.
    val topScrimBrush = remember {
        Brush.verticalGradient(
            0f to Color.Black.copy(alpha = TOP_SCRIM_ALPHA),
            1f to Color.Transparent,
        )
    }

    Box(
        modifier = Modifier
            .zIndex(1f)
            .fillMaxWidth()
            .height(height)
            .drawBehind {
                // Translated rather than offset: the gradient is laid out
                // from the canvas origin, not from the rect's. It runs past
                // this strip to 14% of the player, over the top of the
                // artwork, which is what the system icons sit on.
                val above = statusBarTop.toPx()
                val scrimHeight = playerHeight()
                    .takeIf { it > 0 }
                    ?.let { it * TOP_SCRIM_FRACTION }
                    ?: (size.height + above)
                translate(top = -above) {
                    drawRect(
                        brush = topScrimBrush,
                        size = Size(size.width, scrimHeight),
                    )
                }
            },
    )
}
