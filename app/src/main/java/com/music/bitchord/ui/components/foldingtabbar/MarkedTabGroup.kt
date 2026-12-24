package com.music.bitchord.ui.components.foldingtabbar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.BottomBarLook
import com.music.bitchord.ui.components.backdrop.Backdrop
import com.music.bitchord.ui.components.backdrop.BackdropEffectScope
import com.music.bitchord.ui.components.backdrop.drawBackdrop
import com.music.bitchord.ui.components.backdrop.effects.TabMarkerGlass
import com.music.bitchord.ui.components.backdrop.effects.tabMarker
import com.music.bitchord.ui.components.backdrop.isRuntimeShaderSupported
import com.music.bitchord.ui.components.glassUsesDarkAppearance
import com.music.bitchord.ui.components.isGlassAllowed

/** How a cell of a [MarkedTabGroup] draws itself: in the plain colour, bold and larger where the glass is. */
internal class TabInk(
    val bold: (tab: Int) -> Boolean,
    val scale: (tab: Int) -> Float,
)

/** Null everywhere but in a [MarkedTabGroup]: there the glass colours the chosen tab, not the tab itself. */
internal val LocalTabInk = staticCompositionLocalOf<TabInk?> { null }

private val Capsule = RoundedCornerShape(percent = 50)
private val BarEdge = 4.dp

/**
 * The open bar's tabs with a piece of glass round the chosen one, inside the bar: "Crystal", "Water drop" or
 * "Liquid drop" under Appearance > Bottom bar (2026-12-24, user: no lens out of the bar, not under a finger either).
 * Icons and names grow and turn red as the glass reaches them. [content]'s cells are drawn in one colour of
 * [plainAlpha]; the glass gives them [accentColor].
 */
@Composable
internal fun MarkedTabGroup(
    look: BottomBarLook,
    selectedTabIndex: () -> Int,
    onTabSelected: (Int) -> Unit,
    surfaceBackdrop: Backdrop,
    tabsCount: Int,
    accentColor: Color,
    plainAlpha: Float,
    height: Dp,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val widthPx = remember { mutableFloatStateOf(0f) }
    val lightTheme = !glassUsesDarkAppearance()
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val motionMode = AppSettings.effectiveMotionMode.collectAsStateWithLifecycle()
    val bends = isGlassAllowed() && isRuntimeShaderSupported()

    Box(
        modifier.onSizeChanged { widthPx.floatValue = it.width.toFloat() },
        contentAlignment = Alignment.CenterStart,
    ) {
        val drag = rememberTabDrag(selectedTabIndex, onTabSelected, tabsCount) { widthPx.floatValue }
        val panelOffset by drag.panelOffset
        val marker = remember(look, tabsCount) {
            TabMarkerMotion(selectedTabIndex().toFloat(), liquid = look == BottomBarLook.LIQUID)
        }
        LaunchedEffect(marker, drag) {
            marker.follow(
                place = { drag.slot.targetValue },
                held = { drag.held.value },
                motion = { motionMode.value },
            )
        }
        val glass = remember(look) {
            TabMarkerGlass().apply {
                crystal = look == BottomBarLook.CRYSTAL
                topShine = look == BottomBarLook.DROP
            }
        }
        // Everything about the marker in pixels of the bar, [shift] to the side. Reads the motion, so whatever
        // calls it while drawing is drawn again with every step.
        val place: (Float, Float, Float) -> Unit = remember(marker, drag, glass, isLtr) {
            { edge, restHalfHeight, shift ->
                val tab = drag.tabWidth()
                val bar = widthPx.floatValue
                val swell = 1f + HELD_SWELL * drag.slot.pressProgress
                fun at(tabs: Float) = shift + (edge + (tabs + 0.5f) * tab).let { if (isLtr) it else bar - it }
                glass.restHalfHeight = if (marker.frame >= 0) restHalfHeight else 0f
                glass.x = at(marker.x)
                glass.halfWidth = marker.halfWidth * tab * swell
                glass.halfHeight = restHalfHeight * marker.height * swell
                val flows = marker.tail > 0.03f
                glass.tailX = if (flows) at(marker.tailX) else glass.x
                glass.tailHalfWidth = if (flows) tab * 0.5f * marker.tail else 0f
                glass.tailHalfHeight = if (flows) restHalfHeight * marker.tail else 0f
                glass.neck = if (flows) marker.neck else 0f
                glass.lightAngle = if (isLtr) marker.lightAngle else -marker.lightAngle
            }
        }

        // The glass: under the icons, over the bar.
        val barShape: () -> Shape = remember { { Capsule } }
        if (bends) {
            val markerEffects: BackdropEffectScope.() -> Unit = remember(place, glass, lightTheme, height) {
                {
                    place(BarEdge.toPx(), (height / 2 - BarEdge).toPx(), panelOffset)
                    glass.lightTheme = lightTheme
                    tabMarker(glass)
                }
            }
            Box(
                Modifier
                    .matchParentSize()
                    .drawBackdrop(
                        backdrop = surfaceBackdrop,
                        shape = barShape,
                        effects = markerEffects,
                        highlight = null,
                        shadow = null,
                    ),
            )
        } else {
            val outline = remember { Path() }
            Box(
                Modifier
                    .matchParentSize()
                    .clip(Capsule)
                    .drawBehind {
                        place(BarEdge.toPx(), (height / 2 - BarEdge).toPx(), panelOffset)
                        glass.outline(outline, size.height / 2f)
                        val ink = if (lightTheme) Color.Black else Color.White
                        drawPath(outline, ink.copy(alpha = if (lightTheme) 0.07f else 0.06f))
                        val top = if (glass.crystal || glass.topShine) 0.75f else 0.25f
                        val foot = if (glass.crystal) 0.45f else 0.85f
                        val rim = if (lightTheme) 0.25f else 1f
                        drawPath(
                            outline,
                            Brush.verticalGradient(
                                0f to ink.copy(alpha = top * rim),
                                0.45f to ink.copy(alpha = 0.10f * rim),
                                1f to ink.copy(alpha = foot * rim),
                                startY = size.height / 2f - glass.halfHeight,
                                endY = size.height / 2f + glass.halfHeight,
                            ),
                            style = Stroke(1.dp.toPx()),
                        )
                    },
            )
        }

        val ink = remember(marker) {
            TabInk(
                bold = { marker.boldTab == it },
                scale = { 1f + CHOSEN_GROWTH * marker.covered(it) },
            )
        }
        CompositionLocalProvider(LocalTabInk provides ink) {
            Row(
                Modifier
                    .graphicsLayer { translationX = panelOffset }
                    .clip(Capsule)
                    .height(height)
                    .fillMaxWidth()
                    .drawWithCache {
                        val covered = Path()
                        val coloured = Paint().apply { colorFilter = inkTo(accentColor, plainAlpha) }
                        onDrawWithContent {
                            place(BarEdge.toPx(), size.height / 2f - BarEdge.toPx(), 0f)
                            glass.outline(covered, size.height / 2f)
                            clipPath(covered, ClipOp.Difference) { this@onDrawWithContent.drawContent() }
                            clipPath(covered) {
                                val canvas = drawContext.canvas
                                canvas.saveLayer(covered.getBounds(), coloured)
                                this@onDrawWithContent.drawContent()
                                canvas.restore()
                            }
                        }
                    }
                    .padding(BarEdge),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }

        // What the finger takes hold of: the chosen tab's own place.
        Box(
            Modifier
                .padding(horizontal = BarEdge)
                .graphicsLayer {
                    translationX =
                        if (isLtr) drag.slot.value * drag.tabWidth() + panelOffset
                        else size.width - (drag.slot.value + 1f) * drag.tabWidth() + panelOffset
                }
                .then(drag.slot.modifier)
                .height(height - BarEdge * 2)
                .fillMaxWidth(1f / tabsCount),
        )
    }
}

/** The marker's outline round [middle], as near to the shader's as plain shapes come. */
private fun TabMarkerGlass.outline(path: Path, middle: Float) {
    path.rewind()
    path.addCapsule(x, middle, halfWidth, halfHeight)
    if (tailHalfWidth > 0f) {
        path.addCapsule(tailX, middle, tailHalfWidth, tailHalfHeight)
        val thick = neck * 34f * restHalfHeight / 82f
        if (thick > 0.5f) path.addRect(Rect(minOf(x, tailX), middle - thick, maxOf(x, tailX), middle + thick))
    }
}

private fun Path.addCapsule(x: Float, y: Float, halfWidth: Float, halfHeight: Float) {
    addRoundRect(
        RoundRect(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight, CornerRadius(minOf(halfWidth, halfHeight))),
    )
}

/** Turns ink of any colour and [alpha] into [color] at full strength, soft edges kept. */
private fun inkTo(color: Color, alpha: Float): ColorFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0f, 0f, 0f, 0f, color.red * 255f,
            0f, 0f, 0f, 0f, color.green * 255f,
            0f, 0f, 0f, 0f, color.blue * 255f,
            0f, 0f, 0f, 1f / alpha.coerceAtLeast(0.01f), 0f,
        ),
    ),
)

/** How much larger the chosen tab's icon and name are. */
private const val CHOSEN_GROWTH = 0.2f

/** How much the glass swells under a finger; it still fits into the bar. */
private const val HELD_SWELL = 0.04f
