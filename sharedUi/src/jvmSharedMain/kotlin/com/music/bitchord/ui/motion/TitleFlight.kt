package com.music.bitchord.ui.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.first

/**
 * The words that go along (2026-12-30, user: "the section opened should take the title in transition and apply this to overall
 * app wherever possible like we already have for playlist album and song openings").
 *
 * One taps "Playback" on a tile, and those very words rise to the head of the page they open, growing on the way; Back takes
 * them to the tile again. As with the covers ([CoverFlights]) there is one of them on screen all the way, and no clock of its
 * own: they stand where the page stands, so a Back half way turns them round in the air.
 *
 * No row knows where it leads. A row's words are marked [titleFrom], a page's name [titleHead]; as a page opens under a finger,
 * its name looks for the same words near that finger. A page whose name is another one opens as before.
 */
@Stable
class TitleFlights internal constructor(private val graphics: GraphicsContext) {
    internal val sources = LinkedHashSet<TitleNode>()
    internal val under = mutableStateListOf<TitleFlight>()
    internal var layerAt: LayoutCoordinates? = null
    private var touched: Offset? = null
    private var touchedAt = TimeSource.Monotonic.markNow()

    /** Where a finger came down, on whatever page. */
    internal fun heard(at: Offset) {
        touched = at
        touchedAt = TimeSource.Monotonic.markNow()
    }

    /** The finger that opens a page now; longer ago, and it was a link, a menu or the player. */
    internal fun finger(): Offset? = touched?.takeIf { touchedAt.elapsedNow() < 1_200.milliseconds }

    /** The words [text] nearest to [near] that can be seen, on another page than [page]. */
    internal fun source(text: String, near: Offset, page: TitlePage): Pair<TitleNode, TitleLine>? {
        val screen = layerAt?.takeIf { it.isAttached }?.let { Rect(it.positionInWindow(), it.size.toSize()) } ?: return null
        val spots = sources.mapNotNull { node ->
            if (node.takenBy != null || node.text != text || node.page?.isIn(page) == true) return@mapNotNull null
            node.rest()?.takeIf { it.isIn(screen) }?.let { node to it }
        }
        return nearestLine(near, spots, screen.width * FARTHEST)
    }

    internal fun fly(flight: TitleFlight) {
        flight.page.flight = flight
        under += flight
    }

    /** Words come to stand on the page that is gone back to: a name in the air on its way there is theirs, from their first picture. */
    internal fun sourcePlaced(node: TitleNode) {
        if (node.takenBy != null) return
        for (flight in under) if (flight.returning && flight.source == null && node.text == flight.head.text) flight.findSource()
    }

    internal fun layer(): GraphicsLayer = graphics.createGraphicsLayer()

    internal fun end(flight: TitleFlight) {
        if (flight.over) return
        flight.over = true
        flight.source?.takenBy = null
        flight.head.takenBy = null
        if (flight.page.flight === flight) flight.page.flight = null
        under.remove(flight)
        graphics.releaseGraphicsLayer(flight.headLayer)
        graphics.releaseGraphicsLayer(flight.sourceLayer)
    }

    private companion object {
        /** As a share of the page's width: a tile's words stand under its drawing, a row's at the row's own height. */
        const val FARTHEST = 0.42f
    }
}

/** A line of text on the screen: from where to where its letters go, and the line they stand on. */
internal data class TitleLine(val left: Float, val right: Float, val base: Float, val top: Float) {
    val width: Float get() = right - left
    fun isIn(screen: Rect): Boolean = width > 1f && left >= screen.left - 1f && right <= screen.right + 1f && top >= screen.top && base <= screen.bottom
}

internal fun lerp(from: TitleLine, to: TitleLine, t: Float) =
    TitleLine(lerp(from.left, to.left, t), lerp(from.right, to.right, t), lerp(from.base, to.base, t), lerp(from.top, to.top, t))

/** The line a finger at [at] means: the one at its height, or nearest to it by no more than [within]. */
internal fun <T> nearestLine(at: Offset, spots: List<Pair<T, TitleLine>>, within: Float): Pair<T, TitleLine>? {
    fun down(line: TitleLine) = if (at.y in line.top..line.base) 0f else minOf(abs(at.y - line.top), abs(at.y - line.base))
    fun aside(line: TitleLine) = if (at.x in line.left..line.right) 0f else minOf(abs(at.x - line.left), abs(at.x - line.right))
    return spots.filter { down(it.second) <= within }.minByOrNull { down(it.second) + aside(it.second) * 0.2f }
}

/** Two texts that say the same to a reader. */
internal fun sameWords(text: CharSequence): String =
    text.toString().replace('\u00a0', ' ').trim().trimEnd('\u203a', ' ').lowercase()

/** How far the name is, on a page that stands at [place]. Ahead of the page, or its rows are read with the name still over them. */
internal fun titleShare(place: Float): Float = place.coerceIn(0f, 1f).let { 1f - it * it }

/** The page's own letters over the row's, which are often lighter: the same line, so it is seen as growing bolder. */
internal fun headLetters(t: Float): Float = smooth(0.04f, 0.42f, t)

/** One page as the names see it: a page over the tabs, or one inside it. */
@Stable
class TitlePage internal constructor(internal val flights: TitleFlights, private val parent: TitlePage?, internal val rest: PageRest?) {
    internal val heads = LinkedHashSet<TitleNode>()
    internal var flight: TitleFlight? by mutableStateOf(null)
    internal var place: () -> Float = { 0f }
    internal var goes = false
    private var waits = false
    private var origin: TitleLine? = null
    private var originText = ""

    internal fun isIn(page: TitlePage): Boolean = this === page || parent?.isIn(page) == true

    /** This page and all it is in. */
    internal inline fun up(does: (TitlePage) -> Unit) {
        var at: TitlePage? = this
        while (at != null) {
            does(at)
            at = at.parent
        }
    }

    /** What moves is one page of them: the innermost that is not at its full size. */
    internal fun moving(): PageRest? {
        up { page -> page.rest?.let { if (it.scale() != 1f) return it } }
        return null
    }

    internal fun opens() {
        waits = flights.finger() != null
        origin = null
        heads.lastOrNull()?.let(::headPlaced)
    }

    internal fun headPlaced(head: TitleNode) {
        if (!waits || flight != null) return
        // A name that comes late has nothing to fly to: the page stands already.
        if (place() < 0.72f) {
            waits = false
            return
        }
        val to = head.rest() ?: return
        val (from, line) = flights.source(head.text, flights.finger() ?: return, this) ?: return
        waits = false
        // Nothing to see, and nothing to gain: the same words at the same place.
        if (to.width < 1f) return
        origin = line
        originText = head.text
        flights.fly(TitleFlight(flights, this, head, line, returning = false).also {
            it.take(from)
            it.takeHead()
        })
    }

    internal fun closes() {
        waits = false
        if (flight != null) return
        val to = origin ?: return
        val screen = flights.layerAt?.takeIf { it.isAttached }?.let { Rect(it.positionInWindow(), it.size.toSize()) } ?: return
        val head = heads.lastOrNull { it.text == originText && it.takenBy == null } ?: return
        val now = head.now()?.takeIf { it.isIn(screen) } ?: return
        flights.fly(TitleFlight(flights, this, head, to, returning = true).also {
            it.stood = now
            it.takeHead()
            it.findSource()
        })
    }
}

/** A name under way between the row [source] and the [head] of [page]. */
internal class TitleFlight(
    private val flights: TitleFlights,
    val page: TitlePage,
    val head: TitleNode,
    private var from: TitleLine,
    val returning: Boolean,
) {
    var source: TitleNode? = null
        private set
    var over = false

    /** On the way back: where the name was seen when it left. */
    var stood: TitleLine? = null
    val headLayer = flights.layer()
    val sourceLayer = flights.layer()

    fun take(node: TitleNode) {
        source = node
        node.give(sourceLayer)
    }

    fun takeHead() = head.give(headLayer)

    fun findSource(): Boolean {
        if (source != null) return true
        val (node, line) = flights.source(head.text, Offset((from.left + from.right) / 2f, from.base), page) ?: return false
        from = line
        take(node)
        return true
    }

    fun DrawScope.draw() {
        if (over) return
        val origin = flights.layerAt?.takeIf { it.isAttached }?.positionInWindow() ?: return
        val t = titleShare(page.place())
        val to = stood ?: head.rest() ?: return
        val at = lerp(from, to, t)
        val row = source?.takeIf { sourceLayer.size.width > 0 }
        val headShows = if (row == null) 1f else headLetters(t)
        // The row's letters stay whole under the page's until those are: two half seen lines would be a dimmer one.
        if (row != null) line(row, sourceLayer, at, origin, if (headShows < 1f) 1f else 0f)
        if (headLayer.size.width > 0) line(head, headLayer, at, origin, headShows)
    }

    private fun DrawScope.line(node: TitleNode, layer: GraphicsLayer, at: TitleLine, origin: Offset, shows: Float) {
        val own = node.own() ?: return
        // Seen on the page for this one more frame. Drawn all the same, for Android empties a layer that is drawn nowhere.
        if (!node.aloft || shows <= 0f) {
            clipRect(0f, 0f, 0f, 0f) { drawLayer(layer) }
            node.aloft = true
            return
        }
        layer.alpha = shows
        val by = at.width / own.width
        translate(at.left - own.left * by - origin.x, at.base - own.base * by - origin.y) {
            scale(by, by, pivot = Offset.Zero) { drawLayer(layer) }
        }
    }
}

/** What a `Text` says of how it is laid out; for its `onTextLayout`. */
@Stable
class TitleWords {
    internal var layout: TextLayoutResult? = null
    val read: (TextLayoutResult) -> Unit = { layout = it }
}

@Composable
fun rememberTitleWords(): TitleWords = remember { TitleWords() }

/** Words that lead to a page of their name. On the text itself, inside its paddings. */
fun Modifier.titleFrom(words: TitleWords): Modifier = this then TitleElement(words, false)

/** The name at the head of a page. On the text itself, inside its paddings. */
fun Modifier.titleHead(words: TitleWords): Modifier = this then TitleElement(words, true)

private data class TitleElement(val words: TitleWords, val head: Boolean) : ModifierNodeElement<TitleNode>() {
    override fun create() = TitleNode(words, head)
    override fun update(node: TitleNode) { node.words = words }
    override fun InspectorInfo.inspectableProperties() { name = if (head) "titleHead" else "titleFrom" }
}

internal class TitleNode(var words: TitleWords, private val head: Boolean) :
    Modifier.Node(), DrawModifierNode, LayoutAwareModifierNode, CompositionLocalConsumerModifierNode {
    var page: TitlePage? = null
        private set
    private var flights: TitleFlights? = null
    private var pageRest: PageRest? = null
    private var at: LayoutCoordinates? = null

    val text: String get() = words.layout?.layoutInput?.text?.let(::sameWords).orEmpty()

    /** What it is drawn into while it is under way; the page has a gap there. */
    var takenBy: GraphicsLayer? = null
        set(value) {
            if (field === value) return
            field = value
            if (isAttached && !goneFrom) invalidateDraw()
        }
    private var goneFrom = false

    /** Drawn by the flight at least once: see the same of a cover. */
    var aloft by mutableStateOf(false)

    fun give(into: GraphicsLayer) {
        if (takenBy === into) return
        aloft = false
        takenBy = into
    }

    override fun onAttach() {
        flights = currentValueOf(LocalCoverFlights)?.titles
        page = currentValueOf(LocalTitlePage) ?: currentValueOf(LocalFlightPage)?.titles
        pageRest = currentValueOf(LocalPageRest)
        if (head) page?.up { it.heads += this } else flights?.sources?.add(this)
    }

    override fun onDetach() {
        if (head) page?.up { it.heads -= this } else flights?.sources?.remove(this)
        page = null
        flights = null
        at = null
        goneFrom = true
        takenBy = null
        goneFrom = false
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        at = coordinates
        if (head) page?.up { it.headPlaced(this) } else flights?.sourcePlaced(this)
    }

    /** Where the letters are in the text's own box; null for a text of two lines or a cut one, which do not fly. */
    fun own(): TitleLine? {
        val layout = words.layout ?: return null
        if (layout.lineCount != 1 || layout.isLineEllipsized(0)) return null
        return TitleLine(layout.getLineLeft(0), layout.getLineRight(0), layout.firstBaseline, layout.firstBaseline * 0.2f)
    }

    /** Where they are in the window once their page stands still. */
    fun rest(): TitleLine? = at?.takeIf { it.isAttached }?.let { found ->
        val box = (page?.moving() ?: pageRest)?.inWindow(found) ?: Rect(found.positionInWindow().asDrawn(), found.size.toSize())
        own()?.on(box, 1f)
    }

    /** Where they are seen in this moment, on a page that may be pulled aside. */
    fun now(): TitleLine? = at?.takeIf { it.isAttached && it.size.width > 0 }?.let { found ->
        val start = found.localToWindow(Offset.Zero).asDrawn()
        val end = found.localToWindow(Offset(found.size.width.toFloat(), found.size.height.toFloat())).asDrawn()
        own()?.on(Rect(start, end), (end.x - start.x) / found.size.width)
    }

    private fun TitleLine.on(box: Rect, by: Float) = TitleLine(box.left + left * by, box.left + right * by, box.top + base * by, box.top + top * by)

    override fun ContentDrawScope.draw() {
        val into = takenBy
        if (into == null || into.isReleased) return drawContent()
        into.record { this@draw.drawContent() }
        if (!aloft) drawLayer(into)
    }
}

/** Set inside a page that opens within a page; elsewhere the page is [LocalFlightPage]'s. */
val LocalTitlePage = staticCompositionLocalOf<TitlePage?> { null }

/** A page as it comes and goes: [place] as in [PageZoom], [goes] once it is on its way back. */
@Composable
internal fun TitleFlightOf(page: TitlePage, place: () -> Float, goes: Boolean) {
    page.place = place
    val began = remember(page) { booleanArrayOf(false) }
    SideEffect {
        if (!began[0]) {
            began[0] = true
            if (place() == 1f) page.opens()
        }
        if (goes && !page.goes) page.closes()
        page.goes = goes
    }
    DisposableEffect(page) { onDispose { page.flight?.let(page.flights::end) } }
    val flight = page.flight ?: return
    LaunchedEffect(flight) {
        if (flight.returning) {
            // The page behind is built only now, and its rows a few in each picture. Until then the name flies alone.
            var tries = 0
            while (!flight.findSource() && tries++ < 16) withFrameNanos { }
            if (flight.source == null) return@LaunchedEffect page.flights.end(flight)
            snapshotFlow { place() > 0f }.first { it }
        }
        // There, or there again after a Back that was thought better of.
        snapshotFlow { place() == 0f }.first { it }
        page.flights.end(flight)
    }
}

/**
 * A page that opens inside a page: a section of Settings, a page of Audiophiles. [content] is given what goes on its outermost
 * box, before its zoom.
 */
@Composable
fun InnerTitlePage(place: () -> Float, goes: Boolean, tier: PageTier, content: @Composable (Modifier) -> Unit) {
    val flights = LocalCoverFlights.current?.titles ?: return content(Modifier)
    val parent = LocalTitlePage.current ?: LocalFlightPage.current?.titles
    val rest = remember { PageRest() }
    rest.scale = { PageZoom.scale(place(), tier) }
    rest.place = place
    val page = remember(flights, parent) { TitlePage(flights, parent, rest) }
    TitleFlightOf(page, place, goes)
    CompositionLocalProvider(LocalTitlePage provides page) { content(Modifier.onGloballyPositioned { rest.box = it }) }
}
