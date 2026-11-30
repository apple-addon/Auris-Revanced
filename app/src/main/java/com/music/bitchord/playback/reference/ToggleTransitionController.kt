package com.music.bitchord.playback.reference

import kotlin.math.sqrt

/**
 * Phase 5 cross-topology toggle transitions: a 30 ms equal-power handoff
 * between the outgoing and incoming audio graph topologies.
 *
 * Equal-power (not linear) so the perceived loudness stays constant across
 * the switch: at progress `p` the outgoing gain is `sqrt(1 - p)` and the
 * incoming gain is `sqrt(p)`, and `gOut^2 + gIn^2 == 1` for the whole ramp.
 * After [TRANSITION_MS] the transition completes with `(0, 1)`.
 *
 * Pure state machine with an injectable clock; the router owns the instance.
 */
class ToggleTransitionController(
    val durationMs: Long = TRANSITION_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    enum class Phase { IDLE, RUNNING, COMPLETE }

    /** One cross-topology handoff. [from]/[to] are topology labels. */
    data class Transition(val from: String, val to: String, val startedAtMs: Long)

    /** Equal-power gains for the outgoing and incoming topology. */
    data class Gains(val outgoing: Float, val incoming: Float) {
        /** Sum of squared gains; exactly 1 while the equal-power ramp runs. */
        val power: Float get() = outgoing * outgoing + incoming * incoming
    }

    @Volatile private var transition: Transition? = null
    @Volatile var phase: Phase = Phase.IDLE
        private set

    val current: Transition? get() = transition

    /**
     * Begins a 30 ms equal-power transition from [from] to [to].
     * A same-topology toggle is a no-op and returns null.
     */
    fun begin(from: String, to: String): Transition? {
        if (from == to) {
            phase = Phase.COMPLETE
            return null
        }
        val started = Transition(from, to, clock())
        transition = started
        phase = Phase.RUNNING
        return started
    }

    /** Ramp progress in 0..1 at [nowMs]; 1 once the window has elapsed. */
    fun progressAt(nowMs: Long): Float {
        val started = transition ?: return 1f
        if (durationMs <= 0L) return 1f
        return ((nowMs - started.startedAtMs).toFloat() / durationMs).coerceIn(0f, 1f)
    }

    /**
     * Equal-power gains at [nowMs], or null when idle. After the 30 ms
     * window the answer is `(0, 1)` and the phase flips to COMPLETE.
     */
    fun gainsAt(nowMs: Long = clock()): Gains? {
        val started = transition ?: return null
        val p = progressAt(nowMs)
        if (p >= 1f) {
            phase = Phase.COMPLETE
            return Gains(outgoing = 0f, incoming = 1f)
        }
        return Gains(outgoing = sqrt(1f - p), incoming = sqrt(p))
    }

    fun isRunning(nowMs: Long = clock()): Boolean =
        transition != null && phase == Phase.RUNNING && progressAt(nowMs) < 1f

    /** Ends any running transition immediately (e.g. on release). */
    fun finish() {
        phase = Phase.COMPLETE
        transition = null
    }

    companion object {
        /** Cross-topology transitions are 30 ms, equal-power. */
        const val TRANSITION_MS = 30L
    }
}
