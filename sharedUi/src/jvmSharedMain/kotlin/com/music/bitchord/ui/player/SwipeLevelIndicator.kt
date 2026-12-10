package com.music.bitchord.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class SwipeLevelKind { BRIGHTNESS, VOLUME }

/**
 * The pill shown top-centre while a swipe changes brightness or volume: an
 * icon, a thin bar and the value. Brightness reads as a percentage and its
 * sun fills like a pie with the level (empty at 0 %); volume reads as the
 * system's own step when [steps] is known, and its speaker gains waves.
 */
@Composable
fun SwipeLevelIndicator(
    kind: SwipeLevelKind,
    level: Float,
    modifier: Modifier = Modifier,
    steps: Int = 0,
) {
    val value = level.coerceIn(0f, 1f)
    val label = when {
        kind == SwipeLevelKind.VOLUME && steps > 0 -> (value * steps).roundToInt().toString()
        else -> "${(value * 100).roundToInt()}%"
    }
    Row(
        modifier
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .background(Color(0xE6464B51))
            .padding(start = 14.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(18.dp)) {
            if (kind == SwipeLevelKind.BRIGHTNESS) drawSun(value) else drawSpeaker(value)
        }
        Spacer(Modifier.width(14.dp))
        Box(
            Modifier
                .width(92.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.32f)),
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(value).background(Color.White))
        }
        Text(
            label,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(44.dp),
        )
    }
}

private val INK = Color.White

/** A sun: eight-pointed outline round a ring whose inside fills with [level]. */
private fun DrawScope.drawSun(level: Float) {
    val c = center
    val outer = size.minDimension / 2f
    val inner = outer * 0.74f
    val stroke = outer * 0.13f
    val star = Path()
    for (i in 0 until 16) {
        val r = if (i % 2 == 0) outer - stroke / 2 else inner
        val a = i * PI / 8 - PI / 2
        val p = Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat())
        if (i == 0) star.moveTo(p.x, p.y) else star.lineTo(p.x, p.y)
    }
    star.close()
    drawPath(star, INK, style = Stroke(width = stroke, join = StrokeJoin.Round))
    val ring = outer * 0.42f
    drawCircle(INK, radius = ring, center = c, style = Stroke(width = stroke))
    if (level > 0.005f) {
        val r = ring - stroke * 0.25f
        drawArc(
            INK,
            startAngle = -90f,
            sweepAngle = 360f * level,
            useCenter = true,
            topLeft = Offset(c.x - r, c.y - r),
            size = Size(r * 2, r * 2),
        )
    }
}

/** A speaker; muted at 0, then one and two waves as the level rises. */
private fun DrawScope.drawSpeaker(level: Float) {
    val w = size.width
    val h = size.height
    val stroke = w * 0.1f
    val body = Path().apply {
        moveTo(w * 0.12f, h * 0.38f)
        lineTo(w * 0.3f, h * 0.38f)
        lineTo(w * 0.52f, h * 0.18f)
        lineTo(w * 0.52f, h * 0.82f)
        lineTo(w * 0.3f, h * 0.62f)
        lineTo(w * 0.12f, h * 0.62f)
        close()
    }
    drawPath(body, INK, style = Stroke(width = stroke, join = StrokeJoin.Round))
    when {
        level <= 0.005f -> {
            drawLine(INK, Offset(w * 0.66f, h * 0.38f), Offset(w * 0.9f, h * 0.62f), stroke, StrokeCap.Round)
            drawLine(INK, Offset(w * 0.9f, h * 0.38f), Offset(w * 0.66f, h * 0.62f), stroke, StrokeCap.Round)
        }
        else -> {
            val waves = when {
                level < 0.34f -> 0
                level < 0.67f -> 1
                else -> 2
            }
            for (i in 1..waves) {
                val r = w * (0.14f + 0.16f * i)
                drawArc(
                    INK,
                    startAngle = -45f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(w * 0.5f - r, h / 2 - r),
                    size = Size(r * 2, r * 2),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
    }
}

/**
 * A vertical swipe that starts within [edge] of the left or right side sets a
 * level: up is more, and 60 % of the height goes from end to end.
 *
 * Read on the Initial pass and consumed only once it is plainly a vertical
 * swipe, so taps, horizontal drags and swipes that start elsewhere reach the
 * content below exactly as before.
 */
fun Modifier.edgeLevelSwipe(
    edge: Dp,
    enabled: () -> Boolean = { true },
    start: () -> Float,
    onLevel: (Float) -> Unit,
    onEnd: () -> Unit,
): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!enabled()) return@awaitEachGesture
        val edgePx = edge.toPx()
        if (down.position.x > edgePx && down.position.x < size.width - edgePx) return@awaitEachGesture
        val slop = viewConfiguration.touchSlop
        val startLevel = start()
        var active = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            val dx = change.position.x - down.position.x
            val dy = change.position.y - down.position.y
            if (!active) {
                if (abs(dx) > slop && abs(dx) >= abs(dy)) break
                if (abs(dy) > slop && abs(dy) > abs(dx) * 1.2f) active = true else continue
            }
            change.consume()
            onLevel((startLevel - dy / (size.height * 0.6f)).coerceIn(0f, 1f))
        }
        if (active) onEnd()
    }
}
