package com.music.bitchord.ui.motion

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.settings.MotionMode
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A quarter of its height is a decision; a flick is one wherever it is let go. */
private const val CLOSE_AT = 0.25f
private const val GONE_WITHIN_PX = 3f

/** A finger that has rested this long is not throwing anything. */
private const val STILL_MS = 40L

/** Whether a sheet let go [y] px down, at [velocity] px/s, goes away. */
internal fun drawerCloses(y: Float, height: Float, velocity: Float, flick: Float): Boolean = when {
    height <= 0f -> false
    velocity > flick -> true
    velocity < -flick -> false
    else -> y > height * CLOSE_AT
}

/**
 * One sheet over the bottom edge: a single position, in pixels below open, that the finger, the
 * spring and the shade all share. The finger has it exactly; let go, it carries on at the finger's
 * speed; and it can be caught at any moment, on its way out too.
 */
@Stable
class DrawerMotion internal constructor(private val scope: CoroutineScope) {
    internal var mode = MotionMode.FULL
    internal var flick = 0f
    internal var fastest = Float.MAX_VALUE
    internal var onCaught: () -> Unit = {}

    /** NaN until the sheet has been measured. */
    private var y by mutableFloatStateOf(Float.NaN)
    private var height = 0f
    private var speed = 0f
    private var job: Job? = null
    private var leaving = false

    /** Leaving and more than half way down: touches are for what is behind it, see [letsTouchesThrough]. */
    var gone by mutableStateOf(false)
        internal set

    val offset: Float get() = if (y.isNaN()) 0f else y

    /** How much of it is up, 0 to 1: the shade behind it. */
    fun shown(): Float = if (y.isNaN() || height <= 0f) 0f else (1f - y / height).coerceIn(0f, 1f)

    internal fun drawnAt(ownHeight: Float): Float = if (y.isNaN()) ownHeight else y

    internal fun measured(px: Int) {
        if (px <= 0) return
        height = px.toFloat()
        if (y.isNaN()) {
            y = if (mode == MotionMode.OFF) 0f else height
            move(0f)
        }
    }

    /** The finger moves it by [delta]; says how much of that it took. */
    fun by(delta: Float): Float {
        if (y.isNaN()) return 0f
        job?.cancel()
        speed = 0f
        if (leaving) {
            leaving = false
            onCaught()
        }
        val before = y
        y = (y + delta).coerceIn(0f, height)
        return y - before
    }

    /** Let go at [velocity]: up again, or [dismiss]. */
    fun letGo(velocity: Float, dismiss: () -> Unit) {
        val thrown = MotionSpec.thrown(velocity, fastest)
        if (drawerCloses(offset, height, thrown, flick)) {
            speed = thrown
            dismiss()
        } else {
            move(0f, thrown)
        }
    }

    internal fun leave(gone: () -> Unit) {
        leaving = true
        if (y.isNaN()) gone() else move(height, speed, GONE_WITHIN_PX, gone)
    }

    /** The flag is up again. Not while a finger has it: that decides for itself. */
    internal fun stay() {
        if (!leaving) return
        leaving = false
        move(0f, speed)
    }

    private fun move(to: Float, velocity: Float = speed, within: Float = 0.5f, end: () -> Unit = {}) {
        job?.cancel()
        job = scope.launch {
            if (mode != MotionMode.OFF && abs(to - y) > within) {
                try {
                    animate(y, to, velocity, MotionSpec.sheetPx(mode)) { value, now ->
                        y = value.coerceAtLeast(0f)
                        speed = now
                        if (abs(to - y) <= within) throw Landed
                    }
                } catch (landed: Landed) {
                    // There.
                }
            }
            y = to
            speed = 0f
            end()
        }
    }
}

@Composable
fun rememberDrawerMotion(): DrawerMotion {
    val scope = rememberCoroutineScope()
    val presence = LocalOverlayPresence.current
    val motion = remember { DrawerMotion(scope) }
    motion.mode = rememberMotionMode()
    motion.flick = with(LocalDensity.current) { 400.dp.toPx() }
    motion.fastest = LocalViewConfiguration.current.maximumFlingVelocity
    motion.onCaught = { presence?.caught() }
    presence.Animated()
    val leaving = presence?.leaving == true
    LaunchedEffect(leaving) { if (leaving) motion.leave { presence?.gone() } else motion.stay() }
    // Until it is half way down it can still be caught.
    val low by remember { derivedStateOf { motion.shown() < 0.5f } }
    presence.WindowLetsTouchesThrough(leaving && low)
    motion.gone = leaving && low
    return motion
}

/** Puts a sheet where [motion] has it. */
fun Modifier.drawerPlace(motion: DrawerMotion): Modifier = this
    .onSizeChanged { motion.measured(it.height) }
    .graphicsLayer { translationY = motion.drawnAt(size.height) }

/** Pulled down to put it away, and up again as far as it goes. */
fun Modifier.drawerDrag(motion: DrawerMotion, onDismiss: () -> Unit): Modifier = composed {
    val dismiss by rememberUpdatedState(onDismiss)
    pointerInput(motion) {
        // Fed with the way the finger went: the sheet moves under it, so its place on the sheet says nothing.
        val tracker = VelocityTracker()
        var way = 0f
        var last = 0L
        var up = 0L
        detectVerticalDragGestures(
            onDragStart = { tracker.resetTracking(); way = 0f },
            onDragEnd = {
                up = System.nanoTime() / 1_000_000L
                motion.letGo(if (up - last > STILL_MS) 0f else tracker.calculateVelocity().y) { dismiss() }
            },
            onDragCancel = { motion.letGo(0f) { dismiss() } },
        ) { change, delta ->
            way += delta
            last = System.nanoTime() / 1_000_000L
            tracker.addPosition(change.uptimeMillis, Offset(0f, way))
            motion.by(delta)
        }
    }
}

/** For the list inside a sheet: what the list does not use pulls the sheet, and the sheet gives it back first. */
@Composable
fun rememberDrawerScroll(motion: DrawerMotion, onDismiss: () -> Unit): NestedScrollConnection {
    val away by rememberUpdatedState(onDismiss)
    return remember(motion) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (motion.offset <= 0f || available.y >= 0f) return Offset.Zero
                return Offset(0f, motion.by(available.y))
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) motion.by(available.y)
                // Upward leftover is taken only as far as the drawer has already
                // been dragged. Returning all of it would hand the player sheet
                // — the very thing this connection is here to keep clear — the
                // gesture meant to undo the drag, and the drawer would have no
                // way back to where it started, because a list resting on its
                // top consumes nothing and so never produces a pre-scroll to
                // give back.
                if (motion.offset > 0f && available.y < 0f) return Offset(0f, motion.by(available.y))
                return available
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (motion.offset <= 0f) return Velocity.Zero
                motion.letGo(available.y) { away() }
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
        }
    }
}
