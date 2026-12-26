package com.music.bitchord.ui.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

/**
 * The way out for something raised by a flag. The flag is cleared at once, as it always was, so Back
 * goes on to the next thing without waiting; only the picture stays until it has left.
 */
@Stable
class OverlayPresence internal constructor() {
    /** The flag is down: on its way out. */
    var leaving by mutableStateOf(false)
        internal set
    internal var animated = 0

    /** The window it is raised from: a card there leaves alone what else stands in that window. */
    internal var from: Any? = null
    internal var onGone: () -> Unit = {}
    internal var onCaught: () -> Unit = {}

    /** It has left. */
    fun gone() = onGone()

    /** A finger took hold of it on its way out: it is up again. */
    fun caught() = onCaught()
}

/** Null where nothing waits for a way out: whatever is raised there goes in one frame. */
val LocalOverlayPresence = compositionLocalOf<OverlayPresence?> { null }

/** No way out takes longer than this. */
private const val LEAVE_LIMIT_MS = 1_200L

/** Shows [content] for [value], and for the last one while it leaves. [restore] raises it again if it is caught. */
@Composable
fun <T : Any> KeepWhileLeaving(value: T?, restore: (T) -> Unit = {}, content: @Composable (T) -> Unit) {
    val presence = remember { OverlayPresence() }
    presence.from = currentWindow()
    var kept by remember { mutableStateOf(value) }
    if (value != null) kept = value
    presence.leaving = value == null && kept != null
    val shown = kept ?: return
    val raise by rememberUpdatedState(restore)
    presence.onGone = { if (presence.leaving) kept = null }
    presence.onCaught = { kept?.let { raise(it) } }
    LaunchedEffect(presence.leaving) {
        if (!presence.leaving) return@LaunchedEffect
        if (presence.animated > 0) delay(LEAVE_LIMIT_MS)
        presence.gone()
    }
    CompositionLocalProvider(LocalOverlayPresence provides presence) { content(shown) }
}

/** Tells the [OverlayPresence] around it that this has a way out of its own. */
@Composable
internal fun OverlayPresence?.Animated() {
    DisposableEffect(this) {
        this@Animated?.let { it.animated++ }
        onDispose { this@Animated?.let { it.animated-- } }
    }
}

/**
 * Where this stands in a window of its own, lets touches through that window while [through]: a card on
 * its way out took the next tap, meant for the page under it. The app's own window is left alone, and so is
 * one that stays when the card has gone: the equalizer was dead after its presets closed (2026-12-26).
 */
@Composable
internal fun OverlayPresence?.WindowLetsTouchesThrough(through: Boolean) {
    LetWindowThrough(through && this != null && from !== currentWindow())
}

/** Whatever tells one window from another. */
@Composable
internal expect fun currentWindow(): Any?

/** Takes the window this stands in out of the way of the fingers while [through], and puts it back after. */
@Composable
expect fun LetWindowThrough(through: Boolean)

/** [letsTouchesThrough] from the moment whatever this belongs to is on its way out. */
@Composable
fun Modifier.letsTouchesThroughOnTheWayOut(): Modifier {
    val presence = LocalOverlayPresence.current ?: return this
    return letsTouchesThrough { presence.leaving }
}

/** A card's place as it grows in and goes back out: a page's own numbers, for something smaller. */
@Composable
fun rememberPopMotion(): PagePlace {
    val place = rememberPagePlace()
    val presence = LocalOverlayPresence.current
    val mode = rememberMotionMode()
    val tier = LocalPageTier.current
    presence.Animated()
    val leaving = presence?.leaving == true
    presence.WindowLetsTouchesThrough(leaving)
    LaunchedEffect(leaving) {
        if (leaving) place.go(open = false, mode, tier) { presence?.gone() } else place.go(open = true, mode, tier)
    }
    return place
}

/** Grows a card from 92 % as it fades in. The page around it is left as it is. */
fun Modifier.popZoom(tier: PageTier, place: () -> Float): Modifier = graphicsLayer {
    val at = place().coerceIn(0f, 1f)
    if (at == 0f) return@graphicsLayer
    alpha = ((1f - at) / 0.6f).coerceIn(0f, 1f)
    val size = 1f - 0.08f * at
    scaleX = size
    scaleY = size
    if (tier == PageTier.BUDGET) compositingStrategy = CompositingStrategy.ModulateAlpha
}
