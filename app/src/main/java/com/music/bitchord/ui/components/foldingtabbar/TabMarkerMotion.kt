package com.music.bitchord.ui.components.foldingtabbar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import com.music.bitchord.data.settings.MotionMode
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first

/**
 * Where the marker round the chosen tab of a glass bar is, and what shape it has on the way ("Bottom bar" in
 * Appearance; worked out with the user on pictures and a live sketch, 2026-12-24).
 *
 * Sliding, its front edge runs ahead and its back edge follows. Liquid, a drop pulls out of the old tab, hangs on
 * by a neck, lets go and fills the new one. Either way the light in it sways like water and comes to rest.
 *
 * Along the bar everything is in tabs (tab 2's middle is 2f), so it is the same on every phone; heights are parts of
 * the marker's own. Nothing here is composed: [frame] is read where the marker is drawn.
 */
internal class TabMarkerMotion(start: Float, private val liquid: Boolean) {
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
    private val lead = Spring(start, LEAD_STIFFNESS, 0.86f)
    private val sway = Spring(0f, 150f, 0.24f)
    private var lastSpeed = 0f
    private var from = start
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

    /** What a liquid marker has left behind, 1 for all of it, and the neck between the two. */
    var tailX = start
        private set
    var tail = 0f
        private set
    var neck = 0f
        private set

    /** How far the light in it has swung, in radians. */
    var lightAngle = 0f
        private set

    var settled = true
        private set

    // A tap in the middle of a crossing: the shape goes over from what was on screen, it does not jump.
    private val shape = FloatArray(4)
    private val left0 = FloatArray(4)

    /** The marker heads for [tab]; [held] while a finger carries it. */
    fun aim(tab: Float, held: Boolean, motion: MotionMode = MotionMode.FULL) {
        mode = motion
        val leap = tab != target && (!held || abs(tab - target) > 0.3f)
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
        lead.stiffness = if (held) 1200f else LEAD_STIFFNESS
        if (leap || held != pressed) {
            // The old rest is left behind as the tail. What was still on its way there melts into the new shape.
            val whole = height > 0.97f && tail < 0.03f
            val old = floatArrayOf(height, tailX, tail, neck)
            from = lead.x
            target = tab
            form()
            for (i in shape.indices) left0[i] = if (whole) 0f else old[i] - shape[i]
        }
        target = tab
        pressed = held
        left.to = tab - HALF; right.to = tab + HALF; lead.to = tab
        settled = false
        if (motion == MotionMode.OFF) land()
    }

    /** At its place at once. */
    fun land() {
        left.rest(target - HALF); right.rest(target + HALF); lead.rest(target); sway.rest(0f)
        lastSpeed = 0f; from = target; left0.fill(0f); settled = true
        show()
    }

    fun step(seconds: Float) {
        if (settled) return
        val dt = min(seconds, 0.034f) / SUBSTEPS
        if (dt <= 0f) return
        val flows = flows()
        repeat(SUBSTEPS) {
            left.step(dt); right.step(dt); lead.step(dt)
            val speed = if (flows) lead.v else (left.v + right.v) / 2f
            if (mode == MotionMode.FULL) {
                sway.v -= ((speed - lastSpeed) / dt * 0.4f).coerceIn(-190f, 190f) * dt
                sway.step(dt)
                sway.x = sway.x.coerceIn(-1.25f, 1.25f)
            } else {
                sway.rest(0f)
            }
            lastSpeed = speed
        }
        val fade = exp(-min(seconds, 0.034f) / 0.05f)
        for (i in left0.indices) left0[i] *= fade
        val there = if (flows) lead.still() else left.still() && right.still()
        if (there && abs(sway.x) < 0.01f && abs(sway.v) < 0.1f) land() else show()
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
        val byLead = overlap(tab, x, halfWidth)
        return if (tail > 0.03f) maxOf(byLead, overlap(tab, tailX, HALF * tail)) else byLead
    }

    private fun flows() = liquid && mode == MotionMode.FULL

    private fun form() {
        val way = target - from
        val far = min(1f, abs(way) / 0.8f)
        val done = if (abs(way) < 0.005f) 1f else ((lead.x - from) / way).coerceIn(0f, 1f)
        shape[0] = 1f - (1f - mix(DROP_SIZE, 1f, smooth(0.25f, 1f, done))) * far
        shape[1] = from + (lead.x - from) * 0.22f
        // Next to no way to go: hardly anything can stay behind on it, however far along it is.
        val behind = min(1f, abs(way) / 0.3f)
        shape[2] = behind * (1f - smooth(0.08f, 0.78f, done))
        shape[3] = behind * (1f - smooth(0.30f, 0.30f + 0.42f / sqrt(abs(way).coerceAtLeast(0.2f)), done))
    }

    private fun show() {
        if (flows()) {
            form()
            val way = target - from
            val done = if (abs(way) < 0.005f) 1f else ((lead.x - from) / way).coerceIn(0f, 1f)
            x = lead.x
            height = (shape[0] + left0[0]).coerceIn(0.2f, 1f)
            halfWidth = HALF * height * (1f + 0.10f * min(1f, abs(way)) * sin(PI.toFloat() * done))
            tailX = shape[1] + left0[1]
            tail = (shape[2] + left0[2]).coerceIn(0f, 1f)
            neck = (shape[3] + left0[3]).coerceIn(0f, 1f)
            // Closed again, or not out of it yet: one shape, nothing to join.
            if (done >= 1f && left0[2] < 0.02f) tail = 0f
        } else {
            x = (left.x + right.x) / 2f
            val half = (right.x - left.x) / 2f
            halfWidth = half.coerceAtLeast(0.2f)
            height = 1f - ((half - HALF) * 0.2555f).coerceIn(0f, 0.17f)
            tailX = x; tail = 0f; neck = 0f
        }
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
        /** The drop as it comes out, against the whole marker. */
        const val DROP_SIZE = 0.42f
        const val LEAD_STIFFNESS = 250f
        const val PLAIN_STIFFNESS = 900f
        const val SUBSTEPS = 4

        fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
        fun smooth(a: Float, b: Float, x: Float): Float {
            val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }
}
