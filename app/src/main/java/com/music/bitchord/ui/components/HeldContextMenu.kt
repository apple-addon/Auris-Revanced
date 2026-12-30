package com.music.bitchord.ui.components

import com.music.bitchord.ui.motion.letsTouchesThrough
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import kotlin.math.roundToInt

/**
 * The menu of a *held* item, which hangs off it: the item stays where it is
 * and the page around the menu is left alone; only the menu is glass, the
 * app's one liquid glass (see [heldMenuSurface]).
 *
 * A hold opens this, and so does the ⋮ on the item: both are about the same row
 * (see [LongPressOrigin]). A ⋮ outside any item hangs a [GlassActionMenu] off
 * itself instead.
 *
 * The menu opens *out of* what was pressed rather than appearing beside it:
 * [HeldItem] is already the record of where the finger was, and the menu starts
 * as the item's own rectangle and unfolds into its place and corner radius.
 * See [heldMenuMorph] and [heldMenuMorphingShape].
 *
 * [item] and [held] come and go together: non-null while the menu is wanted,
 * null once anything has closed it. The last pair is kept here so the menu can
 * play its way back into the list after the caller has already let go of it.
 *
 * Both of the app's accessibility switches are honoured: "Reduce animation"
 * (or the system's animator scale at zero) turns the lift into a short fade
 * with nothing moving, and "Reduce dynamic blur" swaps the blurred page for a
 * plain dimming scrim and the glass for the flat plate — which is also the
 * cost that setting exists to remove.
 */
@Composable
fun <T : Any> HeldContextMenu(
    item: T?,
    held: HeldItem?,
    onDismiss: () -> Unit,
    /** Tapping the lifted item — open what it stands for. Null leaves it inert. */
    onPreviewClick: ((T) -> Unit)?,
    /** Whose gradient the menu stands on where there is no glass. */
    coverUrl: (T) -> String? = { null },
    actions: @Composable (T) -> Unit,
) {
    val requested = if (item != null && held != null) item to held else null
    var last by remember { mutableStateOf<Pair<T, HeldItem>?>(null) }
    if (requested != null && requested != last) {
        SideEffect { last = requested }
    }
    val shown = requested ?: last ?: return
    val (menuItem, heldItem) = shown
    val open = requested != null

    val context = LocalContext.current
    val appReduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val systemAnimationsOff = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val reduceMotion = appReduceAnimation || systemAnimationsOff
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()

    val progress = remember { Animatable(0f) }
    val coversFirst = heldMenuUsesGlass(reduceDynamicBlur)
    LaunchedEffect(open) {
        if (open) {
            if (coversFirst) com.music.bitchord.ui.awaitMotionCoversHeld()
            progress.animateTo(
                1f,
                if (reduceMotion) {
                    tween(durationMillis = 140, easing = LinearEasing)
                } else {
                    // Still a spring, but no longer the bouncy one the lift
                    // once ran: the menu now grows out of the press and
                    // settles without the overshoot. Stiffness 330 (from 420)
                    // makes the opening read slightly slower and gentler off
                    // the mark, and damping 0.83 (from 0.72) takes the bounce
                    // from a visible pop to under a percent — smooth, but a
                    // hair short of critical so the arrival is not dead.
                    spring(dampingRatio = 0.83f, stiffness = 330f)
                },
            )
        } else {
            progress.animateTo(
                0f,
                tween(durationMillis = if (reduceMotion) 110 else 230, easing = FastOutSlowInEasing),
            )
            last = null
        }
    }

    // Over the queue too: a plain BackHandler loses there to the queue under the menu.
    com.music.bitchord.ui.player.PlayerBackHandler(enabled = open, onBack = onDismiss)

    val pageColor = MaterialTheme.colorScheme.background
    val dark = pageColor.luminance() < 0.5f
    // What the menu stands on where the app is not drawing glass. Plain white
    // or black at half strength, so the blur shows through as frost rather
    // than the surface greys reading as a flat slab over it. With no blur
    // behind there is nothing for that to frost, so the plate firms up to stay
    // legible over the bare scrim.
    val plate = (if (dark) Color.Black else Color.White).copy(
        alpha = 0.96f,
    )
    val hairline = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
    // The scrim does less work when the blur is there to push the page back,
    // and more when it is the only thing doing it.
    val menuShape = RoundedCornerShape(MENU_RADIUS)
    // No plate around the held item: it lifts as itself, corners rounded.
    // The card keeps its own radius for the whole of the lift; the menu's runs
    // from the card's to its own as it opens, so both are needed in pixels.
    val density = LocalDensity.current
    val cardRadiusPx = with(density) { CARD_RADIUS.toPx() }
    val menuRadiusPx = with(density) { MENU_RADIUS.toPx() }
    // Glass draws its own elevation shadow, so the lift shadow below is only
    // paid for on the surfaces that are not getting one — the double render
    // the nav bar's own comment is about paying for.
    if (heldMenuUsesGlass(reduceDynamicBlur)) com.music.bitchord.ui.HoldMotionCovers()

    val insets = WindowInsets.safeDrawing
    var overlayOffset by remember { mutableStateOf(Offset.Zero) }

    Layout(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { overlayOffset = it.positionInWindow() }
            .letsTouchesThrough { !open }
            // Once it is on its way out nothing on it answers any more — a
            // second tap on a row mid-exit would run its action twice.
            .then(if (open) Modifier else Modifier.pointerInput(Unit) { swallowAll() }),
        content = {
            // The page stays as it is around the menu, neither blurred nor
            // dimmed (2026-12-17, user); this only takes the tap that closes it.
            Spacer(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = open,
                        onClick = onDismiss,
                    ),
            )
            // Over the held item, which stays in its place on the page: a tap opens it.
            Spacer(
                Modifier
                    .pointerInput(Unit) {}
                    .then(
                        if (onPreviewClick != null) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                enabled = open,
                            ) { onPreviewClick(menuItem) }
                        } else {
                            Modifier
                        },
                    ),
            )
            // The menu's own shape for this frame, and with it the surface.
            // Built here rather than above so that reading the radius is its
            // own restart scope: what recomposes each frame of the morph is
            // this one modifier, not the menu's rows underneath it.
            val menuShapeFrame = heldMenuMorphingShape(
                animates = !reduceMotion,
                resting = menuShape,
                radiusPx = {
                    heldMenuCornerRadiusPx(progress.value, cardRadiusPx, menuRadiusPx)
                },
            )
            Column(
                Modifier
                    // Taps between rows land on the menu, not the scrim under it.
                    .pointerInput(Unit) {}
                    .then(
                        // Glass on every page. On a coloured one it used to take the
                        // page's colour, a solid slab over the blur (2026-12-15, user).
                        Modifier.heldMenuSurface(menuShapeFrame, plate, hairline, reduceDynamicBlur),
                    ),
            ) {
                MenuGround(coverUrl(menuItem), Modifier.graphicsLayer { alpha = menuWords(progress.value) }.fillMaxWidth()) { actions(menuItem) }
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val margin = 12.dp.roundToPx()
        val gap = 10.dp.roundToPx()
        val top = insets.getTop(this) + 8.dp.roundToPx()
        val bottom = height - insets.getBottom(this) - 8.dp.roundToPx()

        val backdrop = measurables[0].measure(Constraints.fixed(width, height))

        // The held item, in this layout's own coordinates.
        val itemBounds = heldItem.bounds.translate(-overlayOffset)
        val itemW = itemBounds.width.roundToInt().coerceAtLeast(1)
        val itemH = itemBounds.height.roundToInt().coerceAtLeast(1)
        val spot = measurables[1].measure(Constraints.fixed(itemW, itemH))

        val menuWidth = (width - margin * 2).coerceAtMost(280.dp.roundToPx()).coerceAtLeast(0)
        val menu = measurables[2].measure(
            Constraints(minWidth = menuWidth, maxWidth = menuWidth, maxHeight = (bottom - top).coerceAtLeast(0)),
        )

        // Below the item by preference, above when it is low on screen, and
        // over it when neither side has the room.
        val below = itemBounds.bottom.roundToInt() + gap
        val above = itemBounds.top.roundToInt() - gap - menu.height
        val menuY = when {
            below >= top && below + menu.height <= bottom -> below
            above >= top && above + menu.height <= bottom -> above
            else -> below.coerceIn(top, (bottom - menu.height).coerceAtLeast(top))
        }

        val alignEnd = heldMenuOnTheRight(
            itemCentre = itemBounds.center.x,
            itemWidth = itemBounds.width,
            button = heldItem.buttonX?.minus(overlayOffset.x),
            width = width.toFloat(),
            rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl,
        )
        val menuX = (if (alignEnd) itemBounds.right - menuWidth else itemBounds.left).roundToInt()
            .coerceIn(margin, (width - margin - menuWidth).coerceAtLeast(margin))

        // The rectangle the menu opens out of: the item itself.
        val originRect = Rect(
            itemBounds.left,
            itemBounds.top,
            itemBounds.left + itemW,
            itemBounds.top + itemH,
        )
        // Where the menu ends up, as a rectangle rather than a corner, so the
        // morph at each end is the shape of something already on screen.
        val menuRect = Rect(
            menuX.toFloat(),
            menuY.toFloat(),
            (menuX + menu.width).toFloat(),
            (menuY + menu.height).toFloat(),
        )

        layout(width, height) {
            backdrop.place(0, 0)
            spot.place(itemBounds.left.roundToInt(), itemBounds.top.roundToInt())
            menu.placeWithLayer(menuX, menuY) {
                val p = progress.value
                alpha = menuPlate(p)
                if (!reduceMotion) {
                    // The menu is not arriving somewhere: it is the plate the
                    // finger was on, opening out to where the layout put it.
                    // Pinned to its top-left corner at that end and to its own
                    // at this one, so the corner the press happened in stays
                    // put and the far edges travel — see [heldMenuMorph].
                    val morph = heldMenuMorph(p, originRect, menuRect)
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = morph.scaleX
                    scaleY = morph.scaleY
                    translationX = morph.translationX
                    translationY = morph.translationY
                }
            }
        }
    }
}

internal suspend fun PointerInputScope.swallowAll() {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}

/**
 * The plate's corner radius, and the menu's — named because the two are the
 * ends of one animation rather than two unrelated numbers: the menu opens as
 * the card's plate and closes the corner slightly tighter as it becomes its
 * own surface. Both the shape and the morph are built from these, so the
 * drawn corner and the animated one cannot drift apart.
 */
private val CARD_RADIUS = 14.dp
private val MENU_RADIUS = 16.dp

/**
 * Which side the menu hangs from. Under the ⋮ when that was tapped: a row's dots are at
 * its far end, and the menu opened at the near one, over the cover and the title. A held
 * item's menu hangs off its nearer edge, so a grid's right-hand column keeps it under
 * itself, and a row, as wide as the page, has it where its text begins.
 */
internal fun heldMenuOnTheRight(itemCentre: Float, itemWidth: Float, button: Float?, width: Float, rtl: Boolean): Boolean = when {
    button != null -> button > width / 2f
    itemWidth > width * 0.7f -> rtl
    else -> itemCentre > width / 2f
}
