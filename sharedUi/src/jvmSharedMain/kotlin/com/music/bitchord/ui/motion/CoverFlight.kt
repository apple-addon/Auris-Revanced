package com.music.bitchord.ui.motion

import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireLayoutDirection
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sin
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The cover that goes along (2026-12-29, user: "why doesn't the album open with the cover going to the top and smoothly
 * transitioning into the top cover and its titles").
 *
 * A finger comes down on a card and an album opens: the cover on that card lifts off, grows and becomes the cover at the head
 * of the page, with the title and the artist under it as if they were one piece. Back takes it to the card it came from. There
 * is one of it on screen all the way. It has no clock of its own: it stands where the page stands ([PageZoom]), so a Back half
 * way turns it round in the air.
 *
 * No card has to know of this. Every cover in the app wears `thumbnailBorder`, which is a [flightCover]; the page that is
 * touched finds the one under the finger, or the one the touched words belong to ([coverFor]). A page takes part by having a
 * [flightHead]; one without opens as before.
 */
@Stable
class CoverFlights internal constructor(internal val graphics: GraphicsContext) {
    internal val pages = HashMap<String, FlightPage>()
    internal val under = mutableStateListOf<Flight>()
    internal var touched: Touched? = null

    /** The page in front, by its key. A cover flies only as long as the page it came from or goes to is that one. */
    var front: String? by mutableStateOf(null)

    internal fun holds(flight: Flight): Boolean = flightHolds(front, flight.page.key, origins[flight.page.key]?.page)
    internal var layerAt: LayoutCoordinates? = null

    /** The card each open page came from: its page, its place and its corners. Back goes there, also from a page built again. */
    internal val origins = HashMap<String, Touched>()

    /** What the finger last came down on, if [page] opens because of it. */
    internal fun taken(): Touched? = touched?.takeIf { it.at.elapsedNow() < TOUCH_COUNTS }.also { touched = null }

    internal fun end(flight: Flight) {
        if (flight.over) return
        flight.over = true
        flight.cover?.takenBy = null
        flight.page.head?.takenBy = null
        flight.page.names.forEach { it.takenBy = null }
        if (flight.page.flight === flight) flight.page.flight = null
        under.remove(flight)
        flight.layers.forEach(graphics::releaseGraphicsLayer)
    }

    private companion object {
        /** Longer ago, and the page opened for some other reason: a link, a menu, the player. */
        val TOUCH_COUNTS: Duration = 1_200.milliseconds
    }
}

internal class Touched(val page: String, val cover: FlightNode, val rect: Rect, val corner: Float) {
    val at = TimeSource.Monotonic.markNow()
}

val LocalCoverFlights = staticCompositionLocalOf<CoverFlights?> { null }

/** The page something is on. */
val LocalFlightPage = staticCompositionLocalOf<FlightPage?> { null }

/** One page as the covers see it: a tab, or a page over the tabs. */
@Stable
class FlightPage internal constructor(internal val key: String, internal val flights: CoverFlights) {
    internal val covers = LinkedHashSet<FlightNode>()
    internal val names = LinkedHashSet<FlightNode>()

    /** Where a cover goes on this page: its own, or a picture the width of the page. */
    internal var head: FlightNode? by mutableStateOf(null)
    internal var flight: Flight? by mutableStateOf(null)
    internal var place: () -> Float = { 0f }

    internal val origin: Touched? get() = flights.origins[key]
    internal var goes = false
    private var waiting: Touched? = null

    internal fun touch(at: Offset, near: Float, fromRight: Boolean) {
        // A page on its way out lies over the one that is meant.
        if (flights.front.let { it != null && it != key }) return
        val spots = covers.mapNotNull { node -> node.rest()?.takeIf { it.width > 1f && it.height > 1f }?.let { node to it } }
        val (node, rect) = coverFor(at, spots, near, fromRight) ?: return
        flights.touched = Touched(key, node, rect, node.corner(rect.size))
    }

    /** How much there is to see of the page round the cover and its words: they pass over it, and two texts cannot be read. */
    internal fun restShows(): Float {
        val flight = flight ?: return 1f
        val t = coverShare(place(), flight.returning)
        return if (flight.returning) smooth(WORDS_GO, 1f, t) else smooth(0.36f, 0.84f, t)
    }

    /** How much lower that rest stands while the cover and its words are on their way: under them, as at the end. */
    internal fun restDrops(): Float {
        val flight = flight ?: return 0f
        val head = head ?: return 0f
        val to = flight.stood ?: head.rest() ?: return 0f
        if (to.width < 1f) return 0f
        val end = names.mapNotNull { (if (flight.returning) it.last else null) ?: it.rest() }.maxOfOrNull { it.bottom } ?: to.bottom
        return drop(lerp(flight.card, to, coverShare(place(), flight.returning)), to, maxOf(end, to.bottom))
    }

    /** The page begins to open. The flight itself begins when it is known where to. */
    internal fun opens() {
        waiting = flights.taken()?.takeIf { it.page != key }
        waiting.let { if (it != null) flights.origins[key] = it else flights.origins.remove(key) }
        head?.let { headPlaced() }
    }

    internal fun headPlaced() {
        val from = waiting ?: return
        waiting = null
        // A head that comes late has nothing to fly to: the page stands already.
        if (place() < 0.8f || flight != null) return
        head?.takeIf { it.wide }?.rest()?.let { if (!opensOut(from.rect, it)) return }
        flight = Flight(flights, this, from.rect, from.corner, wide = head?.wide == true, returning = false).also {
            it.take(from.cover)
            flights.under += it
        }
    }

    /** The page goes back: its cover to the card, if both can be seen. */
    internal fun closes() {
        waiting = null
        if (flight != null) return
        val from = origin ?: return
        // Another tab came up instead of the page with the card: the cover flew to a card nobody saw (the user, 2026-12-30).
        if (flights.front.let { it != null && it != from.page }) return
        val head = head ?: return
        val now = head.now() ?: return
        val rest = head.rest() ?: return
        // As it came: what did not open out of its card does not shrink into it either.
        if (head.wide && !opensOut(from.rect, rest)) return
        if (!head.ready() || !mostlyIn(now, flights.layerAt?.let { Rect(it.positionInWindow(), it.size.toSize()) } ?: return)) return
        // Where they are seen now, not where they came to when the page opened: it may have been scrolled since.
        names.forEach { it.last = it.now() }
        flight = Flight(flights, this, from.rect, from.corner, wide = head.wide, returning = true).also {
            it.stood = now
            it.fullWidth = rest.width
            flights.under += it
            // In this very frame, or the page's own cover is seen under the one that leaves it.
            it.takeHead()
            it.findCard()
        }
    }
}

/**
 * A cover under way between a card and the head of [page], [wide] if that is as wide as the page.
 *
 * It is one frame from the first moment to the last, and inside it the card's picture becomes the page's. They are often two
 * pictures (a playlist's square cover has its name printed on it, its page a tall one without), and laid over each other, each at a
 * size of its own, they were a double exposure; Back from a tall one had no flight at all (user's recording, 2026-12-29).
 */
internal class Flight(
    private val flights: CoverFlights,
    val page: FlightPage,
    var card: Rect,
    var cardCorner: Float,
    private val wide: Boolean,
    val returning: Boolean,
) {
    var cover: FlightNode? = null
        private set
    var over = false

    /** On the way back: where the head was seen when it left, and its width on a page nobody pulls at. */
    var stood: Rect? = null
    var fullWidth = 0f

    /** Where the head stood last before the page exchanged it for the other kind, and its words. */
    private var first: Rect? = null
    private var firstCorner = 0f
    private var wordsWere: Map<FlightNode, Rect>? = null

    /** From the square cover a page opened with to the tall picture its answer brought. */
    val grows = Animatable(0f)

    /** How far the head's own picture has come up over the card's: it may be here later than the page. */
    val comes = Animatable(0f)

    /** On the way back: all that the page gives was drawn here once, so it can go from there in one and the same picture. */
    private var handed by mutableStateOf(false)
    private var waits = 0
    val layers = ArrayList<GraphicsLayer>()
    private fun layer() = flights.graphics.createGraphicsLayer().also { layers += it }
    private val cardLayer = layer()
    private val headLayer = layer()
    private val whole = layer()
    private val nameLayers = HashMap<FlightNode, GraphicsLayer>()

    /** What it was on its way to is not in front any more: how far it was just then, and how much of it is left. */
    private var stopped: Float? = null
    private val strength = Animatable(1f)

    private fun share(): Float = stopped ?: coverShare(page.place(), returning)

    /** It goes where it is, at once, and its card has its picture back. The way of the page is not its own any more. */
    suspend fun letGo() {
        stopped = share()
        cover?.takenBy = null
        strength.animateTo(0f, tween(LET_GO_MS, easing = LinearEasing))
    }

    /** Whether the page has the other kind of head by now. */
    fun exchanged(): Boolean = !returning && page.head?.let { it.wide != wide } == true

    fun take(node: FlightNode) {
        cover = node
        node.give(cardLayer)
    }

    /** The head and the names are drawn here from now on, and not on the page. */
    fun takeHead() {
        val head = page.head ?: return
        head.give(headLayer)
        page.names.forEach { name -> name.give(nameLayers.getOrPut(name) { layer() }) }
    }

    /** The picture on the card, for a flight that began at the head: the page it is on may be built only now. */
    fun findCard(): Boolean {
        if (cover != null) return true
        val from = page.origin ?: return false
        val behind = flights.pages[from.page] ?: return false
        val still = from.cover.takeIf { it in behind.covers && it.rest()?.let { now -> sameSpot(now, from.rect) } == true }
        val node = still ?: behind.covers.firstOrNull { node -> node.rest()?.let { sameSpot(it, from.rect) } == true } ?: return false
        node.rest()?.let { card = it }
        take(node)
        return true
    }

    fun DrawScope.draw() {
        if (over) return
        val origin = flights.layerAt?.takeIf { it.isAttached }?.positionInWindow() ?: return
        val t = share()
        val head = page.head
        val rest = stood ?: head?.rest()
        val other = exchanged()
        if (head != null && rest != null && !other) {
            first = rest
            firstCorner = head.corner(rest.size)
        }
        val began = first ?: rest ?: return
        if (other && wordsWere == null) wordsWere = page.names.mapNotNull { name -> name.last?.let { name to it } }.toMap()
        val to = if (other && rest != null) lerp(began, rest, grows.value) else began
        val rect = lerp(card, to, t)
        if (rect.width < 1f || rect.height < 1f) return
        val carded = cardLayer.size.width > 0
        val headed = headLayer.size.width > 0
        if (!carded && (!returning || !headed)) return
        val size = IntSize(ceil(rect.width).toInt(), ceil(rect.height).toInt())
        val opensWide = if (other) !wide else wide
        val shows = pictureShows(opensWide || !sameShape(card, to), t)
        whole.record(this, layoutDirection, size) {
            // Also what is not seen yet: Android empties the layers inside one that is drawn nowhere for a frame, and the
            // cover came up as its shadow alone, the row of buttons not at all.
            fill(cardLayer, size, hair = 2f)
            // Not before its picture is there: until then it is an empty tile.
            headLayer.alpha = if (!carded) 1f else if (returning) shows else shows * comes.value
            fill(headLayer, size, hair = if (opensWide) 0f else 2f)
        }
        val headCorner = if (other && head != null && rest != null) lerp(firstCorner, head.corner(rest.size), grows.value) else firstCorner
        whole.setRoundRectOutline(Offset.Zero, size.toSize(), lerp(cardCorner, headCorner, t))
        whole.clip = true
        // The page shows it for this one more frame, a little apart from here: seen twice, a title is a smear.
        whole.alpha = if (if (returning) handed else cover?.aloft != false) strength.value else 0f
        whole.shadowElevation = LIFT.dp.toPx() * sin(PI.toFloat() * t) * strength.value
        translate(rect.left - origin.x, rect.top - origin.y) { drawLayer(whole) }

        if (carded) cover?.aloft = true
        if (returning && !handed) {
            // The picture and the words are recorded in an order of their own: for one frame a page that went stood there
            // without its title and its buttons (S22, 2026-12-29).
            for (layer in nameLayers.values) if (layer.size.width > 0) clipRect(0f, 0f, 0f, 0f) { drawLayer(layer) }
            if (headed && nameLayers.values.all { it.size.width > 0 } || ++waits > 3) {
                handed = true
                head?.aloft = true
                nameLayers.keys.forEach { it.aloft = true }
            }
            return
        }
        if (headed) head?.aloft = true

        // One piece with the cover: at its distance and its size.
        val away = rect.width / to.width
        val by = if (returning && fullWidth > 0f) rect.width / fullWidth else away
        val named = if (returning) smooth(WORDS_GO, 0.98f, t) else smooth(0.3f, 0.8f, t)
        for ((name, layer) in nameLayers) {
            val now = (if (returning && name.last != null) name.last else name.rest()?.also { name.last = it }) ?: continue
            if (layer.size.width == 0) continue
            val was = wordsWere
            val at = if (was == null) now else lerp(was[name] ?: now, now, grows.value)
            layer.alpha = named * strength.value
            if (!name.aloft) {
                // Seen on the page still. Not by its alpha: that is the layer's own, and the page's copy would go with it.
                clipRect(0f, 0f, 0f, 0f) { drawLayer(layer) }
                name.aloft = true
                continue
            }
            translate(rect.left - origin.x + (at.left - to.left) * away, rect.top - origin.y + (at.top - to.top) * away) {
                scale(by, by, pivot = Offset.Zero) { drawLayer(layer) }
            }
        }
    }

    /** [layer] over all of [size], cut where the shapes differ. A [hair] larger: the line round a small cover is not to grow with it. */
    private fun DrawScope.fill(layer: GraphicsLayer, size: IntSize, hair: Float) {
        val own = layer.size
        if (own.width == 0 || own.height == 0) return
        val by = max(size.width / own.width.toFloat(), size.height / own.height.toFloat()) * (1f + hair / own.width)
        translate((size.width - own.width * by) / 2f, (size.height - own.height * by) / 2f) {
            scale(by, by, pivot = Offset.Zero) { drawLayer(layer) }
        }
    }
}

private const val LIFT = 14
private const val LET_GO_MS = 60

/** Whether a flight between the page [from] with the card and [page] still has a meaning with [front] in front. */
internal fun flightHolds(front: String?, page: String, from: String?): Boolean = front == null || front == page || front == from

/**
 * How far the cover is on its way to the page, which stands at [place]. A little ahead of the page's spring: that one creeps
 * over its last stretch, and for 0.15 s the cover stood almost there with a strip of the page beside it (the user's film, 2026-12-30).
 */
internal fun coverShare(place: Float, returning: Boolean): Float {
    val at = place.coerceIn(0f, 1f)
    val left = if (returning) 1f - at else at
    val ahead = left * kotlin.math.sqrt(left)
    return if (returning) ahead else 1f - ahead
}

/**
 * How much of the page's picture there is to see over the card's, [t] of the way to the page. Where they are [another] picture
 * or another cut of it, they change places near the card, in the quickest part of the movement and while they are small, there
 * and back alike.
 */
internal fun pictureShows(another: Boolean, t: Float): Float = if (another) smooth(0.1f, 0.46f, t) else smooth(0.3f, 0.8f, t)

/** Home's tall cards show a cut of the cover with words on it: over the page's square one its name was read twice (2026-12-29). */
internal fun sameShape(card: Rect, head: Rect): Boolean {
    if (card.height < 1f || head.height < 1f) return true
    return abs((card.width / card.height) / (head.width / head.height) - 1f) < 0.06f
}

/**
 * How far below its place the page's first row is to stand while the cover is at [now] and not yet at [to]: the head, which
 * ends at [end] there, is one piece with the cover, and the rows stood still under it. For 80 ms its buttons and the songs
 * were read through each other (2026-12-29).
 */
internal fun drop(now: Rect, to: Rect, end: Float): Float =
    (now.top + (end - to.top) * (now.width / to.width) - end).coerceAtLeast(0f)

/**
 * By here on the way back a page's words are gone. The page behind can be read from about there on, and an album's name and
 * Play button stood over the Library's cards for two frames, plain to see on a wide screen (2026-12-29).
 */
internal const val WORDS_GO = 0.76f

internal fun smooth(from: Float, to: Float, t: Float): Float = ((t - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/**
 * Whether a card's picture can open out into a [head] as wide as the page. A row's small round one was drawn into a strip across
 * a tablet, eight times its size and of the face only the nose (Tab S9, 2026-12-29): such a page opens by itself.
 */
internal fun opensOut(card: Rect, head: Rect): Boolean = head.width <= head.height * 1.5f && head.width <= card.width * 5f

/** Whether enough of a cover is on the screen to be missed there. */
internal fun mostlyIn(rect: Rect, screen: Rect): Boolean {
    val seen = rect.intersect(screen)
    if (seen.width <= 0f || seen.height <= 0f) return false
    return seen.width * seen.height > rect.width * rect.height * 0.45f
}

/** The same card on a page built again: where it was, to a few pixels, and as large. */
internal fun sameSpot(now: Rect, then: Rect): Boolean =
    abs(now.center.x - then.center.x) < 24f && abs(now.center.y - then.center.y) < 24f && abs(now.width - then.width) < then.width * 0.1f + 2f

/**
 * The cover a finger at [at] means: the one under it (the smallest, should they lie in each other); else the one the words
 * under the finger belong to, which stand below a card's cover or beside a row's. [near] is how far below a card its words go.
 */
internal fun <T> coverFor(at: Offset, spots: List<Pair<T, Rect>>, near: Float, fromRight: Boolean = false): Pair<T, Rect>? {
    spots.filter { it.second.contains(at) }.minByOrNull { it.second.width * it.second.height }?.let { return it }
    spots.filter { (_, r) -> at.x in r.left..r.right && at.y > r.bottom && at.y - r.bottom <= near }.minByOrNull { at.y - it.second.bottom }?.let { above ->
        // Between the covers of two rows it means the nearer one; only a card has words under it.
        val next = spots.filter { (_, r) -> at.x in r.left..r.right && r.top >= at.y && r.top - above.second.bottom <= near * 0.4f }.minByOrNull { it.second.top }
        return if (next != null && next.second.top - at.y < at.y - above.second.bottom) next else above
    }
    // A row's cover is small, and the words run a long way from it. Not the next row's beyond them.
    fun away(r: Rect) = if (fromRight) r.left - at.x else at.x - r.right
    return spots.filter { (_, r) -> r.height <= near * 1.6f && at.y in r.top - near * 0.2f..r.bottom + near * 0.2f && away(r) >= 0f }
        // In the gap between two rows both answer: the first of them flew when the second was tapped (2026-12-30).
        .minWithOrNull(compareBy({ (away(it.second) / 4f).toInt() }, { abs(at.y - it.second.center.y) }))
}

/** A cover, a head or a line of words that can be taken into the air. It costs nothing until it is. */
internal class FlightNode(
    private val part: FlightPart,
    var shape: Shape?,
    var wide: Boolean,
    var ready: () -> Boolean,
) : Modifier.Node(), DrawModifierNode, LayoutAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var page: FlightPage? = null
    private var pageRest: PageRest? = null
    private var at: LayoutCoordinates? = null

    /** Where it last was on the page, for a page that is sliding away. */
    var last: Rect? = null

    /** What it is drawn into while it is under way; the page has a gap there. */
    var takenBy: GraphicsLayer? = null
        set(value) {
            if (field === value) return
            field = value
            if (isAttached && !goneFrom) invalidateDraw()
        }

    /**
     * Drawn by the flight at least once. Until then the page goes on showing it, or there would be a picture with neither,
     * and what lies in it would be drawn nowhere for a frame (see [Flight.draw]). Each for itself: title and cover are
     * recorded in an order of their own.
     */
    var aloft by mutableStateOf(false)

    fun give(into: GraphicsLayer) {
        if (takenBy === into) return
        aloft = false
        takenBy = into
    }

    /** Gone from the page while it is under way: what it was drawn into stays with the flight. */
    private fun letGo() { goneFrom = true; takenBy = null; goneFrom = false }
    private var goneFrom = false

    override fun onAttach() {
        page = currentValueOf(LocalFlightPage)
        pageRest = currentValueOf(LocalPageRest)
        val page = page ?: return
        when (part) {
            FlightPart.COVER -> page.covers += this
            FlightPart.NAME -> page.names += this
            FlightPart.HEAD -> page.head = this
        }
    }

    override fun onDetach() {
        page?.covers?.remove(this)
        page?.names?.remove(this)
        if (page?.head === this) page?.head = null
        page = null
        at = null
        last = null
        letGo()
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        at = coordinates
        if (part == FlightPart.HEAD) page?.headPlaced()
    }

    /** Where it is in the window once its page stands still. */
    fun rest(): Rect? = at?.takeIf { it.isAttached }?.let { pageRest?.inWindow(it) ?: Rect(it.positionInWindow().asDrawn(), it.size.toSize()) }

    /** Where it is seen in this moment, on a page that may be pulled aside. */
    fun now(): Rect? = at?.takeIf { it.isAttached }?.let {
        val start = it.positionInWindow().asDrawn()
        val end = it.localToWindow(Offset(it.size.width.toFloat(), it.size.height.toFloat())).asDrawn()
        Rect(start, end)
    }

    fun corner(size: Size): Float = when (val outline = shape?.createOutline(size, requireLayoutDirection(), requireDensity())) {
        is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
        else -> 0f
    }

    override fun ContentDrawScope.draw() {
        val into = takenBy
        if (into == null || into.isReleased) return drawContent()
        into.record { this@draw.drawContent() }
        if (!aloft) drawLayer(into)
    }
}

internal enum class FlightPart { COVER, HEAD, NAME }

private data class FlightElement(val part: FlightPart, val shape: Shape?, val wide: Boolean, val ready: () -> Boolean) : ModifierNodeElement<FlightNode>() {
    override fun create() = FlightNode(part, shape, wide, ready)
    override fun update(node: FlightNode) {
        node.shape = shape
        node.wide = wide
        node.ready = ready
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "flight"
        properties["part"] = part
    }
}

private val ALWAYS = { true }

/** The page's picture over the card's, once it is there; and a square head opening out into a tall one. */
private const val COMES_MS = 120
private const val GROWS_MS = 300

/** A cover that may be tapped to open a page. `thumbnailBorder` is one: nothing else has to ask for it. */
fun Modifier.flightCover(shape: Shape): Modifier = this then FlightElement(FlightPart.COVER, shape, false, ALWAYS)

/** The cover at the head of a page, inside its clip. [ready] once its own picture is drawn: until then the card's stays. */
fun Modifier.flightHead(shape: Shape, ready: () -> Boolean): Modifier = this then FlightElement(FlightPart.HEAD, shape, false, ready)

/** A picture the width of the page. The card's cover opens out into it. [ready] once any picture is drawn there. */
fun Modifier.flightWideHead(ready: () -> Boolean = ALWAYS): Modifier = this then FlightElement(FlightPart.HEAD, null, true, ready)

/** What belongs to the cover at the head of a page, its title, the line under it and the buttons: it comes with the cover. */
fun Modifier.flightName(): Modifier = this then FlightElement(FlightPart.NAME, null, false, ALWAYS)

/** The page round its cover: see [FlightPage.restShows]. */
@Composable
fun Modifier.flightRest(): Modifier {
    val page = LocalFlightPage.current ?: return this
    return graphicsLayer {
        alpha = page.restShows()
        if (alpha < 1f) compositingStrategy = CompositingStrategy.ModulateAlpha
    }.drawWithContent {
        // Drawn lower, not placed lower: the head is in here too, and is asked where it will stand.
        val drop = page.restDrops()
        if (drop > 0f) translate(top = drop) { this@drawWithContent.drawContent() } else drawContent()
    }
}

@Composable
fun rememberCoverFlights(): CoverFlights {
    val graphics = LocalGraphicsContext.current
    return remember(graphics) { CoverFlights(graphics) }
}

/** The page called [key], for [LocalFlightPage]. */
@Composable
fun rememberFlightPage(key: String): FlightPage? {
    val flights = LocalCoverFlights.current ?: return null
    val page = remember(key, flights) { FlightPage(key, flights) }
    DisposableEffect(page) {
        flights.pages[key] = page
        onDispose {
            page.flight?.let(flights::end)
            if (flights.pages[key] === page) flights.pages.remove(key)
        }
    }
    return page
}

/** Hears which cover a finger comes down on. On the page's own box. */
@Composable
fun Modifier.flightPage(page: FlightPage?): Modifier {
    if (page == null) return this
    val at = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return onPlaced { at[0] = it }.pointerInput(page, rtl) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            at[0]?.takeIf { it.isAttached }?.let {
                page.touch(it.localToWindow(down.position).asDrawn(), 76.dp.toPx(), rtl)
            }
        }
    }
}

/**
 * A page over the tabs as it comes and goes: [place] as in [PageZoom], [goes] once it is on its way back.
 */
@Composable
fun FlightOf(page: FlightPage?, place: () -> Float, goes: Boolean) {
    if (page == null) return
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
    val flight = page.flight ?: return
    LaunchedEffect(flight) {
        snapshotFlow { page.flights.holds(flight) }.first { !it }
        flight.letGo()
        page.flights.end(flight)
    }
    LaunchedEffect(flight) {
        if (flight.returning) {
            // The page behind may be built only now, and its cards placed a moment later.
            var tries = 0
            while (!flight.findCard() && tries++ < 6) withFrameNanos { }
            if (flight.cover == null) return@LaunchedEffect page.flights.end(flight)
            // Tapped again on its way back, the page comes up once more, and its cover is its own again as it stands: it
            // stayed in the air over the page and did not scroll with it (2026-12-30).
            snapshotFlow { place() > 0f }.first { it }
            snapshotFlow { place() == 0f }.first { it }
            page.flights.end(flight)
            return@LaunchedEffect
        }
        flight.takeHead()
        val pictures = launch {
            snapshotFlow { page.head?.let { it to it.ready() } }.collectLatest { now ->
                val (head, ready) = now ?: return@collectLatest
                // The answer had the other kind of head: it opens out from where the first one is.
                if (flight.exchanged() && head.takenBy == null) {
                    flight.comes.snapTo(0f)
                    flight.takeHead()
                    this@LaunchedEffect.launch { flight.grows.animateTo(1f, tween(GROWS_MS, easing = FastOutSlowInEasing)) }
                }
                // Here from the start, it comes with the movement alone.
                if (ready && 1f - place() < 0.1f) flight.comes.snapTo(1f)
                else if (ready) flight.comes.animateTo(1f, tween(COMES_MS, easing = LinearEasing))
            }
        }
        snapshotFlow { place() == 0f }.first { it }
        // It stays until the page's own cover is there, whatever that waits for.
        withTimeoutOrNull(4_000) {
            snapshotFlow { page.head?.ready() == true && flight.comes.value == 1f && (!flight.exchanged() || flight.grows.value == 1f) }.first { it }
        }
        pictures.cancel()
        page.flights.end(flight)
    }
}

/** Where the covers fly: over the pages and under the bars. */
@Composable
fun CoverFlightLayer(flights: CoverFlights) = Box(
    Modifier.fillMaxSize().onPlaced {
        flights.layerAt = it
    }.drawBehind {
        for (flight in flights.under) with(flight) { draw() }
    },
)
