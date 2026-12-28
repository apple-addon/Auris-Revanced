package com.music.bitchord.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Home's one large card: Apple's shape on a phone, and never more than two thirds of a wide screen's height. */
class SuperHeroTest {
    @Test
    fun `a phone keeps the tall card`() {
        for (width in listOf(280, 320, 360, 407, 440)) assertEquals(0.75f, superHeroAspect((width - 40).dp, 850.dp))
    }

    @Test
    fun `on a wide window it lies on its side and leaves room for the rest`() {
        // Tab S9 both ways, the smallest tablet, a PC, an unfolded phone, a phone on its side.
        for ((width, height) in listOf(1204 to 753, 800 to 1204, 600 to 960, 1600 to 900, 673 to 841, 860 to 390, 740 to 360)) {
            val card = (width - 40).dp / superHeroAspect((width - 40).dp, height.dp)
            assertTrue(card <= height.dp * 0.661f, "$width x $height: the card is $card high")
            assertTrue(card >= 200.dp, "$width x $height: only $card high")
        }
        assertEquals(2.44f, superHeroAspect(1164.dp, 753.dp))
    }

    @Test
    fun `white words can be read on any colour`() {
        for (colour in listOf(Color.White, Color.Yellow, Color(0xFFFF9DC2), Color(0xFF1D8A73), Color.Black, Color.Red)) {
            val at = deepened(colour).luminance()
            assertTrue((1.05f) / (at + 0.05f) >= 4.5f, "$colour: ${(1.05f) / (at + 0.05f)}")
        }
    }
}
