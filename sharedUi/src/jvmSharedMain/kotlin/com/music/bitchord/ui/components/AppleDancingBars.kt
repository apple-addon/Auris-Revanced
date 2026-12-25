package com.music.bitchord.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.random.Random

/**
 * Apple Music's now-playing marker, `DancingProgressBar` in Musicify V2:
 * four bars 3dp wide with 1dp between them, in a 16dp box set 2dp above
 * centre. Each rises from 10 % of the box to a random height and back,
 * 270 ms each way on a straight line, then picks a new height — every bar
 * on its own clock. Shown only while the track plays; paused, Apple puts the
 * number (or the plain artwork) back.
 */
@Composable
fun AppleDancingBars(
    color: Color,
    modifier: Modifier = Modifier,
    /** False holds every bar where it is, the way Apple's freeze on pause. */
    playing: Boolean = true,
) {
    val bars = remember { List(4) { Animatable(0.1f) } }
    // Four loops for as long as a playing row is on a page: not under the open
    // player, not on a hidden tab, and not where decoration is off. There the
    // bars stand still at heights of their own, so the row still reads as playing.
    val dancing = playing && com.music.bitchord.ui.motion.rememberDecorativeMotionEnabled()
    bars.forEachIndexed { index, bar ->
        LaunchedEffect(bar, playing, dancing) {
            if (playing && !dancing) bar.snapTo(STILL_BARS[index])
            if (!dancing) return@LaunchedEffect
            while (true) {
                // m16121b / onAnimationRepeat: from the floor to floor + rest * rand.
                val peak = 0.1f + 0.9f * Random.nextFloat()
                bar.animateTo(peak, tween(270, easing = LinearEasing))
                bar.animateTo(0.1f, tween(270, easing = LinearEasing))
            }
        }
    }
    Canvas(modifier.padding(bottom = 2.dp).size(16.dp)) {
        val barWidth = 3.dp.toPx()
        val step = barWidth + 1.dp.toPx()
        bars.forEachIndexed { index, bar ->
            val height = size.height * bar.value
            drawRect(
                color = color,
                topLeft = Offset(index * step, size.height - height),
                size = Size(barWidth, height),
            )
        }
    }
}

private val STILL_BARS = floatArrayOf(0.45f, 0.85f, 0.35f, 0.65f)
