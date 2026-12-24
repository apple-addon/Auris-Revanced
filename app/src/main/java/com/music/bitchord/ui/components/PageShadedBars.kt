package com.music.bitchord.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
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

/** When the old page has gone and the new one is coming up (`PageFade`). At 110 ms the bars kept the old colour over a new page. */
private const val BARS_TURN_MS = 45L

private fun barName(fill: Color): String =
    if (fill.isSpecified) com.music.bitchord.data.TransitionLog.hex(fill.toArgb()) else "the app's own colour"
