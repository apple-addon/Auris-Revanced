package com.music.bitchord.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How many stand side by side in a window this wide: Apple's own numbers, from the resources of its Android app
 * (`grid_b_column_count`, `landing_search_column_count`, `grid_c_column_count`, `radio_live_showcase_column_count`).
 * Two across on a tablet or a desktop were covers as large as a hand (2026-12-27, the user's PC).
 */
object WideGrid {
    /** Albums, playlists and everything else with a square cover. */
    fun covers(window: Dp): Int = when {
        window < 460.dp -> 2
        window < 700.dp -> 3
        window < 834.dp -> 4
        window < 1024.dp -> 5
        else -> 6
    }

    /** Search's tiles. */
    fun genres(window: Dp): Int = when {
        window < 501.dp -> 2
        window < 727.dp -> 3
        window < 982.dp -> 4
        window < 1195.dp -> 5
        window < 1501.dp -> 6
        window < 2501.dp -> 7
        else -> 10
    }

    /** Films: tall posters. */
    fun posters(window: Dp): Int = when {
        window < 460.dp -> 3
        window < 834.dp -> 4
        window < 1024.dp -> 6
        else -> 8
    }

    /** Pictures twice as wide as a cover: a series, a video. */
    fun wide(window: Dp): Int = when {
        window < 700.dp -> 2
        window < 1024.dp -> 3
        else -> 4
    }

    /** Apple's six live stations. */
    fun stations(window: Dp): Int = if (window < 600.dp) 3 else 6
}

/** The window's width, which is not the screen's: a tablet's half, or a window on a desktop. */
@Composable
fun windowWidth(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
