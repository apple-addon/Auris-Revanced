/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.music.bitchord.ui.components

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.music.bitchord.ui.components.backdrop.LocalAmbientBackgroundColor
import com.music.bitchord.ui.components.backdrop.LocalAmbientDarkChrome
import com.music.bitchord.ui.components.backdrop.LocalSampledChromeDark
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.isSpecified
import com.music.bitchord.ui.theme.isHueless
import androidx.compose.ui.graphics.luminance
import com.music.bitchord.ui.components.backdrop.Backdrop
import com.music.bitchord.ui.components.backdrop.BackdropEffectScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.components.backdrop.drawBackdrop
import com.music.bitchord.ui.components.backdrop.isRenderEffectSupported
import com.music.bitchord.ui.components.backdrop.effects.blur
import com.music.bitchord.ui.components.backdrop.effects.colorControls
import com.music.bitchord.ui.components.backdrop.highlight.Highlight
import com.music.bitchord.ui.components.backdrop.highlight.HighlightStyle
import com.music.bitchord.ui.components.backdrop.shadow.Shadow
import com.music.bitchord.ui.theme.outerDarkRim

/**
 * User-configurable parameters of the liquid glass effect, sourced from DataStore
 * preferences in [com.convx.music.MainActivity] and distributed through
 * [LocalGlassEffectConfig].
 */
@Stable
data class GlassEffectConfig(
    val vibrancy: Float = 2.0f,
    /** Blur in dp applied to glass pills. Nav spec = 3dp (Q16). */
    val blurRadius: Float = 3f,
    val chromaticAberration: Boolean = false,
    val depthEffect: Boolean = false,
    /** [Color.Unspecified] means adaptive: derived from the theme surface. */
    val surfaceTintColor: Color = Color.Unspecified,
    /** Specular rim ("pluck") colour. [Color.Unspecified] keeps the default white. */
    val highlightColor: Color = Color.Unspecified,
    /** Specular rim opacity, 0..1. */
    val highlightOpacity: Float = EdgeHighlightAlpha,
    /** Puck wash opacity at rest. It eases toward clear while pressed. */
    val puckOpacity: Float = 0.8f,
    val surfaceOpacity: Float = 0.5f,
    /** [Color.Unspecified] means adaptive monochromatic label (dark over light
     *  content, light over dark) — resolved by [resolvedTextColor]. */
    val textColor: Color = Color.Unspecified,
) {

}


/** Minimum backdrop resolution used for heavily blurred surfaces. */
internal const val MIN_GLASS_RESOLUTION_SCALE = 0.30f

/** Blur radius at which the capture can use [MIN_GLASS_RESOLUTION_SCALE]. */
internal const val FULL_QUALITY_BLUR_DP = 2.5f

/** Scales capture resolution with blur; clear surfaces remain full resolution. */
fun glassResolutionScale(blurRadiusDp: Float): Float {
    val t = (blurRadiusDp / FULL_QUALITY_BLUR_DP).coerceIn(0f, 1f)
    return 1f - t * (1f - MIN_GLASS_RESOLUTION_SCALE)
}

/**
 * The backdrop blur pipeline requires [android.graphics.RenderEffect] on a
 * [android.graphics.RenderNode], which is available from Android 12 (API 31).
 */
fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= Build.VERSION_CODES.S

/** Whether Android classifies this device as low-RAM. */
fun isLowRamDevice(context: Context): Boolean =
    runCatching { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true }
        .getOrDefault(false)

/** Whether Android classifies this device as low-RAM. */
@Composable
fun isLowRamDevice(): Boolean {
    val context = LocalContext.current
    return remember { isLowRamDevice(context) }
}

/** Combines the API-level check with the low-RAM device check; use this to gate glass. */
@Composable
fun isGlassAllowed(): Boolean = isGlassSupported() && !isLowRamDevice()

/** Maps the 0..2 vibrancy preference to a saturation multiplier. */
fun glassSaturation(vibrancy: Float): Float = 1f + 0.5f * vibrancy.coerceIn(0f, 2f)

/** Width of the subtle top-edge highlight. */
internal val EdgeHighlightWidth = 0.8f.dp
private const val EdgeHighlightAlpha = 0.55f

/** Range and timing for the highlight's slow angle drift. */
private const val HighlightAngleMin = 25f
private const val HighlightAngleMax = 65f

/** Midpoint of the [HighlightAngleMin]..[HighlightAngleMax] sweep — see the use site. */
internal const val HighlightAngleFrozen = (HighlightAngleMin + HighlightAngleMax) / 2f

val LocalGlassEffectConfig = staticCompositionLocalOf { GlassEffectConfig() }

/**
 * Appearance follows the active artwork page as well as the app theme -- unless the
 * chrome has sampled what is actually behind it ([LocalSampledChromeDark]), which wins.
 */
@Composable
fun glassUsesDarkAppearance(): Boolean =
    LocalSampledChromeDark.current
        ?: (LocalAmbientDarkChrome.current.value ||
            MaterialTheme.colorScheme.surface.luminance() <= 0.5f)

/** The backdrop content (app UI) that glass surfaces sample from. */
val LocalAppBackdrop = staticCompositionLocalOf<Backdrop> { error("No AppBackdrop provided") }

/** True while app-level motion is active. Freeze nested captures too, since recording them each frame redraws their full subtree. */
val LocalAppBackdropFrozen = staticCompositionLocalOf<() -> Boolean> { { false } }

/**
 * Draws a glass surface from [LocalAppBackdrop], applying configured blur,
 * vibrancy, tint, and optional edge effects. On unsupported devices it paints
 * a readable tinted surface. [shape] must be a [CornerBasedShape] for lens effects.
 */
@Composable
fun Modifier.liquidGlass(
    config: GlassEffectConfig,
    shape: CornerBasedShape = RoundedCornerShape(0.dp),
    applyEdgeEffects: Boolean = true,
    blurRadiusDp: Float = config.blurRadius,
    // Component-specific specular rim opacity.
    highlightAlpha: Float = EdgeHighlightAlpha,
    // Capture resolution; use 1f for crisp, unblurred glass controls.
    backdropScale: Float = glassResolutionScale(blurRadiusDp),
    // Hold the last capture while frozen. Add any component-specific freeze at the call site.
    frozen: () -> Boolean = LocalAppBackdropFrozen.current,
    /** Optional artwork tint for the rim; [Color.Unspecified] uses the configured highlight. */
    rimTintColor: Color = Color.Unspecified,
    /** Disable for surfaces that draw their own elevation shadow. */
    outerShadow: Boolean = true,
    /** Stronger colours in the finished glass, see [barGlass]. */
    deep: Boolean = false,
    /** Nothing blurred to show ("Reduce dynamic blur"): the page behind must not be read through the glass. */
    solid: Boolean = false,
): Modifier {
    // A bar over a coloured page is a shade of that page; see [PageShadedBars].
    // A tint the listener chose for the glass still wins.
    val page = LocalBarPageFill.current.takeIf { it.isSpecified && !config.surfaceTintColor.isSpecified }
    if (!isGlassAllowed()) {
        if (page != null) {
            return this.clip(shape).background(com.music.bitchord.ui.theme.AppleCollectionScheme.barSurface(page))
        }
        val dark = glassUsesDarkAppearance()
        val base = com.music.bitchord.ui.theme.GlassTintTokens.glassBaseColor(dark)
        val tint = config.surfaceTintColor.takeIf { it.isSpecified }
        return this.clip(shape)
            .background(base.copy(alpha = 0.85f))
            .then(if (tint != null) Modifier.background(tint.copy(alpha = config.surfaceOpacity.coerceIn(0f, 1f))) else Modifier)
    }
    val backdrop = LocalAppBackdrop.current
    val density = LocalDensity.current
    val resolutionScale = backdropScale.coerceIn(0.05f, 1f)
    // Pixel-sized effect parameters operate on the backdrop layer at its recorded
    // resolution, so they are pre-multiplied by the resolution scale to keep the
    // same visual size.
    val blurPx = with(density) { blurRadiusDp.dp.toPx() } * resolutionScale
    val saturation = glassSaturation(config.vibrancy)
    val ambientColor = LocalAmbientBackgroundColor.current.value
    val isDark = if (page != null) com.music.bitchord.ui.theme.AppleCollectionScheme.takesWhiteType(page) else glassUsesDarkAppearance()
    val pageTint = page?.takeUnless { solid }?.let(com.music.bitchord.ui.theme.AppleCollectionScheme::barTint)
    val pageMaterial = page?.takeUnless { solid }?.let(com.music.bitchord.ui.theme.AppleCollectionScheme::barMaterial)
    val baseSurfaceColor = pageTint
        ?: page?.takeIf { solid }?.let(com.music.bitchord.ui.theme.AppleCollectionScheme::barSurface)
        ?: com.music.bitchord.ui.theme.GlassTintTokens.glassBaseColor(isDark)
    // A configured tint already carries the chosen opacity. Painting the base
    // beneath it made the transparency slider barely visible, especially when
    // the default tint and base were the same color.
    val baseSurfaceOpacity = if (solid) {
        com.music.bitchord.ui.theme.GlassTintTokens.SolidSurfaceOpacity
    } else if (config.surfaceTintColor.isSpecified) 0f else if (pageTint != null) {
        pageTint.alpha
    } else if (isDark) {
        com.music.bitchord.ui.theme.GlassTintTokens.BaseSurfaceOpacityDark
    } else {
        com.music.bitchord.ui.theme.GlassTintTokens.BaseSurfaceOpacityLight
    }

    val isHeroContext = ambientColor.isSpecified && !ambientColor.isHueless()
    val tintColor = when {
        config.surfaceTintColor.isSpecified -> config.surfaceTintColor
        pageMaterial != null -> pageMaterial
        isHeroContext -> ambientColor
        else -> com.music.bitchord.ui.theme.GlassTintTokens.neutralTintColor(isDark)
    }
    val tintOpacity = when {
        config.surfaceTintColor.isSpecified -> config.surfaceOpacity.coerceIn(0f, 1f)
        pageMaterial != null -> 1f
        isHeroContext -> com.music.bitchord.ui.theme.GlassTintTokens.heroTintOpacity(isDark)
        else -> 1f
    }
    // Neutral tints carry their own spec alpha (0.06/0.05); copy(alpha=1) would
    // make them opaque. Multiply so 1f means "use tint's own alpha".
    val effectiveTintAlpha = (tintColor.alpha * tintOpacity).coerceIn(0f, 1f)

    // Glass crossfades between its light and dark look instead of snapping, so entering a
    // dark-forced screen from a light one does not pop. Read in the draw phase, so animating
    // never recomposes or rebuilds the backdrop effects.
    val glassFade = androidx.compose.animation.core.tween<Color>(GlassThemeFadeMillis)
    val animBaseColor = androidx.compose.animation.animateColorAsState(baseSurfaceColor.copy(alpha = baseSurfaceOpacity), glassFade, label = "glassBase")
    val animTintColor = androidx.compose.animation.animateColorAsState(tintColor.copy(alpha = effectiveTintAlpha), glassFade, label = "glassTint")

    if (!isRenderEffectSupported()) {
        return this
            .clip(shape)
            .background(baseSurfaceColor.copy(alpha = baseSurfaceOpacity))
            .background(tintColor.copy(alpha = effectiveTintAlpha))
    }

    // Keep this angle fixed during composition; animated state here would rebuild
    // the effects and recapture the full backdrop on every frame.
    val animatedHighlightAngle = HighlightAngleFrozen

    // Stable lambda identities keep recomposition from invalidating the backdrop.
    val shapeBlock: () -> Shape = remember(shape) { { shape } }

    val effectsBlock: BackdropEffectScope.() -> Unit = remember(
        saturation,
        blurPx,
    ) {
        {
            if (saturation != 1f) {
                colorControls(saturation = saturation)
            }
            if (blurPx > 0f) {
                blur(blurPx)
            }
        }
    }

    // The rim color is separate from the surface tint; an explicit highlight wins.
    val isHeroContextForPluck = (ambientColor.isSpecified && !ambientColor.isHueless()) || rimTintColor.isSpecified
    val rimColor = when {
        config.highlightColor.isSpecified -> config.highlightColor
        rimTintColor.isSpecified -> rimTintColor
        else -> com.music.bitchord.ui.theme.GlassTintTokens.pluckColor(isDark, ambientColor)
    }
    val baseHighlightAlpha = when {
        highlightAlpha != EdgeHighlightAlpha -> highlightAlpha
        else -> com.music.bitchord.ui.theme.GlassTintTokens.pluckOpacity(isDark, isHeroContextForPluck)
    }
    // Apply both component-specific and preference opacity.
    val rimAlpha = (baseHighlightAlpha * (config.highlightOpacity / EdgeHighlightAlpha)).coerceIn(0f, 1f)

    val animRim = androidx.compose.animation.animateColorAsState(rimColor.copy(alpha = rimAlpha), glassFade, label = "glassRim")
    val highlightBlock: (() -> Highlight?)? = remember(applyEdgeEffects, rimTintColor, animatedHighlightAngle) {
        if (applyEdgeEffects) {
            {
                Highlight(
                    width = EdgeHighlightWidth,
                    style = HighlightStyle.Default(
                        color = animRim.value,
                        angle = animatedHighlightAngle,
                    ),
                )
            }
        } else {
            null
        }
    }

    val shadowBlock: (() -> Shadow?)? = remember(applyEdgeEffects, outerShadow) {
        if (applyEdgeEffects && outerShadow) ({ Shadow.Default }) else null
    }

    // The normal-blend dark rim keeps glass edges visible on light or busy surfaces.
    // A black Plus-blend stroke is invisible.
    val darkRimAlpha = (DarkRimAlpha * (config.highlightOpacity / EdgeHighlightAlpha)).coerceIn(0f, 1f)

    // RenderEffect is guaranteed supported past this point — the unsupported
    // case already returned the translucent-tint fallback above.
    val surfaceBlock: DrawScope.() -> Unit = remember {
        {
            val base = animBaseColor.value
            if (base.alpha > 0f) drawRect(color = base, size = size)
            val tint = animTintColor.value
            if (tint.alpha > 0f) drawRect(color = tint, size = size)
        }
    }

    return drawBackdrop(
        backdrop = backdrop,
        shape = shapeBlock,
        effects = effectsBlock,
        highlight = highlightBlock,
        shadow = shadowBlock,
        onDrawSurface = surfaceBlock,
        backdropScale = resolutionScale,
        frozen = frozen,
        surfaceFilter = if (deep) DeepGlass else null,
    ).then(
        if (applyEdgeEffects && darkRimAlpha > 0f) {
            Modifier.outerDarkRim(
                shape = shape,
                width = DarkRimWidth,
                alpha = darkRimAlpha,
                angle = animatedHighlightAngle,
            )
        } else {
            Modifier
        }
    )
}

/** Dark outer outline paired with [EdgeHighlightWidth]'s light rim: wider so
 *  it extends past it as the outermost layer, dimmer so it outlines without
 *  dirtying the glass. */
/** Measured inside the old tab lens: the glass round it, 1.5 times as colourful and 3 % darker (within 1.3 of 255). */
private val DeepGlass = androidx.compose.ui.graphics.ColorFilter.colorMatrix(
    androidx.compose.ui.graphics.ColorMatrix().apply {
        setToSaturation(1.5f)
        for (row in 0..2) for (column in 0..2) this[row, column] *= 0.97f
    },
)

/** Length of the light-to-dark glass crossfade. */
private const val GlassThemeFadeMillis = 280

private val DarkRimWidth = 1.6.dp
private const val DarkRimAlpha = 0.32f
