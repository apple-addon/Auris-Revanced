package com.music.bitchord.ui.bigscreen

import com.music.bitchord.ui.awaitMotionCoversHeld
import com.music.bitchord.ui.MotionCovers
import com.music.bitchord.data.settings.MotionMode
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.isBigScreen
import com.music.bitchord.ui.motion.MotionSpec
import com.music.bitchord.ui.motion.rememberMotionMode
import kotlin.math.roundToInt

/**
 * How the app is laid out on a tablet lying on its side, a Chromebook or a PC (2026-12-27). Apple's Android app has the
 * tabs in a pill at the top there (`layout-w600dp/fragment_music_content`, `top_nav_tabs`), a menu of 320 dp behind a
 * button in it (`drawer_nav_view`), and the player as one pill at the bottom. Ours has tabs and player in one row at the
 * bottom, and the menu stands beside the pages where the window is wide enough. Held upright a tablet is a large phone.
 *
 * Nothing changes its place with the menu (2026-12-28, user: the button was at the bottom, then at the top): its button
 * stands at the top left whether it is there or not, the tabs and the player stay where they are at the foot, and the menu
 * comes in from its wall and goes back into it.
 */
@Stable
internal class BigScreen {
    /** The window is a big one. */
    var active by mutableStateOf(false)

    /** There is room for the menu beside a page. */
    var docks by mutableStateOf(false)

    /** The menu is laid over the page, where there is no room beside it. */
    var over by mutableStateOf(false)

    /** Whether the listener wants it beside the page. */
    var wanted by mutableStateOf(true)

    /** Tabs and player in one row at the foot: on a big screen, and on a phone lying on its side, whose page is low. */
    var oneRow by mutableStateOf(false)

    /** The whole window's width. */
    var width by mutableStateOf(0.dp)

    /** Opened, and no page since: Back takes it away again first. Later it goes last, when nothing else is open. */
    var fresh by mutableStateOf(false)

    /** A song or a video stands in the bar at the foot. */
    var songInBar by mutableStateOf(false)

    /** Where the bars stand, as [BigBar] has worked it out. */
    var bars by mutableStateOf<BarPlaces?>(null)

    /** 0 behind its wall, 1 the whole menu. */
    val place = Animatable(0f)

    /** How far a finger has pushed it out at its own side: 0 where it stands, 1 behind the edge. */
    val away = Animatable(0f)

    /** What there is to see of it, whichever way it goes. */
    val part: Float get() = place.value * (1f - away.value)

    /** The menu stands beside the page, or is on its way there. */
    val stands: Boolean get() = active && docks && wanted
    val open: Boolean get() = active && if (docks) wanted else over

    fun show(open: Boolean) {
        fresh = open
        if (docks) AppSettings.setSideMenu(open) else over = open
    }

    /** The finger is lifted off it: gone if it was pushed far enough or thrown ([speed], in menus a second), or back. */
    suspend fun letGo(speed: Float, mode: MotionMode) {
        val gone = if (speed > 0.6f) true else if (speed < -0.6f) false else away.value > 0.3f
        away.animateTo(if (gone) 1f else 0f, MotionSpec.spring(mode, MotionSpec.PageStiffness, 1f, 0.0005f), initialVelocity = speed)
        if (!gone) return
        // It is behind the edge already: without another way there.
        wanted = false
        place.snapTo(0f)
        away.snapTo(0f)
        show(false)
    }

    /** What the menu's button takes of a page's head: nothing beside the menu, which has it then. */
    val buttonRoom: () -> Dp = { if (!active) 0.dp else if (docks) BUTTON_ROOM * (1f - part.coerceIn(0f, 1f)) else BUTTON_ROOM }

    /** What the pages have of a window of [width]. */
    fun pageWidth(width: Dp): Dp = if (stands) width - MENU_ROOM else width

    companion object {
        val MENU_WIDTH = 264.dp
        val MENU_MARGIN = 10.dp

        /** The menu with the air round it. */
        val MENU_ROOM = MENU_WIDTH + MENU_MARGIN * 2

        /** What the menu's button takes of the head of a page. */
        val BUTTON_ROOM = 54.dp

        /** A page keeps at least a standing tablet's width beside the menu. */
        val DOCKS_FROM = 960.dp
    }
}

/** What the menu's rows do: the same as the bar's tabs, given to it where that is known. */
internal class MenuDoings {
    var tab: (Int) -> Unit = {}
}

@Composable
internal fun rememberBigScreen(width: Dp, height: Dp): BigScreen {
    val big = remember { BigScreen() }
    val wanted by AppSettings.sideMenu.collectAsStateWithLifecycle()
    val active = isBigScreen(width, height)
    val docks = active && width >= BigScreen.DOCKS_FROM
    // Written before anything below reads them, so a turned tablet never draws a frame in the old layout.
    if (big.active != active) big.active = active
    if (big.width != width) big.width = width
    val oneRow = active || (width >= 640.dp && height < 480.dp)
    if (big.oneRow != oneRow) big.oneRow = oneRow
    if (big.docks != docks) {
        big.docks = docks
        big.over = false
    }
    if (big.wanted != wanted) big.wanted = wanted
    val mode = rememberMotionMode()
    val seen = remember { arrayOf<Pair<Dp, Dp>?>(null) }
    val open = big.open
    LaunchedEffect(open, width, height) {
        val to = if (open) 1f else 0f
        // Turned, or a window drawn to another size: it stands where it belongs, nothing travels.
        if (seen[0] != width to height) big.place.snapTo(to)
        else try {
            // A moving cover plays on a surface under the window, and that follows a frame late when its page goes aside:
            // covers were cut off and stood in each other's room (2026-12-28). Their stills go along instead.
            if (docks) {
                MotionCovers.hold(big)
                awaitMotionCoversHeld()
            }
            big.place.animateTo(to, MotionSpec.spring(mode, MotionSpec.PageStiffness, 1f, 0.0005f))
        } finally {
            MotionCovers.release(big)
        }
        seen[0] = width to height
    }
    return big
}

/** The room beside the pages. Its width is read in layout, so the pages are laid out again and nothing is built again. */
@Composable
internal fun SideMenuRoom(big: BigScreen) {
    Box(
        Modifier.layout { measurable, constraints ->
            val width = if (big.docks) (BigScreen.MENU_ROOM.toPx() * big.part).roundToInt().coerceAtLeast(0) else 0
            val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
            layout(width, placeable.height) { placeable.place(0, 0) }
        },
    )
}
