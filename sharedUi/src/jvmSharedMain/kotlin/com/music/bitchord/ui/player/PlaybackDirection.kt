package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/** The way the app's language reads, kept for [ReadingDirection] inside [PlaybackDirection]. */
private val LocalReading = staticCompositionLocalOf<LayoutDirection?> { null }

/**
 * The player, and whatever drives playback: the bar and its times, back, play
 * and next, the volume. They follow the music, not the script, so they run from
 * left to right in Urdu too, as in Apple's and Google's players: mirrored,
 * "next" pointed back. The player's own geometry (the cover, its way into the
 * mini player, the swipes) counts from the left edge as well; laid out from
 * the right, the cover stood outside the screen.
 */
@Composable
fun PlaybackDirection(content: @Composable () -> Unit) {
    val reading = LocalReading.current ?: LocalLayoutDirection.current
    CompositionLocalProvider(
        LocalReading provides reading,
        LocalLayoutDirection provides LayoutDirection.Ltr,
        content = content,
    )
}

/** Lists, sheets and sentences inside the player: as the app's language reads again. */
@Composable
fun ReadingDirection(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides (LocalReading.current ?: LocalLayoutDirection.current), content = content)
