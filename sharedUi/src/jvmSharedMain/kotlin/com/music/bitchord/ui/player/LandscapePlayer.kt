package com.music.bitchord.ui.player

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.ui.motion.MotionSpec
import androidx.compose.ui.util.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.Layout
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.animateFloatAsState
import com.music.bitchord.sharedui.resources.*

import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song

/**
 * The widest the two columns are allowed to get between them, centred in
 * whatever is left over.
 *
 * Without a cap the lyric column simply takes every pixel past the artwork,
 * and on a wide window that is a column of text with a hand's width of empty
 * backdrop trailing off the right of every line. Lyrics are read down, not
 * across: past a certain measure the extra width is further for the eye to
 * travel back rather than more room for the words.
 */
private val LANDSCAPE_PLAYER_MAX_WIDTH = 1100.dp

/**
 * Below this height the landscape player tightens its right column — smaller
 * transport, shorter gaps — so a phone on its side fits the credits, the
 * scrubber, the transport and the volume bar between its status and
 * navigation bars without any of them falling off the bottom.
 */
private val LANDSCAPE_COMPACT_HEIGHT = 440.dp

/**
 * Side margin of the landscape player's sleeve column and credits on a
 * phone-height window, in place of [PLAYER_GUTTER].
 */
private val LANDSCAPE_GUTTER_COMPACT = 20.dp

/**
 * How much of the landscape column's width the gap between the transport
 * buttons takes, and the bounds it is held to.
 *
 * The portrait gap — 15dp, measured off the reference player — is right for a
 * column one screen wide and wrong for one twice as wide: the three buttons
 * end up crowded together at one end of the deck. The gap grows with the
 * column instead, and stops at 40dp, past which the three read as three
 * separate buttons rather than one transport.
 */
private const val TRANSPORT_LANDSCAPE_SPREAD = 0.09f
private val TRANSPORT_LANDSCAPE_MIN_SPACING = 24.dp
private val TRANSPORT_LANDSCAPE_MAX_SPACING = 40.dp

/**
 * How the right column hands over between the player, the lyrics and the
 * queue. The left column never moves, so a crossfade is the whole transition —
 * the same page being turned, not a panel being opened.
 */
private const val LANDSCAPE_PANE_FADE_IN_MS = 220
private const val LANDSCAPE_PANE_FADE_IN_DELAY_MS = 90
private const val LANDSCAPE_PANE_FADE_OUT_MS = 140

/** Which of its three things the player's content column is showing. */
internal enum class PlayerPane { Main, Lyrics, Queue }

/** The landscape sleeve's corner radius, at rest. */
internal val LANDSCAPE_ART_CORNER = 10.dp

/** The landscape sleeve's shape at rest, for a caller with no docking to do. */
private val LandscapeArtShape = RoundedCornerShape(LANDSCAPE_ART_CORNER)

/** Room above the landscape columns for the sheet's drag handle. */
private val LANDSCAPE_HANDLE_STRIP = 24.dp

/**
 * From this size on there is height for Apple's own player for wide windows (`layout-w600dp/music_player`): the
 * cover, and everything else under it in the cover's width. In two halves the cover stood small in one of them, its
 * row of buttons alone under it and half the window empty (a PC's window, 2026-12-27). A phone on its side is as
 * wide but has no such height.
 */
private val DESK_PLAYER_WIDTH = 760.dp
private val DESK_PLAYER_HEIGHT = 600.dp

/** The widest the two sides get together, in dp: on a large monitor they stay in the middle of it. */
private const val DESK_ACROSS = 1480f
private val DESK_COVER_LEAST = 160.dp

/** How firm the way between the two is: there in about half a second. */
private const val DESK_STIFFNESS = 190f

/** The cover and the way down are done by here, and the way across begins there. */
private const val DESK_FIRST = 0.66f
private const val DESK_LAST = 0.34f

/** How far to the side the words begin. */
private val DESK_WORDS_WAY = 56.dp

/** How far under the middle the controls stand. */
private val DESK_LOWER = 44.dp
private const val DESK_COVER = "cover"
private const val DESK_MAIN = "main"
private const val DESK_ACTIONS = "actions"
private const val DESK_WORDS = "words"

/** Under this much height the column is set closer, or the cover would pay for the gaps. */
private val DESK_CLOSE_HEIGHT = 780.dp

/**
 * The player in a landscape window — a tablet, or a phone on its side. See
 * [landscapePlayerAvailable].
 *
 * Two columns of equal width. The left one is the same in every state: the
 * sleeve, and under it the lyrics / output / queue row with the output name —
 * the controls for *which* of the three the right column shows. The right one
 * is that one thing: the credits and transport, the lyric sheet or the queue.
 * Nothing else is drawn twice and nothing moves between columns, so opening
 * the lyrics or the queue is only ever the right column's page being turned.
 *
 * Purely the arrangement. Every slot is built by [NowPlayingScreen], which is
 * where the state behind all of them lives — the same state the portrait
 * player reads, so rotating mid-song carries the open panel, the scrub and the
 * translation mode straight across.
 *
 * Held to [LANDSCAPE_PLAYER_MAX_WIDTH] and centred, inside the safe-drawing
 * insets: a phone on its side has its status bar, navigation bar and camera
 * cutout down the short edges, and the player's content keeps clear of all
 * three while its backdrop still runs underneath them.
 */
@Composable
internal fun LandscapePlayerLayout(
    pane: PlayerPane,
    background: @Composable (Modifier) -> Unit,
    /** The sleeve; handed a modifier that already fixes its square size. */
    artwork: @Composable (Modifier) -> Unit,
    /** The row under the sleeve, emitted into its column. */
    actions: @Composable () -> Unit,
    /** Credits and transport. [compact] is a phone-height window. */
    mainPane: @Composable (compact: Boolean) -> Unit,
    lyricsPane: @Composable () -> Unit,
    queuePane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    /** The whole player is open and stands still; not on its way up or down. */
    settled: Boolean = true,
) {
    Box(modifier = modifier.fillMaxSize()) {
        background(Modifier.fillMaxSize())

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter,
        ) {
            val compact = maxHeight < LANDSCAPE_COMPACT_HEIGHT
            val gutter = if (compact) LANDSCAPE_GUTTER_COMPACT else PLAYER_GUTTER

            if (maxWidth >= DESK_PLAYER_WIDTH && maxHeight >= DESK_PLAYER_HEIGHT) DeskColumns(
                pane = pane,
                height = maxHeight,
                settled = settled,
                artwork = artwork,
                actions = actions,
                mainPane = mainPane,
                lyricsPane = lyricsPane,
                queuePane = queuePane,
            ) else Row(
                modifier = Modifier
                    .widthIn(max = LANDSCAPE_PLAYER_MAX_WIDTH)
                    .fillMaxSize()
                    .padding(
                        top = LANDSCAPE_HANDLE_STRIP,
                        bottom = if (compact) 8.dp else 20.dp,
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = gutter),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // The sleeve is square and takes whichever of the two axes
                    // runs out first once the row below has had its height —
                    // the column's width on a big tablet, the height on
                    // anything shorter. Measured here rather than estimated,
                    // so the row under it can never be pushed off the bottom.
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        artwork(Modifier.size(minOf(maxWidth, maxHeight)))
                    }
                    Spacer(Modifier.height(if (compact) 12.dp else 24.dp))
                    actions()
                }

                AnimatedContent(
                    targetState = pane,
                    transitionSpec = {
                        fadeIn(
                            tween(
                                LANDSCAPE_PANE_FADE_IN_MS,
                                delayMillis = LANDSCAPE_PANE_FADE_IN_DELAY_MS,
                            ),
                        ) togetherWith fadeOut(tween(LANDSCAPE_PANE_FADE_OUT_MS))
                    },
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    label = "landscapePane",
                ) { shown ->
                    when (shown) {
                        PlayerPane.Main -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = gutter),
                            contentAlignment = Alignment.Center,
                        ) {
                            mainPane(compact)
                        }
                        // The lyric sheet and the queue both reach back across
                        // [PLAYER_GUTTER] on their own (see
                        // [bleedHorizontally]), so that is the padding they
                        // get: their scroll areas then run exactly to the
                        // column's edges.
                        PlayerPane.Lyrics -> Box(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = PLAYER_GUTTER),
                        ) {
                            lyricsPane()
                        }
                        PlayerPane.Queue -> Box(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = PLAYER_GUTTER),
                        ) {
                            queuePane()
                        }
                    }
                }
            }

            // The sheet closes from a downward drag anywhere nothing else
            // claims, as it does in portrait; this is only the promise.
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 8.dp)
                    .width(38.dp)
                    .height(5.dp)
                    .shadow(2.dp, RoundedCornerShape(3.dp), clip = false)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.70f)),
            )
        }
    }
}

/**
 * The player in a window with height to spare (2026-12-28, user: the cover at the left, the controls at the right). With
 * the lyrics or the queue open the cover steps back into its corner, the controls swing down under it, and the words
 * have the other side: what plays, and the buttons, are never behind them.
 *
 * Everything is measured once and then only moved: the cover is drawn smaller, not laid out smaller, and the controls
 * have one width in both places. A step of the way is a new place for three layers and nothing else.
 */
@Composable
private fun DeskColumns(
    pane: PlayerPane,
    height: Dp,
    settled: Boolean,
    artwork: @Composable (Modifier) -> Unit,
    actions: @Composable () -> Unit,
    mainPane: @Composable (compact: Boolean) -> Unit,
    lyricsPane: @Composable () -> Unit,
    queuePane: @Composable () -> Unit,
) {
    val open = pane != PlayerPane.Main
    val close = height < DESK_CLOSE_HEIGHT
    val mode = com.music.bitchord.ui.motion.rememberMotionMode()
    val aside = remember { Animatable(if (open) 1f else 0f) }
    LaunchedEffect(open) {
        // The words are built in one frame and the way begins after it: together they cost its first steps.
        if (open) repeat(2) { withFrameNanos { } }
        aside.animateTo(if (open) 1f else 0f, MotionSpec.spring(mode, DESK_STIFFNESS, 1f, 0.0008f))
    }
    // What was open stays drawn while it goes.
    var beside by remember { mutableStateOf(pane) }
    if (open) beside = pane
    val drawn by remember { derivedStateOf { aside.value > 0f } }
    // Opened from the bar with the words: they are built once the player has landed, or its flight stops for them.
    var landed by remember { mutableStateOf(settled) }
    if (settled) landed = true
    val shown = animateFloatAsState(if (landed) 1f else 0f, tween(LANDSCAPE_PANE_FADE_IN_MS), label = "deskLanded")
    Layout(
        modifier = Modifier.fillMaxSize().padding(top = LANDSCAPE_HANDLE_STRIP, bottom = if (close) 10.dp else 24.dp),
        content = {
            Box(Modifier.layoutId(DESK_COVER)) { artwork(Modifier.fillMaxSize()) }
            Box(Modifier.layoutId(DESK_MAIN)) { mainPane(close) }
            Column(Modifier.layoutId(DESK_ACTIONS), horizontalAlignment = Alignment.CenterHorizontally) { actions() }
            if ((open || drawn) && landed) AnimatedContent(
                targetState = beside,
                transitionSpec = { fadeIn(tween(LANDSCAPE_PANE_FADE_IN_MS)) togetherWith fadeOut(tween(LANDSCAPE_PANE_FADE_OUT_MS)) },
                label = "deskPane",
                modifier = Modifier.layoutId(DESK_WORDS),
            ) { shown ->
                Box(Modifier.fillMaxSize().padding(horizontal = PLAYER_GUTTER)) {
                    if (shown == PlayerPane.Queue) queuePane() else if (shown == PlayerPane.Lyrics) lyricsPane()
                }
            }
        },
    ) { parts, constraints ->
        fun part(id: String) = parts.firstOrNull { it.layoutId == id }
        val wide = constraints.maxWidth
        val tall = constraints.maxHeight
        val desk = deskPlaces(wide / density, tall / density)
        val column = desk.controls.dp.roundToPx()
        val below = Constraints(minWidth = column, maxWidth = column)
        val main = part(DESK_MAIN)!!.measure(below)
        val row = part(DESK_ACTIONS)!!.measure(below)
        val side = desk.cover.dp.roundToPx()
        val cover = part(DESK_COVER)!!.measure(Constraints.fixed(side, side))
        val edge = desk.edge.dp.roundToPx()
        val between = desk.between.dp.roundToPx()
        val words = part(DESK_WORDS)?.measure(Constraints.fixed((wide - edge * 2 - column - between).coerceAtLeast(0), tall))

        val way = DeskWay(
            wide = wide.toFloat(), tall = tall.toFloat(), edge = edge.toFloat(), between = between.toFloat(),
            cover = side.toFloat(), column = column.toFloat(), main = main.height.toFloat(), row = row.height.toFloat(),
            restGap = (if (close) 26.dp else 40.dp).toPx(),
            gap = (if (close) 14.dp else 26.dp).toPx(),
            rowGap = (if (close) 8.dp else 20.dp).toPx(),
            least = DESK_COVER_LEAST.toPx(),
            lower = DESK_LOWER.toPx(),
        )
        val rtl = layoutDirection == LayoutDirection.Rtl
        fun side(x: Float, width: Float) = if (rtl) wide - x - width else x

        layout(wide, tall) {
            words?.placeWithLayer(0, 0) {
                val come = way.wordsCome(aside.value) * shown.value
                translationX = side((wide - edge - words.width).toFloat(), words.width.toFloat()) +
                    (if (rtl) -1f else 1f) * (1f - come) * DESK_WORDS_WAY.toPx()
                alpha = come
            }
            cover.placeWithLayer(0, 0) {
                val now = way.coverSize(aside.value)
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = now / side
                scaleY = now / side
                translationX = side(way.coverX(aside.value), now)
                translationY = way.coverY(aside.value)
            }
            main.placeWithLayer(0, 0) {
                translationX = side(way.controlsX(aside.value), column.toFloat())
                translationY = way.mainY(aside.value)
            }
            row.placeWithLayer(0, 0) {
                translationX = side(way.controlsX(aside.value), column.toFloat())
                translationY = way.rowY(aside.value)
            }
        }
    }
}

/**
 * Where the parts of the wide player are on the way from "by itself" (0) to "beside the words" (1), in pixels from the
 * window's start. The cover steps back and the controls come down first, then they go across: they pass under the
 * cover and not over it.
 */
internal class DeskWay(
    wide: Float,
    tall: Float,
    private val edge: Float,
    between: Float,
    private val cover: Float,
    private val column: Float,
    private val main: Float,
    row: Float,
    private val restGap: Float,
    gap: Float,
    private val rowGap: Float,
    least: Float,
    /** How far under the middle of the window the controls stand by themselves. */
    lower: Float = 0f,
) {
    // By themselves: the two side by side, in the middle of the window together.
    private val restLeft = (wide - cover - between - column) / 2f
    private val restTop = (tall - cover) / 2f
    // A little under the middle, where the right hand is, and never lower than the cover's own foot.
    private val restMain = (tall - main - restGap - row) / 2f + ((cover - main - restGap - row) / 2f).coerceIn(0f, lower)
    private val restControls = restLeft + cover + between

    // Beside the words: one under the other, the cover with what height is left.
    private val small = (tall - main - row - gap - rowGap).coerceIn(least, maxOf(least, column))
    private val top = ((tall - small - gap - main - rowGap - row) / 2f).coerceAtLeast(0f)
    private val mainTop = top + small + gap

    private fun first(at: Float) = smooth(at / DESK_FIRST)

    fun coverSize(at: Float) = lerp(cover, small, first(at))
    fun coverX(at: Float) = lerp(restLeft, edge + (column - small) / 2f, first(at))
    fun coverY(at: Float) = lerp(restTop, top, first(at))
    fun controlsX(at: Float) = lerp(restControls, edge, smooth((at - DESK_LAST) / (1f - DESK_LAST)))
    fun mainY(at: Float) = lerp(restMain, mainTop, first(at))
    fun rowY(at: Float) = lerp(restMain + main + restGap, mainTop + main + rowGap, first(at))
    /** Once the controls are nearly out of their way. */
    fun wordsCome(at: Float) = smooth((at - 0.66f) / 0.34f)
}

/** What the parts of the wide player measure in a window of [width] by [height], all in dp. */
internal class DeskPlaces(val cover: Float, val controls: Float, val edge: Float, val between: Float)

internal fun deskPlaces(width: Float, height: Float): DeskPlaces {
    val edge = maxOf((width - DESK_ACROSS) / 2f, (width * 0.046f).coerceIn(24f, 56f))
    val between = (width * 0.06f).coerceIn(36f, 80f)
    val controls = (width * 0.36f).coerceIn(320f, 520f)
    // What it was while paused is its size while it plays now, and paused it steps back from there (2026-12-28, user: too large).
    val cover = (minOf(height * 0.87f, width - edge * 2 - between - controls) * 0.88f).coerceIn(200f, 680f)
    return DeskPlaces(cover, controls, edge, between)
}

/** Slow at both ends, whatever the spring under it does. */
private fun smooth(at: Float): Float {
    val x = at.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/**
 * The landscape player's sleeve: the still cover, and over it the looping
 * clip when there is one.
 *
 * Draws from the screen's own [request][PlayerArtwork.request] rather than a
 * request of its own, so it shares the portrait sleeve's bitmap, its retries
 * and its [loaded][PlayerArtwork.loaded] — rotating never reloads the cover.
 *
 * The clip keeps playing whichever pane is up. The portrait player stops it
 * because its sleeve shrinks to a thumbnail behind a panel; this one never
 * shrinks.
 */
@Composable
internal fun LandscapeArtwork(
    artRequest: ImageRequest,
    artLoaded: Boolean,
    onArtState: (AsyncImagePainter.State) -> Unit,
    canvas: CanvasArtwork?,
    canvasRendered: Boolean,
    isPlaying: Boolean,
    onCanvasRenderedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** The bar's copy of the cover, under the sharp one until that has loaded — see [PlayerArtwork.smallRequest]. */
    smallRequest: ImageRequest? = null,
    /** Halts the clip for a transition — see [CanvasArtworkPlayer]'s own. */
    pausedForTransition: Boolean = false,
    /**
     * The sleeve's shape, asked for each frame: its corner rounds off into the
     * mini player's cover's as the player docks into it.
     */
    sleeveShape: () -> Shape = { LandscapeArtShape },
    /** How much of the sleeve's shadow is cast, 1 at rest. */
    shadowFraction: () -> Float = { 1f },
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val casts = artLoaded || canvasRendered
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // What `.shadow` and then `.clip` laid down, asked for in the
                // layers' own blocks so a docking player can move them
                // without recomposing the sleeve.
                //
                // Only cast once there is a picture: on the flat placeholder
                // tile a shadow reads as a second, darker square.
                .graphicsLayer {
                    shadowElevation = if (casts) 14.dp.toPx() * shadowFraction() else 0f
                    shape = sleeveShape()
                    // As `.shadow` did: it clips only when it casts.
                    clip = casts
                }
                .graphicsLayer {
                    shape = sleeveShape()
                    clip = true
                }
                .background(Color.Black.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            if (!artLoaded && !canvasRendered && smallRequest == null) {
                Icon(
                    painter = PlayerIcons.NoArtwork.painter(),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxSize(0.36f),
                )
            }
            AsyncImage(
                model = artRequest,
                contentDescription = null,
                placeholder = smallRequest?.let { coil3.compose.rememberAsyncImagePainter(it) },
                contentScale = ContentScale.Crop,
                onLoading = onArtState,
                onSuccess = onArtState,
                onError = onArtState,
                // Not drawn under a clip that got there first — see the
                // portrait sleeve's note on TextureView stacking order.
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent { if (artLoaded || !canvasRendered) drawContent() },
            )
            canvas?.let { clip ->
                CanvasArtworkPlayer(
                    // A square sleeve: Apple's square cut (see CanvasArtwork.squareUrl).
                    canvas = remember(clip) { clip.forSquare() },
                    isPlaying = isPlaying,
                    pausedForTransition = pausedForTransition,
                    onRenderedChanged = onCanvasRenderedChange,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        overlay()
    }
}

/**
 * The landscape player's right column in its main state: where the session
 * came from, the credits, the current line, the scrubber, the transport and
 * the volume bar — the portrait half-player, less the row the left column
 * already has.
 *
 * Centred in the column rather than pinned to its foot: there is no artwork
 * above it here to hand the spare height to.
 */
@Composable
internal fun LandscapeMainPane(
    compact: Boolean,
    /** "Playing from …", or null where Settings hides it. */
    caption: String?,
    onOpenCaption: () -> Unit,
    credits: @Composable () -> Unit,
    /** The one-line lyric over the scrubber; null where synced lyrics are off. */
    lyricStrip: (@Composable () -> Unit)?,
    scrubber: @Composable () -> Unit,
    /**
     * The transport row, with the gap its column has room for: the landscape
     * player's column is twice the portrait one's width, and the portrait gap
     * leaves the three buttons crowded there.
     */
    transport: @Composable (spacing: Dp) -> Unit,
    /** Null where Settings hides the volume bar. */
    volume: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .widthIn(max = PLAYER_MAX_WIDTH)
            .fillMaxWidth(),
    ) {
        if (caption != null) {
            PlaybackOriginCaption(
                text = caption,
                onClick = onOpenCaption,
                textAlign = TextAlign.Start,
                contentPadding = PaddingValues(vertical = 2.dp),
            )
            Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
        }
        credits()
        Spacer(Modifier.height(if (compact) 2.dp else 10.dp))
        lyricStrip?.invoke()
        scrubber()
        Spacer(Modifier.height(if (compact) 0.dp else 8.dp))
        // The transport sits under the middle of the scrubber, not under the
        // left edge of the column.
        //
        // It used to be a row of its own, left-aligned with everything else
        // above it, which on a wide screen left the three buttons bunched at
        // one end of the deck while the scrubber and the volume bar ran the
        // whole width. The portrait player's row is centred by the column that
        // owns it; this one is the same row in a column twice as wide, so it
        // is centred here, and the gap between the buttons grows with the
        // room — the portrait gap is measured for a narrow screen and leaves
        // the three of them crowded on a landscape one.
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val spacing = (maxWidth * TRANSPORT_LANDSCAPE_SPREAD).coerceIn(
                TRANSPORT_LANDSCAPE_MIN_SPACING,
                TRANSPORT_LANDSCAPE_MAX_SPACING,
            )
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                transport(spacing)
            }
        }
        if (volume != null) {
            Spacer(Modifier.height(if (compact) 0.dp else 12.dp))
            volume()
        }
    }
}

/**
 * Title, artist, like and the three-dot menu, for the landscape player.
 *
 * Marquee rather than a plain ellipsis, matching the portrait player: a tablet
 * is wider, not infinitely wide, and a long title truncated on the one surface
 * with room to scroll it would be the odd one out.
 */
@Composable
internal fun LandscapeCredits(
    song: Song,
    signedIn: Boolean,
    likeStatus: LikeStatus,
    /** The menu glyph is briefly the undo arrow after a quality upgrade. */
    showRevertCue: Boolean,
    onToggleLike: () -> Unit,
    onOpenMenu: () -> Unit,
    /** Where the three-dot button sits, so the menu can hang off it. */
    onMenuAnchor: ((IntRect) -> Unit)? = null,
    onOpenAlbum: (String) -> Unit,
    /** Null browse id for anyone but the lead credit — see [NowPlayingScreen]. */
    onOpenArtist: (browseId: String?, name: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Crossfade(
            targetState = song.title to song.artist,
            animationSpec = tween(durationMillis = 300),
            modifier = Modifier.weight(1f),
            label = "landscapeCredits",
        ) {
            Column {
                var titleOverflowing by remember { mutableStateOf(false) }
                MarqueeText(
                    text = song.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = CREDITS_TITLE_SIZE, fontWeight = FontWeight.Medium),
                    color = Color.White,
                    onOverflowChange = { titleOverflowing = it },
                    trailing = if (song.isExplicit == true) {
                        { ExplicitBadge(Color.White) }
                    } else {
                        null
                    },
                    modifier = Modifier.opensPage(song.albumId, onOpenAlbum),
                )
                Spacer(Modifier.height(2.dp))
                ArtistCreditsMarquee(
                    text = song.artist,
                    credits = remember(song.artist, song.artists, song.artistId) {
                        artistCredits(song.artist, song.artists, song.artistId)
                    },
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = CREDITS_ARTIST_SIZE, fontWeight = FontWeight.Normal),
                    color = Color.White.copy(alpha = 0.55f),
                    // A title that's also scrolling gets to go first — starting
                    // together reads as clutter, so the artist waits a beat.
                    startDelayMillis = if (titleOverflowing) MARQUEE_ARTIST_STAGGER_MS else 0L,
                    onOpenArtist = onOpenArtist,
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        // Same gate as the portrait player's: the caller says whether a star
        // has somewhere to be recorded. The marks are bare here too — the
        // two layouts are the same player at two shapes.
        if (signedIn) {
            val liked = likeStatus == LikeStatus.LIKE
            // Apple's star: a faint disc with the outline on it, and once
            // the song is a favourite a solid disc with the star cut out.
            AppleCircleButton(
                icon = if (liked) PlayerIcons.Liked else PlayerIcons.LikedOff,
                contentDescription = stringResource(
                    if (liked) Res.string.remove_from_liked else Res.string.like,
                ),
                onClick = onToggleLike,
                filled = liked,
                haptic = if (liked) Haptic.ToggleOff else Haptic.ToggleOn,
                modifier = Modifier.favoritePop(liked),
            )
            // 16dp between the two discs, as in Apple's player.
            Spacer(Modifier.width(APPLE_CIRCLE_GAP))
        }
        AppleCircleButton(
            icon = if (showRevertCue) PlayerIcons.Revert else PlayerIcons.More,
            contentDescription = stringResource(Res.string.more),
            onClick = onOpenMenu,
            modifier = Modifier.reportMenuAnchor(onMenuAnchor),
        )
    }
}

/**
 * The landscape player's right column with the lyrics open: the sheet, and
 * under it the romanize / source / translate bar.
 *
 * The bar is where the portrait player's status line and its two floating
 * toggles went. There the line sits over the scrubber and the toggles float
 * over the foot of the words; here there is no scrubber beside the lyrics, and
 * the bar gives all three a place of their own that costs the sheet no lines.
 */
@Composable
internal fun LandscapeLyricsPane(
    hasLyrics: Boolean,
    /** Shown in place of the sheet while there are no lines to draw. */
    placeholder: String,
    status: String,
    onStatusClick: () -> Unit,
    /** Whether lines are being picked, which is what the bar stands in for. */
    picking: Boolean = false,
    /** The pick bar itself, drawn in place of the row below. */
    pickBar: @Composable () -> Unit = {},
    romanizationToggle: @Composable () -> Unit,
    translationToggle: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    panel: @Composable (Modifier) -> Unit,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (hasLyrics) {
                panel(Modifier.fillMaxSize())
            } else {
                // Held at a fixed line rather than through
                // [LyricsUnavailableLine] or [LyricsLoadingLine]: those fade
                // out after a few seconds, which here would leave the whole
                // column blank for as long as the track keeps playing.
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.titleMedium,
                    // The panel's ink, like every other word in it: the
                    // placeholder sits over the artwork, and it was the one
                    // line in the pane that stayed white while the lyrics
                    // around it followed the cover.
                    color = (LocalPlayerLyrics.current ?: LocalPlayerInk.current.value)
                        .copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
        // While a pick is open the row below gives way to the bar: the two
        // toggles in it would redraw the very lines the pick is indexing, and
        // the status line is the one thing the bar's own Cancel and Share sit
        // where.
        if (picking) {
            Box(Modifier.fillMaxWidth()) { pickBar() }
        } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Fixed slots either side whether or not the toggles are drawn, so
            // the status line stays centred as lyrics arrive.
            Box(Modifier.size(34.dp)) { if (hasLyrics) romanizationToggle() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                LyricsStatusWithChange(
                    status = status,
                    onStatusClick = onStatusClick,
                )
            }
            Box(Modifier.size(34.dp)) { if (hasLyrics) translationToggle() }
        }
        }
    }
}
