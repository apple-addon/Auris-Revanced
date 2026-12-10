package com.music.bitchord.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.pow

/**
 * The two header colours Apple Music derives for a collection page, ported
 * line for line from Musicify V2 (Apple Music 7.0.3):
 *
 * - [contrastGradient]: `C20587f.a.m27134c`'s fifth value, bound as
 *   `contrastGradientColor` and painted by `ViewOnLayoutChangeListenerC22062L5`
 *   as a radial gradient behind the header.
 * - [artworkShadow]: `C22193T1.m28775m`, the cover's drop-shadow colour,
 *   computed from the page colour (`artworkBGColor`).
 *
 * The page colour itself is the addon's `pageBackgroundColor`, which is the
 * same method's dark-mode value.
 */
object AppleCollectionScheme {

    /** Apple's `m19334n`: sRGB channel to linear. */
    private fun linear(channel: Int): Float {
        val value = channel / 255f
        return if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
    }

    private fun cbrt(value: Float): Float =
        if (value >= 0f) value.toDouble().pow(1.0 / 3.0).toFloat() else -(-value).toDouble().pow(1.0 / 3.0).toFloat()

    /** Apple's `m19333m`: Oklch lightness of an sRGB colour. */
    private fun oklchLightness(rgb: Int): Float {
        val r = linear((rgb shr 16) and 0xFF)
        val g = linear((rgb shr 8) and 0xFF)
        val b = linear(rgb and 0xFF)
        val l = cbrt(0.051445995f * b + 0.53633255f * g + 0.41222146f * r)
        val m = cbrt(0.10739696f * b + 0.6806995f * g + 0.2119035f * r)
        val s = cbrt(0.6299787f * b + 0.28171885f * g + 0.08830246f * r)
        return (0.7936178f * m + 0.21045426f * l) - 0.004072047f * s
    }

    /** Apple's `m19322b`: relative luminance with its own weights. */
    private fun luminance(rgb: Int): Float =
        linear(rgb and 0xFF) * 0.060609758f +
            linear((rgb shr 8) and 0xFF) * 0.71689504f +
            linear((rgb shr 16) and 0xFF) * 0.2224952f

    /** Apple's `m19325e`: the colour with its alpha scaled by [fraction]. */
    private fun withAlpha(fraction: Float, opaque: Color): Color =
        opaque.copy(alpha = (minOf(255f * fraction, 255f).toInt()) / 255f)

    private fun parse(hex: String?): Int? {
        val value = hex?.trim()?.removePrefix("#") ?: return null
        if (value.length != 6) return null
        return value.toIntOrNull(16)
    }

    /**
     * The glow behind the header. White over dark artwork, black over light;
     * 2–9 % strong, strongest for mid-lightness artwork (`m16749l` with the
     * folded input and a quadratic ease-out).
     */
    fun contrastGradient(artworkBgHex: String?): Color? {
        val rgb = parse(artworkBgHex) ?: return null
        // m27130b without a text gradient: dark when luminance < 0.43.
        val dark = luminance(rgb) < 0.43f
        val lightness = oklchLightness(rgb).coerceIn(0f, 1f)
        val folded = if (lightness <= 0.5f) lightness * 2f else 2f - lightness * 2f
        val eased = 1f - (1f - folded).pow(2)
        var strength = eased * (0.09f - 0.02f) + 0.02f
        if (!dark) strength = maxOf(0f, strength - 0.07f)
        return withAlpha(strength, if (dark) Color.White else Color.Black)
    }

    /**
     * The cover's shadow: black, 15–73 % strong, stronger on darker pages
     * (`m16749l` with PowerEase 0.28, inverted, then mapped linearly).
     */
    fun artworkShadow(pageHex: String?): Color? {
        val rgb = parse(pageHex) ?: return null
        val eased = oklchLightness(rgb).coerceIn(0f, 1f).pow(0.28f)
        val strength = (1f - eased).coerceIn(0f, 1f) * (0.73f - 0.15f) + 0.15f
        return withAlpha(strength, Color.Black)
    }

}
