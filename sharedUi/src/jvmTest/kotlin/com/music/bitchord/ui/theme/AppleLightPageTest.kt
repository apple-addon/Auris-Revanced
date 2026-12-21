package com.music.bitchord.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Expected fills come from a separate Python copy of Musicify v3's `li3`. */
class AppleLightPageTest {
    private val blank = Color.Unspecified.let { ArtworkPalette(it, it, it, it, it, it, it) }

    @Test
    fun lightFillsMatchApple() {
        mapOf(
            "#004E83" to 0x004E83, "#F2F2F2" to 0xF2F2F2, "#FF2D55" to 0xD23147, "#0A0A0A" to 0x121212,
            "#808080" to 0x727272, "#FFD60A" to 0xE0BD2A, "#9AA5B1" to 0x838E9A,
        ).forEach { (artwork, expected) ->
            val got = AppleCollectionScheme.lightPage(artwork)!!.toArgb()
            for (shift in listOf(16, 8, 0)) {
                val off = abs((got shr shift and 0xFF) - (expected shr shift and 0xFF))
                assertTrue(off <= 1, "$artwork gave ${Integer.toHexString(got)}")
            }
        }
        assertNull(AppleCollectionScheme.lightPage(null))
    }

    /** A light blue, #8FC4D6, counts as light by itself, as dark with the white type it comes with. */
    @Test
    fun aMovingCoversTypeColourDecides() {
        val plain = AppleCollectionScheme.lightPage("#8FC4D6")!!
        val withType = AppleCollectionScheme.lightPage("#8FC4D6", "#FFFFFF")!!
        assertEquals(0xFF8FC4D6.toInt(), plain.toArgb())
        assertTrue(withType.red < plain.red && withType.green < plain.green)
        assertTrue(AppleCollectionScheme.takesWhiteType(withType))
        assertEquals(Color.White, AppleCollectionScheme.contrastGradient("#8FC4D6", "#FFFFFF")!!.copy(alpha = 1f))
        assertEquals(Color.Black, AppleCollectionScheme.contrastGradient("#8FC4D6")!!.copy(alpha = 1f))
    }

    @Test
    fun typeSuitsTheFill() {
        assertEquals(Color.Black, blank.withApplePageBackground("#202020", "#F2F2F2", dark = false).onBackground)
        assertEquals(Color.White, blank.withApplePageBackground("#202020", "#004E83", dark = false).onBackground)
    }

    /** 0xF2 less 0.6 of (1 - 0x3C/255), as Apple's `db1` draws secondary type. */
    @Test
    fun secondaryTypeIsBurntIntoTheFill() {
        val type = blank.withAppleInk(Color(0xFFF2F2F2)).onBackgroundVariant.toArgb()
        assertEquals(0x7D, type shr 16 and 0xFF)
        assertEquals(0xFF, type ushr 24)
    }

    @Test
    fun darkModeKeepsTheAddonsFill() {
        val page = blank.withApplePageBackground("#002E61", "#F2F2F2", dark = true)
        assertEquals(Color(0xFF002E61), page.wash)
        assertEquals(Color.White, page.onBackground)
        assertEquals(Color.White.copy(alpha = 0.14f), page.elevated)
    }
}
