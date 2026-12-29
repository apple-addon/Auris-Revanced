package com.music.bitchord.data.canvas

import android.os.SystemClock

/**
 * How heavy a full-size moving cover may be on the line of the moment.
 *
 * The best rendition is 11 Mbit a second. A line that carries less showed its first frame and then stood still for five seconds
 * (S24 behind a busy hotspot, 2026-12-29). So a cover that stands goes on in a lighter one, of the same size on the screen
 * first; once that has gone round, the best one is fetched beside it and takes over when it is all there. The next covers begin
 * with what this line has carried; a new line, and ten minutes, make it forget.
 */
internal object ClipWeight {
    /** Most bits a second: the best there is, about 4.5 Mbit in the same size, about 2.5 in three fifths of it. */
    private val MOST = intArrayOf(Int.MAX_VALUE, 4_700_000, 2_600_000)
    const val LIGHTEST = 2

    /** A cover that should move and does not for this long is too heavy. */
    const val STANDS_MS = 1_000L
    private const val REMEMBERED_MS = 10 * 60_000L

    private var weight = 0
    private var since = 0L

    fun most(weight: Int): Int = MOST[weight.coerceIn(0, LIGHTEST)]

    @Synchronized
    fun now(at: Long = SystemClock.elapsedRealtime()): Int = if (weight > 0 && at - since < REMEMBERED_MS) weight else 0

    /** The rendition of [stood] stood still: what to go on with, and to begin the next covers with. */
    @Synchronized
    fun tooHeavy(stood: Int, at: Long = SystemClock.elapsedRealtime()): Int {
        weight = (stood + 1).coerceAtMost(LIGHTEST)
        since = at
        return weight
    }

    @Synchronized
    fun forget() {
        weight = 0
    }
}
