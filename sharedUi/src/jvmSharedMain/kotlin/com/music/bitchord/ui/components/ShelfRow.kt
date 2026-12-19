package com.music.bitchord.ui.components

import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineStart
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

/**
 * What a sideways shelf is wrapped in, on top of the row itself.
 *
 * Nothing on the phone, where a finger drags the row. A window's mouse can't
 * swipe sideways, so the desktop wraps each row in the arrows it pages with,
 * the drag that pulls it, and the horizontal wheel.
 */
interface ShelfRowChrome {
    @Composable
    fun Wrap(state: LazyListState, row: @Composable () -> Unit)
}

private object NoShelfRowChrome : ShelfRowChrome {
    @Composable
    override fun Wrap(state: LazyListState, row: @Composable () -> Unit) = row()
}

val LocalShelfRowChrome = staticCompositionLocalOf<ShelfRowChrome> { NoShelfRowChrome }

/**
 * Where a shelf comes to rest once a finger lets go of it.
 *
 * Either way it rests with an item's leading edge on the row's leading content
 * padding, the same inset as the shelf's heading, never partway through an item
 * with both ends clipped. The only difference is how far one fling may carry it.
 */
enum class ShelfSnap {
    /** A flick travels as far as its speed takes it, then settles on the nearest item. */
    Item,

    /**
     * A fling moves exactly one item forward or back, like a pager. For rows
     * whose items are nearly the row's width (Recents' columns of four tracks),
     * where skating past several at once loses the reader.
     */
    OneItemPerFling,
}

/** A sideways-scrolling shelf, in whatever the platform wraps one in — see [ShelfRowChrome]. */
@Composable
fun ShelfRow(
    contentPadding: PaddingValues,
    horizontalArrangement: Arrangement.Horizontal,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    snap: ShelfSnap = ShelfSnap.Item,
    content: LazyListScope.() -> Unit,
) {
    val flingBehavior = rememberShelfFlingBehavior(state, snap)
    LocalShelfRowChrome.current.Wrap(state) {
        LazyRow(
            modifier = modifier.verticalShelfPassThrough(),
            state = state,
            contentPadding = contentPadding,
            horizontalArrangement = horizontalArrangement,
            flingBehavior = flingBehavior,
            content = content,
        )
    }
}

/**
 * Locks a drag that began on a sideways shelf to one axis, and makes sure a
 * vertical one always reaches the page.
 *
 * The axis is decided once, when the finger first passes the touch slop: more
 * sideways than up or down belongs to the row, otherwise to the page. Only that
 * one scrolls. (This used to pass a row's vertical drift on to the page as
 * well, so a slightly diagonal swipe moved both at once.)
 *
 * The page normally takes its own vertical drags. The exception is a row that
 * is still flinging or settling when the finger lands: Compose then starts the
 * row's drag immediately, without waiting for slop, and the row swallows the
 * whole gesture, so a swipe up or down on a moving shelf did nothing. When the
 * row is seen consuming a drag that is vertical, the page is driven from here
 * instead, through nested scroll, release velocity included.
 */
@Composable
internal fun Modifier.verticalShelfPassThrough(): Modifier {
    val dispatcher = remember { NestedScrollDispatcher() }
    val connection = remember { object : NestedScrollConnection {} }
    // Where this row is on screen. The row scrolls with the page it is
    // driving, so a finger measured in the row's own coordinates looks still
    // as soon as the page follows it: the page used to stop after a row or
    // two and the release read as no throw at all. Measured against the
    // screen instead, the drag and the fling are the finger's own.
    val origin = remember { floatArrayOf(0f, 0f) }
    // The throw outlives this row: see [com.music.bitchord.ui.LocalPageScope].
    val pageScope = com.music.bitchord.ui.LocalPageScope.current
    return this
        .onGloballyPositioned { coordinates ->
            val at = coordinates.positionInRoot()
            origin[0] = at.x
            origin[1] = at.y
        }
        .nestedScroll(connection, dispatcher)
        .pointerInput(dispatcher) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val touchSlop = viewConfiguration.touchSlop
                val tracker = VelocityTracker()
                fun onScreen(local: Offset) = Offset(local.x + origin[0], local.y + origin[1])
                var last = onScreen(down.position)
                tracker.addPosition(down.uptimeMillis, last)
                var totalX = 0f
                var totalY = 0f
                var vertical: Boolean? = null
                var driving = false
                var passedY = 0f
                var lockX = 0f
                var lockY = 0f
                while (true) {
                    // The release is caught on its way down, before the row
                    // sees it. Let the row see it first and the row's own
                    // fling (sideways, nothing vertical) reaches the page
                    // first: the page starts a fling of nothing, and the
                    // page's real throw, a moment later, is turned away
                    // because the page is already flinging. That left the
                    // page stopping exactly where the finger let go.
                    val early = awaitPointerEvent(PointerEventPass.Initial)
                    val lifted = early.changes.firstOrNull { it.id == down.id }
                    if (lifted != null && !lifted.pressed && driving) {
                        val now = onScreen(lifted.position)
                        tracker.addPosition(lifted.uptimeMillis, now)
                        val wanted = now.y - last.y
                        if (wanted != 0f) {
                            val available = Offset(0f, wanted)
                            val pre = dispatcher.dispatchPreScroll(available, NestedScrollSource.UserInput)
                            dispatcher.dispatchPostScroll(Offset.Zero, available - pre, NestedScrollSource.UserInput)
                        }
                        val velocity = Velocity(0f, tracker.calculateVelocity().y)
                        // Launched off the page, not off this row: the fling
                        // carries the row off screen, the list disposes it,
                        // and the row's own scope would end the page's fling
                        // a row or two in.
                        (pageScope ?: dispatcher.coroutineScope).launch(start = CoroutineStart.UNDISPATCHED) {
                            // Straight to the page, without the pre-fling
                            // round. Above the page sits a pull-to-refresh
                            // that waits out its own settle in that round,
                            // and the throw stood waiting behind it until
                            // it was too late to be a throw at all.
                            dispatcher.dispatchPostFling(Velocity.Zero, velocity)
                        }
                        lifted.consume()
                        break
                    }
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val now = onScreen(change.position)
                    val delta = now - last
                    last = now
                    totalX += delta.x
                    totalY += delta.y
                    tracker.addPosition(change.uptimeMillis, now)
                    if (vertical == null && (abs(totalX) > touchSlop || abs(totalY) > touchSlop)) {
                        vertical = abs(totalY) > abs(totalX)
                        lockX = totalX
                        lockY = totalY
                    } else if (vertical == false) {
                        // Locked sideways, but the finger has clearly turned:
                        // well past the slop vertically and mostly vertical
                        // since the lock. A wobble stays with the shelf; a
                        // deliberate turn becomes a page scroll from the lock.
                        val dy = totalY - lockY
                        val dx = totalX - lockX
                        if (abs(dy) > touchSlop * 2 && abs(dy) > abs(dx) * 2) {
                            vertical = true
                            passedY = lockY
                            // The fling is measured from the turn on; the
                            // corner itself is not a throw.
                            tracker.resetTracking()
                            tracker.addPosition(change.uptimeMillis, now)
                        }
                    }
                    if (vertical == true && !driving && change.isConsumed) {
                        // The row took a vertical drag: it was moving when the
                        // finger landed. The page will not see this gesture.
                        driving = true
                    }
                    if (driving) {
                        val wanted = totalY - passedY
                        if (wanted != 0f) {
                            val available = Offset(0f, wanted)
                            val pre = dispatcher.dispatchPreScroll(available, NestedScrollSource.UserInput)
                            val remaining = available - pre
                            if (remaining.y != 0f) {
                                dispatcher.dispatchPostScroll(
                                    consumed = Offset.Zero,
                                    available = remaining,
                                    source = NestedScrollSource.UserInput,
                                )
                            }
                            passedY = totalY
                        }
                        change.consume()
                    }
                    if (!change.pressed) {
                        break
                    }
                }
            }
        }
}

/**
 * Only the fling is replaced: a drag still follows the finger exactly. On
 * release the snap reads the item positions the list has already measured,
 * once, and runs one decay-and-settle through the list's own scroll path, so a
 * snapping shelf does no more work per frame than a free one did.
 *
 * [SnapPosition.Start] is measured from the list's content padding rather than
 * its edge, which is what puts the resting item on the heading's inset. At the
 * end of the row the scroll range itself stops the last item against the
 * trailing padding.
 *
 * Remembered per row, and never read during composition, so snapping adds no
 * recomposition.
 */
@Composable
internal fun rememberShelfFlingBehavior(state: LazyListState, snap: ShelfSnap): FlingBehavior {
    val provider = remember(state, snap) {
        val nearestItem = SnapLayoutInfoProvider(state, SnapPosition.Start)
        when (snap) {
            ShelfSnap.Item -> nearestItem
            ShelfSnap.OneItemPerFling -> OneItemPerFling(nearestItem)
        }
    }
    return rememberSnapFlingBehavior(provider)
}

/**
 * No approach phase: the fling goes straight to the snap step, which picks the
 * next item boundary in the fling's direction, or the closest one when the
 * release was too slow to count as a fling.
 */
private class OneItemPerFling(
    private val nearestItem: SnapLayoutInfoProvider,
) : SnapLayoutInfoProvider by nearestItem {
    override fun calculateApproachOffset(velocity: Float, decayOffset: Float): Float = 0f
}
