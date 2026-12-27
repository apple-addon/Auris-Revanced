package com.music.bitchord.ui.bigscreen

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.lazy.LazyItemScope
import com.music.bitchord.data.settings.MotionMode
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.draw.drawWithContent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UserPlaylist
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.BottomTab
import com.music.bitchord.ui.components.LocalBarPageFill
import com.music.bitchord.ui.components.PageShadedBars
import com.music.bitchord.ui.components.TopBarContentHeight
import com.music.bitchord.ui.components.heldMenuSurface
import com.music.bitchord.ui.components.topButtonsDrop
import com.music.bitchord.ui.components.topWindowInset
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.motion.MotionSpec
import com.music.bitchord.ui.motion.rememberMotionMode
import com.music.bitchord.ui.screens.AppleLibraryCategory
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.painterResource

/** One of the menu's rows, by name: "tab:0", "library:albums", "playlist:p.abc". */
@Immutable
internal class SideMenuRows(
    val tabs: List<BottomTab>,
    val library: List<AppleLibraryCategory>,
    val playlists: List<UserPlaylist>,
    /** The row whose page is on screen. */
    val chosen: String,
)

/**
 * The menu of a big screen, laid over everything but the player. It grows out of the pill the tabs stand in and
 * folds back into it. Beside a page it is a shade of that page; over one it is the menus' own glass.
 */
@Composable
internal fun BoxScope.SideMenuHost(
    big: BigScreen,
    /** The page's own colour, as the bars take it. */
    pageFill: () -> Color?,
    rows: SideMenuRows,
    onTab: (Int) -> Unit,
    onLibrary: (String) -> Unit,
    onPlaylist: (UserPlaylist) -> Unit,
    /** Nothing here is for a reader or a finger while the player lies over it. */
    covered: Boolean,
    account: @Composable () -> Unit,
) {
    val drawn by remember(big) { derivedStateOf { big.active && (big.open || big.place.value > 0f) } }
    if (!drawn) return
    val over = !big.docks
    if (over && big.open) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { big.show(false) } })
        BackHandler { big.show(false) }
    }
    PageShadedBars(fill = pageFill) {
        val page = LocalBarPageFill.current.takeIf { it.isSpecified } ?: MaterialTheme.colorScheme.background
        // The page's colour runs on under the menu, so the two are one page and not two panes.
        val under by animateColorAsState(page, tween(COLOUR_MS), label = "menuUnder")
        val plate = MaterialTheme.colorScheme.onBackground.copy(alpha = PLATE).compositeOver(under)
        val hairline = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.09f)
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val still by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
        val rest = remember { RoundedCornerShape(MENU_CORNER) }
        val scope = rememberCoroutineScope()
        val mode = rememberMotionMode()
        Box(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxHeight()
                .width(BigScreen.MENU_ROOM)
                .then(if (covered) Modifier.clearAndSetSemantics {} else Modifier)
                .drawBehind {
                    if (over) return@drawBehind
                    val width = size.width * big.part.coerceAtLeast(0f)
                    drawRect(under, Offset(if (rtl) size.width - width else 0f, 0f), Size(width, size.height))
                }
                // Pushed out at its side it goes with the finger (2026-12-28, user). Asked here and not on the menu
                // itself: that moves under the finger, and would be measuring its own way.
                .pointerInput(big, rtl) {
                    val speed = VelocityTracker()
                    var at = 0f
                    val outwards = if (rtl) 1f else -1f
                    fun letGo(perSecond: Float) {
                        scope.launch { big.letGo(perSecond * outwards / size.width, mode) }
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { speed.resetTracking(); at = big.away.value },
                        onDragEnd = { letGo(speed.calculateVelocity().x) },
                        onDragCancel = { letGo(0f) },
                    ) { change, by ->
                        speed.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        at = (at + by * outwards / size.width).coerceIn(0f, 1f)
                        scope.launch { big.away.snapTo(at) }
                    }
                },
        ) {
            val growing by remember(big) { derivedStateOf { big.place.value < 1f } }
            Box(
                Modifier
                    .padding(BigScreen.MENU_MARGIN)
                    .fillMaxSize()
                    .offset {
                        val pushed = big.away.value * BigScreen.MENU_ROOM.toPx() * (if (rtl) 1f else -1f)
                        growth(big, rtl).let { IntOffset((it.x + pushed).roundToInt(), it.y.roundToInt()) }
                    }
                    .graphicsLayer {
                        if (growing) {
                            clip = true
                            shape = GrowingShape(growth(big, rtl))
                            alpha = (big.place.value / 0.2f).coerceIn(0f, 1f)
                        }
                    }
                    .then(
                        // Thicker than a menu's glass: a dozen names must be read over whatever covers lie under it.
                        if (over) Modifier.heldMenuSurface(rest, plate, hairline, still).background(under.copy(alpha = 0.45f), rest)
                        else Modifier.background(plate, rest).border(0.5.dp, hairline, rest),
                    ),
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = ((big.place.value - 0.3f) / 0.5f).coerceIn(0f, 1f) },
                ) {
                    MenuHead(onFold = { big.show(false) })
                    MenuRows(
                        rows = rows,
                        onTab = { big.leaveIfOver(); onTab(it) },
                        onLibrary = { big.leaveIfOver(); onLibrary(it) },
                        onPlaylist = { big.leaveIfOver(); onPlaylist(it) },
                        modifier = Modifier.weight(1f),
                    )
                    account()
                }
            }
        }
    }
}

private fun BigScreen.leaveIfOver() {
    if (!docks) over = false
}

/** Where the menu's corner and its size stand on the way from the pill; all relative to where it rests. */
private class Growth(val x: Float, val y: Float, val left: Float, val width: Float, val height: Float, val corner: Float)

private fun Density.growth(big: BigScreen, rtl: Boolean): Growth {
    val at = big.place.value.coerceIn(0f, 1f)
    val margin = BigScreen.MENU_MARGIN.toPx()
    val width = BigScreen.MENU_WIDTH.toPx()
    val pill = big.pill
    if (at >= 1f || pill.isEmpty) return Growth((if (rtl) 1f else -1f) * (width + margin) * (1f - at), 0f, 0f, width, REST, MENU_CORNER.toPx())
    val wide = lerp(minOf(pill.width, width), width, at)
    // The pill is given in the window; the menu rests [margin] from the window's corner.
    val x = if (rtl) (pill.right - big.windowWidth + margin) * (1f - at) else (pill.left - margin) * (1f - at)
    return Growth(
        x = x,
        y = (pill.top - margin) * (1f - at),
        left = if (rtl) width - wide else 0f,
        width = wide,
        height = lerp(pill.height, big.windowHeight - margin * 2, at),
        corner = lerp(pill.height / 2f, MENU_CORNER.toPx(), at),
    )
}

/** More than any menu is tall: the whole of it. */
private const val REST = 100_000f

private class GrowingShape(private val now: Growth) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Rounded(
        androidx.compose.ui.geometry.RoundRect(
            now.left, 0f, now.left + now.width, minOf(now.height, size.height), CornerRadius(now.corner),
        ),
    )
}

@Composable
private fun MenuHead(onFold: () -> Unit) {
    val haptics = rememberHaptics()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            // Level with the buttons of the page beside it.
            .padding(top = (topWindowInset() + topButtonsDrop() - BigScreen.MENU_MARGIN).coerceAtLeast(0.dp))
            .height(TopBarContentHeight)
            .padding(start = 8.dp, end = 8.dp),
    ) {
        IconButton(onClick = { haptics.play(Haptic.ToggleOff); onFold() }) {
            Icon(SideMenuIcon, stringResource(R.string.side_menu_hide), tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun MenuRows(
    rows: SideMenuRows,
    onTab: (Int) -> Unit,
    onLibrary: (String) -> Unit,
    onPlaylist: (UserPlaylist) -> Unit,
    modifier: Modifier,
) {
    val list = rememberLazyListState()
    val mode = rememberMotionMode()
    val key = MaterialTheme.colorScheme.primary
    val libraryOpen by AppSettings.sideMenuLibrary.collectAsStateWithLifecycle()
    val playlistsOpen by AppSettings.sideMenuPlaylists.collectAsStateWithLifecycle()
    // The mark slides from the row it lay on to the one just chosen, and scrolls with them. Lying still it is the
    // row's own, so it goes along when a group over it is folded.
    val from = remember { mutableFloatStateOf(0f) }
    val travel = remember { Animatable(1f) }
    var marked by remember { mutableStateOf(rows.chosen) }
    fun topOf(row: String): Float? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == row }?.offset?.toFloat()
    LaunchedEffect(rows.chosen) {
        if (marked == rows.chosen) return@LaunchedEffect
        val there = topOf(rows.chosen)
        val here = topOf(marked)
        from.floatValue = if (there != null && here != null) here - there else 0f
        travel.snapTo(if (from.floatValue == 0f) 1f else 0f)
        marked = rows.chosen
        travel.animateTo(1f, MotionSpec.spring(mode, MotionSpec.SnappyStiffness, MotionSpec.SnappyDamping, 0.001f))
    }
    val lies = { travel.value >= 1f }
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(bottom = 8.dp),
        modifier = modifier
            .fillMaxWidth()
            // More below: the last row fades instead of being cut.
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fade = 22.dp.toPx()
                if (list.canScrollForward) drawRect(
                    androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - fade, size.height),
                    Offset(0f, size.height - fade), Size(size.width, fade), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
            }
            .drawBehind {
                if (travel.value >= 1f) return@drawBehind
                val row = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == marked } ?: return@drawBehind
                val inset = ROW_INSET.toPx()
                val top = row.offset + from.floatValue * (1f - travel.value) + 1.dp.toPx()
                val tall = row.size - 2.dp.toPx()
                if (top + tall < 0f || top > size.height) return@drawBehind
                drawRoundRect(key, Offset(inset, top), Size(size.width - inset * 2, tall), CornerRadius(ROW_CORNER.toPx()))
            },
    ) {
        items(rows.tabs.size, key = { "tab:$it" }, contentType = { "row" }) { index ->
            val tab = rows.tabs[index]
            MenuRow(tab.label, marked == "tab:$index", lies, { onTab(index) }) { ink -> MenuGlyph(tab.icon, ink) }
        }
        if (rows.library.isNotEmpty()) {
            item(key = "head:library", contentType = "head") {
                MenuHeading(stringResource(R.string.library), libraryOpen, Modifier.moves(mode, this)) { AppSettings.setSideMenuLibrary(!libraryOpen) }
            }
            if (libraryOpen) items(rows.library, key = { "library:${it.id}" }, contentType = { "row" }) { category ->
                MenuRow(category.label, marked == "library:${category.id}", lies, { onLibrary(category.id) }, Modifier.moves(mode, this)) { ink ->
                    val glyph = category.glyph
                    if (glyph != null) Icon(painterResource(glyph), null, tint = ink, modifier = Modifier.size(28.dp))
                    else category.icon?.let { MenuGlyph(it, ink) }
                }
            }
        }
        if (rows.playlists.isNotEmpty()) {
            item(key = "head:playlists", contentType = "head") {
                MenuHeading(stringResource(R.string.playlists), playlistsOpen, Modifier.moves(mode, this)) { AppSettings.setSideMenuPlaylists(!playlistsOpen) }
            }
            if (playlistsOpen) items(rows.playlists, key = { "playlist:${it.playlistId}" }, contentType = { "playlist" }) { playlist ->
                MenuRow(playlist.title, marked == "playlist:${playlist.playlistId}", lies, { onPlaylist(playlist) }, Modifier.moves(mode, this)) {
                    com.music.bitchord.ui.components.AppleCollectionArtwork(
                        item = remember(playlist) { playlist.asCard() },
                        artPx = 120,
                        modifier = Modifier.size(28.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                }
            }
        }
    }
}

internal fun UserPlaylist.asCard() = ShelfItem(
    title = title, subtitle = subtitle, thumbnailUrl = thumbnailUrl, videoId = null, browseId = null, mosaicArtworkUrls = mosaicArtworkUrls,
)

@Composable
private fun MenuGlyph(icon: ImageVector, ink: Color) = Icon(icon, null, tint = ink, modifier = Modifier.size(22.dp))

/** A row of a group that folds: the others close up over it. */
private fun Modifier.moves(mode: MotionMode, items: LazyItemScope): Modifier = if (mode == MotionMode.OFF) this else with(items) {
    this@moves.animateItem(
        fadeInSpec = tween(FOLD_MS, delayMillis = FOLD_MS / 3),
        placementSpec = MotionSpec.spring(mode, MotionSpec.PageStiffness, 1f, IntOffset(1, 1)),
        fadeOutSpec = tween(FOLD_MS / 2),
    )
}

/** A group's name and the arrow that folds it (2026-12-28, user): it points at the name while the group is away, and down at its rows. */
@Composable
private fun MenuHeading(text: String, open: Boolean, modifier: Modifier, onFold: () -> Unit) {
    val haptics = rememberHaptics()
    val mode = rememberMotionMode()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val turn by animateFloatAsState(if (open) 90f else 0f, MotionSpec.spring(mode, MotionSpec.SnappyStiffness, 1f, 0.1f), label = "menuFold")
    val ink = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = ROW_INSET, end = ROW_INSET, top = 8.dp)
            .clip(RoundedCornerShape(ROW_CORNER))
            .clickable(role = Role.Button) {
                haptics.play(if (open) Haptic.ToggleOff else Haptic.ToggleOn)
                onFold()
            }
            .semantics { if (open) collapse { onFold(); true } else expand { onFold(); true } }
            .padding(start = 12.dp, end = 8.dp)
            .height(34.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = ink,
            modifier = Modifier.padding(start = 2.dp).size(20.dp).graphicsLayer { rotationZ = if (rtl) -turn else turn },
        )
    }
}

@Composable
private fun MenuRow(
    label: String,
    chosen: Boolean,
    /** The mark has arrived, and is this row's own. */
    lies: () -> Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    picture: @Composable (Color) -> Unit,
) {
    val key = MaterialTheme.colorScheme.primary
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val click by rememberUpdatedState(onClick)
    val haptics = rememberHaptics()
    val plain = MaterialTheme.colorScheme.onBackground
    val ink by animateColorAsState(if (chosen) MaterialTheme.colorScheme.onPrimary else plain, tween(INK_MS), label = "menuInk")
    val lit by animateColorAsState(plain.copy(alpha = if (hovered && !chosen) 0.07f else 0f), tween(INK_MS), label = "menuHover")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .padding(horizontal = ROW_INSET, vertical = 1.dp)
            .clip(RoundedCornerShape(ROW_CORNER))
            .drawBehind { drawRect(if (chosen && lies()) key else lit) }
            .hoverable(source)
            .selectable(selected = chosen, role = Role.Tab) {
                haptics.play(Haptic.ToggleOn)
                click()
            }
            .padding(horizontal = 10.dp),
    ) {
        Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) { picture(ink) }
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** The menu's foot: whose app this is, and the way to Settings. */
@Composable
internal fun SideMenuAccount(picture: @Composable () -> Unit, name: String, about: String?, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(0.5.dp).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)))
        val below = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = ROW_INSET, end = ROW_INSET, top = 6.dp, bottom = maxOf(6.dp, below - BigScreen.MENU_MARGIN))
                .clip(RoundedCornerShape(14.dp))
                .selectable(selected = false, role = Role.Button, onClick = onOpen)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            picture()
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!about.isNullOrBlank()) Text(about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A page with its side marked off: the button that shows and folds the menu. */
internal val SideMenuIcon: ImageVector by lazy {
    ImageVector.Builder("SideMenu", 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = androidx.compose.ui.graphics.vector.addPathNodes(
            "M6,5h12a3,3 0 0,1 3,3v8a3,3 0 0,1 -3,3h-12a3,3 0 0,1 -3,-3v-8a3,3 0 0,1 3,-3z M9.5,5v14 M5.4,8.2h1.8 M5.4,10.8h1.8 M5.4,13.4h1.8",
        ),
        stroke = androidx.compose.ui.graphics.SolidColor(Color.Black),
        strokeLineWidth = 1.7f,
        strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
        strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
    ).build()
}

private val MENU_CORNER = 24.dp
private val ROW_HEIGHT = 40.dp
private val ROW_INSET = 10.dp
private val ROW_CORNER = 12.dp

/** How much lighter than the page the menu beside it is; darker on a white one. */
private const val PLATE = 0.075f
private const val COLOUR_MS = 260
private const val INK_MS = 160
private const val FOLD_MS = 180
