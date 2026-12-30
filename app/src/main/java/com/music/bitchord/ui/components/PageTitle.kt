package com.music.bitchord.ui.components

import com.music.bitchord.ui.motion.titleHead
import com.music.bitchord.ui.motion.rememberTitleWords
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import com.music.bitchord.ui.theme.isLowAndWide
import com.music.bitchord.ui.theme.windowWidthDp
import androidx.compose.ui.unit.dp

/** The side of a big screen a page of Settings opens in, beside the list. */
@Stable
internal class SidePane {
    /** What stands over the page with a way back: its name, when it was opened from another page there. */
    var title by mutableStateOf<String?>(null)
}

/** Set for a page that opens beside the list it was chosen from. */
internal val LocalSidePane = staticCompositionLocalOf<SidePane?> { null }

/**
 * The large name a page begins with. Beside the list of Settings it has none: the row it was opened by is marked there,
 * and the room is the page's (2026-12-28, user).
 */
@Composable
internal fun PageTitle(text: String, inset: Dp = 20.dp, below: Dp = 14.dp) {
    if (LocalSidePane.current != null) return
    val words = rememberTitleWords()
    Text(
        text = text,
        style = MaterialTheme.typography.displayLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = (if (isLowAndWide()) {
            Modifier.besideTheWayBack(inset, windowWidthDp())
        } else {
            Modifier.padding(start = inset, end = inset, top = 8.dp, bottom = below)
        }).titleHead(words),
        onTextLayout = words.read,
    )
}

/**
 * On the level of the back button, in the row the page keeps free for it. A phone on its side is 400 dp high: under that row
 * the name of the page took a second one, and three lines of the page were left (2026-12-29).
 *
 * The pages stand in the middle of the window, so where this one begins follows from its width.
 */
private fun Modifier.besideTheWayBack(inset: Dp, window: Dp): Modifier = layout { measurable, constraints ->
    val from = titleStart(window.roundToPx(), constraints.maxWidth, inset.roundToPx(), WAY_BACK.roundToPx())
    val text = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = (constraints.maxWidth - from - inset.roundToPx()).coerceAtLeast(0)))
    val row = TopBarContentHeight.roundToPx()
    val top = (row - text.height) / 2 - row - TopBarContentGap.roundToPx()
    layout(constraints.maxWidth, (top + text.height).coerceAtLeast(0)) { text.placeRelative(from, top) }
}

/**
 * Whether a page's name stands in the row of its buttons, as every tab's does: wherever the window is wider than it is high.
 * Upright there is no room for it beside them.
 */
@Composable
internal fun headInOneRow(): Boolean = isLowAndWide() ||
    LocalBigScreen.current && windowWidthDp() > com.music.bitchord.ui.theme.windowHeightDp()

/**
 * The first row of a list as wide as the window, up in the row its page keeps free for the buttons. [start] is read as it is
 * laid out: the button of the side menu comes and goes step by step.
 */
internal fun Modifier.upBesideTheButtons(start: () -> Dp): Modifier = layout { measurable, constraints ->
    val from = start().roundToPx().coerceIn(0, constraints.maxWidth)
    val head = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = constraints.maxWidth - from))
    val row = TopBarContentHeight.roundToPx()
    val top = (row - head.height) / 2 - row - TopBarContentGap.roundToPx()
    layout(constraints.maxWidth, (top + head.height).coerceAtLeast(0)) { head.placeRelative(from, top) }
}

/** Where a title begins in a page [page] wide that stands in the middle of [window]: at [inset], and never under the way back. */
internal fun titleStart(window: Int, page: Int, inset: Int, wayBack: Int): Int = maxOf(inset, wayBack - (window - page) / 2)

/** From the edge of the window to clear of the round button. */
internal val WAY_BACK = 76.dp
