package com.music.bitchord.ui.player

import kotlinx.coroutines.delay
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.WindowInfo
import com.music.bitchord.ui.components.GlassMotion
import com.music.bitchord.ui.components.MiniPlayerPull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/**
 * The spring every open and close runs on: critically damped, so it never
 * bounces, with about 0.45s of response — the way Apple Music's player sheet
 * moves. Unlike a timed ease it has no fast end: it leaves briskly and then
 * spends most of its time settling, slower and slower, into place, which is
 * where the eye is following the artwork home.
 */
private const val SLIDE_STIFFNESS = 195f

/** Close enough to stop, in pixels — rather than a spring's whole long tail. */
private const val SLIDE_SETTLED_PX = 0.5f

/**
 * Where a close counts as landed. The spring's last half pixel took most of
 * a second more, with the panel standing on the bar all the while, and the
 * bar then changed under the listener's eyes long after the motion had ended.
 */
private const val CLOSE_SETTLED_PX = 1f

/**
 * Where a close is on the bar as far as anyone can see: from here the panel is
 * set down and handed over at once. A pull thrown hard at the bar carried the
 * spring past it, and with the panel held at the bar the spring then spent
 * half a second coming back to it out of sight, so the hand-over — the bar's
 * own rim and cover taking over — came long after the panel had visibly
 * stopped (2026-12-13).
 */
private const val CLOSE_LANDED_PX = 3f

/** Thrown from a slide's frame to end it where it stands. */
private object Landed : kotlinx.coroutines.CancellationException("landed") {
    private fun readResolve(): Any = Landed
}

/** How long the panel takes to fade off the bar once a close has landed. */
private const val FINGER_WAIT_MS = 500L
private const val HANDOVER_FADE_MS = 180

/** How far down a Back swipe takes the open player before it is let go, as a share of its travel. */
private const val BACK_PREVIEW = 0.1f

/** Longer than any tap: past this a prepared player that was not opened is put away. */
private const val FORGET_TOUCH_MS = 900L

/** A frame that took no longer than this came on time, on a screen of 60 as well, and after so many it goes anyway. */
private const val CALM_FRAME_NANOS = 25_000_000L
private const val CALM_FRAMES = 4

/** How long a panel waits to be laid out before an open starts regardless. */
private const val LAYOUT_WAIT_MS = 300L

/**
 * Where the player panel stands, between fully open and docked on the mini
 * player's pill.
 *
 * The player is one panel in the app's own window (see [PlayerPanel]), grown
 * out of the mini player's pill; nothing else moves it. [held] says how far
 * below fully open it is, in pixels, and NaN means simply open. The
 * [PlayerDock] reads [position], so the artwork flies the same way however the
 * player is being moved.
 *
 * Opened with [open] from a tap, pulled up from the pill with [drag] /
 * [release], pulled down from inside with [pullBy] / [releasePull], and closed
 * with [close] — a back press, a page opened from inside the player.
 *
 * Every point where this class moves the panel also stamps [GlassMotion]'s
 * sheet clock, and every point where the motion ends clears it — so the
 * app's glass holds its last backdrop capture for the whole of a swipe
 * instead of re-recording it on every frame of the spring. The stamping is
 * per frame, not per gesture, so however long a motion runs the freeze
 * follows it; see [GlassMotion] for why the clock's own expiry is the
 * guarantee that a cancelled slide can never leave the glass frozen.
 *
 * The panel and the pull down are ported from Appix
 * (internal module), part of Appix.
 */
@Stable
class PlayerSheetMotion(
    private val scope: CoroutineScope,
    private val dock: PlayerDock,
    private val shown: () -> Boolean,
    private val setShown: (Boolean) -> Unit,
) : MiniPlayerPull {
    /** NaN while the player simply stands open. */
    var held by mutableFloatStateOf(Float.NaN)
        private set

    /** Whether the player is somewhere other than fully open. */
    val holding: Boolean get() = !held.isNaN()

    // When the current pull started and how far the finger has taken it — for
    // a flick whose own release speed came through as nothing: a short, fast
    // swipe can lift with no speed on its last event at all.
    private var pullStartNanos = 0L
    private var pullStartAt = 0f

    /** Set by the host once the panel has been laid out at all. */
    var laidOut by mutableStateOf(false)

    /**
     * The window, for its height before the sheet has ever been measured.
     * Held rather than its height read off it: read in composition, that
     * height subscribed the app's whole root to window resizes.
     */
    var windowInfo: WindowInfo? = null

    /** How fast a release has to be, in pixels a second, to be a flick. */
    var flingVelocity = 0f

    private var settle: Job? = null

    /** How fast the running slide moves, in pixels a second, for whatever turns it round. */
    private var speed = 0f

    /** The close has reached the bar and is fading off it: too late to catch. */
    private var landed = false

    /**
     * Whether the player is already on its way down. A second close — back
     * pressed twice, say — restarted the slide from a standstill where it
     * stood, a visible stall halfway home.
     */
    private var closing = false

    /** On its way down already: a Back now is for the page under the player. */
    val isClosing: Boolean get() = closing

    private fun travel(): Float =
        dock.travel().takeIf { it > 0f } ?: (windowInfo?.containerSize?.height ?: 0).toFloat()

    /** How far below fully open the player is: what [PlayerDock] is told. */
    fun position(): Float = when {
        holding -> held
        shown() && laidOut -> 0f
        else -> Float.NaN
    }

    /** Built under a finger that rests on the bar, and nothing has come of it yet. See [touch]. */
    private var prepared = false

    /** Put together for nobody, folded into the bar: nothing on the page takes it for an open player. See [rehearse]. */
    var rehearsing by androidx.compose.runtime.mutableStateOf(false)
        private set

    /**
     * Once, in a pause after the start: the player is built as under a finger ([touch]) and let go again. Its first real
     * opening took twice as long as every later one, for fonts, colours and code that were read for the first time.
     */
    suspend fun rehearse() {
        if (shown() || holding) return
        rehearsing = true
        try {
            touch()
            withTimeoutOrNull(LAYOUT_WAIT_MS) { snapshotFlow { laidOut }.first { it } }
        } finally {
            // Somebody has taken hold of it meanwhile: it is theirs now.
            if (rehearsing) untouch()
            rehearsing = false
        }
    }
    private var forget: Job? = null

    /**
     * A finger rests on the bar. The player is put together now, folded into the bar exactly as at
     * the start of a pull, so that a tap finds it ready: building it takes 80 ms on a fast phone and
     * several times that on a slow one, and all of it used to lie between the tap and the first movement.
     */
    override fun touch() {
        if (landed && holding) {
            // It is just giving its place back to the bar: it stays until it is known what the finger wants.
            takeSpeed()
            reopening()
            prepared = true
        } else {
            if (shown() || holding) return
            settle?.cancel()
            closing = false
            prepared = true
            dock.beginPanelTravel()
            held = travel()
            setShown(true)
        }
        // Whatever becomes of the finger (a call, another app, the bar itself going), an unopened
        // player never stays: it would lie unseen over the page and take its touches.
        forget?.cancel()
        forget = scope.launch {
            delay(FORGET_TOUCH_MS)
            untouch()
        }
    }

    private var finger by androidx.compose.runtime.mutableStateOf(false)

    override fun finger(down: Boolean) {
        if (down) rehearsing = false
        finger = down
    }

    /** The finger went elsewhere, or lifted without a tap. */
    override fun untouch() {
        if (!prepared) return
        prepared = false
        if (!dock.panelStands) return dismissQuietly()
        // Seen already: it goes as it was going.
        closing = true
        settle = scope.launch { handOver() }
    }

    /** A tap on the mini player. */
    fun open() {
        rehearsing = false
        if (prepared) {
            prepared = false
            com.music.bitchord.data.TransitionLog.open { "player opens, built under the finger" }
            GlassMotion.sheet.moved()
            settle = scope.launch {
                withTimeoutOrNull(LAYOUT_WAIT_MS) { snapshotFlow { laidOut }.first { it } }
                calm()
                slide(from = held, to = 0f)
                held = Float.NaN
                GlassMotion.sheet.settled()
            }
            return
        }
        if (shown()) {
            // Tapped while still on its way down: back up from where it is.
            if (closing && holding) {
                val turning = takeSpeed()
                reopening()
                val from = held
                settle = scope.launch {
                    slide(from = from, to = 0f, velocity = turning)
                    held = Float.NaN
                    GlassMotion.sheet.settled()
                }
            }
            return
        }
        takeSpeed()
        closing = false
        com.music.bitchord.data.TransitionLog.open { "player opens" }
        // The page may scroll or fold while the panel travels. One open/close
        // uses one pill rect; otherwise the mini row visibly stretches.
        dock.beginPanelTravel()
        val travel = travel()
        held = travel
        // The raise is motion from its first frame: the docked artwork is
        // placed at the bottom of its travel and the sheet's window comes
        // up over the app's content. Stamped once here because the slide
        // below cannot stamp for its first [LAYOUT_WAIT_MS] — the clock's
        // window is what carries the freeze across that wait.
        GlassMotion.sheet.moved()
        // Raised already open: [held] is what slides it up.
        setShown(true)
        dock.panelStays()
        settle = scope.launch {
            // The panel takes a frame or two to be laid out. Started before
            // then, the first stretch of the slide would happen to nothing.
            withTimeoutOrNull(LAYOUT_WAIT_MS) { snapshotFlow { laidOut }.first { it } }
            calm()
            slide(from = travel, to = 0f)
            held = Float.NaN
            // Open, and still — the glass may capture live again.
            GlassMotion.sheet.settled()
        }
    }

    /**
     * The first frames of a player just built are long ones: its pictures and words are drawn for the first time. Setting
     * off among them, it went in leaps. It waits on the bar, where nothing of it is seen, for a frame that comes on time.
     */
    private suspend fun calm() {
        // On the screen's own time: the app's makes light of a late picture, which is what is waited out here.
        suspend fun picture() = withFrameNanos { it + com.music.bitchord.ui.motion.CalmClock.behind }
        var last = picture()
        repeat(CALM_FRAMES) {
            val now = picture()
            if (now - last < CALM_FRAME_NANOS) return
            last = now
        }
    }

    /** A close caught before it finished: the player is staying up after all. */
    private fun reopening() {
        closing = false
        landed = false
        dock.panelStays()
    }

    /** Stops the running slide and says how fast it was going, so the next one can carry on from there. */
    private fun takeSpeed(): Float {
        val was = if (settle?.isActive == true) speed else 0f
        settle?.cancel()
        speed = 0f
        return was
    }

    /** Whatever asked for the player to go — back, a page opened from it — this is how it goes. */
    fun close() {
        if (!shown() || closing) return
        com.music.bitchord.data.TransitionLog.open { "player closes" }
        closing = true
        val turning = takeSpeed()
        backPreview = false
        dismissPull = false
        dock.beginPanelTravel()
        val from = position().takeUnless { it.isNaN() } ?: run {
            dismissQuietly()
            return
        }
        held = from
        // The slide stamps per frame; this covers the handoff into it.
        GlassMotion.sheet.moved()
        settle = scope.launch {
            slide(
                from = from,
                to = travel(),
                velocity = turning,
                settledPx = CLOSE_SETTLED_PX,
                landPx = CLOSE_LANDED_PX,
            )
            handOver()
        }
    }

    /** Whether a Back swipe is holding the open player a little way down. */
    private var backPreview = false

    /** The Back swipe as it moves: the open player gives way a little under it. [close] goes on from there. */
    fun previewBack(progress: Float) {
        if (!shown() || closing || dismissPull) return
        if (!backPreview) {
            // Still on its way somewhere: let it arrive, and leave the Back itself to close().
            if (holding) return
            backPreview = true
        }
        held = travel() * BACK_PREVIEW * progress.coerceIn(0f, 1f)
        GlassMotion.sheet.moved()
    }

    /** The Back swipe was let go of early: up again. */
    fun cancelBackPreview() {
        if (!backPreview) return
        backPreview = false
        val from = held
        takeSpeed()
        settle = scope.launch {
            slide(from = from, to = 0f)
            held = Float.NaN
            GlassMotion.sheet.settled()
        }
    }

    override fun drag(delta: Float) {
        if (prepared) {
            prepared = false
            com.music.bitchord.data.TransitionLog.open { "player is pulled up" }
            pullStartAt = held
            pullStartNanos = System.nanoTime()
        }
        if (!holding) {
            // Only upwards starts one, and only from a closed player: a
            // downward drag on the bar has nothing to pull.
            if (delta >= 0f || shown()) return
            com.music.bitchord.data.TransitionLog.open { "player is pulled up" }
            settle?.cancel()
            closing = false
            dock.beginPanelTravel()
            held = travel()
            pullStartAt = held
            pullStartNanos = System.nanoTime()
            setShown(true)
        } else if (settle?.isActive == true) {
            // Caught on its way: the pull begins here. Counted from the one that sent it down, it was a throw at the bar still.
            pullStartAt = held
            pullStartNanos = System.nanoTime()
        }
        takeSpeed()
        if (landed) {
            landed = false
            dock.panelStays()
        }
        held = (held + delta).coerceIn(0f, travel())
        // Every finger movement is motion, stamped as it happens — the
        // glass holds its capture from the first pixel of the pull until
        // [release] hands the sheet to the spring.
        GlassMotion.sheet.moved()
    }

    override fun release(velocity: Float) {
        if (!holding) return
        val travel = travel()
        // The finger's speed as it lifted, or across the whole pull if that
        // was faster — see [pullStartNanos].
        val seconds = (System.nanoTime() - pullStartNanos) / 1e9f
        val average = if (seconds > 0f) (held - pullStartAt) / seconds else 0f
        val speed = if (abs(average) > abs(velocity)) average else velocity
        val flick = abs(speed) >= flingVelocity
        // A flick decides on its own, either way; otherwise it is where the
        // finger left it.
        val open = if (flick) speed < 0f else held < travel / 2f
        com.music.bitchord.data.TransitionLog.open { "player is let go and " + if (open) "opens" else "closes" }
        if (!open) {
            closing = true
        } else if (closing) {
            // Caught by the mini player on its way down and pulled back up.
            reopening()
        }
        val from = held
        // The spring stamps per frame; this covers the handoff into it.
        GlassMotion.sheet.moved()
        settle = scope.launch {
            // The finger's own speed goes into the spring, so the player
            // carries on as it was moving and then settles — a flick fast,
            // a slow pull gently.
            slide(
                from = from,
                to = if (open) 0f else travel,
                velocity = speed,
                settledPx = if (open) SLIDE_SETTLED_PX else CLOSE_SETTLED_PX,
                landPx = if (open) SLIDE_SETTLED_PX else CLOSE_LANDED_PX,
            )
            if (open) {
                held = Float.NaN
                // Released open, and still — the glass may capture live
                // again.
                GlassMotion.sheet.settled()
            } else {
                handOver()
            }
        }
    }

    private var dismissPull = false

    /** Whether a finger is pulling the open player down. */
    val pulling: Boolean get() = dismissPull

    /**
     * A finger pulling the open player down by [delta] pixels (negative: back
     * up). Returns how much of it the player took, for a nested scroll that
     * has to hand the rest on. Only a downward pull starts one.
     */
    fun pullBy(delta: Float): Float {
        // On its way down it can be caught, either way, until it has reached the bar.
        val caught = closing && holding && !landed
        if (!shown() || (closing && !caught)) return 0f
        if (!dismissPull) {
            if (delta <= 0f && !caught) return 0f
            takeSpeed()
            if (caught) reopening()
            backPreview = false
            dismissPull = true
            if (!holding) held = 0f
            pullStartAt = held
            pullStartNanos = System.nanoTime()
        }
        val before = held
        held = (held + delta).coerceIn(0f, travel())
        GlassMotion.sheet.moved()
        return held - before
    }

    /** The finger lifted off a pull down: it goes home or it goes, as any other pull does. */
    fun releasePull(velocity: Float) {
        if (!dismissPull) return
        dismissPull = false
        release(velocity)
    }

    /** From the host, once the panel has left composition. */
    fun onSheetGone() {
        dock.openedStraight = false
        closing = false
        landed = false
        backPreview = false
        speed = 0f
        dismissPull = false
        settle?.cancel()
        held = Float.NaN
        laidOut = false
        dock.endPanelTravel()
        // The net under every other clear: whatever ended here — the close
        // finishing, a slide cancelled by the host tearing the panel down
        // mid-gesture, a configuration change — the motion is over and the
        // glass must be allowed to capture again. The clock would lift on
        // its own; this makes the end immediate, and certain even if some
        // future path cancels a settle without starting another motion.
        GlassMotion.sheet.settled()
    }

    private suspend fun slide(
        from: Float,
        to: Float,
        velocity: Float = 0f,
        settledPx: Float = SLIDE_SETTLED_PX,
        /** Within this of [to], set the panel down and stop. */
        landPx: Float = settledPx,
    ) {
        val travel = travel()
        if (landPx > 0f && abs(to - from) <= landPx) {
            held = to
            return
        }
        try {
            animate(
            initialValue = from,
            targetValue = to,
            initialVelocity = velocity,
            // A slow frame holds the panel back instead of making it leap.
            animationSpec = com.music.bitchord.ui.motion.frameSafe(
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = SLIDE_STIFFNESS,
                    visibilityThreshold = settledPx,
                ),
            ),
        ) { value, velocity ->
            speed = velocity
            // Critically damped never bounces from rest, but thrown hard
            // enough at its target it can pass it once: never past open or
            // past the bar.
            held = value.coerceIn(0f, travel)
            // The spring's own heartbeat: stamped every frame, so the
            // glass freeze lasts exactly as long as the animation runs —
            // however long a hard flick makes it.
            GlassMotion.sheet.moved()
            if (landPx > 0f && abs(to - held) <= landPx) {
                held = to
                throw Landed
            }
        }
        } catch (arrived: Landed) {
            // Set down: the caller hands over.
        }
        speed = 0f
    }

    /**
     * A close that reached the bar: the panel standing on it gives way to the
     * bar itself by fading, not in one frame.
     *
     * Cut in one frame, the swap showed: the panel's held glass and the
     * player's sharp cover became the bar's live glass, its brighter rim and
     * its own cover, all at once. The bar's glass goes live first, under the
     * panel, and the panel then fades off it.
     */
    private suspend fun handOver() {
        landed = true
        GlassMotion.sheet.settled()
        dock.releasePanel()
        try {
            animate(
                initialValue = 1f,
                targetValue = 0f,
                animationSpec = tween(HANDOVER_FADE_MS, easing = LinearEasing),
            ) { value, _ -> dock.panelFade = value }
            // A finger that came down on it in its last moments still has its tap to give: with the player gone from under it
            // the tap was nobody's, and the bar did nothing (2026-12-30).
            if (finger) withTimeoutOrNull(FINGER_WAIT_MS) { snapshotFlow { finger }.first { !it } }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            // Caught on its way out — the bar tapped again: the player stays.
            dock.panelFade = 1f
            throw cancelled
        }
        dismissQuietly()
    }

    /** Gone. */
    private fun dismissQuietly() {
        // The pill comes back while the panel is still there to cover for it.
        dock.releasePanel()
        dock.endPanelTravel()
        setShown(false)
        // However the close went, the motion is over with it.
        GlassMotion.sheet.settled()
    }
}
