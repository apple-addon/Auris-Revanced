package com.music.bitchord.ui.performance

import android.os.SystemClock
import com.music.bitchord.ui.ScrollActivity
import kotlinx.coroutines.delay

/** Whether somebody is using the screen this very moment: work ahead waits for a pause. Main thread only. */
internal object Quiet {
    private var finger = false
    private var touchedAt = 0L

    fun finger(down: Boolean) {
        finger = down
        touchedAt = SystemClock.uptimeMillis()
    }

    /** So long until it has been quiet for [forMs], 0 once it has. */
    fun leftMs(forMs: Long, now: Long = SystemClock.uptimeMillis()): Long = when {
        finger || ScrollActivity.active -> forMs
        else -> (touchedAt + forMs - now).coerceAtLeast(0)
    }

    suspend fun await(forMs: Long = PAUSE_MS) {
        while (true) {
            val left = leftMs(forMs)
            if (left == 0L) return
            delay(left)
        }
    }

    private const val PAUSE_MS = 700L
}
