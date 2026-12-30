package com.music.bitchord.ui.components

import com.music.bitchord.R
import com.music.bitchord.words.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.music.bitchord.ui.motion.letsTouchesThrough
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.ui.motion.landOn
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.player.PlayerBackHandler
import com.music.bitchord.ui.theme.ArtworkPalette
import com.music.bitchord.ui.theme.rememberArtworkPalette
import com.music.bitchord.ui.utils.containSheetGestures
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch

// The app's menus and pickers as pop-ups over the blurred page, in place of the
// sheets that used to slide up from the bottom (2026-12-16, user). Settings
// keeps its sheets.

/** What the pop-ups need to know about the window under them. Written by the root alone. */
internal object PopupHost {
    var hazeState by mutableStateOf<HazeState?>(null)
        private set

    /** The player is up: the blur would show the page under it, so it is not used. */
    var overPlayer by mutableStateOf(false)
        private set

    @Composable
    fun Follow(haze: HazeState, playerUp: Boolean) {
        SideEffect {
            hazeState = haze
            overPlayer = playerUp
        }
    }
}

/** The cover's colours, for rows on a menu that stands on the cover's gradient. */
internal val LocalMenuPalette = staticCompositionLocalOf<ArtworkPalette?> { null }

/**
 * How solid a menu's plate and its words are on the way in and out: the plate is there first and goes last. Both at one strength,
 * the menu's rows were read over the page's own for a tenth of a second (S22 and S24, 2026-12-30).
 */
internal fun menuPlate(progress: Float): Float = (progress / 0.35f).coerceIn(0f, 1f)
internal fun menuWords(progress: Float): Float = ((progress - 0.3f) / 0.45f).coerceIn(0f, 1f)

/**
 * A menu's ground: the glass shows the page through it, and where there is no
 * glass the menu stands on its cover's own gradient, as the track sheet did,
 * never on plain black (2026-12-16, user).
 */
@Composable
internal fun MenuGround(
    coverUrl: String?,
    modifier: Modifier = Modifier,
    onGlass: Boolean = true,
    /** The page's own menu, without glass: a shade of the page, as the bars have it, and no cover. */
    pageFill: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val glass = onGlass && heldMenuUsesGlass(reduceDynamicBlur)
    if (!glass && pageFill != null) {
        Column(Modifier.background(com.music.bitchord.ui.theme.AppleCollectionScheme.barSurface(pageFill)).then(modifier), content = content)
        return
    }
    if (coverUrl == null || glass) {
        Column(modifier, content = content)
        return
    }
    val palette = rememberArtworkPalette(imageUrl = coverUrl, artPx = ROW_ART_PX)
    Box {
        ArtworkBackdrop(
            palette = palette,
            imageUrl = coverUrl,
            modifier = Modifier.matchParentSize(),
            washFraction = 0.75f,
            artPx = ROW_ART_PX,
        )
        CompositionLocalProvider(LocalMenuPalette provides palette) {
            Column(modifier, content = content)
        }
    }
}

/** Where a menu with no row to lift hangs from: the button just tapped, else the top right corner. */
@Composable
internal fun rememberTouchAnchor(key: Any?): IntRect {
    val width = LocalWindowInfo.current.containerSize.width
    return remember(key) {
        LongPressOrigin.touchPoint()?.let { (x, y) ->
            IntRect(x.toInt() - ANCHOR_HALF, y.toInt() - ANCHOR_HALF, x.toInt() + ANCHOR_HALF, y.toInt() + ANCHOR_HALF)
        } ?: IntRect(width - 170, 90, width - 34, 220)
    }
}

/**
 * A picker, list or form in a card over the page: the page stays as it
 * is around it, the held menu's own surface under it. Tapping outside or going back closes it.
 */
@Composable
internal fun GlassPopup(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    /** Whose gradient the card stands on where there is no glass. */
    coverUrl: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val overPlayer = PopupHost.overPlayer
    val hazeState = PopupHost.hazeState
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val progress = remember { Animatable(0f) }
    val usesGlass = !overPlayer && hazeState != null && heldMenuUsesGlass(reduceDynamicBlur)
    var ready by remember { mutableStateOf(!usesGlass) }
    LaunchedEffect(Unit) {
        if (!ready) {
            com.music.bitchord.ui.awaitMotionCoversHeld()
            ready = true
        }
        progress.animateTo(
            1f,
            if (reduceAnimation) tween(140, easing = LinearEasing) else spring(dampingRatio = 0.86f, stiffness = 380f),
        )
    }
    // Back or a tap beside it: the card goes the way it came, from wherever it is. A second one is done waiting.
    val leaveScope = androidx.compose.runtime.rememberCoroutineScope()
    var leaving by remember { mutableStateOf(false) }
    val dismissNow by androidx.compose.runtime.rememberUpdatedState(onDismissRequest)
    val leave: () -> Unit = {
        if (leaving || reduceAnimation) {
            dismissNow()
        } else {
            leaving = true
            leaveScope.launch {
                progress.landOn(
                    0f,
                    com.music.bitchord.ui.motion.MotionSpec.tab(com.music.bitchord.data.settings.MotionMode.FULL),
                    within = 0.03f,
                )
                dismissNow()
            }
        }
    }
    // Closed by something on it: the same way out. What it shows is kept for that time by [MenuStays].
    val stays = LocalMenuLeaving.current
    LaunchedEffect(stays?.open) {
        if (stays == null || stays.open) return@LaunchedEffect
        if (!reduceAnimation && progress.value > 0f) progress.animateTo(0f, tween(150, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        stays.gone()
    }
    val closeLabel = stringResource(R.string.close)
    // Over the player too, whose own back handling outranks a plain one.
    PlayerBackHandler(enabled = true, onBack = leave)
    com.music.bitchord.ui.HoldMotionCovers()

    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    // The glass samples the page, so over the player the card is a solid one.
    val solid = overPlayer || hazeState == null
    val shape = RoundedCornerShape(POPUP_RADIUS)
    val hairline = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
    val plate = when {
        solid -> scheme.surfaceContainerHigh
        else -> (if (dark) Color.Black else Color.White).copy(alpha = 0.96f)
    }

    Box(
        Modifier
            .fillMaxSize()
            .letsTouchesThrough { leaving }
            .containSheetGestures(),
    ) {
        // Only the card is glass: the page around it stays as it is (2026-12-17, user).
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = leave,
                )
                .semantics { contentDescription = closeLabel },
        )
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (ready) Box(
                modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * 0.88f)
                    .graphicsLayer {
                        val p = progress.value
                        alpha = menuPlate(p)
                        if (!reduceAnimation) {
                            val scale = 0.92f + 0.08f * p
                            scaleX = scale
                            scaleY = scale
                        }
                    }
                    // Taps between rows land on the card, not the scrim under it.
                    .pointerInput(Unit) {}
                    .heldMenuSurface(shape, plate, hairline, reduceDynamicBlur || solid)
                    // The card keeps clear of the bars itself.
                    .consumeWindowInsets(WindowInsets.safeDrawing),
            ) {
                MenuGround(
                    coverUrl = coverUrl,
                    modifier = Modifier
                        .graphicsLayer { alpha = menuWords(progress.value) }
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    onGlass = !solid,
                ) {
                    // Bare text took the default black, unreadable on the glass.
                    CompositionLocalProvider(
                        androidx.compose.material3.LocalContentColor provides
                            if (dark || (coverUrl != null && !usesGlass)) Color.White else scheme.onSurface,
                    ) { content() }
                }
            }
        }
    }
}

private val POPUP_RADIUS = 22.dp

/** Half a 48 dp button, near enough, around the finger. */
private const val ANCHOR_HALF = 60
