package com.music.bitchord.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.view.ContextThemeWrapper
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One layout size on every phone (user, 2026-12-23).
 *
 * Makers ship the same size of phone with different densities: 360, 384, 407
 * or 411 dp across. The pages were therefore roomier on one phone and more
 * crowded on the next. They are all laid out at the width of the phone whose
 * pages the user likes best, a 1220 px panel at 480 dpi, while text keeps the
 * share of the screen it has on a 384 dp phone, so compact pages do not mean
 * small print.
 *
 * A wider phone shows the same page larger, by its real width in inches: laid
 * out like the others, the S24 FE's looked small on its glass (user,
 * 2026-12-24). Text, covers and buttons all grow together.
 *
 * What the listener sets in the phone's own Display size and Text size still
 * counts, on top of this. Tablets and open foldables keep their own density.
 */
internal object AppDensity {
    private const val PAGE_WIDTH_DP = 1220f * 160f / 480f
    private const val TEXT_WIDTH_DP = 384f

    /** The width, in inches, of the glass that page was made for. */
    private const val PAGE_WIDTH_INCHES = 1220f / 445.6f

    /** A page grows by this many times what the glass gains. 3 (the S24 FE 6 % larger) was a bit too big (user, 2026-12-24). */
    private const val GROWTH = 1.5f

    /** Down to 360 dp across, the narrowest page phones commonly have. */
    private const val MAX_GROWTH = PAGE_WIDTH_DP / 360f

    /** Widths a phone can have; some report a made-up panel density. */
    private val PHONE_INCHES = 2.3f..3.2f

    /** Phones only: anything wider has its own two-pane layouts. */
    private val PHONES = 320f..480f

    /** The density to lay the pages out at, or null to leave it alone. */
    fun dpi(current: Int, stock: Int, panelShortSide: Int, inches: Float = 0f): Int? {
        if (current <= 0 || stock <= 0 || panelShortSide <= 0) return null
        val stockWidth = panelShortSide * 160f / stock
        if (stockWidth !in PHONES) return null
        return (current * stockWidth / PAGE_WIDTH_DP * growth(inches)).roundToInt()
    }

    /** How much larger than on the POCO the page is on glass [inches] wide. */
    fun growth(inches: Float): Float =
        if (inches !in PHONE_INCHES) 1f else (1f + GROWTH * (inches / PAGE_WIDTH_INCHES - 1f)).coerceIn(1f, MAX_GROWTH)

    fun fontScale(current: Float): Float = current * PAGE_WIDTH_DP / TEXT_WIDTH_DP

    fun dpiFor(context: Context, stock: Int = DisplayMetrics.DENSITY_DEVICE_STABLE): Int? = runCatching {
        // Through the app, not [context]: an activity's own display service
        // reads the activity's resources, and it has none before it is
        // attached and may not be given a density once they were read.
        val displays = context.applicationContext.getSystemService(DisplayManager::class.java)
        val display = displays.getDisplay(Display.DEFAULT_DISPLAY)
        // The panel's full resolution, which the stock density belongs to: a
        // phone set to a lower resolution scales its density along with it.
        val panel = (display.supportedModes.toList() + display.mode).maxOf { min(it.physicalWidth, it.physicalHeight) }
        val glass = DisplayMetrics().also { @Suppress("DEPRECATION") display.getRealMetrics(it) }
        val inches = min(display.mode.physicalWidth / glass.xdpi, display.mode.physicalHeight / glass.ydpi)
        dpi(context.resources.configuration.densityDpi, stock, panel, inches)
    }.getOrNull()

    /**
     * Lays the pages' density and text size over [activity] as it is attached
     * to [phone]: in before [attachBase], and nothing here may touch the
     * activity's resources. The display was first asked for through the
     * activity, which reads them: after attaching, Android then refused the
     * density and the app closed at every start; before it, there were none to
     * read and the density was dropped (both seen on phones, 2026-12-23).
     * Returns the density used.
     */
    inline fun attach(
        activity: ContextThemeWrapper,
        phone: Context,
        stock: Int = DisplayMetrics.DENSITY_DEVICE_STABLE,
        attachBase: () -> Unit,
    ): Int? {
        val dpi = dpiFor(phone, stock)
        if (dpi != null) {
            activity.applyOverrideConfiguration(
                Configuration().apply {
                    densityDpi = dpi
                    fontScale = fontScale(phone.resources.configuration.fontScale)
                },
            )
        }
        attachBase()
        return dpi
    }
}

/**
 * The window's size in this app's own dp. `Configuration.screenWidthDp` counts
 * in the phone's density, which is not the one the pages are drawn at.
 */
@Composable
internal fun windowWidthDp(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }

@Composable
internal fun windowHeightDp(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }

/**
 * A phone on its side: wide, and too low for a row of its own for every heading. The same shape as `BigScreen.oneRow` on a
 * phone.
 */
@Composable
internal fun isLowAndWide(): Boolean = windowHeightDp() < 480.dp && windowWidthDp() >= 640.dp
