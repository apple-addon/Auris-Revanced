package com.music.bitchord.ui.screens

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.components.topBarContentPadding
import kotlin.math.roundToInt

/** The search field, and the room under it. */
internal val PULLED_FIELD = 46.dp
private val PULLED_GAP = 12.dp

/**
 * The search field over a playlist's cover, as Apple has it: put away until the page, standing at its very top,
 * is pulled down; the first scroll puts it away again. A scroll that only arrives at the top leaves it there.
 */
@Stable
internal class PulledSearch(private val list: LazyListState, private val whole: Float) : NestedScrollConnection {
    private var shown by mutableFloatStateOf(0f)
    private var newTouch = true
    private var fromTop = false

    /** 0 away, 1 out. */
    val part: Float get() = shown / whole
    val out by derivedStateOf { shown > 0f }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && newTouch) {
            newTouch = false
            fromTop = !list.canScrollBackward
        }
        if (available.y >= 0f || shown <= 0f) return Offset.Zero
        val taken = available.y.coerceAtLeast(-shown)
        shown += taken
        return Offset(0f, taken)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0f || !fromTop || source != NestedScrollSource.UserInput) return Offset.Zero
        val taken = available.y.coerceAtMost(whole - shown)
        shown += taken
        return Offset(0f, taken)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        newTouch = true
        if (shown <= 0f || shown >= whole) return Velocity.Zero
        settle(if (available.y > 0f || available.y == 0f && part > 0.4f) whole else 0f)
        return available
    }

    suspend fun putAway() = settle(0f)

    private suspend fun settle(to: Float) = animate(shown, to, animationSpec = spring(1f, 700f)) { at, _ -> shown = at }
}

@Composable
internal fun rememberPulledSearch(list: LazyListState): PulledSearch {
    val whole = with(LocalDensity.current) { (PULLED_FIELD + PULLED_GAP).toPx() }
    return remember(list, whole) { PulledSearch(list, whole) }
}

/**
 * A page's [header] with the [field] that is pulled out over it. While [searching] the field stands alone under
 * the bar with what it finds right below it; it is the same field in the same place, so the keyboard stays.
 */
@Composable
internal fun WithPulledSearch(pull: PulledSearch, searching: Boolean, field: @Composable () -> Unit, header: @Composable () -> Unit) {
    val top = topBarContentPadding()
    Layout(
        content = {
            Box(Modifier.fillMaxWidth().graphicsLayer { alpha = if (searching) 1f else ((pull.part - 0.3f) / 0.7f).coerceIn(0f, 1f) }) {
                if (searching || pull.out) field()
            }
            if (!searching) Box(Modifier.fillMaxWidth()) { header() }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val box = measurables[0].measure(loose)
        val page = measurables.getOrNull(1)?.measure(loose)
        val field = PULLED_FIELD.roundToPx()
        val gap = PULLED_GAP.roundToPx()
        val under = top.roundToPx()
        if (page == null) {
            layout(constraints.maxWidth, under + field + gap) { box.place(0, under) }
        } else {
            val down = (pull.part * (field + gap)).roundToInt()
            layout(constraints.maxWidth, page.height + down) {
                page.place(0, down)
                box.place(0, under - field + (pull.part * field).roundToInt(), zIndex = 1f)
            }
        }
    }
}
