package com.music.bitchord.ui.components

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp
import com.music.bitchord.data.settings.MotionMode
import com.music.bitchord.ui.motion.MotionSpec
import com.music.bitchord.ui.motion.rememberMotionMode

/** Where the choices of one row stand; see [slidingPill]. */
@Stable
class PillPlaces {
    internal var row: LayoutCoordinates? = null
    internal val at = mutableStateMapOf<Int, Rect>()
}

/** One choice of the row, the [index]th. It draws its words and nothing under them. */
fun Modifier.pillPlace(places: PillPlaces, index: Int): Modifier = onPlaced { choice ->
    val row = places.row?.takeIf { it.isAttached } ?: return@onPlaced
    places.at[index] = row.localBoundingBoxOf(choice, clipBounds = false)
}

/**
 * The one pill of a row of choices: it glides from the old choice to the new one, and the words are of [words]' colour
 * exactly where it is. Two pills that faded, one out and one in, left the words white on white half way (2026-12-29).
 */
@Composable
fun Modifier.slidingPill(places: PillPlaces, selected: Int, pill: Color, words: Color, corner: Dp): Modifier {
    val at = glides(selected)
    return onPlaced { places.row = it }.drawWithContent {
        // Nothing is chosen: a mix of one's own stood there as "Light" (2026-12-30).
        val rect = if (selected < 0) null else pillAt(at.value, places.at)
        if (rect == null) {
            drawContent()
            return@drawWithContent
        }
        val shape = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(corner.toPx()))) }
        clipPath(shape, ClipOp.Difference) { this@drawWithContent.drawContent() }
        drawPath(shape, pill)
        clipPath(shape) {
            drawIntoCanvas { canvas ->
                canvas.saveLayer(rect, Paint())
                this@drawWithContent.drawContent()
                drawRect(words, rect.topLeft, rect.size, blendMode = BlendMode.SrcIn)
                canvas.restore()
            }
        }
    }
}

/** The same for a row of tabs with a line of [height] under the open one. */
@Composable
fun Modifier.slidingLine(places: PillPlaces, selected: Int, line: Color, height: Dp): Modifier {
    val at = glides(selected)
    return onPlaced { places.row = it }.drawWithContent {
        drawContent()
        val rect = pillAt(at.value, places.at) ?: return@drawWithContent
        drawRect(line, Offset(rect.left, rect.bottom - height.toPx()), Size(rect.width, height.toPx()))
    }
}

@Composable
private fun glides(selected: Int): Animatable<Float, AnimationVector1D> {
    val mode = rememberMotionMode()
    val at = remember { Animatable(selected.toFloat()) }
    LaunchedEffect(selected, mode) {
        if (mode == MotionMode.OFF) at.snapTo(selected.toFloat()) else at.animateTo(selected.toFloat(), MotionSpec.snappy(mode, 0.001f))
    }
    return at
}

/** The pill at [at] among the choices: 1 is on the second one, 1.5 half way between it and the third. */
internal fun pillAt(at: Float, places: Map<Int, Rect>): Rect? {
    val first = kotlin.math.floor(at).toInt()
    val from = places[first] ?: places[first + 1] ?: return null
    val to = places[first + 1] ?: from
    val t = at - first
    return Rect(lerp(from.left, to.left, t), lerp(from.top, to.top, t), lerp(from.right, to.right, t), lerp(from.bottom, to.bottom, t))
}
