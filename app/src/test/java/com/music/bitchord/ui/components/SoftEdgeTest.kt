package com.music.bitchord.ui.components

import androidx.compose.ui.geometry.Size
import com.music.bitchord.ui.components.backdrop.internal.ShadowPictures
import com.music.bitchord.ui.components.backdrop.internal.belowNormal
import com.music.bitchord.ui.components.backdrop.internal.blurSigma
import com.music.bitchord.ui.components.backdrop.internal.blurredLine
import com.music.bitchord.ui.components.backdrop.internal.softLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoftEdgeTest {
    @Test
    fun theNormalCurveIsRight() {
        assertEquals(0.5f, belowNormal(0f), 1e-5f)
        assertEquals(0.8413f, belowNormal(1f), 1e-4f)
        assertEquals(0.0228f, belowNormal(-2f), 1e-4f)
    }

    /** What the pixel at [at] gets: each line covers it in full, in part or not at all. */
    private fun drawn(at: Float, halfWidth: Float, sigma: Float) = softLines(halfWidth, sigma)
        .sumOf { (it.weight * (it.halfWidth - at + 0.5f).coerceIn(0f, 1f)).toDouble() }.toFloat()

    @Test
    fun theLinesOfTheRimAddUpToTheBlurredOne() {
        // 0.8 dp wide with half of it as blur, at the phones' densities: the rim of the bar.
        for (density in listOf(2f, 2.625f, 3f, 3.25f, 4f)) {
            val half = kotlin.math.ceil(0.8f * density)
            val sigma = blurSigma(0.4f * density)
            var at = 0f
            while (at < half + 4f * sigma) {
                assertEquals("$density at $at", blurredLine(at, half, sigma), drawn(at, half, sigma), 0.045f)
                at += 0.25f
            }
            assertTrue(softLines(half, sigma).all { it.weight >= 0f })
            assertTrue(softLines(half, sigma).size <= 9)
        }
    }

    @Test
    fun aSharpLineStaysOneLine() {
        assertEquals(1, softLines(2f, 0f).size)
        assertEquals(0, softLines(0f, 1f).size)
    }

    @Test
    fun aFoldGoesThroughFewShadowSizes() {
        val sigma = blurSigma(24f * 3f)
        val sizes = (168..1080).map { ShadowPictures.fixedSize(Size(it.toFloat(), 192f - (1080 - it) * 24f / 912f), sigma) }
        assertTrue("${sizes.distinct().size}", sizes.distinct().size <= 60)
        for ((i, s) in sizes.withIndex()) assertEquals(1f, s.width / (168 + i), 0.07f)
    }
}
