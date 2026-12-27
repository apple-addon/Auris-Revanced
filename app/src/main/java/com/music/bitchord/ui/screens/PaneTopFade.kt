package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.components.BottomFadeScrim

/** How far a pane has moved from its beginning: told by the pane itself, or added up from what its list moves. */
@Stable
internal class PaneMoved : NestedScrollConnection {
    private var told by mutableStateOf<(() -> Int)?>(null)
    private var sum by mutableFloatStateOf(0f)

    val px: Float get() = told?.invoke()?.toFloat() ?: sum

    /** The pane's own place, which is also right where it was opened scrolled. */
    fun tell(place: () -> Int) { told = place }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        // Something left over on the way down: it stands at its beginning.
        sum = if (available.y > 0.5f) 0f else (sum - consumed.y).coerceAtLeast(0f)
        return Offset.Zero
    }
}

private val LocalPaneMoved = compositionLocalOf<PaneMoved?> { null }

/** Says to the pane round this page how far it has moved. */
@Composable
internal fun TellPane(place: () -> Int) {
    val moved = LocalPaneMoved.current ?: return
    SideEffect { moved.tell(place) }
}

/**
 * One of the two lists of Settings on a big screen. What runs up behind the clock fades into the page, and nothing is
 * faded while the pane stands at its beginning: its first rows are up there beside the buttons (2026-12-28).
 */
@Composable
internal fun FadingPane(modifier: Modifier = Modifier, fades: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    val moved = remember { PaneMoved() }
    Box(modifier.nestedScroll(moved)) {
        CompositionLocalProvider(LocalPaneMoved provides moved) { content() }
        // Asked inside, so that a turned phone keeps the page under it as it is.
        if (fades) BottomFadeScrim(
            Modifier
                .align(Alignment.TopCenter)
                .rotate(180f)
                .graphicsLayer { alpha = (moved.px / RAMP.toPx()).coerceIn(0f, 1f) },
        )
    }
}

private val RAMP = 48.dp
