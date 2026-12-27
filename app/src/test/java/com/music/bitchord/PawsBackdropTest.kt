package com.music.bitchord

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.music.bitchord.ui.reference.calmLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The grey words of the EQ hub over the light of any cover. */
class PawsBackdropTest {
    private fun contrast(a: Color, b: Color): Float {
        val (high, low) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (high + 0.05f) / (low + 0.05f)
    }

    @Test
    fun `small words can be read over the brightest covers`() {
        for (cover in listOf(Color.White, Color.Yellow, Color.Cyan, Color(0xFFFFC0CB), Color.Red, Color.Blue, Color(0xFFBDBDBD))) {
            for (strength in listOf(0.5f, 0.39f)) {
                val page = calmLight(cover, strength).copy(alpha = strength).compositeOver(Color.Black)
                val panel = Color(0x1CFFFFFF).compositeOver(page)
                val words = Color(0xB3FFFFFF).compositeOver(panel)
                assertTrue("$cover at $strength: ${contrast(words, panel)}", contrast(words, panel) >= 4.5f)
            }
        }
    }

    @Test
    fun `a dark cover keeps its colour`() {
        val red = Color(0xFF5A0A14)
        assertEquals(red, calmLight(red, 0.5f))
    }
}
