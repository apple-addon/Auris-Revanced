package com.music.bitchord.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.currentCompositeKeyHash
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Failures that pass by themselves: no line, a server or an Apple too busy for a moment.
 *
 * A page that says one of these asks again on its own, soon first and then less and less often, and at once when the line is
 * back. "Trying again shortly" stood on a page that did nothing until somebody pressed Retry (2026-12-29). Whoever turns a
 * failure into words names the words here; every [MessageState] with a Retry then does the rest.
 */
object TriesAgain {
    private val asked = ConcurrentHashMap<String, Long>()
    private val tried = ConcurrentHashMap<String, Tried>()

    private class Tried(val times: Int, val at: Long)

    /** Tells every message on screen that the line is back. */
    @Volatile
    var lineBack: Flow<Unit> = MutableSharedFlow()

    /** [words] stand for a failure that passes; the server asked for [waitMs] of patience, if it said so. */
    fun passes(words: String, waitMs: Long = 0L) {
        asked[words] = waitMs
    }

    internal fun isPassing(words: String): Boolean = asked.containsKey(words)

    /** How long the message with these [words] at [place] waits before it asks again, or null when it has asked often enough. */
    internal fun next(words: String, place: Int, now: Long): Long? {
        val key = "$place|$words"
        val before = tried[key]?.takeIf { now - it.at < FORGOTTEN_MS }?.times ?: 0
        val wait = waitBefore(before, asked[words] ?: 0L) ?: return null
        if (tried.size > 200) tried.clear()
        tried[key] = Tried(before + 1, now + wait)
        return wait
    }

    /** The wait before the try after [times] others: 2 s first, a minute at most, never less than the server [askedMs] for. */
    internal fun waitBefore(times: Int, askedMs: Long): Long? =
        STEPS_MS.getOrNull(times)?.let { maxOf(it, askedMs.coerceIn(0L, LONGEST_ASKED_MS)) }

    private val STEPS_MS = longArrayOf(2_000, 4_000, 8_000, 15_000, 30_000, 60_000, 60_000, 60_000)
    private const val LONGEST_ASKED_MS = 120_000L
    private const val FORGOTTEN_MS = 180_000L
}

/** Presses [again] by itself while the message with these [words] is on the screen and the app in front. */
@Composable
internal fun TryAgainByItself(words: String, again: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val place = currentCompositeKeyHash
    val ask by rememberUpdatedState(again)
    LaunchedEffect(words) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val wait = TriesAgain.next(words, place, System.nanoTime() / 1_000_000)
                if (wait == null) TriesAgain.lineBack.first() else withTimeoutOrNull(wait) { TriesAgain.lineBack.first() }
                ask()
            }
        }
    }
}
