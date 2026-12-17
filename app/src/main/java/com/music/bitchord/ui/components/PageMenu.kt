package com.music.bitchord.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * What the three dots beside the profile button open: the menu of the page on
 * screen. A page with a menu says so with [Offer]; a page without one leaves no
 * dots in the bar (2026-12-16, user: it used to be a round button on the page).
 */
internal object PageMenu {
    private val offers = mutableStateListOf<Offered>()

    private class Offered(val open: () -> Unit)

    /** The newest page's menu, or null when the page on screen has none. */
    val current: (() -> Unit)? get() = offers.lastOrNull()?.open

    @Composable
    fun Offer(open: (() -> Unit)?) {
        if (open == null) return
        val latest = rememberUpdatedState(open)
        val offered = remember { Offered { latest.value() } }
        DisposableEffect(offered) {
            offers += offered
            onDispose { offers -= offered }
        }
    }
}
