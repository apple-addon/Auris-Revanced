package com.music.bitchord.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.MotionMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** The plan's time wherever it is shown: the member's own line of sound, full as far as there are days [left], from the side one reads from. */
@Composable
internal fun PlanWave(left: Float, ink: Color, modifier: Modifier = Modifier, height: Dp = 24.dp) {
    val session by AppAuth.session.collectAsStateWithLifecycle()
    val heights = remember(session?.subject) { waveOf(session?.subject.hashCode()) }
    val motion by AppSettings.effectiveMotionMode.collectAsStateWithLifecycle()
    // It comes up once after a start of the app.
    val risen = remember { Animatable(if (motion == MotionMode.OFF || waveShown) 1f else 0f) }
    LaunchedEffect(Unit) {
        waveShown = true
        risen.animateTo(1f, tween(720, easing = FastOutSlowInEasing))
    }
    Canvas(modifier.fillMaxWidth().height(height).clearAndSetSemantics {}) {
        val thick = 2.6.dp.toPx()
        val count = ((size.width - thick) / 5.2.dp.toPx()).toInt().coerceAtLeast(2)
        val step = (size.width - thick) / (count - 1)
        val full = left * count
        for (i in 0 until count) {
            val up = (risen.value * 1.7f - 0.7f * i / count).coerceIn(0f, 1f)
            val tall = (size.height - thick) * heights[i % heights.size] * up / 2
            val at = thick / 2 + step * i
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - at else at
            drawLine(
                color = if (i < full) ink else ink.copy(alpha = 0.26f),
                start = Offset(x, size.height / 2 - tall), end = Offset(x, size.height / 2 + tall),
                strokeWidth = thick, cap = StrokeCap.Round,
            )
        }
    }
}

private var waveShown = false

/** A line of sound out of a number: the same for the same number, with the swell and the rests of a song. */
internal fun waveOf(seed: Int, count: Int = 180): FloatArray {
    val chance = Random(seed)
    val slow = 0.09 + chance.nextDouble() * 0.05
    val quick = 0.41 + chance.nextDouble() * 0.23
    val turn = chance.nextDouble() * 2 * PI
    return FloatArray(count) { i ->
        val swell = 0.45 + 0.55 * abs(sin(i * slow + turn))
        val beat = 0.55 + 0.45 * abs(sin(i * quick))
        (swell * beat * (0.62 + 0.38 * chance.nextDouble())).toFloat().coerceIn(0.14f, 1f)
    }
}
