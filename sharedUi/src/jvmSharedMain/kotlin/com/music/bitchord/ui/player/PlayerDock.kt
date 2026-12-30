package com.music.bitchord.ui.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize

/**
 * The mini player the expanded player docks into, for a host that has one.
 *
 * Opening and closing the player is one movement on screen: the sheet's
 * artwork travels between its own place and the mini player's cover while the
 * rest of the player fades — see the sleeve in [NowPlayingScreen]. The player
 * and the mini player are one panel in the app's own window (see the app's
 * `PlayerPanel`), grown from the pill's rect to the whole window; the two ends
 * of the movement are still each reported by the side that owns it, and met
 * in screen coordinates.
 *
 * The panel half of this — the pill's rect, [panelBounds], [panelCornerPx],
 * [panelFill] — is Internal module (internal module),
 * a internal module.
 *
 * Read in layout and draw only. Nothing in it is worth a recomposition: a
 * frame of the sheet's travel moves the artwork and re-tints a layer, and that
 * is all it does.
 */
@Stable
class PlayerDock {
    private val miniSlots = arrayOfNulls<MiniSlot>(DockSlot.entries.size)

    /** The column the bar's names stand in. */
    internal var miniNames: LayoutCoordinates? = null

    internal fun reportMini(slot: DockSlot, at: MiniSlot) { miniSlots[slot.ordinal] = at }
    internal fun releaseMini(slot: DockSlot, at: LayoutCoordinates) {
        if (miniSlots[slot.ordinal]?.at === at) miniSlots[slot.ordinal] = null
    }

    /** Where and how [slot] stands in the bar, if the bar has it. See [DockFlights]. */
    internal fun mini(slot: DockSlot): MiniSlot? = miniSlots[slot.ordinal]?.takeIf { it.at.isAttached }

    internal var clipColorOf: String? = null

    /** Opened at the words or the queue from a button of the bar: a step back leads to the bar, not to the player. */
    var openedStraight by mutableStateOf(false)

    /**
     * The mini player's cover, as last laid out. Held as coordinates rather than
     * as a rect, and only turned into one when the player asks: the bar moves
     * on every scroll that folds it, and working out a screen position for each
     * of those frames would be paid for by a player that isn't open.
     */
    private var miniArt: LayoutCoordinates? = null
    private var miniArtCorner: Dp = 8.dp

    /**
     * How far the player sheet sits below fully open, in pixels. Set by the
     * host while the sheet is up, null while it is not. `NaN` before the sheet
     * has been laid out.
     */
    var sheetOffset: (() -> Float)? by mutableStateOf(null)

    /** How far the sheet travels from fully open to gone, in pixels. */
    var sheetTravel by mutableFloatStateOf(0f)

    /**
     * Whether the player on screen takes part. Only its portrait shape does —
     * a landscape player has no sleeve that could become a cover, and keeps
     * the plain slide.
     */
    var attached by mutableStateOf(false)
        internal set

    /** Reported by the mini player's cover whenever it is placed. */
    fun reportMiniArt(coordinates: LayoutCoordinates, corner: Dp) {
        miniArt = coordinates
        miniArtCorner = corner
    }

    /** From the cover leaving composition, so a stale rect is never flown to. */
    fun releaseMiniArt(coordinates: LayoutCoordinates) {
        if (miniArt === coordinates) miniArt = null
    }

    internal fun hasMiniArt(): Boolean = miniArt?.isAttached == true

    /**
     * Both corners mapped through every transform above the cover, not its
     * position plus its laid-out size: the glass bar draws its player scaled,
     * and the artwork landed on a cover a fifth bigger than the one on screen.
     */
    internal fun miniArtOnScreen(): Rect? {
        val coordinates = miniArt?.takeIf { it.isAttached } ?: return null
        val size = coordinates.size.toSize()
        return Rect(
            coordinates.localToScreen(Offset.Zero),
            coordinates.localToScreen(Offset(size.width, size.height)),
        )
    }

    internal fun miniArtCorner(): Dp = miniArtCorner

    // ---- The one panel: the mini player's pill and the full player ----
    // The pill's rect (at rest, without the pull lift) is where the player
    // starts and ends; the panel is a rounded rect that grows from that pill
    // to the whole window — see [panelBounds].
    private var miniPill: LayoutCoordinates? = null
    private var originW = -1
    private var originH = -1

    /** One transmission's pill anchor; page scroll/fold may not stretch the panel. */
    private var lockedPill: Rect? = null
    private var lockedTravel: Float? = null

    /** Where the panel's window starts on screen. */
    private var windowOrigin: Offset = Offset.Zero

    // Dozens of layout, graphics-layer and draw blocks ask for the pill every
    // frame of an open or close, and each ask walks the coordinate chain twice.
    // The pill does not move during the trip, so one answer serves the frame.
    private var pillCache: Rect? = null
    private var pillCacheNanos = 0L

    /** Reported by the mini player's pill whenever it is placed. */
    fun reportMiniPill(coordinates: LayoutCoordinates) {
        miniPill = coordinates
        pillCache = null
    }

    /** From the pill leaving composition, so a stale rect is never grown from. */
    fun releaseMiniPill(coordinates: LayoutCoordinates) {
        if (miniPill === coordinates) {
            miniPill = null
            pillCache = null
        }
    }

    private fun currentMiniPillInWindow(): Rect? {
        val c = miniPill?.takeIf { it.isAttached } ?: return null
        val now = System.nanoTime()
        pillCache?.let { if (now - pillCacheNanos < PILL_CACHE_NANOS) return it }
        val size = c.size.toSize()
        return Rect(
            c.localToScreen(Offset.Zero) - windowOrigin,
            c.localToScreen(Offset(size.width, size.height)) - windowOrigin,
        ).also {
            pillCache = it
            pillCacheNanos = now
        }
    }

    /** The pill in the panel window's own pixels, or null with no pill on screen. */
    fun miniPillInWindow(): Rect? = lockedPill ?: currentMiniPillInWindow()

    /** Captures the pill once, before an open/close begins. */
    fun beginPanelTravel() {
        if (lockedPill != null || lockedTravel != null) return
        val pill = currentMiniPillInWindow()
        lockedPill = pill
        lockedTravel = pill?.top?.takeIf { it > 1f } ?: sheetTravel.takeIf { it > 0f }
    }

    /** The panel is gone; the next open captures the pill where it then is. */
    fun endPanelTravel() {
        panelFade = 1f
        lockedPill = null
        lockedTravel = null
    }

    /**
     * How far the player travels between fully open and docked on the pill:
     * the pill's top edge. Falls back to the whole window with no pill.
     */
    fun travel(): Float {
        lockedTravel?.let { return it }
        val top = miniPillInWindow()?.top
        return if (top != null && top > 1f) top else sheetTravel
    }

    /**
     * True while the single panel stands where the mini player's pill is, so
     * the pill itself stands aside instead of showing as a second panel.
     */
    var panelShown by mutableStateOf(false)
        private set

    /**
     * The panel's plain fill while it grows out of the pill: taken from the
     * track's cover by the host, a near-black before that is known.
     */
    var panelColor by mutableStateOf(PANEL_FALLBACK_COLOR)

    /** The colour under a playing cover, when the player stands on one: it is what the panel opens into. */
    var clipColor by mutableStateOf<Color?>(null)

    /** From the panel's root, once placed: where its window starts on screen. */
    fun panelPlaced(coordinates: LayoutCoordinates) {
        val origin = coordinates.localToScreen(Offset.Zero)
        if (origin != windowOrigin) pillCache = null
        windowOrigin = origin
        originW = coordinates.size.width
        originH = coordinates.size.height
        panelUp()
    }

    /** The panel is laid out over the page. */
    fun panelUp() {
        hosted = true
        if (!panelShown) movedSinceShown = false
        panelShown = true
    }

    /**
     * Whether the sheet has left the bar since the panel came up. Until it
     * has, nothing of the player's is drawn over the bar yet, so the bar's
     * own cover stays: hiding it the moment the panel was placed left the
     * thumbnail blank for ~0.3 s on every tap, before the sheet had moved
     * (2026-12-13, user's recordings). Set by [trackMovement].
     */
    private var movedSinceShown by mutableStateOf(false)

    /** Watches for the sheet's first movement; run once, where the panel is hosted. */
    suspend fun trackMovement() {
        androidx.compose.runtime.snapshotFlow { panelShown && openFraction() > 0f }
            .collect { if (it) movedSinceShown = true }
    }

    /** The panel's own opacity: 1, until a landed close fades it off the bar. */
    var panelFade by mutableFloatStateOf(1f)

    /** Whether there is a panel over the page at all, whoever stands for the bar at the moment. */
    private var hosted = false

    /**
     * Wanted again after [releasePanel], and before it had left. Being placed is what says that a panel stands, and one that
     * never went is not placed again: tapped while it faded off the bar it came up unseen, and the page under it went out,
     * for it was "covered". A black screen until the listener found the player by chance (2026-12-30, user's film).
     */
    fun panelStays() {
        if (!hosted) return
        panelShown = true
        movedSinceShown = true
        panelFade = 1f
    }

    /** The panel has left the page. */
    fun panelGone() {
        hosted = false
        releasePanel()
    }

    /** Nothing of the page is to be seen: the player is all the way up, and it is really drawn. */
    val hidesPage: Boolean get() = attached && panelStands && panelFade >= 1f && openFraction() >= 1f

    /** The pill comes back. Called as the panel goes, not after it has. */
    fun releasePanel() {
        panelShown = false
        movedSinceShown = false
        // Gone in one step, with no way back into the bar: what it lent to the flight is its own again.
        miniSlots.forEach { it?.layer?.alpha = 1f }
    }

    /**
     * The panel stands where the bar was. Until it moves the bar itself is seen: the player's window may be there a few
     * frames before anything of the player is, and there would be an empty pill.
     */
    val panelStands: Boolean get() = panelStandsState.value
    private val panelStandsState = derivedStateOf { panelShown && (openFraction() > 0f || movedSinceShown) }


    private fun panelProgress(pill: Rect): Float =
        (1f - (offset() ?: 0f) / pill.top).coerceIn(0f, 1f)

    /**
     * The panel's rect this frame, in the window's own pixels. At the bottom
     * of its travel it is the pill's rect; fully open, the whole window. In
     * between its left and right close in on the pill, its top follows the
     * player's offset, and its bottom rises to meet the pill: one shape
     * changing size. With no pill to grow from it is the whole window,
     * sliding as one.
     */
    fun panelBounds(window: Size): Rect {
        val offset = offset() ?: 0f
        val pill = miniPillInWindow()
        if (pill == null || pill.top <= 1f) {
            val top = kotlin.math.round(offset)
            return Rect(0f, top, window.width, window.height + top)
        }
        return panelRect(pill, window, offset, panelProgress(pill))
    }

    /** The head of the panel as it is placed this frame, on [panelRect]'s grid: how far down the player inside it stands. */
    internal fun placedOffset(): Float? {
        val offset = offset() ?: return null
        val pill = miniPillInWindow()
        if (pill == null || pill.top <= 1f) return kotlin.math.round(offset)
        return onGrid(offset, panelGrid(pill.top, panelProgress(pill)))
    }

    /**
     * Down to where the page is still to be seen while the panel lies over the whole width of the window; null while there
     * is page beside the panel too. Below that nobody sees it, and it was painted all the same, under everything the player
     * paints: a budget phone had time for every second frame (2026-12-28).
     */
    fun pageSeenDown(sheetCornerPx: Float): Float? {
        if (!attached || !panelShown || panelFade < 1f) return null
        val pill = miniPillInWindow() ?: return null
        if (pill.top <= 1f || panelProgress(pill) < PANEL_WIDE_AT) return null
        return (placedOffset() ?: return null) + panelCornerPx(sheetCornerPx) + 1f
    }

    /** What lies under the player on the panel. */
    val floor: Color get() = clipColor ?: panelColor

    /** The middle of the colours the open player's backdrop shows, once it is known. */
    var backdropColor by mutableStateOf<Color?>(null)

    /**
     * [floor] as it is this frame: on its way to the backdrop's own colour. Kept to the end, a dark panel turned into a light
     * cover's backdrop within three frames, and the song's name stood dark on dark until then (2026-12-30).
     */
    fun floorNow(): Color {
        val to = backdropColor
        return if (clipColor != null || to == null) floor else androidx.compose.ui.graphics.lerp(floor, to, com.music.bitchord.ui.motion.smooth(0.12f, 0.72f, openFraction()))
    }

    /** 0 on the pill (all glass), 1 once the plain panel has fully covered the glass. */
    fun panelFill(until: Float = PANEL_FILL_UNTIL): Float = (openFraction() / until).coerceIn(0f, 1f)

    /** The panel's corner radius this frame: the pill's, rounding off to square. */
    fun panelCornerPx(sheetCornerPx: Float = 0f): Float {
        val pill = miniPillInWindow() ?: return 0f
        if (pill.top <= 1f) return 0f
        val progress = panelProgress(pill)
        val pillCorner = pill.height / 2f * (1f - progress)
        // The top corners stay rounded while the panel rises, as a sheet's
        // do, and square off only as it covers the whole screen.
        val sheetCorner = sheetCornerPx *
            (progress / PANEL_WIDE_AT).coerceIn(0f, 1f) *
            (1f - ((progress - 0.9f) / 0.1f).coerceIn(0f, 1f))
        return maxOf(pillCorner, sheetCorner)
    }

    /** The sheet's offset this frame, or null with no sheet laid out. */
    internal fun offset(): Float? = sheetOffset?.invoke()?.takeUnless { it.isNaN() }

    /**
     * 1 with the player fully open, 0 down on the mini player. 0 too while
     * there is no sheet yet, which is where an opening player starts.
     */
    fun openFraction(): Float {
        val travel = travel()
        val offset = offset() ?: return 0f
        if (travel <= 0f) return 0f
        return (1f - offset / travel).coerceIn(0f, 1f)
    }

    /**
     * Whether the player is fully open **and has stopped moving**.
     *
     * The answer work needs before it may touch the screen: the player's own
     * heavy layouts — the lyrics list, the queue — must not be laid out in the
     * middle of the sheet's slide up, because a list laid out mid-slide is a
     * dropped frame in the middle of the slide.
     *
     * Derived, so a reader hears about it once — as the sheet arrives — rather
     * than on every frame of the travel. It reads the fraction rather than the
     * app's own motion, so it answers for the sheet's own animation too (the
     * one M3 drives when "reduce animation" is on) and not only for the one
     * the app drives.
     */
    val settled: Boolean get() = settledState.value

    private val settledState = derivedStateOf { openFraction() >= 1f }

    /**
     * Up as far as the eye can tell: the spring's last tenth takes longer than all before it. The words and the queue
     * were built only when it had ended, and half the wide player stood empty until then (2026-12-28, user).
     */
    val nearlyUp: Boolean get() = nearlyState.value

    private val nearlyState = derivedStateOf { openFraction() >= NEARLY_UP }

    /**
     * Whether the mini player's own cover should stand aside, because the
     * player's is on its way to or from it. Not before the sheet has moved at
     * all: the sheet's window can land a frame after the page's, and a cover
     * hidden in that frame is a hole in the bar.
     */
    val coversMiniArt: Boolean
        get() = coversMiniArtState.value

    // Derived, so a reader hears about it twice a transition — when it flips
    // — rather than on every frame of the sheet's travel. Read straight off
    // the fraction, the cover's layer re-ran every frame of an open or a close,
    // and every one of those invalidated the page's whole window behind the
    // player: a full redraw, liquid glass and all, for a cover that hadn't
    // changed.
    //
    // Also while the panel stands on the pill, even fully down: the panel's own
    // row shows a cover of its own, and at the end of a close — the player at
    // the bottom but not yet gone — it was a second cover beside the one
    // flying in.
    private val coversMiniArtState = derivedStateOf {
        attached && panelStands
    }
}

/** How long one measurement of the mini pill stands, in nanoseconds: under a frame. */
private const val PILL_CACHE_NANOS = 8_000_000L

/** The share of the opening over which the glass gives way to the plain panel. */
private const val PANEL_FILL_UNTIL = 0.2f

/** How far open the panel is once it is the window's full width. */
private const val PANEL_WIDE_AT = 0.8f

/** The fraction of a pixel the panel's edges stand on: the bar's own on the lower half of the way, none above it. */
private fun panelGrid(edge: Float, progress: Float): Float = if (progress < 0.5f) edge - kotlin.math.floor(edge) else 0f

private fun onGrid(value: Float, grid: Float): Float = kotlin.math.round(value - grid) + grid

/**
 * The panel on its way between the bar ([pill]) and the whole [window].
 *
 * Every edge goes in whole pixels, counted from where the bar's own edge is. Placed at fractions and measured in whole
 * pixels, its right and lower edges swung to and fro by up to a pixel from frame to frame, and so did the bar's names and
 * buttons, which are placed from its edges and should not move at all (2026-12-28, user: "still jitter").
 */
internal fun panelRect(pill: Rect, window: Size, offset: Float, progress: Float): Rect {
    // The width catches up faster than the rise, so the screen's corners
    // are covered well before halfway.
    val wide = panelWideEase(progress)
    val across = panelGrid(pill.left, progress)
    val down = panelGrid(pill.top, progress)
    val left = onGrid(pill.left * (1f - wide), across)
    val right = onGrid(window.width - (window.width - pill.right) * (1f - wide), across)
    val top = onGrid(offset, down)
    val bottom = onGrid(pill.bottom + (window.height - pill.bottom) * progress, down)
    return Rect(left, top, right.coerceAtLeast(left + 1f), bottom.coerceAtLeast(top + 1f))
}

/** The panel's fill before the cover's colour is known. */
val PANEL_FALLBACK_COLOR = Color(0xFF151517)

/** The panel's width curve: 0 on the pill, 1 once it is the window's width. */
internal fun panelWideEase(t: Float): Float {
    val x = (t / PANEL_WIDE_AT).coerceIn(0f, 1f)
    return 1f - (1f - x) * (1f - x)
}

/** The [PlayerDock] around the player, if its host has a mini player to dock into. */
val LocalPlayerDock = staticCompositionLocalOf<PlayerDock?> { null }

/** From here on the panel moves less than a tenth of its way, and slower with every frame. */
private const val NEARLY_UP = 0.9f

/**
 * How much of the sheet's travel the cover may ride on its way between the player and the bar and still never pass the
 * bar's own. Measured at the lower edges: the cover shrinks as it goes, and measured at the upper ones its foot went
 * down through the bar, was cut off there, and climbed back (2026-12-28, user).
 */
internal fun coverRide(miniBottom: Float, openBottom: Float, travel: Float): Float =
    if (travel <= 0f) 0f else ((miniBottom - openBottom) / travel).coerceIn(0f, 1f)
