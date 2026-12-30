package com.music.bitchord.ui.player

import com.music.bitchord.ui.motion.smooth
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp

/**
 * What the player's bar and the open player both have, besides the cover (2026-12-28, user: "why can't we have smooth
 * transitions of the title, the buttons and the cover"). There is one of each on screen: it leaves its place in the bar,
 * grows and arrives at its place in the player, and goes back the same way.
 *
 * Until then the bar's row was built a second time inside the player's panel and faded over the player's own. The song was
 * named twice or not at all on the way, and building that row in the middle of the slide cost the longest frame of it.
 */
enum class DockSlot { TITLE, EXPLICIT, ARTIST, PREVIOUS, PLAY, NEXT, LYRICS, QUEUE }

private val DockSlot.isName: Boolean get() = this <= DockSlot.ARTIST

/** One of them as it stands in the bar, and as it looks there. [size] is its type's or its drawing's, in pixels. */
internal class MiniSlot(val at: LayoutCoordinates, val layer: GraphicsLayer, val size: Float)

/** Says where in the bar [slot] stands and how it looks. Nothing of the bar moves or is drawn differently for it. */
@Composable
fun Modifier.miniSlot(dock: PlayerDock?, slot: DockSlot, size: Float): Modifier {
    if (dock == null) return this
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val layer = rememberGraphicsLayer()
    DisposableEffect(dock, slot) { onDispose { placed[0]?.let { dock.releaseMini(slot, it) } } }
    return onPlaced {
        placed[0] = it
        dock.reportMini(slot, MiniSlot(it, layer, size))
    }.drawWithContent {
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
    }
}

/** What the names in the bar are cut at. */
@Composable
fun Modifier.miniNames(dock: PlayerDock?): Modifier = if (dock == null) this else onPlaced { dock.miniNames = it }

/** One of them as the player draws it, recorded while it flies. */
internal class Flyer(val layer: GraphicsLayer) {
    var at: LayoutCoordinates? = null
    var size = 0f
}

/** The flights of one player. [open] is 1 with the player fully up, or with no bar to fly to. */
internal class DockFlights(val dock: PlayerDock, private val frame: DockFrame, private val open: () -> Float) {
    private val flyers = arrayOfNulls<Flyer>(DockSlot.entries.size)

    /** The column the names stand in: what they are cut at. */
    var names: LayoutCoordinates? = null

    /** How much of the names there is to see in the player: none with the words over the whole of it. */
    var namesShown: () -> Float = { 1f }

    /** On the way, or in the bar. Turns only as the player leaves its place and comes back to it. */
    val moving: Boolean by derivedStateOf { open() < 1f }

    fun join(slot: DockSlot, flyer: Flyer) { flyers[slot.ordinal] = flyer }
    fun leave(slot: DockSlot, flyer: Flyer) { if (flyers[slot.ordinal] === flyer) flyers[slot.ordinal] = null }
    fun flies(slot: DockSlot, flyer: Flyer): Boolean = moving && flyers[slot.ordinal] === flyer && dock.mini(slot) != null

    /** All of them where they are in this frame, over the player. */
    fun draw(scope: DrawScope, sleeve: GraphicsLayer) {
        if (!moving) return
        val t = open()
        sleeveSize = sleeve.size.toSize()
        val host = frame.host?.takeIf { it.isAttached } ?: return
        val anchor = frame.anchor ?: return
        val down = dock.placedOffset() ?: return
        val mini = dock.miniArtOnScreen() ?: return
        // Everything in the player's own pixels, where it stands in this frame.
        fun Rect.here() = translate(-anchor.x, -anchor.y - down)
        fun LayoutCoordinates.onScreen() = positionOnScreen().let { Rect(it, size.toSize()) }
        val trip = CoverTrip(
            mini = mini.here(),
            open = frame.openCover ?: return,
            now = Rect(Offset(frame.portalLeft, frame.portalTop), sleeve.size.toSize() * frame.portalScale),
            down = down,
            rest = down - restUp(),
        )
        val column = names?.takeIf { it.isAttached }?.let { host.localBoundingBoxOf(it, clipBounds = false) }
        val barColumn = dock.miniNames?.takeIf { it.isAttached }?.onScreen()?.here()
        val head = place(host, DockSlot.TITLE)?.top
        // Both are the same thing in the same place, but not letter for letter: one turns into the other while it is fast,
        // in two or three pictures. Near the bar, where the way ends slowly, the title was read double (2026-12-29).
        val turned = ((t - TURNS_FROM) / (TURNED_BY - TURNS_FROM)).coerceIn(0f, 1f)
        // The panel is told in the window's pixels, which in a window beside another app are not the screen's.
        val window = host.positionOnScreen().y - host.positionInWindow().y
        val panel = dock.panelBounds(host.size.toSize())
        val lowest = panel.bottom + window - anchor.y - down
        val across = host.positionOnScreen().x - host.positionInWindow().x - anchor.x
        // Where the buttons are in this picture: a name ends at the one that stands at its height.
        val buttons = DockSlot.entries.mapNotNull { slot ->
            if (slot.isName) return@mapNotNull null
            val bar = dock.mini(slot) ?: return@mapNotNull null
            val flyer = flyers[slot.ordinal]?.takeIf { it.size > 0f } ?: return@mapNotNull null
            val to = place(host, slot) ?: return@mapNotNull null
            val side = lerp(bar.size, flyer.size, t)
            Rect(trip.button(bar.at.onScreen().here(), to, t, late = slot >= DockSlot.LYRICS, lowest = lowest), side / 2f)
        }
        for (slot in DockSlot.entries) {
            val bar = dock.mini(slot) ?: continue
            val flyer = flyers[slot.ordinal]
            val from = bar.at.onScreen().here()
            val shown = if (slot.isName) namesShown() else 1f
            val to = if (shown > 0f && flyer != null && flyer.size > 0f && flyer.layer.size.height > 0) place(host, slot) else null
            if (flyer == null || to == null) {
                // The player has none of it now: the bar's stays where it is and goes.
                bar.layer.alpha = (1f - 5f * t).coerceIn(0f, 1f)
                if (bar.layer.alpha > 0f) scope.lay(bar.layer, from.left, from.top, 1f)
                continue
            }
            // Above the player's own size, which is less than laid out beside the words and the queue.
            val size = lerp(bar.size / flyer.size, to.height / flyer.layer.size.height, t)
            val barSize = size * flyer.size / bar.size
            // Letters give way to each other; a drawing is the same drawing and stays whole.
            bar.layer.alpha = if (slot.isName) 1f - turned else (2f - 2f * turned).coerceIn(0f, 1f)
            flyer.layer.alpha = (if (slot.isName) turned else (2f * turned).coerceIn(0f, 1f)) * lerp(1f, shown, t)
            if (slot.isName) {
                val under = trip.goesUnder(from, to)
                if (under) {
                    bar.layer.alpha = 1f - smooth(0f, NAMES_GONE, t)
                    flyer.layer.alpha = smooth(NAMES_COME, NAMES_THERE, t) * lerp(1f, shown, t)
                }
                val there = trip.name(from, to, head ?: to.top, t)
                for (mine in arrayOf(true, false)) {
                    val layer = if (mine) bar.layer else flyer.layer
                    if (layer.alpha <= 0f) continue
                    // The bar's own line leaves as it stands there, beside the cover.
                    val leaves = mine && under
                    val at = if (leaves) trip.beside(from) else there
                    val by = if (leaves) 1f else if (mine) barSize else size
                    val on = if (leaves) 0f else t
                    val high = layer.size.height * by
                    val line = Rect(at.x, at.y - high / 2f, at.x, at.y + high / 2f)
                    val near = mini.width * NEAR
                    val soft = mini.width * SOFT
                    val end = if (column == null || barColumn == null) null else if (trip.mirrored) {
                        trip.reach(line, (barColumn.left - from.right) * barSize, column.left - to.right, panel.left + across, buttons, near, soft, on)
                    } else {
                        trip.reach(line, (barColumn.right - from.left) * barSize, column.right - to.left, panel.right + across, buttons, near, soft, on)
                    }
                    scope.upTo(line, end, trip.mirrored, soft) {
                        lay(layer, if (trip.mirrored) at.x - layer.size.width * by else at.x, at.y - layer.size.height * by / 2f, by)
                    }
                }
            } else {
                val at = trip.button(from, to, t, late = slot >= DockSlot.LYRICS, lowest = lowest)
                for ((layer, by) in arrayOf(bar.layer to barSize, flyer.layer to size)) if (layer.alpha > 0f) scope.lay(
                    layer, at.x - layer.size.width * by / 2f, at.y - layer.size.height * by / 2f, by,
                )
            }
        }
    }

    /** How far the title is from its place in the player: the star and the menu beside it keep to it. */
    fun titleAway(): Float {
        if (!moving) return 0f
        val host = frame.host?.takeIf { it.isAttached } ?: return 0f
        val anchor = frame.anchor ?: return 0f
        val down = dock.placedOffset() ?: return 0f
        val mini = dock.miniArtOnScreen() ?: return 0f
        val bar = dock.mini(DockSlot.TITLE) ?: return 0f
        val to = place(host, DockSlot.TITLE) ?: return 0f
        fun Rect.here() = translate(-anchor.x, -anchor.y - down)
        val from = bar.at.takeIf { it.isAttached }?.let { Rect(it.positionOnScreen(), it.size.toSize()) }?.here() ?: return 0f
        val trip = CoverTrip(mini.here(), frame.openCover ?: return 0f, Rect(Offset(frame.portalLeft, frame.portalTop), sleeveSize * frame.portalScale), down)
        return trip.name(from, to, to.top, open()).y - to.center.y + restUp()
    }

    /**
     * How much is seen of what stands in the middle of the player's lowest row: the words' button comes past it from the
     * bar's far end, and the two were read as one mark there (2026-12-29).
     */
    fun clearOfWords(): Float {
        if (!moving || dock.mini(DockSlot.LYRICS) == null) return 1f
        val x = ((open() - CLEAR_FROM) / (CLEAR_BY - CLEAR_FROM)).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /**
     * How much higher the rest of the player is drawn than the panel carries it: it keeps to the cover and the names. It came
     * up with the panel, over the whole height of the window, and the seek bar ran through the play button (the user's film,
     * 2026-12-30). Nothing where the names stand beside the cover.
     */
    fun restUp(): Float {
        if (!moving) return 0f
        val host = frame.host?.takeIf { it.isAttached } ?: return 0f
        val cover = frame.openCover ?: return 0f
        val title = place(host, DockSlot.TITLE) ?: return 0f
        val aside = title.left > cover.right - cover.width * 0.25f || title.right < cover.left + cover.width * 0.25f
        if (aside || title.center.y <= cover.center.y) return 0f
        return (dock.placedOffset() ?: return 0f) * (1f - restKeeps(frame.ride, open()))
    }

    /** A button of the row that the bar has none of comes where it belongs, level with those that arrive there. */
    fun comesUp(slot: DockSlot): Float {
        if (!moving || slot.isName || slot >= DockSlot.LYRICS || dock.mini(slot) != null) return 0f
        val host = frame.host?.takeIf { it.isAttached } ?: return 0f
        val anchor = frame.anchor ?: return 0f
        val down = dock.placedOffset() ?: return 0f
        val mini = dock.miniArtOnScreen() ?: return 0f
        val bar = dock.mini(DockSlot.PLAY)?.at?.takeIf { it.isAttached } ?: return 0f
        val to = place(host, DockSlot.PLAY) ?: return 0f
        fun Rect.here() = translate(-anchor.x, -anchor.y - down)
        val cover = frame.openCover ?: return 0f
        if (to.center.y <= cover.bottom) return 0f
        val rest = down - restUp()
        val play = CoverTrip(mini.here(), cover, cover, down, rest).button(Rect(bar.positionOnScreen(), bar.size.toSize()).here(), to, open())
        return rest - (play.y + down - to.center.y)
    }

    /** The cover's own size, as last drawn. */
    private var sleeveSize = Size.Zero

    private fun place(host: LayoutCoordinates, slot: DockSlot): Rect? =
        flyers[slot.ordinal]?.at?.takeIf { it.isAttached }?.let { host.localBoundingBoxOf(it, clipBounds = false) }
}

/** Draws a line of names from [line]'s edge up to [end], where it gives way softly: a hard cut left half a letter. */
private fun DrawScope.upTo(line: Rect, end: Float?, mirrored: Boolean, soft: Float, draw: DrawScope.() -> Unit) {
    if (end == null) return draw()
    val room = (if (mirrored) Rect(end, line.top, line.left, line.bottom) else Rect(line.left, line.top, end, line.bottom)).inflate(1f)
    if (room.width <= 2f || room.height <= 2f) return
    val gone = minOf(soft, room.width / 2f)
    drawIntoCanvas { canvas ->
        canvas.saveLayer(room, Paint())
        clipRect(room.left, room.top, room.right, room.bottom) {
            draw()
            val (from, to) = if (mirrored) room.left + gone to room.left else room.right - gone to room.right
            drawRect(
                Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = from, endX = to),
                Offset(minOf(from, to), room.top), Size(gone, room.height), blendMode = BlendMode.DstIn,
            )
        }
        canvas.restore()
    }
}

private fun DrawScope.lay(layer: GraphicsLayer, left: Float, top: Float, size: Float) =
    translate(left, top) { scale(size, size, pivot = Offset.Zero) { drawLayer(layer) } }

internal val LocalDockFlights = staticCompositionLocalOf<DockFlights?> { null }

/** What the player's names are cut at. */
@Composable
internal fun Modifier.dockNames(): Modifier {
    val flights = LocalDockFlights.current ?: return this
    return onPlaced { flights.names = it }
}

/** Beside the title, at its height also while it flies. */
@Composable
internal fun Modifier.besideDockNames(): Modifier {
    val flights = LocalDockFlights.current ?: return this
    return graphicsLayer { translationY = flights.titleAway() }
}

/** Stands where the words' button comes past: see [DockFlights.clearOfWords]. */
@Composable
internal fun Modifier.givesWayToDock(): Modifier {
    val flights = LocalDockFlights.current ?: return this
    return graphicsLayer { alpha = flights.clearOfWords() }
}

/** The player's own end of [slot]'s flight. While it flies it is drawn by the player over everything, and not here. */
@Composable
internal fun Modifier.dockFlight(slot: DockSlot?, size: Float): Modifier {
    val flights = LocalDockFlights.current
    if (flights == null || slot == null) return this
    val layer = rememberGraphicsLayer()
    val flyer = remember(layer) { Flyer(layer) }
    flyer.size = size
    DisposableEffect(flights, slot, flyer) {
        flights.join(slot, flyer)
        onDispose { flights.leave(slot, flyer) }
    }
    return onPlaced { flyer.at = it }.drawWithContent { flown(flights, slot, flyer) }
}

private fun ContentDrawScope.flown(flights: DockFlights, slot: DockSlot, flyer: Flyer) {
    if (flights.flies(slot, flyer)) return flyer.layer.record { this@flown.drawContent() }
    val up = flights.comesUp(slot)
    if (up == 0f) drawContent() else translate(top = -up) { this@flown.drawContent() }
}

/**
 * The cover's way, and the ways of everything else beside it: from the bar's [mini] to the player's [open], [now] in this
 * frame. All in one set of pixels. The others are led by the cover and not by lines of their own, so that they never lie
 * on it. A name stands beside a small cover and under a large one: there it goes at the one place and comes at the other. It
 * went round the cover's corner until 2026-12-30, and was seen running right, down and left again (the user's film).
 * [down] is how far below its place the player is in this frame, and [rest] how far everything in it that does not fly.
 */
internal class CoverTrip(val mini: Rect, val open: Rect, val now: Rect, private val down: Float = 0f, private val rest: Float = 0f) {
    /** Read from the right, with the cover at the right end of the bar. Set by the first name that is asked for. */
    var mirrored = false
        private set

    private fun smooth(from: Float, to: Float, t: Float): Float {
        val x = ((t - from) / (to - from)).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    private fun Rect.flip() = Rect(-right, top, -left, bottom)

    /** Whether [to] stands under the open cover, or on the foot of one that fills the screen, and not beside it. */
    private fun under(to: Rect) = to.center.y > open.center.y && to.left < open.right - open.width * 0.25f

    /** Whether a name goes from beside the cover to under it. */
    fun goesUnder(from: Rect, to: Rect): Boolean {
        mirrored = from.center.x < mini.center.x
        return if (mirrored) CoverTrip(mini.flip(), open.flip(), now.flip(), down, rest).under(to.flip()) else under(to)
    }

    /** Where a name of the bar goes: at the side of the cover, which grows. */
    fun beside(from: Rect): Offset {
        val y = now.center.y + from.center.y - mini.center.y
        return if (from.center.x < mini.center.x) Offset(now.left + from.right - mini.left, y) else Offset(now.right + from.left - mini.right, y)
    }

    /**
     * Where a line of names is: the edge it is read from, and its middle. [head] is the top of the first line, so that the
     * others keep below it on the way.
     */
    fun name(from: Rect, to: Rect, head: Float, t: Float): Offset {
        mirrored = from.center.x < mini.center.x
        if (!mirrored) return way(mini, open, now, from, to, head, t)
        val at = CoverTrip(mini.flip(), open.flip(), now.flip(), down, rest).way(mini.flip(), open.flip(), now.flip(), from.flip(), to.flip(), head, t)
        return Offset(-at.x, at.y)
    }

    private fun way(mini: Rect, open: Rect, now: Rect, from: Rect, to: Rect, head: Float, t: Float): Offset {
        val beside = now.right + lerp(from.left - mini.right, to.left - open.right, t)
        if (!under(to)) return Offset(beside, level(mini, open, now, from, to, t))
        // Close under the cover while there is little room below it.
        val close = (to.center.y - head) * lerp(from.height / to.height.coerceAtLeast(1f), 1f, t) + mini.height * CLOSE_UNDER
        return Offset(now.left + to.left - open.left, now.bottom + lerp(close, to.center.y - open.bottom, t))
    }

    /**
     * How far a [line] of names may be read: as [long] as its column in the player lets it be there, but not over the panel's
     * edge and no further than a button that stands at its height, [near] which it never comes. In the bar it is
     * [barLong], as in the bar's, at the size the letters have now. The column moves along with the line: in an upright player it is only as wide as its words, and cut at its place
     * there a title on its way read "I Love You B" (2026-12-29). [soft] is the length over which it gives way at its end:
     * behind the words, which end by themselves at their column.
     */
    fun reach(line: Rect, barLong: Float, long: Float, panelEnd: Float, buttons: List<Rect>, near: Float, soft: Float, t: Float): Float {
        if (mirrored) {
            return -CoverTrip(mini.flip(), open.flip(), now.flip(), down, rest).reach(line.flip(), -barLong, -long, -panelEnd, buttons.map { it.flip() }, near, soft, t)
        }
        var end = minOf(line.left + long + soft, panelEnd - near)
        for (button in buttons) {
            if (button.center.x <= line.left) continue
            val apart = kotlin.math.abs(button.center.y - line.center.y) - (button.height + line.height) / 2f
            end = lerp(minOf(end, button.left - near), end, smooth(0f, near, apart))
        }
        return maxOf(lerp(line.left + barLong + soft, end, smooth(0f, BAR_UNTIL, t)), line.left)
    }

    /** Whether a button's place [to] is under the open cover, or on the foot of one that fills the screen. */
    private fun below(to: Rect) =
        to.center.y > open.bottom || to.center.y > open.center.y && to.center.x > open.left && to.center.x < open.right

    /** The height on the screen of a button between [from] in the bar and [to] in the player. */
    private fun row(from: Float, to: Float, t: Float): Float {
        if (from <= to) return lerp(from, to, 1f - (1f - t) * (1f - t))
        val comes = to + rest
        // The turn from waiting to going, made round.
        val round = minOf(mini.height, (from - to) * 0.5f)
        val near = (round - kotlin.math.abs(from - comes)).coerceAtLeast(0f)
        return minOf(from, comes) - near * near / (4f * round)
    }

    /** How high something stands that is beside the cover at both ends: led by the cover at first, and in its own place in
     *  the player before the player's lines can be seen. Until 2026-12-29 the buttons ran over the seek bar. */
    private fun level(mini: Rect, open: Rect, now: Rect, from: Rect, to: Rect, t: Float): Float {
        val led = now.center.y + lerp(from.center.y - mini.center.y, to.center.y - open.center.y, t)
        return lerp(led, to.center.y, smooth(SETTLES_FROM, SETTLED_BY, t))
    }

    /**
     * The middle of a button. Under an upright player's cover it goes the short way over the screen, from where it is in the bar
     * to where it is in the player: it was led by the panel, down to its lower edge and up again (the user's film, 2026-12-30).
     * Where that is higher than the bar, it waits at the bar's height until its row comes by, and goes on as one of it.
     * [late]: the words and the queue, last in the bar's row and first in one of their own below it. They go down before
     * they go across, or they cross the button beside them. [lowest]: the end of what is seen of the player yet.
     */
    fun button(from: Rect, to: Rect, t: Float, late: Boolean = false, lowest: Float = Float.POSITIVE_INFINITY): Offset =
        if (below(to)) Offset(
            lerp(from.center.x, to.center.x, smooth(0f, 1f, t)),
            row(from.center.y + down, to.center.y, t) - down,
        ) else Offset(
            lerp(from.center.x, to.center.x, if (late) smooth(LATE_FROM, 1f, t) else t),
            held(level(mini, open, now, from, to, t), from, lowest),
        )

    /** Not below what is seen of the player: its place there may be under the edge still. In the bar itself it stands lower. All of a row keep the same distance, or they step up and down. */
    private fun held(y: Float, from: Rect, lowest: Float) = minOf(y, maxOf(lowest - mini.height * EDGE, from.center.y))
}

/** Under an upright player's cover: by here the bar's names have gone, and between these two the player's come. */
internal const val NAMES_GONE = 0.14f
internal const val NAMES_COME = 0.36f
private const val NAMES_THERE = 0.64f

/** The share of the panel's way that the rest of the player goes, one piece with its cover, which rides [ride] of it, [t] of the way up. */
internal fun restKeeps(ride: Float, t: Float): Float = (ride * (1f + t)).coerceIn(0f, 1f)

/** How near a name comes to a button, over what length it gives way there, both in covers of the bar, and how long it ends as in the bar. */
private const val NEAR = 0.18f
private const val SOFT = 0.4f
private const val BAR_UNTIL = 0.1f

/** How far under the cover they are until then, in heights of the bar's cover. */
private const val CLOSE_UNDER = 0.14f

/** How far a button keeps from the lower edge of what is seen of the player, in covers of the bar. */
private const val EDGE = 0.5f

/** Between these two buttons, and what stands beside the cover, go to their own height in the player. */
private const val SETTLES_FROM = 0.15f
private const val SETTLED_BY = 0.64f

/** From here on the words' and the queue's buttons go across, and between these two the middle one comes, when they are past. */
private const val LATE_FROM = 0.4f
internal const val CLEAR_FROM = 0.8f
private const val CLEAR_BY = 0.97f

/** Between these two shares of the way what flies takes on the look it has in the player. */
private const val TURNS_FROM = 0.42f
private const val TURNED_BY = 0.5f
