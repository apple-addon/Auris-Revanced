/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 *
 * Selector adapted from the Backdrop catalog's LiquidBottomTabs (Kyant0/AndroidLiquidGlass,
 * Apache-2.0). The group draws no shell: [FoldingTabBar] owns the surface.
 */

package com.music.bitchord.ui.components.foldingtabbar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.music.bitchord.ui.components.backdrop.Backdrop
import com.music.bitchord.ui.components.backdrop.BackdropEffectScope
import com.music.bitchord.ui.components.backdrop.backdrops.layerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.ui.components.backdrop.catalog.components.LocalLiquidBottomTabScale
import com.music.bitchord.ui.components.backdrop.catalog.utils.DampedDragAnimation
import com.music.bitchord.ui.components.backdrop.catalog.utils.InteractiveHighlight
import com.music.bitchord.ui.components.backdrop.drawBackdrop
import com.music.bitchord.ui.components.backdrop.effects.blur
import com.music.bitchord.ui.components.backdrop.effects.calmLight
import com.music.bitchord.ui.components.backdrop.effects.lens
import com.music.bitchord.ui.components.backdrop.effects.vibrancy
import com.music.bitchord.ui.components.backdrop.highlight.Highlight
import com.music.bitchord.ui.components.backdrop.shadow.InnerShadow
import com.music.bitchord.ui.components.backdrop.shadow.Shadow
import com.music.bitchord.ui.components.glassUsesDarkAppearance
import com.music.bitchord.ui.components.MIN_GLASS_RESOLUTION_SCALE
import androidx.compose.ui.graphics.Shape
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private val Capsule = RoundedCornerShape(percent = 50)

/**
 * The open bar's tabs with a draggable glass slot under the selected one. Press-and-drag
 * moves the slot; releasing selects the nearest tab, including the one already selected.
 */
@Composable
internal fun FoldingTabGroup(
    selectedTabIndex: () -> Int,
    onTabSelected: (Int) -> Unit,
    backdrop: Backdrop,
    surfaceBackdrop: Backdrop,
    tabsCount: Int,
    accentColor: Color,
    containerColor: Color,
    height: Dp,
    modifier: Modifier = Modifier,
    indicatorVisible: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val isLightTheme = !glassUsesDarkAppearance()
    val tabsBackdrop = rememberLayerBackdrop()
    val widthPx = remember { mutableFloatStateOf(0f) }

    Box(
        modifier.onSizeChanged { widthPx.floatValue = it.width.toFloat() },
        contentAlignment = Alignment.CenterStart,
    ) {
        val drag = rememberTabDrag(selectedTabIndex, onTabSelected, tabsCount, classic = true) { widthPx.floatValue }
        val dampedDragAnimation = drag.slot
        val tabWidth = drag.tabWidth
        val panelOffset by drag.panelOffset
        val animationScope = rememberCoroutineScope()
        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr

        // How far the slot is out of the bar under a finger.
        val lift: () -> Float = remember(dampedDragAnimation) { { dampedDragAnimation.pressProgress } }

        // The slot's size against its place in the bar, a little drawn out along its way.
        val slotScaleX: () -> Float = remember(dampedDragAnimation) {
            { dampedDragAnimation.scaleX / (1f - (dampedDragAnimation.velocity / 10f * 0.75f).fastCoerceIn(-0.2f, 0.2f)) }
        }
        val slotScaleY: () -> Float = remember(dampedDragAnimation) {
            { dampedDragAnimation.scaleY * (1f - (dampedDragAnimation.velocity / 10f * 0.25f).fastCoerceIn(-0.2f, 0.2f)) }
        }

        val interactiveHighlight = remember(animationScope) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { size, _ ->
                    Offset(
                        if (isLtr) (dampedDragAnimation.value + 0.5f) * tabWidth() + panelOffset
                        else size.width - (dampedDragAnimation.value + 0.5f) * tabWidth() + panelOffset,
                        size.height / 2f,
                    )
                },
            )
        }

        Row(
            Modifier
                .graphicsLayer { translationX = panelOffset }
                .clip(Capsule)
                .then(interactiveHighlight.modifier)
                .height(height)
                .fillMaxWidth()
                .drawWithCache {
                    val slot = Path()
                    onDrawWithContent {
                        if (lift() <= 0f) return@onDrawWithContent drawContent()
                        // Under the raised slot the bar draws no tab of its own: the slot shows the tab itself,
                        // larger, and over a dark page the one below was read through it as a second label.
                        val across = 4.dp.toPx() + (dampedDragAnimation.value + 0.5f) * tabWidth()
                        val halfWidth = tabWidth() * slotScaleX() / 2f
                        val halfHeight = (height - 8.dp).toPx() * slotScaleY() / 2f
                        val x = if (isLtr) across else size.width - across
                        slot.rewind()
                        slot.addRoundRect(
                            RoundRect(
                                x - halfWidth, size.height / 2f - halfHeight, x + halfWidth, size.height / 2f + halfHeight,
                                CornerRadius(minOf(halfWidth, halfHeight)),
                            ),
                        )
                        clipPath(slot, ClipOp.Difference) { this@onDrawWithContent.drawContent() }
                    }
                }
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )

        // The tabs again, tinted and invisible: what the slot shows the selected tab through.
        CompositionLocalProvider(
            LocalLiquidBottomTabScale provides { lerp(1f, 1.2f, lift()) },
        ) {
            Row(
                Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer { translationX = panelOffset }
                    .height(height - 8.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .graphicsLayer(colorFilter = ColorFilter.tint(accentColor)),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }

        val indicatorAlpha by animateFloatAsState(
            targetValue = if (indicatorVisible) 1f else 0f,
            animationSpec = tween(220),
            label = "indicatorAlpha",
        )
        val slotPlacement = Modifier
            .padding(horizontal = 4.dp)
            .graphicsLayer {
                alpha = indicatorAlpha
                translationX =
                    if (isLtr) dampedDragAnimation.value * tabWidth() + panelOffset
                    else size.width - (dampedDragAnimation.value + 1f) * tabWidth() + panelOffset
            }
        val slotGrowth = Modifier.layout { measurable, constraints ->
            val scaleX = slotScaleX()
            val scaleY = slotScaleY()
            val width = constraints.maxWidth
            val slotHeight = constraints.maxHeight
            val grownWidth = (width * scaleX).roundToInt().coerceAtLeast(1)
            val grownHeight = (slotHeight * scaleY).roundToInt().coerceAtLeast(1)
            val child = measurable.measure(Constraints.fixed(grownWidth, grownHeight))
            layout(width, slotHeight) {
                child.placeRelative((width - grownWidth) / 2, (slotHeight - grownHeight) / 2)
            }
        }
        val slotLens: BackdropEffectScope.() -> Unit = remember(dampedDragAnimation) {
            {
                val progress = lift()
                lens(10.dp.toPx() * progress, 14.dp.toPx() * progress, chromaticAberration = true)
            }
        }
        // At rest the slot is only a soft blur of the page under a 10% film: no lens,
        // no rim, no shadow. That blur ran at full resolution — the only glass in the
        // bar that did — so this small capsule cost more GPU per frame than the whole
        // bar's surface. Resting, it is sampled at the bar's own reduced resolution and
        // the blur radius scaled to match, which the blur hides; pressed, it goes back
        // to full resolution for the sharp lens. Derived, so it flips once per press.
        val slotPressed by remember(dampedDragAnimation) {
            derivedStateOf { lift() > 0f }
        }
        val slotScale = if (slotPressed) 1f else MIN_GLASS_RESOLUTION_SCALE
        val slotEffects: BackdropEffectScope.() -> Unit = remember(dampedDragAnimation, slotScale, slotLens, isLightTheme) {
            {
                vibrancy()
                blur(8.dp.toPx() * slotScale * (1f - lift().coerceIn(0f, 1f)))
                if (!isLightTheme) calmLight()
                slotLens()
            }
        }
        // Each of these is invisible at zero progress, and still recorded and drawn
        // as its own layer (the inner shadow re-recorded on every draw). Null skips them.
        val slotHighlight: () -> Highlight? = remember(dampedDragAnimation) {
            {
                val progress = lift()
                if (progress > 0f) Highlight.Default.copy(alpha = progress) else null
            }
        }
        val slotShadow: () -> Shadow? = remember(dampedDragAnimation) {
            {
                val progress = lift()
                if (progress > 0f) Shadow(alpha = progress) else null
            }
        }
        val slotInnerShadow: () -> InnerShadow? = remember(dampedDragAnimation) {
            {
                val progress = lift()
                if (progress > 0f) InnerShadow(radius = 8.dp * progress, alpha = progress) else null
            }
        }
        val slotSurface: DrawScope.() -> Unit = remember(dampedDragAnimation, containerColor, isLightTheme) {
            {
                val progress = lift()
                drawRect(containerColor, alpha = 1f - progress)
                drawRect(
                    if (isLightTheme) Color.Black.copy(0.1f) else Color.White.copy(0.1f),
                    alpha = 1f - progress,
                )
                drawRect(Color.Black.copy(alpha = 0.03f * progress))
            }
        }
        val capsuleShape: () -> Shape = remember { { Capsule } }
        // While pressed the slot also refracts the bar's own surface, faded in so release doesn't pop.
        val pressedBackdrop = remember(backdrop, surfaceBackdrop, dampedDragAnimation) {
            object : Backdrop {
                private val surfacePaint = Paint()
                override val isCoordinatesDependent = true
                override fun DrawScope.drawBackdrop(
                    density: Density,
                    coordinates: LayoutCoordinates?,
                    layerBlock: (GraphicsLayerScope.() -> Unit)?,
                ) {
                    with(backdrop) { drawBackdrop(density, coordinates, layerBlock) }
                    val progress = lift().coerceIn(0f, 1f)
                    if (progress > 0f) {
                        surfacePaint.alpha = progress
                        val canvas = drawContext.canvas
                        canvas.saveLayer(Rect(0f, 0f, size.width, size.height), surfacePaint)
                        try {
                            with(surfaceBackdrop) { drawBackdrop(density, coordinates, layerBlock) }
                        } finally {
                            canvas.restore()
                        }
                    }
                }
            }
        }

        Box(
            slotPlacement
                .then(interactiveHighlight.gestureModifier)
                .then(dampedDragAnimation.modifier)
                .height(height - 8.dp)
                .fillMaxWidth(1f / tabsCount)
                .then(slotGrowth)
                .drawBackdrop(
                    backdrop = pressedBackdrop,
                    shape = capsuleShape,
                    effects = slotEffects,
                    highlight = slotHighlight,
                    shadow = slotShadow,
                    innerShadow = slotInnerShadow,
                    onDrawSurface = slotSurface,
                    backdropScale = slotScale,
                )
        )
        Box(
            slotPlacement
                .height(height - 8.dp)
                .fillMaxWidth(1f / tabsCount)
                .then(slotGrowth)
                .drawBackdrop(
                    backdrop = tabsBackdrop,
                    shape = capsuleShape,
                    effects = slotLens,
                    highlight = null,
                    shadow = null,
                )
        )
    }
}

/** How much larger than its place in the bar the slot is while a finger holds it out of it. */
private const val RAISED_SCALE = 78f / 56f

/** One cell of [FoldingTabGroup]: icon over title, scaled with the slot while pressed. */
@Composable
internal fun RowScope.FoldingTabCell(
    index: Int,
    onClick: () -> Unit,
    onLongClick: ((Rect) -> Unit)?,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val slotScale = LocalLiquidBottomTabScale.current
    val ink = LocalTabInk.current
    val scale: () -> Float = if (ink != null) ({ ink.scale(index) }) else slotScale
    var bounds by remember { androidx.compose.runtime.mutableStateOf(Rect.Zero) }
    androidx.compose.foundation.layout.Column(
        Modifier
            .clip(Capsule)
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .combinedClickable(
                interactionSource = null,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
                onLongClick = onLongClick?.let { { it(bounds) } },
            )
            .fillMaxHeight()
            .weight(1f)
            .graphicsLayer {
                val s = scale()
                scaleX = s
                scaleY = s
            },
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/** Where the chosen tab's slot is, with a finger on it or without; both looks of the bar go by it. */
internal class TabDrag(
    val slot: DampedDragAnimation,
    val tabWidth: () -> Float,
    /** How far the whole group gives way to a finger that pulls it sideways. */
    val panelOffset: State<Float>,
    /** A finger is on the slot. */
    val held: State<Boolean>,
)

@Composable
internal fun rememberTabDrag(
    selectedTabIndex: () -> Int,
    onTabSelected: (Int) -> Unit,
    tabsCount: Int,
    /** See [DampedDragAnimation]. */
    classic: Boolean = false,
    /** The group's width in pixels. */
    width: () -> Float,
): TabDrag {
    val onSelected by rememberUpdatedState(onTabSelected)
    val held = remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val tabWidth: () -> Float = remember(density, tabsCount) {
        { with(density) { (width() - 8.dp.toPx()) / tabsCount } }
    }

    val offsetAnimation = remember { Animatable(0f) }
    val panelOffset = remember(density) {
        derivedStateOf {
            val whole = width()
            val fraction = if (whole > 0f) (offsetAnimation.value / whole).fastCoerceIn(-1f, 1f) else 0f
            with(density) { 4.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction)) }
        }
    }

    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val animationScope = rememberCoroutineScope()
    var currentIndex by remember { mutableIntStateOf(selectedTabIndex()) }
    val dampedDragAnimation = remember(animationScope, tabsCount) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = selectedTabIndex().toFloat(),
            valueRange = 0f..(tabsCount - 1).coerceAtLeast(0).toFloat(),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = RAISED_SCALE,
            classic = classic,
            onDragStarted = { held.value = true },
            onDragStopped = {
                held.value = false
                val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                // Releasing on the current tab still navigates: it is how a detail screen returns to its tab root.
                if (targetIndex == currentIndex) onSelected(targetIndex)
                currentIndex = targetIndex
                animateToValue(targetIndex.toFloat())
                animationScope.launch { offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f)) }
            },
            onDrag = { _, dragAmount ->
                updateValue(
                    (targetValue + dragAmount.x / tabWidth() * if (isLtr) 1f else -1f)
                        .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                )
                animationScope.launch { offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x) }
            },
        )
    }
    LaunchedEffect(Unit) {
        snapshotFlow { selectedTabIndex() }.collectLatest { currentIndex = it }
    }
    LaunchedEffect(dampedDragAnimation) {
        snapshotFlow { currentIndex }
            .drop(1)
            .collectLatest { index ->
                dampedDragAnimation.animateToValue(index.toFloat())
                if (index != selectedTabIndex()) onSelected(index)
            }
    }
    return remember(dampedDragAnimation, tabWidth, panelOffset) { TabDrag(dampedDragAnimation, tabWidth, panelOffset, held) }
}
