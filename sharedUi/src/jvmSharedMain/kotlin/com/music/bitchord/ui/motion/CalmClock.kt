package com.music.bitchord.ui.motion

import androidx.compose.runtime.MonotonicFrameClock

/**
 * The clock everything in the app moves by. A picture that came late (a page being built, a cover being unpacked) counts as
 * one that came on time, so whatever is moving goes on from where it was last seen instead of leaping over what nobody saw.
 *
 * Pages and the player had this for themselves ([frameSafe]); every fade, menu, switch and pill has it from here. A phone
 * that is slow all the time is not made slower still: only so much is held back in one movement ([SPARE_NANOS]).
 */
class CalmClock(private val screen: MonotonicFrameClock, private val now: () -> Long = System::nanoTime) : MonotonicFrameClock {
    private var real = Long.MIN_VALUE
    private var shown = 0L

    /** What a picture takes on this screen, as it has been lately. */
    private var usual = 16_700_000L
    private var spare = SPARE_NANOS

    private var waiting = 0
    private var freeAt = 0L

    /** Nothing moved since the last picture: the time in between is no late picture. */
    private var rested = true

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        // Whoever moves asks for the next picture as soon as the thread is free again; a pause before that is rest.
        if (waiting == 0 && now() - freeAt > REST_NANOS) rested = true
        waiting++
        try {
            return screen.withFrameNanos { onFrame(at(it)) }
        } finally {
            waiting--
            freeAt = now()
        }
    }

    /** The time the app is told for the picture of [frame]. */
    internal fun at(frame: Long): Long {
        val passed = frame - real
        when {
            real == Long.MIN_VALUE -> shown = frame
            passed <= 0L -> return shown
            rested -> {
                shown += passed
                spare = SPARE_NANOS
            }
            else -> {
                val held = (passed - maxOf(LEAST_STEP_NANOS, usual * 5 / 4)).coerceIn(0L, spare)
                shown += passed - held
                spare = if (held > 0L) spare - held else minOf(SPARE_NANOS, spare + passed / 8)
                usual += (passed.coerceAtMost(LONGEST_USUAL_NANOS) - usual) / 8
            }
        }
        rested = false
        real = frame
        behind = real - shown
        return shown
    }

    companion object {
        /** How far the app's time is behind the screen's. For the few who compare the two: a frame's time plus this is real. */
        @Volatile
        var behind = 0L
            private set

        /** One picture at 60 Hz, two at 120. */
        private const val LEAST_STEP_NANOS = 17_000_000L
        private const val LONGEST_USUAL_NANOS = 40_000_000L

        /** The most one movement is held back by: a page's first two pictures on a slow phone. */
        private const val SPARE_NANOS = 160_000_000L
        private const val REST_NANOS = 4_000_000L
    }
}
