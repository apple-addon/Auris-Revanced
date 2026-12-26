package com.music.bitchord.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.BottomBarTone
import com.music.bitchord.ui.components.backdrop.LocalSampledChromeDark
import com.music.bitchord.ui.theme.AppleCollectionScheme

/** The fill of the page under the floating bars, or unspecified over a page in the app's own colours. */
val LocalBarPageFill = compositionLocalOf { Color.Unspecified }

/**
 * Gives the player bar and the tab bar a shade of the page they float over, as
 * Apple Music does: glass takes it from [LocalBarPageFill] (see [liquidGlass]),
 * the plain frosted and solid bars from the theme's `surface`, and the type on
 * all of them turns white or black with the page.
 *
 * [content] always sits in the same place in the tree, so a page opening or
 * closing under the bars does not rebuild them.
 */
@Composable
fun PageShadedBars(fill: () -> Color?, content: @Composable () -> Unit) {
    // The bars turn with the page, not ahead of it: at the first frame the old
    // page is still the whole screen, and it stood under the new page's bars.
    // The rebuild also no longer lands on the movement's first and heaviest frame.
    val wanted = fill() ?: Color.Unspecified
    var page by remember { androidx.compose.runtime.mutableStateOf(wanted) }
    androidx.compose.runtime.LaunchedEffect(wanted) {
        if (wanted != page) {
            kotlinx.coroutines.delay(BARS_TURN_MS)
            page = wanted
        }
    }
    val before = remember { arrayOf(page) }
    androidx.compose.runtime.SideEffect {
        if (before[0] != page) {
            val from = before[0]
            before[0] = page
            com.music.bitchord.data.TransitionLog.note { "bars ${barName(from)} > ${barName(page)}" }
        }
    }
    val app = MaterialTheme.colorScheme
    val scheme = remember(app, page) {
        if (!page.isSpecified) return@remember app
        val ink = if (AppleCollectionScheme.takesWhiteType(page)) Color.White else Color.Black
        app.copy(
            surface = AppleCollectionScheme.barSurface(page),
            onSurface = ink,
            onBackground = ink,
            onSurfaceVariant = ink.copy(alpha = 0.68f),
            surfaceVariant = ink.copy(alpha = 0.12f),
        )
    }
    CompositionLocalProvider(
        LocalBarPageFill provides page,
        LocalSampledChromeDark provides
            if (page.isSpecified) AppleCollectionScheme.takesWhiteType(page) else LocalSampledChromeDark.current,
    ) {
        MaterialTheme(colorScheme = scheme, shapes = MaterialTheme.shapes, typography = MaterialTheme.typography, content = content)
    }
}

/**
 * A menu over a page wears a shade of that page, as the bars do. With glass always; without it only [ofPage], the
 * page's own menu: a row's or a card's stands on its own cover then. The page's stood on the cover too, and of
 * a playlist on its first song's: teal over the golden Today's Hits, dark red over the blue Starboy (2026-12-26).
 */
@Composable
internal fun PageShadedMenu(ofPage: Boolean = false, content: @Composable () -> Unit) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val glass = heldMenuUsesGlass(reduceDynamicBlur)
    PageShadedBars(fill = { if (glass || ofPage) PagePalettes.underMenus else null }, content = content)
}

/**
 * The page the bottom bars take their shade from: black if the listener chose a colour (Appearance > Bar colour), so
 * every look of the bar, the mini player and the solid bars follow it the way they follow a page; else [page].
 */
@Composable
internal fun rememberBottomBarFill(page: () -> Color?): () -> Color? {
    val tone by AppSettings.bottomBarTone.collectAsStateWithLifecycle()
    val fill = tone.fill
    return if (fill != null) ({ fill }) else page
}

/** Silver is the black bar with light on it ([barSheen]). */
internal val BottomBarTone.fill: Color?
    get() = if (this == BottomBarTone.AUTO) null else Color.Black

/**
 * What lies under the open tab of the Classic bar at rest, over the page behind it. A page need not match a chosen
 * colour: the bare patch was a dark hole in a silver bar and would be a white one in a black bar on a white page.
 */
internal val BottomBarTone.patch: Color
    get() = when (this) {
        BottomBarTone.AUTO -> Color.Transparent
        BottomBarTone.BLACK -> Color(0xFF1D1D1F).copy(alpha = 0.8f)
        BottomBarTone.SILVER -> Color(0xFF363638).copy(alpha = 0.8f)
    }

/** The light on a silver bar: as much as a held tab used to give the glass round it. */
internal const val SILVER_SHEEN = 0.08f

/** Lays the light of a silver bar over the bar and under what stands on it. Goes after the bar's own background. */
@Composable
internal fun Modifier.barSheen(shape: Shape): Modifier {
    val tone by AppSettings.bottomBarTone.collectAsStateWithLifecycle()
    return if (tone != BottomBarTone.SILVER) this else drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        onDrawWithContent {
            drawOutline(outline, Color.White.copy(alpha = SILVER_SHEEN), blendMode = BlendMode.Plus)
            drawContent()
        }
    }
}

/** When the old page has gone and the new one is coming up (`PageFade`). At 110 ms the bars kept the old colour over a new page. */
private const val BARS_TURN_MS = 45L

private fun barName(fill: Color): String =
    if (fill.isSpecified) com.music.bitchord.data.TransitionLog.hex(fill.toArgb()) else "the app's own colour"
