package com.music.bitchord.ui.components.foldingtabbar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import com.music.bitchord.data.settings.MotionMode
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first

/**
 * Where the marker round the chosen tab of a glass bar is, and what shape it has on the way ("Bottom bar" in
 * Appearance; worked out with the user on pictures and a live sketch, 2026-12-24).
 *
 * It slides: its front edge runs ahead and its back edge follows. The light in it sways like water and comes to rest.
 *
 * Along the bar everything is in tabs (tab 2's middle is 2f), so it is the same on every phone; heights are parts of
 * the marker's own. Nothing here is composed: [frame] is read where the marker is drawn.
 */
internal class TabMarkerMotion(start: Float) {
    private class Spring(var x: Float, var stiffness: Float, var damping: Float) {
        var v = 0f
        var to = x
        fun step(dt: Float) {
            v += (-stiffness * (x - to) - 2f * damping * sqrt(stiffness) * v) * dt
            x += v * dt
        }
        fun rest(at: Float) { x = at; to = at; v = 0f }
        fun still() = abs(x - to) < 0.0006f && abs(v) < 0.006f
    }

    private val left = Spring(start - HALF, 430f, 0.95f)
    private val right = Spring(start + HALF, 430f, 0.95f)
    private val sway = Spring(0f, 150f, 0.24f)
    private var lastSpeed = 0f
    private var pressed = false
    private var mode = MotionMode.FULL

    /** Where it is going. */
    var target = start
        private set

    /** Changes with every step of it: whoever draws the marker reads this. */
    var frame by mutableIntStateOf(0)
        private set

    /** The tab whose name is bold: the one the glass stands on, none while it is between two. */
    var boldTab by mutableIntStateOf(start.roundToInt())
        private set

    /** The marker: its middle, half its width in tabs, and its height, 1 at rest. */
    var x = start
        private set
    var halfWidth = HALF
        private set
    var height = 1f
        private set

    /** How far the light in it has swung, in radians. */
    var lightAngle = 0f
        private set

    var settled = true
        private set

    /** The marker heads for [tab]; [held] while a finger carries it. */
    fun aim(tab: Float, held: Boolean, motion: MotionMode = MotionMode.FULL) {
        mode = motion
        if (tab == target && held == pressed) return
        val goesRight = tab > (left.x + right.x) / 2f
        if (motion == MotionMode.REDUCED) {
            left.stiffness = PLAIN_STIFFNESS; right.stiffness = PLAIN_STIFFNESS
            left.damping = 1f; right.damping = 1f
        } else {
            val front = if (goesRight) right else left
            val back = if (goesRight) left else right
            front.stiffness = if (held) 1500f else 560f
            back.stiffness = if (held) 900f else 230f
            front.damping = 0.9f; back.damping = 0.98f
        }
        target = tab
        pressed = held
        left.to = tab - HALF; right.to = tab + HALF
        settled = false
        if (motion == MotionMode.OFF) land()
    }

    /** At its place at once. */
    fun land() {
        left.rest(target - HALF); right.rest(target + HALF); sway.rest(0f)
        lastSpeed = 0f; settled = true
        show()
    }

    fun step(seconds: Float) {
        if (settled) return
        val dt = min(seconds, 0.034f) / SUBSTEPS
        if (dt <= 0f) return
        repeat(SUBSTEPS) {
            left.step(dt); right.step(dt)
            val speed = (left.v + right.v) / 2f
            if (mode == MotionMode.FULL) {
                sway.v -= ((speed - lastSpeed) / dt * 0.4f).coerceIn(-190f, 190f) * dt
                sway.step(dt)
                sway.x = sway.x.coerceIn(-1.25f, 1.25f)
            } else {
                sway.rest(0f)
            }
            lastSpeed = speed
        }
        if (left.still() && right.still() && abs(sway.x) < 0.01f && abs(sway.v) < 0.1f) land() else show()
    }

    /** Follows [place] frame by frame while there is something to move, and asks for no frame while there is not. */
    suspend fun follow(place: () -> Float, held: () -> Boolean, motion: () -> MotionMode) {
        while (true) {
            snapshotFlow { place() != target || held() != pressed }.first { it || !settled }
            var last = 0L
            do {
                val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
                withFrameNanos { now ->
                    aim(place(), held(), if (scale == 0f) MotionMode.OFF else motion())
                    val passed = if (last == 0L) 1f / 120f else (now - last) / 1e9f
                    last = now
                    step(if (scale > 0f) passed / scale else 0f)
                }
            } while (!settled || place() != target || held() != pressed)
        }
    }

    /** 0 to 1: how much of [tab]'s icon and name the glass covers. */
    fun covered(tab: Int): Float {
        // Read for its own sake: whoever draws a tab by this is drawn again with the next step.
        if (frame < 0) return 0f
        return overlap(tab, x, halfWidth)
    }

    private fun show() {
        x = (left.x + right.x) / 2f
        val half = (right.x - left.x) / 2f
        halfWidth = half.coerceAtLeast(0.2f)
        height = 1f - ((half - HALF) * 0.2555f).coerceIn(0f, 0.17f)
        lightAngle = sway.x
        val near = target.roundToInt()
        if (covered(near) > 0.6f) boldTab = near else if (covered(boldTab) < 0.4f) boldTab = -1
        frame++
    }

    private fun overlap(tab: Int, middle: Float, half: Float): Float =
        smooth(0f, 1f, (min(middle + half, tab + INK) - maxOf(middle - half, tab - INK)).coerceAtLeast(0f) / (2f * INK))

    private companion object {
        /** Half the marker's width at rest: as wide as a tab. */
        const val HALF = 0.5f
        /** Half the width of an icon with its name. */
        const val INK = 0.315f
        const val PLAIN_STIFFNESS = 900f
        const val SUBSTEPS = 4

        fun smooth(a: Float, b: Float, x: Float): Float {
            val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }
}
