package com.music.bitchord.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Keeps the page on screen still while the listener's finger is on it.
 *
 * Fresh pages land whenever Apple answers (a pull, a cold start, a live
 * re-read). One that landed mid-scroll or mid-tap moved the rows under the
 * finger, and a tap could open the card that slid into its place. The update
 * waits until the finger is lifted and the list has stopped moving, then
 * appears at once; the list keeps its place by its keys. Pages not on screen
 * are not drawn, so they take every update straight away.
 */
@Stable
class PageHold {
    internal var touching by mutableStateOf(false)
}

/** Marks [hold] as touched from the first finger down until the last one is up. */
fun Modifier.holdOnTouch(hold: PageHold): Modifier = pointerInput(hold) {
    awaitEachGesture {
        // The Initial pass sees the finger before the list or a card takes it.
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        hold.touching = true
        com.music.bitchord.data.TransitionLog.note { "finger on the page" }
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
        } finally {
            hold.touching = false
            com.music.bitchord.data.TransitionLog.note { "finger off the page" }
        }
    }
}

/**
 * The decision behind [held], apart from Compose so it can be tested: what the
 * page shows, given the newest value and whether a finger is on it.
 */
class HoldGate<T>(initial: T) {
    enum class Change { NONE, HELD, RELEASED }

    var shown: T = initial
        private set
    var holding = false
        private set

    fun offer(newest: T, busy: Boolean): Change {
        if (!busy) {
            val released = holding
            holding = false
            shown = newest
            return if (released) Change.RELEASED else Change.NONE
        }
        if (newest != shown && !holding) {
            holding = true
            return Change.HELD
        }
        return Change.NONE
    }
}

/** [value] as the page should show it: the newest, except while [list] is touched or moving. */
@Composable
fun <T> PageHold.held(value: T, list: LazyListState): T {
    val gate = remember { HoldGate(value) }
    var shown by remember { mutableStateOf(value) }
    val latest = rememberUpdatedState(value)
    LaunchedEffect(this, list) {
        snapshotFlow { Triple(latest.value, list.isScrollInProgress, touching) }
            .collect { (newest, moving, touched) ->
                when (gate.offer(newest, moving || touched)) {
                    HoldGate.Change.HELD -> com.music.bitchord.data.TransitionLog.note { "page update held while touched" }
                    HoldGate.Change.RELEASED -> com.music.bitchord.data.TransitionLog.note { "page update shown after the finger lifted" }
                    HoldGate.Change.NONE -> Unit
                }
                shown = gate.shown
            }
    }
    return if (!list.isScrollInProgress && !touching) value else shown
}
