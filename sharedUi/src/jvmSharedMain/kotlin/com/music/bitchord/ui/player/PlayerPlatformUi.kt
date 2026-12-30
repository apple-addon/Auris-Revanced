package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.drawscope.DrawScope

/** Milliseconds on the clock `SystemClock.uptimeMillis` reads on the phone. */
internal expect fun uptimeMillis(): Long

/** Whether `Modifier.blur` actually blurs here, rather than being a no-op. */
internal expect val renderEffectBlurSupported: Boolean

/** Holds off the display's idle timeout for as long as [enabled]. */
@Composable
internal expect fun KeepScreenOn(enabled: Boolean)

/** The app's language, as a BCP 47 tag. */
@Composable
internal expect fun appLanguageTag(): String

/**
 * Back, for one of the player's own layers. Call order is priority order: a
 * later call is the one back reaches first while both are enabled. On the
 * desktop, back is Escape.
 */
@Composable
expect fun PlayerBackHandler(enabled: Boolean, onBack: () -> Unit)

/**
 * Whether a scroll that runs out inside a [PlayerDrawer] should drag the drawer
 * with it.
 *
 * True only where scrolling *is* dragging. On the phone a finger both scrolls
 * the list and moves the drawer, so a pull down past the top of the list has to
 * carry the drawer — the way a sheet with a list in it behaves. On the desktop
 * the list is scrolled by the wheel, which is not a drag at all, and by the time
 * it arrives as a nested scroll the two are indistinguishable: a drawer that
 * took its leftover would slide out from under a reader who was only scrolling.
 * There it keeps to its own gesture, a held drag.
 */
internal expect val drawerFollowsListScroll: Boolean

/**
 * Draws [block] clipped to the rectangle given, moved down by [dy] pixels.
 *
 * On the phone this is a plain clip and translate. Skia on the desktop places
 * glyphs at sub-pixel precision across a line but snaps them to whole pixels
 * down it, so a lyric lifted by a fraction of a pixel stays put and then jumps
 * a whole one — a two-pixel rise becomes three steps. The desktop's version
 * moves the fractional part through a filtered layer instead.
 */
internal expect fun DrawScope.clipShiftedDown(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    dy: Float,
    block: DrawScope.() -> Unit,
)

/**
 * Draws one of Apple's backdrop frames over the whole surface, the way
 * `LyricsBackgroundLayerView.onDraw` does: a MIRROR BitmapShader scaled up
 * by [downscale], with the 1.3x margin cropped off, on a `Paint(7)` —
 * filtered and **dithered**. [scrim] is the 50 % black Apple lays over the
 * copies; it is folded into this one draw so the screen's 8-bit output is
 * quantised (and dithered) once, not stepped again by a second layer.
 */
internal expect fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAppleBackdropFrame(
    image: androidx.compose.ui.graphics.ImageBitmap,
    downscale: Float,
    alpha: Float,
    scrim: Float,
)

/**
 * A finger that starts here is ours, also at the edge of the screen. Without it Android takes a drag from the start of the
 * seek bar for "Back" and closes the player (its zone is 30 dp wide, the bar begins 28 dp from the edge; 2026-12-30).
 * Android is told once this stands still: Compose's own modifier tells it for every picture of a page that moves.
 */
expect fun androidx.compose.ui.Modifier.ownsEdgeTouches(): androidx.compose.ui.Modifier
