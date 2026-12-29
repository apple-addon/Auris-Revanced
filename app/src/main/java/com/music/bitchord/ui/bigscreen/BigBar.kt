package com.music.bitchord.ui.bigscreen

import com.music.bitchord.ui.player.PlayerDock
import androidx.compose.ui.util.lerp
import com.music.bitchord.ui.components.LocalAppBackdrop
import com.music.bitchord.ui.components.foldingtabbar.MarkedTabGroup
import com.music.bitchord.ui.components.foldingtabbar.LocalTabInk
import com.music.bitchord.ui.components.foldingtabbar.FoldingTabGroup
import com.music.bitchord.ui.components.foldingtabbar.FoldingTabCell
import com.music.bitchord.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.layerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.LayerBackdrop
import com.music.bitchord.data.settings.BottomBarLook
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import com.music.bitchord.words.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.LastPlayerScreen
import com.music.bitchord.ui.components.BAR_GUTTER
import com.music.bitchord.ui.components.BottomTab
import com.music.bitchord.ui.components.glassContentColor
import com.music.bitchord.ui.components.glassUsesDarkAppearance
import com.music.bitchord.ui.components.patch
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.motion.MotionSpec
import com.music.bitchord.ui.motion.rememberMotionMode
import com.music.bitchord.ui.theme.GlassTintTokens
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * The foot of a big screen: the tabs and the player side by side in one row, where a phone has them on top of each
 * other (the user, 2026-12-28: the tabs belong at the bottom, not at the top as Apple has them on a tablet).
 *
 * The tabs stand in the middle of the window and the player at the end of the row (2026-12-28, user: "bottom bar at the
 * middle, the song bar somewhere else suitable"). Neither moves with the menu beside the page or with a song that comes:
 * until then the two were one row in the middle of what the page had. A window with no room for that has them so still
 * ([barPlaces]).
 */
@Composable
internal fun BigBar(
    big: BigScreen,
    tabs: List<BottomTab>,
    selected: Int,
    onTab: (Int) -> Unit,
    /** What the tabs stand on: the glass of the player's bar, or its plain plate. */
    surface: Modifier,
    /** The glass is on: the tabs are marked as in the phone's bar. */
    glass: Boolean,
    hasPlayer: Boolean,
    /** The player's bar; told whether it has room for more than a phone's buttons. */
    player: @Composable (roomy: Boolean) -> Unit,
) {
    val foot = WindowInsets.navigationBars.union(WindowInsets(bottom = if (big.active) 14.dp else 10.dp))
    // The glass round the chosen tab keeps its own distance to the bar's edge, the same on every side. With more at the
    // ends its curve did not follow the bar's (2026-12-28, user: "the oval is not perfect").
    val ends = if (glass) 0.dp else MARK_INSET
    val at = barPlaces(big.width, big.active, big.docks, tabs.size, ends)
    SideEffect {
        big.bars = at
        big.songInBar = hasPlayer
    }
    Layout(
        modifier = Modifier.fillMaxWidth().windowInsetsPadding(foot).padding(horizontal = BAR_GUTTER),
        content = {
            if (hasPlayer) Box(Modifier.layoutId(PLAYER)) { player(at.roomy(big.stands)) }
            TabsPill(tabs, selected, onTab, at.tab, ends, Modifier.layoutId(TABS), surface, glass)
        },
    ) { measurables, constraints ->
        // Laid over the page the menu takes no room, and nothing moves.
        val taken = if (big.docks) big.part.coerceIn(0f, 1f) else 0f
        val kept = (at.tabs + GAP).roundToPx()
        val bar = measurables.firstOrNull { it.layoutId == PLAYER }?.let {
            val width = lerp(at.player.toPx(), at.playerBeside.toPx(), taken).roundToInt().coerceIn(0, (constraints.maxWidth - kept).coerceAtLeast(0))
            it.measure(Constraints(minWidth = width, maxWidth = width))
        }
        val tall = bar?.height ?: BAR_HEIGHT.roundToPx()
        val row = measurables.first { it.layoutId == TABS }.measure(Constraints.fixed(at.tabs.roundToPx(), tall))
        // The page's own room begins behind the menu, by just as many pixels as [SideMenuRoom] takes: the middle of the
        // window stays where it is while the menu comes and goes.
        val menu = (BigScreen.MENU_ROOM.toPx() * taken).roundToInt()
        val from = if (at.middle) ((constraints.maxWidth + menu - row.width) / 2 - menu).coerceAtLeast(0)
        else (constraints.maxWidth - (if (bar != null) kept + bar.width else row.width)) / 2
        layout(constraints.maxWidth, tall) {
            row.placeRelative(from, 0)
            bar?.placeRelative(if (at.middle) constraints.maxWidth - bar.width else from + kept, 0)
        }
    }
}

/** Where tabs and player stand in the row, and how wide they are. */
internal class BarPlaces(
    val tab: Dp,
    val tabs: Dp,
    /** The player's bar with the page alone, and with the menu beside it. */
    val player: Dp,
    val playerBeside: Dp,
    /** The tabs in the middle of the window and the player at the row's end; otherwise both together in the middle. */
    val middle: Boolean,
) {
    fun roomy(menu: Boolean): Boolean = if (middle) player >= ROOMY_ASIDE else (if (menu) playerBeside else player) >= ROOMY
}

internal fun barPlaces(width: Dp, active: Boolean, docks: Boolean, count: Int, ends: Dp): BarPlaces {
    if (active) {
        // What is left for a tab when the player has [player] at one side, and nothing stands at the other.
        fun tabBeside(player: Dp): Dp = (width - (BAR_GUTTER + player + GAP + ends) * 2) / count
        val withAll = tabBeside(ROOMY_ASIDE)
        val tab = if (withAll >= TAB_GOOD) minOf(withAll, TAB_WIDE) else minOf(tabBeside(PLAYER_ASIDE), TAB_PHONE)
        if (tab >= TAB_LEAST) {
            val tabs = tab * count + ends * 2
            val player = minOf((width - tabs) / 2 - GAP - BAR_GUTTER, BIG_PLAYER_BAR)
            return BarPlaces(tab, tabs, player, player, middle = true)
        }
    }
    // The two share it evenly, as much as there is with the menu beside the page.
    val room = minOf(width - BAR_GUTTER * 2, ROW_MOST)
    val beside = if (active && docks) minOf(width - BigScreen.MENU_ROOM - BAR_GUTTER * 2, ROW_MOST) else room
    val forTabs = minOf(beside * (if (active) TABS_SHARE else 0.49f), beside - GAP - PLAYER_NEEDS)
    val tab = ((forTabs - ends * 2) / count).coerceIn(TAB_LEAST, TAB_MOST)
    val tabs = tab * count + ends * 2
    val playerBeside = beside - tabs - GAP
    val player = if (active) minOf(room - tabs - GAP, maxOf(playerBeside, BIG_PLAYER_BAR)) else playerBeside
    return BarPlaces(tab, tabs, player, playerBeside, middle = false)
}

/**
 * Where a thumb may miss the bars, for [com.music.bitchord.ui.components.FloatingBarsTapGuard]: from the tabs to the end
 * of the row, or the tabs alone while no song is there. The page beside them takes its taps and scrolls as elsewhere.
 */
internal class BarsGuard(val width: Dp, val toEnd: Dp)

internal fun barsGuard(width: Dp, places: BarPlaces, song: Boolean, margin: Dp = 8.dp): BarsGuard? {
    if (!places.middle) return null
    val side = (width - places.tabs) / 2 - margin
    return if (song) BarsGuard(width - side, 0.dp) else BarsGuard(places.tabs + margin * 2, side)
}

/** The tabs, picture over name as in a phone's bar, with the same glass round the chosen one. */
@Composable
private fun TabsPill(
    tabs: List<BottomTab>,
    selected: Int,
    onTab: (Int) -> Unit,
    tabWidth: Dp,
    ends: Dp,
    modifier: Modifier,
    surface: Modifier,
    glass: Boolean,
) {
    val haptics = rememberHaptics()
    val ink = glassContentColor()
    val now by rememberUpdatedState(selected)
    val chosenTab: (Int) -> Unit = { index ->
        haptics.play(Haptic.ToggleOn)
        onTab(index)
    }
    val plate = rememberLayerBackdrop()
    Box(modifier) {
        Box(Modifier.matchParentSize().layerBackdrop(plate).then(surface))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxHeight().padding(horizontal = ends)) {
            Box(Modifier.width(tabWidth * tabs.size).fillMaxHeight()) {
                if (glass) GlassTabs(tabs, { now }, chosenTab, plate, ink) else PlainTabs(tabs, selected, chosenTab, tabWidth, ink)
            }
        }
    }
}

/** The tabs as the phone's bar has them: Appearance > Bottom bar says how the glass round the chosen one looks. */
@Composable
private fun GlassTabs(tabs: List<BottomTab>, selected: () -> Int, onTab: (Int) -> Unit, plate: LayerBackdrop, ink: Color) {
    val look by AppSettings.bottomBarLook.collectAsStateWithLifecycle()
    val tone by AppSettings.bottomBarTone.collectAsStateWithLifecycle()
    val red = GlassTintTokens.selectedRedColor(glassUsesDarkAppearance())
    val quiet = ink.copy(alpha = UNSELECTED)
    val cells: @Composable RowScope.() -> Unit = {
        tabs.forEachIndexed { index, tab ->
            FoldingTabCell(index = index, onClick = { onTab(index) }, onLongClick = null) {
                val marked = LocalTabInk.current
                val bold by remember(marked, index) { derivedStateOf { marked?.bold?.invoke(index) ?: (selected() == index) } }
                TabFace(tab, if (marked == null && selected() == index) red else quiet, bold)
            }
        }
    }
    if (look == BottomBarLook.CLASSIC) {
        FoldingTabGroup(
            selectedTabIndex = selected,
            onTabSelected = onTab,
            backdrop = LocalAppBackdrop.current,
            surfaceBackdrop = plate,
            tabsCount = tabs.size,
            accentColor = red,
            containerColor = tone.patch,
            height = BAR_HEIGHT,
            indicatorVisible = true,
            content = cells,
        )
    } else {
        MarkedTabGroup(
            look = look,
            selectedTabIndex = selected,
            onTabSelected = onTab,
            surfaceBackdrop = plate,
            tabsCount = tabs.size,
            accentColor = red,
            plainAlpha = UNSELECTED,
            height = BAR_HEIGHT,
            content = cells,
        )
    }
}

/** The same without the glass, where the phone or the listener has it off. */
@Composable
private fun PlainTabs(tabs: List<BottomTab>, selected: Int, onTab: (Int) -> Unit, tabWidth: Dp, ink: Color) {
    val red = GlassTintTokens.selectedRedColor(glassUsesDarkAppearance())
    val mode = rememberMotionMode()
    val left = remember { Animatable(selected.toFloat()) }
    val right = remember { Animatable(selected.toFloat()) }
    LaunchedEffect(selected) {
        val to = selected.toFloat()
        // The edge that leads is the quicker one: the mark stretches as it goes and is itself again when it is there.
        val ahead = to > left.value
        val quick = MotionSpec.spring<Float>(mode, MotionSpec.SnappyStiffness * 1.5f, 1f, 0.002f)
        val slow = MotionSpec.spring<Float>(mode, MotionSpec.SnappyStiffness * 0.7f, 0.95f, 0.002f)
        launch { left.animateTo(to, if (ahead) slow else quick) }
        launch { right.animateTo(to, if (ahead) quick else slow) }
    }
    Row(
        Modifier.fillMaxHeight().drawBehind {
            val inset = MARK_INSET.toPx()
            val step = tabWidth.toPx()
            val wide = (right.value - left.value + 1f) * step
            val at = left.value * step
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - at - wide else at
            val tall = size.height - inset * 2
            drawRoundRect(ink.copy(alpha = 0.13f), Offset(x, inset), Size(wide, tall), CornerRadius(tall / 2))
        },
    ) {
        tabs.forEachIndexed { index, tab ->
            val chosen = index == selected
            val colour by animateColorAsState(if (chosen) red else ink.copy(alpha = 0.86f), tween(160), label = "tabInk")
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                modifier = Modifier
                    .width(tabWidth)
                    .fillMaxHeight()
                    .selectable(selected = chosen, role = Role.Tab, interactionSource = remember { MutableInteractionSource() }, indication = null) { onTab(index) },
            ) { TabFace(tab, colour, chosen) }
        }
    }
}

@Composable
private fun TabFace(tab: BottomTab, colour: Color, bold: Boolean) {
    Icon(tab.icon, null, tint = colour, modifier = Modifier.size(24.dp))
    Text(
        text = tab.label,
        style = MaterialTheme.typography.labelSmall.copy(
            // As large as a name can be and still stand under its picture.
            fontSize = with(LocalDensity.current) { minOf(10.5.sp.toPx(), 12.5.dp.toPx()).toSp() },
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        ),
        color = colour,
        maxLines = 1,
        softWrap = false,
        // A long name (French "Bibliothèque") may stand a little over its place; the names beside it are shorter.
        overflow = TextOverflow.Visible,
        modifier = Modifier.wrapContentWidth(unbounded = true),
    )
}

/** The player opens with what it was last seen with, so that is said first; and that Back leads here again, and not into the player. */
internal fun openPlayerAt(screen: LastPlayerScreen, dock: PlayerDock?, expand: () -> Unit) {
    AppSettings.setLastPlayerScreen(screen)
    dock?.openedStraight = true
    expand()
}

/** The player's bar where there is room. Apple's stays at 420 dp; ours carries three more buttons. */
private val BIG_PLAYER_BAR = 480.dp

/** Tabs and player together: from thumb to thumb on a tablet, in the middle of a monitor. */
internal val ROW_MOST = 1040.dp

/** What the tabs have of it. */
private const val TABS_SHARE = 0.5f

/** From this width on the player has them: a step back, the words and the queue. */
private val ROOMY = 415.dp

/** The same at the end of the row, beside tabs in the middle: a name of about eighteen letters is left. */
private val ROOMY_ASIDE = 400.dp

/** The least it has there. */
private val PLAYER_ASIDE = 304.dp

/** A cover, a name that can be read and two buttons. */
private val PLAYER_NEEDS = 310.dp
private val BAR_HEIGHT = 60.dp
private val GAP = 10.dp
private val TAB_LEAST = 56.dp

/** Tabs in the middle: no narrower for the sake of the player's further buttons, as wide as a phone's without them, and the most. */
private val TAB_GOOD = 64.dp
private val TAB_PHONE = 72.dp
private val TAB_WIDE = 88.dp
private val TAB_MOST = 100.dp
private val MARK_INSET = 5.dp

/** How strong the other tabs are, as in the phone's bar. */
private const val UNSELECTED = 0.65f
private const val TABS = "tabs"
private const val PLAYER = "player"
