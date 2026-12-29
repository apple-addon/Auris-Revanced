package com.music.bitchord.ui.components

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.Stable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import com.music.bitchord.words.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.model.Account
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.theme.stableStatusBarInsets
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlin.math.roundToInt

/**
 * The bar's own height, above whatever inset it is sitting under.
 *
 * The single source of truth for it: the bar lays itself out to this, and
 * everything that has to clear the bar — page content padding, either top
 * backdrop, fixed headers that sit directly beneath it — measures from here
 * rather than from a copy of the number.
 */
val TopBarContentHeight = 52.dp

/**
 * The breathing room between the bar's bottom edge and the first thing under
 * it, so content rests below the glass instead of against it.
 */
val TopBarContentGap = 12.dp

/** How wide the buttons at the top right are, for a page that stands in one row with them. */
internal object TopButtons {
    var width by androidx.compose.runtime.mutableIntStateOf(0)
}


/**
 * How far down the window the bar actually ends: the status bar inset it is
 * pinned under, plus its own height.
 *
 * This has to be read at composition rather than baked in as a constant — the
 * inset is a property of the device and of the window, not of the app. A phone
 * with a cutout, one without, and a freeform window with no status bar at all
 * are all different numbers, and a fixed guess is wrong on all but one of them:
 * too tight and content is clipped under the bar, too loose and every page
 * opens on a band of empty space.
 */
@Composable
fun topBarHeight(): Dp =
    topWindowInset() + topButtonsDrop() + TopBarContentHeight

/** Where a tab's large title starts under the status bar; Apple Music 7.0.3's place (measured). */
val rootTitleTop: Dp
    get() = if (AppleChrome.active) 16.dp else 8.dp

/**
 * How much lower than the status bar's edge the row of buttons starts, so that their middle is level with the
 * large title's: Home, and with it every page (2026-12-24, user). They sat about 11dp above it.
 *
 * From the listener's own text size, since the title grows with it: the capitals of a 34sp title in its 38sp
 * line have their middle 20.7sp below the top of that line (measured on the S24).
 */
@Composable
fun topButtonsDrop(): Dp {
    if (!AppleChrome.active) return 0.dp
    val titleMiddle = rootTitleTop + with(androidx.compose.ui.platform.LocalDensity.current) { 20.7f.sp.toDp() }
    return (titleMiddle - TopBarContentHeight / 2).coerceAtLeast(0.dp)
}

/**
 * The inset the top of the window has to clear.
 *
 * The status bar's own inset, whether it is showing or not.
 *
 * `WindowInsets.statusBars` drops to zero the moment the bar is hidden — see
 * [com.music.bitchord.ui.theme.HideStatusBar] — and a bar pinned to the top of
 * the window would then jump up into the punch-hole camera, and jump back down
 * when the bar came back. [stableStatusBarInsets] reports the same space
 * either way, so the page under it keeps its place.
 */
@Composable
fun topWindowInset(): Dp =
    stableStatusBarInsets().asPaddingValues().calculateTopPadding()

/**
 * Where page content should start: clear of the bar, plus [TopBarContentGap].
 */
@Composable
fun topBarContentPadding(): Dp = topBarHeight() + TopBarContentGap

/**
 * The top bar's content — title, back affordance, actions — over no blur of its
 * own.
 *
 * The app mounts it with [transparentBackdrop] and [artworkPageChrome] on every
 * page, in either material: no full-width pane, just floating circles over the
 * shared top gradient — liquid glass when that is on, the navbar's blur when it
 * is not. The bounded-pane path ([TopBarBlur] underneath, lower hairline, solid
 * fill under Reduce dynamic blur) is kept for previews only.
 *
 * Apple Music behaviour: the big in-list header owns the title at rest;
 * once the list scrolls, the small centered title fades in.
 */
@Composable
fun FrostedTopBar(
    title: String,
    scrolled: Boolean,
    modifier: Modifier = Modifier,
    /** Leaves the whole bar transparent so the page's own top gradient is the backdrop. */
    transparentBackdrop: Boolean = false,
    /** Circular back surface and no collapsing title, for artwork-led pages. */
    artworkPageChrome: Boolean = false,
    /** Source sampled by floating top-bar surfaces when liquid glass is off. */
    backButtonHazeState: HazeState? = null,
    trailingTitle: String? = null,
    onBack: (() -> Unit)? = null,
    refreshing: Boolean = false,
    // A lambda, not a value: the drag changes every frame, and reading it in
    // the caller would recompose the whole app on each one.
    pullFraction: () -> Float = { 0f },
    /**
     * Whose buttons these are. The old ones go with their page and the new ones come up together, each in its
     * place already: they used to push each other aside while the pages changed (2026-12-26, user).
     */
    page: Any? = null,
    /** Whether the buttons, the back one too, are out of the way of the page; see [TopBarScroll]. */
    away: () -> Boolean = { false },
    /** Whether the page has any [actions]: the ring goes with its page then, whole. Asked in a scope of its own. */
    actionsShown: @Composable () -> Boolean = { true },
    /** Every button in a circle of its own, as on Apple's albums and playlists, instead of one ring around them all. */
    buttonsApart: Boolean = false,
    actions: @Composable () -> Unit = {},
) {
    val menuButton = LocalMenuButtonRoom.current
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    // Every bounded bar uses the same hairline, whether its pane is blurred or
    // solid. A transparent artwork page has no pane edge for a line to mark.
    val dividerColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.outline.copy(
            alpha = when {
                transparentBackdrop -> 0f
                else -> 0.6f
            },
        ),
        animationSpec = tween(220),
        label = "topBarDivider",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (reduceDynamicBlur && !transparentBackdrop) {
                    Modifier.background(MaterialTheme.colorScheme.surface)
                } else Modifier,
            ),
    ) {
        val still = com.music.bitchord.ui.motion.rememberMotionMode() == com.music.bitchord.data.settings.MotionMode.OFF
        val gone = animateFloatAsState(
            targetValue = if (away()) 1f else 0f,
            animationSpec = if (still) snap() else tween(AWAY_MS, easing = FastOutSlowInEasing),
            label = "topBarAway",
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // Out over the top edge, so that a finger does not find them there either.
                .graphicsLayer {
                    translationY = -size.height * gone.value
                    alpha = 1f - gone.value
                }
                .padding(top = topWindowInset() + topButtonsDrop())
                .height(TopBarContentHeight),
        ) {
            // On a pushed page the back affordance is always visible, since
            // there is no large in-list header to fall back on. It comes and
            // goes with its page: put there at once, it stood over the old
            // page's title for the first frames of every opening.
            val lastBack = remember { arrayOf(onBack) }
            if (onBack != null) lastBack[0] = onBack
            // The surface edge aligns with the floating navbar. The padding
            // belongs outside the circle; its icon remains centred in the
            // same 44dp control in every material.
            WithItsPage(onBack != null, Modifier.align(Alignment.CenterStart).padding(start = BAR_GUTTER).offset { IntOffset(menuButton().roundToPx(), 0) }) {
                ArtworkPageBackButton(
                    onClick = { if (onBack != null) lastBack[0]?.invoke() },
                    hazeState = backButtonHazeState,
                )
            }
            // No wordmark at the leading end: the root tabs carry it above
            // their large heading instead (LargePageTitle in :sharedUi).
            AnimatedContent(
                targetState = page,
                contentAlignment = Alignment.CenterEnd,
                transitionSpec = {
                    val comes = if (still) EnterTransition.None else fadeIn(tween(CONTROL_COMES_MS, delayMillis = CONTROL_WAITS_MS))
                    val goes = if (still) ExitTransition.None else fadeOut(tween(CONTROL_GOES_MS))
                    comes togetherWith goes using null
                },
                label = "topBarPage",
                // Same outer edge as the navbar; PILL_INSET below is
                // internal padding around the icons, not extra margin.
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = BAR_GUTTER),
            ) {
                // Those of the page that goes stay as they were until they are gone.
                val leaves = transition.targetState == EnterExitState.PostExit
                val was = remember { booleanArrayOf(false, false) }
                if (!leaves) {
                    was[0] = actionsShown()
                    was[1] = buttonsApart
                }
                val shown = was[0]
                WithItsPage(shown) {
                    val wide = remember { intArrayOf(0) }
                    androidx.compose.runtime.SideEffect { if (!leaves && wide[0] > 0) TopButtons.width = wide[0] }
                    CompositionLocalProvider(LocalTopBarLeaving provides (leaves || !shown)) {
                        Box(
                            Modifier.onSizeChanged {
                                wide[0] = it.width
                                if (!leaves) TopButtons.width = it.width
                            },
                        ) { ArtworkPageActions(hazeState = backButtonHazeState, apart = was[1], content = actions) }
                    }
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
        RefreshPuck(refreshing = refreshing, pullFraction = pullFraction)
    }
}

/** Fades a floating control in and out along with the page it belongs to, see [com.music.bitchord.ui.motion.PageFade]. */
@Composable
private fun WithItsPage(shown: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val still = com.music.bitchord.ui.motion.rememberMotionMode() == com.music.bitchord.data.settings.MotionMode.OFF
    AnimatedVisibility(
        visible = shown,
        modifier = modifier,
        enter = if (still) EnterTransition.None else fadeIn(tween(CONTROL_COMES_MS, delayMillis = CONTROL_WAITS_MS)),
        exit = if (still) ExitTransition.None else fadeOut(tween(CONTROL_GOES_MS)),
    ) { content() }
}

/** Whether the whole pill is on its way out: what is in it stays as it was. */
private val LocalTopBarLeaving = compositionLocalOf { false }

/**
 * One button of the pill. It comes and goes together with its room, so the others move over and the ring
 * never stands there empty: the picture used to vanish at once and leave a hollow ring closing behind it.
 */
@Composable
internal fun TopBarSlot(shown: Boolean, content: @Composable () -> Unit) {
    val leaving = LocalTopBarLeaving.current
    val before = remember { booleanArrayOf(shown) }
    val now = if (leaving) before[0] else shown
    SideEffect { before[0] = now }
    val still = com.music.bitchord.ui.motion.rememberMotionMode() == com.music.bitchord.data.settings.MotionMode.OFF
    AnimatedVisibility(
        visible = now,
        enter = if (still) EnterTransition.None else {
            expandHorizontally(tween(SLOT_MS), expandFrom = Alignment.End) + fadeIn(tween(CONTROL_COMES_MS, delayMillis = CONTROL_WAITS_MS))
        },
        exit = if (still) ExitTransition.None else {
            shrinkHorizontally(tween(SLOT_MS), shrinkTowards = Alignment.End) + fadeOut(tween(CONTROL_GOES_MS))
        },
    ) {
        val circle = LocalOwnCircle.current
        if (circle == null) content() else Box(Modifier.padding(start = 10.dp).then(circle())) { content() }
    }
}

/** The surface of a button that stands by itself; null in the ring they share. */
private val LocalOwnCircle = compositionLocalOf<(@Composable () -> Modifier)?> { null }

private const val CONTROL_GOES_MS = 80
private const val CONTROL_WAITS_MS = 60
private const val CONTROL_COMES_MS = 120
private const val SLOT_MS = 200
private const val AWAY_MS = 240

/**
 * Sends the floating buttons off while a page is scrolled down, and brings them back a little way up: they lay
 * over the covers of every page (2026-12-26, user). By what the page really moved, like the bar below.
 */
@Stable
class TopBarScroll internal constructor(private val awayAfter: Float, private val backAfter: Float) : NestedScrollConnection {
    var away by mutableStateOf(false)
        private set
    private var way = 0f

    /** Another page, or its very top. */
    fun back() {
        away = false
        way = 0f
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y > 0f && source == NestedScrollSource.UserInput) back()
        val moved = consumed.y
        if (moved == 0f) return Offset.Zero
        if (way * moved < 0f) way = 0f
        way += moved
        if (way <= -awayAfter) away = true else if (way >= backAfter) away = false
        return Offset.Zero
    }
}

@Composable
internal fun rememberTopBarScroll(): TopBarScroll = with(LocalDensity.current) {
    val far = 28.dp.toPx()
    val near = 10.dp.toPx()
    remember(far, near) { TopBarScroll(far, near) }
}

/** Circular floating back affordance, material-matched to the navbar. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun ArtworkPageBackButton(
    onClick: () -> Unit,
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
) {
    val shape = CircleShape
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val useLiquidGlass = LocalLiquidGlassEnabled.current && isGlassSupported()
    val contentColor = if (useLiquidGlass && !reduceDynamicBlur) {
        glassContentColor()
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(44.dp)
            .then(artworkPageSurface(shape = shape, hazeState = hazeState)),
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = stringResource(R.string.back),
            tint = contentColor,
        )
    }
}

/** One shared pill for every action at the right of a floating top bar. */
@Composable
private fun ArtworkPageActions(
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
    apart: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (apart) {
        CompositionLocalProvider(LocalOwnCircle provides { artworkPageSurface(shape = CircleShape, hazeState = hazeState) }) {
            Row(modifier, verticalAlignment = Alignment.CenterVertically) { content() }
        }
        return
    }
    Row(
        modifier = modifier
            .then(artworkPageSurface(shape = CircleShape, hazeState = hazeState))
            // Its width is its buttons' own: each opens and closes its room
            // by itself, see [TopBarSlot].
            // One 48dp profile target with no inset is a true 48x48 circle.
            // Once another action exists, restore the navbar's PILL_INSET at
            // both edges. This is layout padding inside the surface, not an
            // outer margin, so BAR_GUTTER remains unchanged.
            .artworkActionEdgePadding(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

/**
 * Navbar edge padding that collapses only for the profile-only state.
 *
 * Invisible/animating action slots can measure between zero and 48dp, so the
 * natural content width—not the number of emitted composables—is the reliable
 * source of truth. At exactly one icon target the pill stays circular; above
 * that it gains the same inset as the navbar while retaining fully round ends.
 */
private fun Modifier.artworkActionEdgePadding(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0))
    val oneActionWidth = 48.dp.roundToPx()
    val extraActionFraction = ((placeable.width - oneActionWidth).toFloat() / oneActionWidth)
        .coerceIn(0f, 1f)
    val edgePadding = (PILL_INSET.roundToPx() * extraActionFraction).roundToInt()
    val width = (placeable.width + edgePadding * 2).coerceIn(constraints.minWidth, constraints.maxWidth)

    layout(width, placeable.height) {
        placeable.placeRelative(edgePadding, 0)
    }
}

/** The navbar's exact material choice, reusable by every floating top control. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
internal fun artworkPageSurface(
    shape: CornerBasedShape,
    hazeState: HazeState?,
): Modifier {
    val container = MaterialTheme.colorScheme.surface
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val useLiquidGlass = LocalLiquidGlassEnabled.current && isGlassSupported()

    return Modifier
        .clip(shape)
        .then(
            when {
                useLiquidGlass -> Modifier.liquidGlass(shape)
                reduceDynamicBlur || hazeState == null -> Modifier.background(container)
                else -> Modifier.optimizedHazeEffect(
                    state = hazeState,
                    style = HazeMaterials.regular(container),
                )
            },
        )
        // Keep the same explicit hairline as FloatingBottomBar. Liquid glass
        // also has its refractive highlight, but the navbar retains this edge
        // so these surfaces do as well.
        .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
}

/** Keeps the listener's picture and the number of our answers up to date, wherever their picture stands; gives that number. */
@Composable
internal fun accountUpkeep(): Int {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember { com.music.bitchord.data.apple.AppleFace.load(context) }
    val apple by com.music.bitchord.data.apple.AppleFace.face.collectAsStateWithLifecycle()
    val addon by com.music.bitchord.data.apple.AppleManifestLocator.access.collectAsStateWithLifecycle()
    LaunchedEffect(addon) {
        // After the first page has had the network to itself.
        kotlinx.coroutines.delay(2_500)
        com.music.bitchord.data.apple.AppleFace.refresh(context)
    }
    // Our answers in Your inbox, counted on the picture's top right corner.
    val session by com.music.bitchord.auth.AppAuth.session.collectAsStateWithLifecycle()
    val unread by com.music.bitchord.data.support.SupportInbox.unread.collectAsStateWithLifecycle()
    LaunchedEffect(session?.subject) {
        while (session != null) {
            kotlinx.coroutines.delay(4_000)
            com.music.bitchord.data.support.SupportInbox.load()
            kotlinx.coroutines.delay(INBOX_CHECK_MS)
        }
    }
    return unread
}

/**
 * The profile button at the right end of every page's bar, with the picture
 * [AppleAccountAvatar] chooses. It opens Settings.
 */
@Composable
fun TopBarAccountButton(
    account: Account?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unread = accountUpkeep()
    val name = com.music.bitchord.words.stringResource(com.music.bitchord.R.string.settings)
    IconButton(
        onClick = {
            FaceFlight.leaves()
            onOpen()
        },
        // A picture alone: a screen reader had nothing to say for it.
        modifier = modifier.semantics { contentDescription = name },
    ) {
        androidx.compose.foundation.layout.Box(with(FaceFlight) { Modifier.faceButton() }) {
            AppleAccountAvatar(size = AVATAR_SIZE)
            if (unread > 0) {
                androidx.compose.foundation.layout.Box(
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                    modifier = Modifier
                        .align(androidx.compose.ui.Alignment.TopEnd)
                        .offset(x = 6.dp, y = (-5).dp)
                        .heightIn(min = 16.dp)
                        .widthIn(min = 16.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 4.dp),
                ) {
                    Text(
                        text = if (unread > 9) "9+" else unread.toString(),
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/** How often the profile picture asks whether we answered. */
private const val INBOX_CHECK_MS = 5 * 60_000L

/** The three dots beside the profile button: the open page's own menu. Nothing when it has none. */
@Composable
internal fun TopBarPageMenuButton(offered: Boolean, certain: Boolean = false) {
    val menu = PageMenu.current
    TopBarSlot(offered && (menu != null || certain)) {
        // Kept while the button goes with its page.
        val last = remember { arrayOf(PageMenu.options) }
        PageMenu.options.takeIf { it.isNotEmpty() || menu != null }?.let { last[0] = it }
        MenuAnchor(options = last[0]) { openHere ->
            IconButton(onClick = { if (last[0].isEmpty()) PageMenu.current?.invoke() else openHere() }) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.more),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/**
 * The refresh indicator: a round puck that slides out from under the bar's
 * bottom edge as the list is pulled, Chrome-style.
 *
 * It is drawn by the bar rather than by the pull-to-refresh box, so it lands on
 * top of the glass instead of behind it, and it is clipped to the band just
 * below the bar so it emerges from the edge instead of appearing over the
 * status bar. Its position is the pull state's own distance fraction — which
 * the pull box holds at 1 while refreshing and animates back to 0 when done —
 * so the slide down, the rest while loading and the slide back up are all one
 * value. The arc fills with the drag, then spins once the refresh is away.
 *
 * Laid out at zero height, so the bar keeps its size and the puck overhangs
 * the content without taking any touches from it.
 */
@Composable
private fun RefreshPuck(refreshing: Boolean, pullFraction: () -> Float, modifier: Modifier = Modifier) {
    val currentFraction by rememberUpdatedState(pullFraction)
    val pulling by remember { derivedStateOf { currentFraction() > 0f } }
    if (!refreshing && !pulling) return

    val travel = with(LocalDensity.current) { (PUCK_REST + PUCK_SIZE).toPx() }
    Box(
        modifier = modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minHeight = 0))
                layout(placeable.width, 0) { placeable.place(0, 0) }
            }
            .fillMaxWidth()
            .height(PUCK_REST + PUCK_SIZE + PUCK_OVERSHOOT + 12.dp)
            .clipToBounds(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val f = currentFraction().coerceIn(0f, 2f)
                    // Past the threshold the puck keeps following, but
                    // reluctantly, like the list under it.
                    val eased = if (f <= 1f) f else 1f + (f - 1f) * 0.35f
                    translationY = travel * eased - PUCK_SIZE.toPx()
                    alpha = (f * 3f).coerceAtMost(1f)
                }
                .shadow(6.dp, CircleShape)
                .size(PUCK_SIZE)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            val indicatorModifier = Modifier.size(22.dp)
            if (refreshing) {
                CircularProgressIndicator(
                    modifier = indicatorModifier,
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 2.5.dp,
                    strokeCap = StrokeCap.Round,
                )
            } else {
                CircularProgressIndicator(
                    progress = { (currentFraction() * 0.8f).coerceIn(0f, 0.8f) },
                    modifier = indicatorModifier.graphicsLayer {
                        rotationZ = currentFraction().coerceIn(0f, 2f) * 180f
                    },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.Transparent,
                    strokeWidth = 2.5.dp,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                )
            }
        }
    }
}

private val PUCK_SIZE = 40.dp

/** How far below the bar's edge the puck rests while a refresh runs. */
private val PUCK_REST = 16.dp

/** Headroom for the damped travel past the threshold. */
private val PUCK_OVERSHOOT = 20.dp

/**
 * The account photo's diameter.
 *
 * Smaller than an icon's 24dp box: a filled circle carries more weight than a
 * glyph does, and at 24 it sat heavier in the bar than the wordmark opposite it.
 */
private val AVATAR_SIZE = 28.dp
