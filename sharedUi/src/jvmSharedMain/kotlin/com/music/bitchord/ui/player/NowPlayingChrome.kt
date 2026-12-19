package com.music.bitchord.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex

/**
 * The scrim across the top of the portrait player.
 *
 * The down chevron and the "Playing from…" caption that used to live here are
 * gone: the player is closed by dragging it down, and the source is already
 * named by the queue and the track menu. What remains is the strip's own place
 * above the artwork.
 */
@Composable
internal fun PlayerTopStrip(
    height: Dp,
    statusBarTop: Dp,
    playerHeight: () -> Int,
    /** The "Playing from" caption, when Settings shows it. */
    caption: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? = null,
) {
    // No shade over the cover (2026-12-13, user: "fix it everywhere such
    // haze is affecting the view"): Apple's player shows the artwork at full
    // brightness to the top edge. The strip only holds its place.
    Box(
        modifier = Modifier
            .zIndex(1f)
            .fillMaxWidth()
            .height(height),
    ) {
        caption?.invoke(this)
    }
}
