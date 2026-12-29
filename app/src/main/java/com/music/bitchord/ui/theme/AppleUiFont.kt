package com.music.bitchord.ui.theme

import android.content.Context
import android.graphics.Typeface
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.music.bitchord.R
import java.util.concurrent.ConcurrentHashMap

/**
 * One weight of Apple's variable face, with the weight built into the typeface.
 *
 * Compose's own `Font(resId, variationSettings)` asks for the weight through
 * `Paint.setFontVariationSettings`, and HyperOS answers yes and draws 400
 * whatever was asked: every title in the app was thin on Xiaomi phones
 * (measured on Android 16, 2026-12-23: 400 to 800 drew the same ink, and
 * built this way each drew its own).
 */
@OptIn(ExperimentalTextApi::class)
internal class AppleUiFont(override val weight: FontWeight) : AndroidFont(
    FontLoadingStrategy.Blocking,
    Loader,
    FontVariation.Settings(FontVariation.weight(weight.weight)),
) {
    override val style: FontStyle get() = FontStyle.Normal

    override fun equals(other: Any?): Boolean = other is AppleUiFont && other.weight == weight

    override fun hashCode(): Int = weight.hashCode()

    companion object {
        /**
         * Builds the weights the pages draw with, off the main thread. Each took
         * 11 to 14 ms of Home's first frames on the S22 (2026-12-23).
         */
        fun warm(context: Context) {
            val app = context.applicationContext
            kotlin.concurrent.thread(name = "font-warm") {
                for (weight in intArrayOf(400, 600, 700, 500, 800)) Loader.faceOf(app, weight)
            }
        }

        /** One weight for a picture drawn on a canvas; null when the phone can't build it. */
        fun face(context: Context, weight: Int): Typeface? = Loader.faceOf(context.applicationContext, weight)
    }

    private object Loader : TypefaceLoader {
        private val built = ConcurrentHashMap<Int, Typeface>()

        override fun loadBlocking(context: Context, font: AndroidFont): Typeface? {
            return faceOf(context, font.weight.weight)
        }

        /** Built once a weight; whoever asks meanwhile waits for that one instead of building a second. */
        fun faceOf(context: Context, weight: Int): Typeface? =
            runCatching { built.computeIfAbsent(weight) { build(context, it) } }.getOrNull()

        override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface? = loadBlocking(context, font)

        private fun build(context: Context, weight: Int): Typeface {
            val face = android.graphics.fonts.Font.Builder(context.resources, R.font.sf_pro_android_ui)
                .setFontVariationSettings("'wght' $weight")
                .setWeight(weight)
                .build()
            // The phone's own faces stay behind it, for Hindi and Urdu.
            return Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(face).build())
                .setStyle(android.graphics.fonts.FontStyle(weight, android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT))
                .build()
        }
    }
}
