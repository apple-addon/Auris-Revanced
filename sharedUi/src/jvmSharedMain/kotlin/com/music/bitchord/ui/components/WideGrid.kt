package com.music.bitchord.ui.components

import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Modifier
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified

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

    /** Songs side by side under an artist's name (`grid_a_column_count`; one on a phone, however it is held). */
    fun songs(window: Dp): Int = when {
        window < 600.dp -> 1
        window < 834.dp -> 2
        else -> 3
    }

    /** Apple's six live stations. */
    fun stations(window: Dp): Int = if (window < 600.dp) 3 else 6
}

/** What the pages have of the window where a menu stands beside them; unspecified where they have all of it. */
val LocalPageWidth = compositionLocalOf { Dp.Unspecified }

/** A tablet's window on its side, a Chromebook's or a PC's: tabs and player in one row, a menu at the side, Settings in two panes. */
val LocalBigScreen = compositionLocalOf { false }

/** What a big screen's menu button takes of the head of a page, where the menu is away. Asked in layout: it goes with the menu. */
val LocalMenuButtonRoom = staticCompositionLocalOf<() -> Dp> { { 0.dp } }

/** Begins beside the menu's button, on the level of which it stands. */
@Composable
fun Modifier.besideMenuButton(): Modifier {
    val room = LocalMenuButtonRoom.current
    return layout { measurable, constraints ->
        val start = room().roundToPx()
        val placed = measurable.measure(constraints.offset(horizontal = -start))
        layout(constraints.constrainWidth(placed.width + start), placed.height) { placed.placeRelative(start, 0) }
    }
}

/** The library stands in the menu beside the page, and need not stand on the page as well. */
val LocalSideMenuStands = compositionLocalOf { false }

/**
 * From this size on, and lying on its side: no phone has it (Apple's own tablet layouts start at 600). A tablet held
 * upright has the phone's layout in everything (2026-12-28, user).
 */
fun isBigScreen(width: Dp, height: Dp): Boolean = width >= 700.dp && height >= 480.dp && width > height

/** Wider than it is high: a tablet, a phone or a window on its side. */
@Composable
fun windowLies(): Boolean = LocalWindowInfo.current.containerSize.let { it.width > it.height }

/** The width a page is laid out in, which is not the screen's: a tablet's half, a window on a desktop, what the menu leaves. */
@Composable
fun windowWidth(): Dp {
    val page = LocalPageWidth.current
    return if (page.isSpecified) page else with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
}
