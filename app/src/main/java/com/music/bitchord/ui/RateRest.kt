package com.music.bitchord.ui

/**
 * Lets go of the display's fast rate [REST_AFTER_MS] after the last touch, and asks for it again on the next.
 *
 * Moving covers keep the screen awake, and "High performance mode" then held it at 120 Hz with nobody touching
 * it: 289 to 321 mA on the S24's Home, against 179 without the request (2026-12-24, the user's decision).
 *
 * Asking through the window lays it out again, 3 to 11 ms in the first frames under the finger. Where the phone
 * can be woken without that ([wake]), the window's own request waits until nothing moves.
 */
internal class RateRest(
    /** Runs the second argument after that many ms, instead of whatever was waiting; null only stops that. */
    private val later: (Long, Runnable?) -> Unit,
    /** Something is still moving by itself, a list after a fling. */
    private val busy: () -> Boolean,
) {
    /** Asks the display for the fast rate, or lets it go. */
    var apply: (fast: Boolean) -> Unit = {}

    /** Asks for the fast rate without touching the window; false where that cannot be done. */
    var wake: () -> Boolean = { false }

    var resting = false
        private set
    private var wanted = false

    /** Awake through [wake]; the window has not asked yet. */
    private var owed = false
    private var fingers = false
    private var elsewhere = false

    fun start(wanted: Boolean) {
        this.wanted = wanted
        resting = false
        owed = false
        apply(true)
        countDown()
    }

    fun finger(down: Boolean) {
        fingers = down
        used()
    }

    /** Another window has the touches. */
    fun elsewhere(so: Boolean) {
        elsewhere = so
        used()
        if (so && owed) ask()
    }

    fun used() {
        if (resting) {
            resting = false
            if (wake()) owed = true else apply(true)
        }
        countDown()
    }

    private fun ask() {
        owed = false
        apply(true)
    }

    private fun countDown(ms: Long = if (owed) QUIET_AFTER_MS else REST_AFTER_MS) =
        later(ms, if (wanted && !fingers && !elsewhere) Runnable { timeUp() } else null)

    private fun timeUp() {
        if (!wanted || fingers || elsewhere) return
        if (busy()) return countDown(LOOK_AGAIN_MS)
        if (owed) {
            ask()
            return countDown(REST_AFTER_MS - QUIET_AFTER_MS)
        }
        resting = true
        apply(false)
    }

    companion object {
        const val REST_AFTER_MS = 3_000L
        const val LOOK_AGAIN_MS = 400L

        /** A page has opened and a list has come to rest by then. */
        const val QUIET_AFTER_MS = 700L
    }
}
