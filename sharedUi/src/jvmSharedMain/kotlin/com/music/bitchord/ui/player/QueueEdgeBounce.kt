package com.music.bitchord.ui.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * How the queue stops at its ends: a pull past either one gives with rising
 * resistance and springs back, and a fling that runs into one carries over a
 * little and settles. The top and the bottom use the same numbers (2026-12-15,
 * user: both must stop alike; both used to stop dead, because the leftover
 * scroll was swallowed here before the app's own bounce could see it).
 *
 * It still keeps every leftover drag from the player's sheet, which would read
 * one as "pull me down".
 */
internal class QueueEdgeBounce(
    private val listState: LazyListState,
    private val scope: CoroutineScope,
) : NestedScrollConnection {
    /** Off with animations off: the list then simply stops. */
    var enabled = true

    private var pull by mutableFloatStateOf(0f)
    private var settling: Job? = null

    /** How far the list is drawn from its place, in px; below zero at the foot. */
    val offset: Float get() = edgeBand(pull, listState.layoutInfo.viewportSize.height.toFloat())

    fun reset() {
        settling?.cancel()
        pull = 0f
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        // A finger takes over a bounce where it is, without a jump.
        settling?.cancel()
        if (pull == 0f || available.y == 0f || sign(available.y) == sign(pull)) return Offset.Zero
        // Turning back unwinds the pull first, then scrolls.
        val used = if (abs(available.y) <= abs(pull)) available.y else -pull
        pull += used
        return Offset(0f, used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        // A fling's leftover is handed back, so the list ends the fling at once
        // and its speed arrives in [onPostFling].
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (enabled) pull += available.y
        return available
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (pull == 0f) return Velocity.Zero
        // Let go while pulled: back to rest. Thrown the other way, the list
        // takes the throw while the rest of the pull settles.
        val away = sign(available.y) == sign(pull)
        settle(if (away) available.y else 0f)
        return if (away || available.y == 0f) available else Velocity.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (enabled && available.y != 0f) settle(available.y)
        return available
    }

    private fun settle(velocity: Float) {
        settling?.cancel()
        settling = scope.launch {
            animate(
                initialValue = pull,
                targetValue = 0f,
                initialVelocity = velocity.coerceIn(-MAX_BOUNCE_VELOCITY, MAX_BOUNCE_VELOCITY),
                animationSpec = spring(Spring.DampingRatioNoBouncy, BOUNCE_STIFFNESS),
            ) { value, _ -> pull = value }
        }
    }

    /**
     * Holds the pinned [header] still while the rows bounce at the foot, as a
     * pinned heading does; a heading below it still pushes it. At the top the
     * heading is the first thing in the list and moves with it.
     */
    fun pinShift(info: LazyListLayoutInfo, header: LazyListItemInfo, headers: Set<Any>): Float {
        val moved = offset
        if (moved >= 0f || header.offset > 0) return 0f
        val next = info.visibleItemsInfo.firstOrNull { it.index > header.index && it.key in headers }
        val room = next?.let { (it.offset - header.offset - header.size).toFloat() } ?: Float.MAX_VALUE
        return (-moved).coerceAtMost(room).coerceAtLeast(0f)
    }

    private companion object {
        const val MAX_BOUNCE_VELOCITY = 9_000f
        const val BOUNCE_STIFFNESS = 300f
    }
}

/** UIKit's self-limiting curve, the same in both directions. */
internal fun edgeBand(raw: Float, viewport: Float): Float {
    if (raw == 0f || viewport <= 0f) return 0f
    val banded = (1f - 1f / (abs(raw) * 0.55f / viewport + 1f)) * viewport
    return banded * sign(raw)
}
