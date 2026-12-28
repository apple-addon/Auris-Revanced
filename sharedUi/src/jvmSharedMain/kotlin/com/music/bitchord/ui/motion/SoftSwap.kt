package com.music.bitchord.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.music.bitchord.data.settings.MotionMode

/** Dimmed, not gone: where only the words and numbers change, an empty page between them was a blink (2026-12-29). */
private const val LEAST = 0.18f

/** What a page shows while it goes from one content to another: see [rememberSoftSwap]. */
@Stable
class SoftSwap<T> internal constructor(first: T, internal var kind: Any?) {
    var value by mutableStateOf(first)
        internal set
    internal val strength = Animatable(1f)

    /** For whatever shows [value]. */
    fun Modifier.swapped(): Modifier = graphicsLayer { alpha = strength.value }
}

/**
 * [latest], but when it is of another [kind] than what stands there (another year of the same page) the old is dimmed and the
 * new comes up in its place. The same kind with newer numbers is simply shown. For lists, in which an `AnimatedContent` round the
 * rows would build two of them at once.
 */
@Composable
fun <T> rememberSoftSwap(latest: T, kind: Any?): SoftSwap<T> {
    val swap = remember { SoftSwap(latest, kind) }
    val mode = rememberMotionMode()
    val newest by rememberUpdatedState(latest)
    if (swap.kind == kind && swap.value != latest) swap.value = latest
    LaunchedEffect(kind) {
        if (swap.kind != kind && swap.kind != null && mode != MotionMode.OFF) swap.strength.animateTo(LEAST, tween(70))
        swap.kind = kind
        swap.value = newest
        if (swap.strength.value < 1f) swap.strength.animateTo(1f, tween(200, easing = LinearOutSlowInEasing))
    }
    return swap
}
