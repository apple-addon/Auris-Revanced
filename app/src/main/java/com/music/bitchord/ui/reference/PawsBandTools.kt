package com.music.bitchord.ui.reference

import com.music.bitchord.words.stringResource
import com.music.bitchord.R
import com.music.bitchord.ui.appText
import com.music.bitchord.ui.uiText
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Expand
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.abs

/** The colours a band's card can take. */
internal object PawsBandColours {
    /** Our own bright row-set, over Poweramp's deeper one. */
    val VIVID: List<Int> = listOf(
        0xFF3B30, 0xFF6D00, 0xFFAB00, 0xFFD60A, 0xA4D600, 0x2ECC40,
        0x00C896, 0x00B8D4, 0x0A9BFF, 0x2962FF, 0x5B3DF5, 0x8E24FF,
        0xD500F9, 0xFF2D95, 0xFF4F7B, 0xFF7A59, 0xB0722C, 0x5C7A99,
    ).map(::opaque)

    /** PAWS's EqParamColorSet_Default, its first entry (no colour of its own) being 0 here. */
    val PAWS: List<Int> = listOf(
        0x000000, 0x881100, 0x770000, 0x550000, 0x440000, 0x330000,
        0x113399, 0x001188, 0x000077, 0x000055, 0x000044, 0x000033,
        0x119933, 0x118833, 0x007700, 0x005500, 0x004400, 0x003300,
        0x999933, 0x888833, 0x777700, 0x555500, 0x444400, 0x333300,
        0x888888, 0x777777, 0x666666, 0x444444, 0x333333, 0x222222,
        0x990099, 0x880088, 0x770077, 0x550055, 0x440044, 0x330033,
    ).mapIndexed { i, rgb -> if (i == 0) 0 else opaque(rgb) }

    /** What bands get in turn until the listener picks: 0xFFRRGGBB. */
    private val AUTOMATIC: List<Int> = listOf(
        0x1FA83C, 0xA2A238, 0x1C2BB0, 0x8D18AF, 0x8A1010, 0x8C8C8C, 0x0E8A8A, 0xB0651C,
    ).map(::opaque)

    fun automatic(index: Int): Int = AUTOMATIC[index.mod(AUTOMATIC.size)]

    /** For a band added beside [existing]: the automatic colour used least, so neighbours differ. */
    fun next(existing: List<PowerampEqBand>): Int {
        val used = existing.mapIndexed { i, b -> of(b, i) }
        return AUTOMATIC.minBy { c -> used.count { it == c } * 100 + if (used.lastOrNull() == c) 1 else 0 }
    }

    fun of(band: PowerampEqBand, index: Int): Int = if (band.colour != 0) band.colour else automatic(index)

    private fun opaque(rgb: Int): Int = rgb or (0xFF shl 24)
}

internal fun pawsCardColour(band: PowerampEqBand, index: Int): Color = Color(PawsBandColours.of(band, index))

/**
 * What the listener is doing with the parametric cards: which are ticked, which
 * one is being carried, whose colour is being chosen. Bands have no identity of
 * their own, so each place gets an id here that travels with it.
 */
@Stable
internal class PawsBandTools {
    var ids by mutableStateOf<List<Long>>(emptyList())
        private set

    /** Null while nothing is being selected. */
    var selected by mutableStateOf<Set<Long>?>(null)
        private set
    var colourFor by mutableStateOf<Long?>(null)
    var notice by mutableStateOf<PawsNotice?>(null)

    /** The places the bands are shown in while one is carried, until the moved EQ comes back. */
    var order by mutableStateOf<List<Int>?>(null)
        private set
    var carried by mutableStateOf<Long?>(null)
        private set
    var carriedLeft by mutableFloatStateOf(0f)
        private set
    var autoScroll by mutableFloatStateOf(0f)
        private set

    private var nextId = 0L
    private var coming: List<Long>? = null

    val selecting: Boolean get() = selected != null

    /** Takes in a new band list. Called while composing, before anything reads the ids. */
    fun adopt(count: Int) {
        val next = coming?.takeIf { it.size == count }
            ?: (ids.take(count) + List((count - ids.size).coerceAtLeast(0)) { nextId++ })
        coming = null
        if (next != ids) ids = next
        if (order != null) order = null
        if (carried != null) carried = null
        if (autoScroll != 0f) autoScroll = 0f
        selected?.let { s -> val kept = s.intersect(next.toSet()); if (kept.size != s.size) selected = kept }
        if (colourFor != null && colourFor !in next) colourFor = null
    }

    fun places(of: Set<Long>): Set<Int> = ids.mapIndexedNotNullTo(mutableSetOf()) { i, id -> i.takeIf { id in of } }

    fun startSelecting(id: Long) {
        selected = setOf(id)
    }

    fun toggle(id: Long) {
        val now = selected ?: emptySet()
        selected = if (id in now) now - id else now + id
    }

    fun stopSelecting() {
        selected = null
    }

    fun toggleAll() {
        selected = if (selected?.size == ids.size) emptySet() else ids.toSet()
    }

    /** Toggles all items in a range between already checked items. */
    fun toggleRange() {
        val now = selected ?: return
        val at = places(now)
        if (at.size < 2) return
        val inside = (at.min()..at.max()).map { ids[it] }
        selected = if (inside.all { it in now }) setOf(inside.first(), inside.last()) else now + inside
    }

    /** The bands an action on [id] is for: all the ticked ones when it is one of them. */
    fun targets(id: Long): Set<Int> = places(selected?.takeIf { id in it } ?: setOf(id))

    fun willRemove(places: Set<Int>) {
        coming = ids.filterIndexed { i, _ -> i !in places }
    }

    fun carry(id: Long, list: LazyListState) {
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id } ?: return
        if (order == null) order = ids.indices.toList()
        carriedLeft = item.offset.toFloat()
        carried = id
    }

    fun carryBy(dx: Float, list: LazyListState, edge: Float, speed: Float) {
        val id = carried ?: return
        carriedLeft += dx
        val view = list.layoutInfo
        val item = view.visibleItemsInfo.firstOrNull { it.key == id } ?: return
        val places = order ?: return
        val centre = carriedLeft + item.size / 2f
        val target = view.visibleItemsInfo.firstOrNull {
            it.key is Long && it.key != id && centre >= it.offset && centre <= it.offset + it.size
        }
        if (target != null) {
            // The list holds its place by the key of its first visible card;
            // moving that card would take the whole row along.
            val first = list.firstVisibleItemIndex
            val firstOffset = list.firstVisibleItemScrollOffset
            order = places.toMutableList().apply { add(target.index, removeAt(item.index)) }
            if (item.index == first || target.index == first) list.requestScrollToItem(first, firstOffset)
        }
        val at = (order ?: places).indexOf(ids.indexOf(id))
        autoScroll = when {
            at > 0 && carriedLeft < view.viewportStartOffset - edge && list.canScrollBackward -> -speed
            at < places.lastIndex && carriedLeft + item.size > view.viewportEndOffset + edge && list.canScrollForward -> speed
            else -> 0f
        }
    }

    /** The order to save, or null when nothing moved. */
    fun drop(): List<Int>? {
        autoScroll = 0f
        carried = null
        val places = order ?: return null
        if (places == ids.indices.toList()) {
            order = null
            return null
        }
        coming = places.map { ids[it] }
        return places
    }

    /** The moved EQ never came back as a new one (two equal bands swapped). */
    fun settle() {
        if (carried != null || order == null) return
        coming?.let { ids = it }
        coming = null
        order = null
    }
}

internal data class PawsNotice(val icon: ImageVector, val title: String, val text: String)

internal val PAWS_LOCKED_NOTICE =
    PawsNotice(Icons.Rounded.Lock, "Band is locked", "Tap its lock, or select it and use Lock/unlock")

/** Scrolls the cards along while a carried one is held against an edge. */
@Composable
internal fun PawsCarryScroll(tools: PawsBandTools, list: LazyListState) {
    val density = LocalDensity.current
    LaunchedEffect(tools.autoScroll) {
        if (tools.autoScroll == 0f) return@LaunchedEffect
        val (edge, speed) = with(density) { CARRY_EDGE.toPx() to CARRY_SPEED.toPx() }
        var previous = withFrameNanos { it }
        while (tools.carried != null && tools.autoScroll != 0f) {
            val now = withFrameNanos { it }
            val seconds = ((now - previous) / 1_000_000_000f).coerceAtMost(1f / 30f)
            previous = now
            if (list.scrollBy(tools.autoScroll * seconds) == 0f) break
            tools.carryBy(0f, list, edge, speed)
        }
    }
    LaunchedEffect(tools.order, tools.carried) {
        if (tools.order != null && tools.carried == null) {
            delay(400)
            tools.settle()
        }
    }
}

private val CARRY_EDGE = 24.dp
private val CARRY_SPEED = 620.dp

/** The grip along a card's foot while selecting: carries the card left or right. */
@Composable
internal fun PawsCarryHandle(
    id: Long,
    tools: PawsBandTools,
    list: LazyListState,
    onDropped: (List<Int>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dropped by rememberUpdatedState(onDropped)
    val haptic = com.music.bitchord.ui.components.rememberLiquidGlassHaptics()
    val dragLabel = stringResource(R.string.drag_to_reorder)
    Box(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(pawsTone(Color(0xCC3C3C3C)))
            .semantics { contentDescription = dragLabel }
            .pointerInput(id, list) {
                detectHorizontalDragGestures(
                    onDragStart = { haptic(); tools.carry(id, list) },
                    onDragEnd = { tools.drop()?.let(dropped) },
                    onDragCancel = { tools.drop()?.let(dropped) },
                ) { change, dx ->
                    change.consume()
                    tools.carryBy(dx, list, CARRY_EDGE.toPx(), CARRY_SPEED.toPx())
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(width = 26.dp, height = 18.dp)) {
            val mid = size.width / 2f
            val gap = 3.dp.toPx()
            listOf(-1f, 1f).forEach { side ->
                drawPath(
                    Path().apply {
                        moveTo(mid + side * gap, 0f)
                        lineTo(mid + side * gap, size.height)
                        lineTo(mid + side * size.width / 2f, size.height / 2f)
                        close()
                    },
                    pawsTone(Color.White),
                )
            }
        }
    }
}

/** Over a locked card's controls: it stops them and says why, and lets the row scroll. */
@Composable
internal fun PawsLockShield(onTouched: () -> Unit, modifier: Modifier = Modifier) {
    val touched by rememberUpdatedState(onTouched)
    Box(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    val move = change.position - down.position
                    if (change.isConsumed || abs(move.x) > viewConfiguration.touchSlop) break
                    if (!change.pressed || abs(move.y) > viewConfiguration.touchSlop) {
                        touched()
                        break
                    }
                }
            }
        },
    )
}

/**
 * What floats over the equalizer while bands are worked on: the selection bar,
 * the colour picker and the short notices. The page under them stays as it is.
 */
@Composable
internal fun BoxScope.PawsBandOverlays(
    tools: PawsBandTools,
    state: PowerampEqState,
    onStateChange: (PowerampEqState) -> Unit,
) {
    val bands = state.effectiveBands()
    BackHandler(enabled = tools.selecting) { tools.stopSelecting() }
    BackHandler(enabled = tools.colourFor != null) { tools.colourFor = null }
    LaunchedEffect(tools.notice) {
        if (tools.notice != null) {
            delay(2_500)
            tools.notice = null
        }
    }

    AnimatedVisibility(
        visible = tools.selecting,
        modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 8.dp),
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        PawsSelectionBar(
            tools = tools,
            total = bands.size,
            anyUnlocked = tools.places(tools.selected.orEmpty()).any { bands.getOrNull(it)?.locked == false },
            onDelete = {
                val places = tools.places(tools.selected.orEmpty())
                val open = places.filterTo(mutableSetOf()) { bands.getOrNull(it)?.locked == false }
                val keep = PowerampEqReducer.minimumBands(state)
                when {
                    open.isEmpty() -> tools.notice = PAWS_LOCKED_NOTICE
                    bands.size - open.size < keep -> tools.notice =
                        PawsNotice(Icons.Rounded.Delete, "Not deleted", "The equalizer keeps at least one band")
                    else -> {
                        tools.willRemove(open)
                        onStateChange(PowerampEqReducer.removeBands(state, open))
                        if (open.size == places.size) tools.stopSelecting() else tools.notice = PAWS_LOCKED_NOTICE
                    }
                }
            },
            onLock = { lock ->
                onStateChange(PowerampEqReducer.setBandsLocked(state, tools.places(tools.selected.orEmpty()), lock))
            },
            onColour = { tools.colourFor = tools.ids.firstOrNull { it in tools.selected.orEmpty() } },
        )
    }

    val picking = tools.colourFor
    if (picking != null) {
        // A tap beside the picker closes it; the cards stay in view, undimmed.
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { tools.colourFor = null } })
    }
    AnimatedVisibility(
        visible = picking != null,
        modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 8.dp),
        enter = scaleIn(initialScale = 0.92f) + fadeIn(),
        exit = scaleOut(targetScale = 0.92f) + fadeOut(),
    ) {
        val id = picking ?: return@AnimatedVisibility
        val place = tools.ids.indexOf(id)
        val band = bands.getOrNull(place) ?: return@AnimatedVisibility
        PawsColourPicker(
            current = PawsBandColours.of(band, place),
            onPick = { onStateChange(PowerampEqReducer.setBandsColour(state, tools.targets(id), it)) },
        )
    }

    AnimatedVisibility(
        visible = tools.notice != null,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = if (tools.selecting) 138.dp else 84.dp),
        enter = slideInVertically { it / 2 } + fadeIn(),
        exit = fadeOut(),
    ) {
        // Kept for the fade: the notice itself is gone by then.
        val last = remember { mutableStateOf(tools.notice) }
        tools.notice?.let { last.value = it }
        val notice = last.value ?: return@AnimatedVisibility
        Row(
            Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(pawsTone(Color(0xFF333333)))
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(notice.icon, null, tint = pawsTone(Color.White), modifier = Modifier.size(22.dp))
            Column {
                Text(uiText(notice.title), style = PawsLabel.copy(fontSize = 14.sp))
                Text(uiText(notice.text), style = PawsValue.copy(color = pawsTone(Color(0xFFD0D0D0))))
            }
        }
    }
}

@Composable
private fun PawsSelectionBar(
    tools: PawsBandTools,
    total: Int,
    anyUnlocked: Boolean,
    onDelete: () -> Unit,
    onLock: (Boolean) -> Unit,
    onColour: () -> Unit,
) {
    // Kept as it was while the bar slides away.
    val count = tools.selected?.size ?: 0
    var help by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(pawsTone(Color(0xFF232323)))
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Row(
            Modifier.fillMaxWidth().height(50.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PawsBarOption(
                if (count == total) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                "All", true, tools::toggleAll,
            )
            PawsBarOption(Icons.Rounded.Expand, "Range", count >= 2, tools::toggleRange)
            Text(
                "$count / $total",
                style = PawsLabel.copy(fontSize = 14.sp),
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            PawsBarIcon(Icons.AutoMirrored.Rounded.HelpOutline, "Help") { help = !help }
            PawsBarIcon(Icons.Rounded.Close, uiText("Stop selecting"), tools::stopSelecting)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(pawsTone(Color(0xFF343434))))
        AnimatedContent(help, label = "band help") { showing ->
            if (showing) {
                Text(
                    "Tick bands to work on several at once. Range ticks, or unticks, everything between the first and " +
                        "last ticked band. Drag the grip at a band's foot to move it.",
                    style = PawsValue,
                    modifier = Modifier.fillMaxWidth().clickable { help = false }.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            } else {
                Row(Modifier.fillMaxWidth().padding(6.dp)) {
                    PawsBarAction(Icons.Rounded.Delete, "Delete", count > 0, onDelete)
                    PawsBarAction(
                        if (anyUnlocked || count == 0) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        "Lock/unlock", count > 0,
                    ) { onLock(anyUnlocked) }
                    PawsBarAction(Icons.Rounded.Palette, "Colour", count > 0, onColour)
                }
            }
        }
    }
}

@Composable
private fun PawsBarOption(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .height(40.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.35f }
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = pawsTone(Color.White), modifier = Modifier.size(20.dp))
        Text(label, style = PawsLabel)
    }
}

@Composable
private fun PawsBarIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = pawsTone(Color.White), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun RowScope.PawsBarAction(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .graphicsLayer { alpha = if (enabled) 1f else 0.35f }
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = pawsTone(Color.White), modifier = Modifier.size(22.dp))
        Text(label, style = PawsLabel.copy(fontSize = 12.sp))
    }
}

/** Every colour on one sheet: ours, then Poweramp's. Each tap is seen on the card at once. */
@Composable
private fun PawsColourPicker(current: Int, onPick: (Int) -> Unit) {
    val most = com.music.bitchord.ui.theme.windowHeightDp() * 0.56f
    Column(
        Modifier
            .widthIn(max = 380.dp)
            .fillMaxWidth()
            .heightIn(max = most)
            .clip(RoundedCornerShape(26.dp))
            .background(pawsTone(Color(0xFF232323)))
            .border(1.dp, pawsTone(Color(0xFF383838)), RoundedCornerShape(26.dp))
            .pointerInput(Unit) { detectTapGestures { } }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        (PawsBandColours.VIVID + PawsBandColours.PAWS).chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { colour -> PawsSwatch(colour, colour == current) { onPick(colour) } }
            }
        }
    }
}

@Composable
private fun RowScope.PawsSwatch(colour: Int, chosen: Boolean, onClick: () -> Unit) {
    val ring by animateColorAsState(if (chosen) pawsTone(Color.White) else pawsTone(Color(0x33FFFFFF)), label = "swatch ring")
    Box(
        Modifier
            .weight(1f)
            .height(42.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = if (colour == 0) appText("Automatic colour") else "Colour #%06X".format(colour and 0xFFFFFF)
                selected = chosen
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (colour == 0) Color.Transparent else Color(colour))
                .border(if (chosen) 3.dp else 1.dp, ring, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (colour == 0) Text("A", style = PawsLabel.copy(color = PawsColors.TextDim))
        }
    }
}

/** Marks on a card, dark on a bright colour and light on a deep one. */
internal fun pawsCardInk(card: Color): Color = if (card.luminance() > 0.12f) (Color(0xE6000000)) else (Color(0xCCFFFFFF))
