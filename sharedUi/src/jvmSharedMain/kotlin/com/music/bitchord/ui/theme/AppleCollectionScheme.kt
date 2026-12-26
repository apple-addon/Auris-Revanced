package com.music.bitchord.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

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

    /** Apple's `m20326n`: an sRGB colour as Oklch lightness, a and b. */
    private fun oklab(rgb: Int): FloatArray {
        val r = linear((rgb shr 16) and 0xFF)
        val g = linear((rgb shr 8) and 0xFF)
        val b = linear(rgb and 0xFF)
        val l = cbrt(0.051445995f * b + 0.53633255f * g + 0.41222146f * r)
        val m = cbrt(0.10739696f * b + 0.6806995f * g + 0.2119035f * r)
        val s = cbrt(0.6299787f * b + 0.28171885f * g + 0.08830246f * r)
        return floatArrayOf(
            (0.7936178f * m + 0.21045426f * l) - 0.004072047f * s,
            0.4505937f * s + (1.9779985f * l - 2.4285922f * m),
            (m * 0.78277177f + l * 0.025904037f) - s * 0.80867577f,
        )
    }

    /** Apple's `m20324l`: back to sRGB, clipped. */
    private fun rgbOf(lightness: Float, a: Float, b: Float): Int {
        fun cube(v: Float) = v * v * v
        val l = cube(0.21580376f * b + 0.39633778f * a + lightness)
        val m = cube(lightness - 0.105561346f * a - 0.06385417f * b)
        val s = cube(lightness - a * 0.08948418f - b * 1.2914855f)
        fun channel(v: Float): Int {
            val lit = if (v <= 0.0031308f) v * 12.92f else v.toDouble().pow(1.0 / 2.4).toFloat() * 1.055f - 0.055f
            return (lit.coerceIn(0f, 1f) * 255f).roundToInt()
        }
        return (channel(0.23096994f * s + (4.0767417f * l - 3.3077116f * m)) shl 16) or
            (channel((2.6097574f * m - 1.268438f * l) - 0.34131938f * s) shl 8) or
            channel(s * 1.7076147f + (l * -0.0041960864f - m * 0.7034186f))
    }

    /**
     * Apple's `m20325m`: [tint] at [strength] burnt into a light [fill], which
     * is how its light pages draw secondary type, buttons and lines (`db1`).
     */
    fun burn(fill: Color, tint: Color, strength: Float): Color {
        fun ch(under: Float, over: Float) = (under + over * strength - strength).coerceIn(0f, 1f)
        return Color(ch(fill.red, tint.red), ch(fill.green, tint.green), ch(fill.blue, tint.blue))
    }

    /**
     * The other way round, on its dark pages: [tint] at [strength] added to [fill] as light. Its quiet
     * type is the page's own colour with 0.6 of #EBEBF5 on top, so it is warm on a gold cover and blue on
     * a blue one (the same step on three pages of Apple's app, 2026-12-26). White at an alpha is grey on all.
     */
    fun lit(fill: Color, tint: Color, strength: Float): Color {
        fun ch(under: Float, over: Float) = (under + over * strength).coerceIn(0f, 1f)
        return Color(ch(fill.red, tint.red), ch(fill.green, tint.green), ch(fill.blue, tint.blue))
    }

    /** Apple's `m27131b`: whether white type goes on [fill]; black does otherwise. */
    fun takesWhiteType(fill: Color): Boolean = luminance(fill.toArgb() and 0xFFFFFF) < 0.43f

    /**
     * Apple's `m27131b` for artwork: a moving cover's own type colour decides
     * when it has one (light type, dark cover), else the cover's colour does.
     */
    private fun countsAsDark(rgb: Int, textHex: String?): Boolean =
        parse(textHex)?.let { luminance(it) >= 0.43f } ?: (luminance(rgb) < 0.43f)

    /**
     * An album or playlist page's fill in light mode (Apple Music 7.1, `li3`'s
     * first value): the artwork's own published colour, a strong one softened,
     * never below 0.18 lightness, and one that takes white type darkened by a
     * quarter of its luminance. The dark-mode fill is the addon's
     * `pageBackgroundColor`.
     */
    fun lightPage(artworkBgHex: String?, textHex: String? = null): Color? {
        val rgb = parse(artworkBgHex) ?: return null
        val (lightness, a, b) = oklab(rgb)
        val chroma = sqrt(a * a + b * b)
        var l = lightness
        var keep = 1f
        if (chroma > 0.13f) {
            l /= 0.11f * l + 1f
            keep = 1f / (0.9f * chroma + 1f)
        }
        val fill = rgbOf(maxOf(l, 0.18f), a * keep, b * keep)
        val lit = luminance(fill)
        if (lit <= 0.15f || !countsAsDark(rgb, textHex)) return Color(0xFF000000.toInt() or fill)
        fun ch(shift: Int): Int =
            (maxOf(0f, (fill shr shift and 0xFF) / 255f - lit * 0.25f) * 255f).roundToInt().coerceIn(0, 255)
        return Color(ch(16), ch(8), ch(0))
    }

    /**
     * The dark-mode fill for a cover of colour [artworkBgHex]: its hue, with
     * the lightness held to 0.18-0.30 and the chroma to 0.125. The addon sends
     * this finished (`_apple_page_bg`); made here too, so a page can wear it
     * before the addon has answered.
     */
    fun darkPage(artworkBgHex: String?): Color? {
        val (lightness, a, b) = oklab(parse(artworkBgHex) ?: return null)
        val chroma = sqrt(a * a + b * b)
        val keep = if (chroma > 0.125f) 0.125f / chroma else 1f
        return Color(0xFF000000.toInt() or rgbOf(lightness.coerceIn(0.18f, 0.30f), a * keep, b * keep))
    }

    /**
     * The first layer of a bar floating over a page: the page's fill, its
     * saturation raised to 2.2, over the blur behind the bar. With
     * [barMaterial] over it, the bar is a shade of the page (`y58.m27830f`).
     */
    fun barTint(page: Color): Color {
        val rgb = page.toArgb()
        val r = rgb shr 16 and 0xFF
        val g = rgb shr 8 and 0xFF
        val b = rgb and 0xFF
        val grey = (1f - BAR_SATURATION) * (0.213f * r + 0.715f * g + 0.072f * b)
        fun ch(c: Int) = ((grey + BAR_SATURATION * c) / 255f).coerceIn(0f, 1f)
        return Color(ch(r), ch(g), ch(b), barStrength(page))
    }

    /** The second layer: `apple_material_background`, dark or light by the page's type. */
    fun barMaterial(page: Color): Color =
        (if (takesWhiteType(page)) Color(0xFF262628) else Color(0xFFF5F5F7)).copy(alpha = barStrength(page))

    /** The bar as it looks at rest on the bare [page], for one that is drawn as a solid. */
    fun barSurface(page: Color): Color =
        barMaterial(page).compositeOver(barTint(page).compositeOver(page.copy(alpha = 1f)))

    private fun barStrength(page: Color): Float = if (takesWhiteType(page)) 0.6f else 0.55f

    private const val BAR_SATURATION = 2.2f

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
    fun contrastGradient(artworkBgHex: String?, textHex: String? = null): Color? {
        val rgb = parse(artworkBgHex) ?: return null
        val dark = countsAsDark(rgb, textHex)
        val lightness = oklchLightness(rgb).coerceIn(0f, 1f)
        val folded = if (lightness <= 0.5f) lightness * 2f else 2f - lightness * 2f
        val eased = 1f - (1f - folded).pow(2)
        var strength = eased * (0.09f - 0.02f) + 0.02f
        if (!dark) strength = maxOf(0f, strength - 0.07f)
        return withAlpha(strength, if (dark) Color.White else Color.Black)
    }

    /**
     * An artist page's fill (Apple Music 7.1, `wz0`): the photograph's own
     * published colour as it is when it is dark, otherwise with 0.6 of its
     * luminance taken off every channel.
     */
    fun artistPage(photo: Color): Color {
        val rgb = photo.toArgb() and 0xFFFFFF
        val lit = luminance(rgb)
        if (lit <= 0.1f) return photo
        fun ch(shift: Int): Int {
            val value = (rgb shr shift and 0xFF) / 255f - lit * 0.6f
            return (maxOf(0f, value) * 255f).roundToInt().coerceIn(0, 255)
        }
        return Color(ch(16), ch(8), ch(0))
    }

    /**
     * The cover's shadow: black, 15–73 % strong, stronger on darker pages
     * (`m16749l` with PowerEase 0.28, inverted, then mapped linearly).
     */
    fun artworkShadow(page: Color): Color {
        val rgb = page.toArgb() and 0xFFFFFF
        val eased = oklchLightness(rgb).coerceIn(0f, 1f).pow(0.28f)
        val strength = (1f - eased).coerceIn(0f, 1f) * (0.73f - 0.15f) + 0.15f
        return withAlpha(strength, Color.Black)
    }

}

/** Whether a page going from [from] to [to] changes between black and white type. */
fun fillFlipsType(from: Color, to: Color): Boolean =
    AppleCollectionScheme.takesWhiteType(from) != AppleCollectionScheme.takesWhiteType(to)
