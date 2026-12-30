package com.music.bitchord.ui.components

import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import com.music.bitchord.ui.motion.contentSwap
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.music.bitchord.ui.motion.LocalPageTier
import com.music.bitchord.ui.motion.pageZoom
import com.music.bitchord.ui.motion.rememberMotionMode
import com.music.bitchord.ui.motion.rememberPagePlace
import kotlinx.coroutines.delay

/** Closes the page a [TitleWindow] shows, with its movement. For whatever stands on it. */
internal val LocalTitleClose = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * A page in a window of its own (a film, a series, a person): it opens and closes in place like every other page of the app
 * ([com.music.bitchord.ui.motion.PageZoom]). Android's own movement of windows was another one, and on some phones none on the way back.
 */
@Composable
internal fun TitleWindow(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val dismiss by rememberUpdatedState(onDismiss)
    val motion = rememberMotionMode()
    val tier = LocalPageTier.current
    val place = rememberPagePlace()
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(leaving) {
        if (leaving) place.go(open = false, motion, tier) { dismiss() } else place.go(open = true, motion, tier)
    }
    // Gone by another way (a related title, a playlist on it): it goes as it would by itself. See [MenuStays].
    val stays = LocalMenuLeaving.current
    LaunchedEffect(stays?.open) {
        if (stays == null) return@LaunchedEffect
        if (stays.open) {
            if (leaving) leaving = false
        } else {
            place.go(open = false, motion, tier) { stays.gone() }
        }
    }
    val close = remember { { leaving = true } }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let {
                it.setWindowAnimations(0)
                it.setDimAmount(0f)
            }
        }
        BackHandler(onBack = close)
        CompositionLocalProvider(LocalTitleClose provides close) {
            Box(Modifier.fillMaxSize().pageZoom(tier, floor = Color.Black, leaving = { leaving }) { place.value }) { content() }
        }
    }
}

/**
 * What a [TitleWindow] shows, when it becomes something else: the answer after the wait, a related film. The window is clear, so
 * the page under it stands to be seen while the old goes and the new comes, for one picture as bright as day: dark is behind them
 * for just that long. Not longer, a page pulled down shows what it came from.
 */
@Composable
internal fun <T> TitleSwap(
    state: T,
    key: (T) -> Any?,
    /** Clear where the window has a colour of its own. */
    floor: Color = TITLE_FLOOR,
    content: @Composable (T) -> Unit,
) {
    val motion = rememberMotionMode()
    val tier = LocalPageTier.current
    val change = updateTransition(state, label = "title")
    Box(Modifier.fillMaxSize().drawBehind { if (change.isRunning) drawRect(floor) }) {
        change.AnimatedContent(transitionSpec = { contentSwap(motion, tier) }, contentKey = key) { content(it) }
    }
}

/**
 * Whether everything that stands under a title's picture is here ([ready]), or it has been waited for long enough. Shown piece
 * by piece, each piece pushed the ones below it down.
 */
@Composable
internal fun rememberWhole(of: Any?, ready: Boolean, longest: Long): Boolean {
    var waited by remember(of) { mutableStateOf(false) }
    LaunchedEffect(of, ready) {
        if (!ready) {
            delay(longest)
            waited = true
        }
    }
    return ready || waited
}

/** What comes as one piece under a title's picture: nothing (after a while a turning ring), then all of it. */
@Composable
internal fun WholePart(whole: Boolean, content: @Composable () -> Unit) {
    val here = animateFloatAsState(if (whole) 1f else 0f, tween(170), label = "whole")
    if (whole) Column(Modifier.graphicsLayer { alpha = here.value }) { content() }
    else Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
        LateSpinner(Modifier.size(26.dp), strokeWidth = 2.5.dp)
    }
}

internal val TITLE_FLOOR = Color(0xFF0B0B0C)

/** Turns only where somebody really waits: for an answer that is here at once it was a blink. */
@Composable
internal fun LateSpinner(
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    strokeWidth: androidx.compose.ui.unit.Dp = androidx.compose.material3.ProgressIndicatorDefaults.CircularStrokeWidth,
) {
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(220L)
        waited = true
    }
    if (waited) CircularProgressIndicator(modifier = modifier, color = color, strokeWidth = strokeWidth)
}
