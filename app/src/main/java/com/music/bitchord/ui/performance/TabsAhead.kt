package com.music.bitchord.ui.performance

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos

/**
 * The tabs nobody has opened yet, built in the pauses after the start. A tab once opened is kept and comes back in the next
 * picture; its first opening built it under the tap, 90 to 190 ms on a Snapdragon 680 (measured 2026-12-30).
 *
 * A list builds its rows as it is measured, so the page is measured too, never placed: a little of its height at a time, and
 * each step waits for a pause of its own. After the last one it rests like any other hidden tab.
 */
@Stable
internal class TabsAhead {
    /** Changes with every tab put among the kept ones: read where they are composed. */
    var added by mutableIntStateOf(0)
        private set

    /** The hidden tab to measure now, and how much of the page's height. */
    var measuring by mutableStateOf<Step?>(null)
        private set

    data class Step(val tab: Int, val share: Float)

    suspend fun prepare(
        tabs: List<Int>,
        kept: MutableList<Int>,
        pause: suspend () -> Unit = { Quiet.await() },
        /** Waits until the tab has something to show, but not for ever. */
        loaded: suspend (Int) -> Unit = {},
        picture: suspend () -> Unit = { withFrameNanos { } },
    ) {
        for (tab in tabs) {
            if (tab in kept) continue
            loaded(tab)
            pause()
            if (tab in kept) continue
            kept += tab
            added++
            picture()
            try {
                for (share in SHARES) {
                    pause()
                    measuring = Step(tab, share)
                    // One to measure it in, one for what the measuring asked for.
                    picture()
                    picture()
                }
            } finally {
                measuring = null
            }
        }
    }

    companion object {
        /** The last is the whole page: measured like that it needs nothing more when it is opened. */
        val SHARES = listOf(0.3f, 0.65f, 1f)

        /** The page the app opens on comes first, with its pictures. */
        const val AFTER_START_MS = 1_500L
        const val LOADED_WITHIN_MS = 6_000L
    }
}
