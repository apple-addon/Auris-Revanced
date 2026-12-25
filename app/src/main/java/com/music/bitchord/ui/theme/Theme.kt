package com.music.bitchord.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.music.bitchord.R
import androidx.compose.runtime.CompositionLocalProvider
import com.music.bitchord.data.settings.AccentChoice
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.AppleKeyBlue
import com.music.bitchord.ui.components.LocalAppleKeyColor
import com.music.bitchord.ui.policy.AudioConflictDialog

// Apple Music's signature red: the accent when the listener picks Red, and the
// spots (Replay's rank badge) that want that specific red regardless of it.
val AccentRed = Color(0xFFFA2D48)

/**
 * Apple's own accent and surfaces, for the pages that wear Apple's look.
 *
 * Apple's Music app is black to the edge, with system blue for anything the
 * listener can act on — the tab that is selected, the links, the buttons.
 */
private val AppleDarkColors = darkColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color.White,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF1C1C1E),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFF8E8E93),
    outline = Color(0xFF38383A),
    // Named one by one: what is left out, Material fills with its own purple
    // greys and a pink for errors, seen on every dialog, menu and divider.
    outlineVariant = Color(0xFF38383A),
    surfaceTint = Color(0xFF1C1C1E),
    surfaceDim = Color.Black,
    surfaceBright = Color(0xFF3A3A3C),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF1C1C1E),
    surfaceContainer = Color(0xFF1C1C1E),
    // A shade over the cards (2C2C2E), or a dialog on top of them has no edge.
    surfaceContainerHigh = Color(0xFF343436),
    surfaceContainerHighest = Color(0xFF424245),
    primaryContainer = Color(0xFF0A3A6B),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF8E8E93),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF3A3A3C),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFF30D158),
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF3A3A3C),
    onTertiaryContainer = Color.White,
    error = Color(0xFFFF453A),
    onError = Color.White,
    errorContainer = Color(0xFF4A1512),
    onErrorContainer = Color(0xFFFFB4AB),
    inverseSurface = Color(0xFFF2F2F7),
    inverseOnSurface = Color.Black,
    inversePrimary = Color(0xFF007AFF),
)

private val AppleLightColors = lightColorScheme(
    primary = Color(0xFF007AFF),
    onPrimary = Color.White,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color(0xFFF2F2F7),
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFE5E5EA),
    onSurfaceVariant = Color(0xFF6E6E73),
    outline = Color(0xFFD1D1D6),
    outlineVariant = Color(0xFFC6C6C8),
    surfaceTint = Color(0xFFF2F2F7),
    surfaceDim = Color(0xFFE5E5EA),
    surfaceBright = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF2F2F7),
    surfaceContainer = Color(0xFFF2F2F7),
    surfaceContainerHigh = Color(0xFFF2F2F7),
    surfaceContainerHighest = Color(0xFFE5E5EA),
    primaryContainer = Color(0xFFD6E8FF),
    onPrimaryContainer = Color(0xFF00325F),
    secondary = Color(0xFF6E6E73),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5E5EA),
    onSecondaryContainer = Color.Black,
    tertiary = Color(0xFF248A3D),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE5E5EA),
    onTertiaryContainer = Color.Black,
    error = Color(0xFFD70015),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF6B0009),
    inverseSurface = Color(0xFF1C1C1E),
    inverseOnSurface = Color.White,
    inversePrimary = Color(0xFF0A84FF),
)

/**
 * SF Pro Display, the face Apple Music itself is set in. Only the weights the
 * type scale actually asks for are bundled; Compose synthesises nothing, so a
 * missing weight would silently fall back to the nearest one shipped.
 */
val SFProDisplay = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_medium, FontWeight.W500),
    Font(R.font.sf_pro_display_semibold, FontWeight.W600),
    Font(R.font.sf_pro_display_bold, FontWeight.W700),
    Font(R.font.sf_pro_display_heavy, FontWeight.W800),
)

/**
 * SF Pro Android UI, the variable face Apple Music for Android 7.0.3 itself
 * ships (res/font/sf_pro_android_ui.ttf; @font/regular, medium, semibold,
 * bold are its 'wght' 400/500/600/700 instances).
 */
val SFProAndroidUi = FontFamily(listOf(400, 500, 600, 700, 800).map { AppleUiFont(FontWeight(it)) })

/**
 * Apple's type as Apple's app sets it: no tracking anywhere (its styles set
 * no letterSpacing) and the large title at weight 700 (SystemFont40dp:
 * DefaultFontBold, 34sp), not 800.
 */
private fun Typography.appleSpacing() = Typography(
    displayLarge = displayLarge.copy(fontWeight = FontWeight.W700, letterSpacing = 0.sp),
    displayMedium = displayMedium.copy(letterSpacing = 0.sp),
    displaySmall = displaySmall.copy(letterSpacing = 0.sp),
    headlineLarge = headlineLarge.copy(letterSpacing = 0.sp),
    headlineMedium = headlineMedium.copy(letterSpacing = 0.sp),
    headlineSmall = headlineSmall.copy(letterSpacing = 0.sp),
    titleLarge = titleLarge.copy(letterSpacing = 0.sp),
    titleMedium = titleMedium.copy(letterSpacing = 0.sp),
    titleSmall = titleSmall.copy(letterSpacing = 0.sp),
    bodyLarge = bodyLarge.copy(letterSpacing = 0.sp),
    bodyMedium = bodyMedium.copy(letterSpacing = 0.sp),
    bodySmall = bodySmall.copy(letterSpacing = 0.sp),
    labelLarge = labelLarge.copy(letterSpacing = 0.sp),
    labelMedium = labelMedium.copy(letterSpacing = 0.sp),
    labelSmall = labelSmall.copy(letterSpacing = 0.sp),
)

// Heavy, tight typography — the backbone of the Apple Music look.
private val BitChordTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.2).sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).withFamily(SFProDisplay)

/** Applies [family] to every style in the scale, so nothing is left on Roboto. */
private fun Typography.withFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

/**
 * The app's own theme.
 *
 * The face is the listener's to choose: the default is the one Apple Music
 * sets its text in, and the others — the platform's, a serif, one of their
 * own — are all here.
 */
@Composable
fun BitChordTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val fontChoice by AppSettings.appFont.collectAsStateWithLifecycle()
    val customPath by AppSettings.customFontPath.collectAsStateWithLifecycle()
    val appleType = fontChoice == AppFonts.CHOICE_DEFAULT
    val family = remember(fontChoice, customPath, appleType) {
        if (appleType) SFProAndroidUi else AppFonts.family(fontChoice, customPath)
    }
    val accent by AppSettings.accentChoice.collectAsStateWithLifecycle()
    val redAccent = accent == AccentChoice.RED
    val colors = remember(darkTheme, redAccent) {
        val base = if (darkTheme) AppleDarkColors else AppleLightColors
        if (redAccent) base.copy(primary = AccentRed) else base
    }
    CompositionLocalProvider(
        LocalAppleKeyColor provides if (redAccent) AccentRed else AppleKeyBlue,
    ) {
    MaterialTheme(
        colorScheme = colors,
        typography = BitChordTypography.withFamily(family)
            .let { if (appleType) it.appleSpacing() else it },
        content = {
            // A text that names no colour is the page's, not black: "In this
            // mix" stood black on black.
            CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides colors.onBackground,
                content = content,
            )
            val policyState by AppSettings.audioPolicyState.collectAsStateWithLifecycle()
            AudioConflictDialog(
                pending = policyState.pendingConflict,
                provider = com.music.bitchord.data.settings.MusicProvider.APPLE,
                onCancel = AppSettings::cancelAudioPolicyConflict,
                onConfirm = AppSettings::confirmAudioPolicyConflict,
            )
        },
    )
    }
}

/** The dark colours in either theme, for what stands over the player: that is dark in both. */
@Composable
internal fun OverPlayerTheme(content: @Composable () -> Unit) {
    val accent by AppSettings.accentChoice.collectAsStateWithLifecycle()
    MaterialTheme(
        colorScheme = if (accent == AccentChoice.RED) AppleDarkColors.copy(primary = AccentRed) else AppleDarkColors,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        content = content,
    )
}

/**
 * Draws the status and navigation bar glyphs dark or light.
 *
 * `enableEdgeToEdge()` decides this from the *system* dark-mode setting, which
 * is the wrong input the moment the in-app theme disagrees with it: Light theme
 * on a phone in dark mode left white icons on a white bar, invisible. The bars
 * have to follow the content the app is actually painting. The player supplies
 * its own stable light-icon value and paints contrast behind it; every other
 * surface follows the theme. Hence a parameter rather than reading it here.
 */
@Composable
fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}

