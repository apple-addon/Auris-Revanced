package com.music.bitchord.ui.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PageBarFillTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun fill(id: String) = PagePalettes.barFillFor(context, id, darkTheme = false, appBackground = Color.White)

    @Test
    fun aPageSeenBeforeGivesTheBarsItsColourOnTheFirstFrame() {
        assertNull(fill("a"))
        PageColourMemory.put(context, PagePalettes.colourKey("a", false), Color.White, Color.Black)
        assertEquals(Color.Black, fill("a"))
        PagePalettes.barFill[PagePalettes.colourKey("a", false)] = Color.Red
        assertEquals(Color.Red, fill("a"))
        PagePalettes.barFill[PagePalettes.colourKey("a", false)] = Color.Unspecified
        assertNull(fill("a"))
    }

    @Test
    fun theAppsOwnBackgroundIsNoColour() {
        PageColourMemory.put(context, PagePalettes.colourKey("b", false), Color.White, Color.White)
        assertNull(fill("b"))
        assertNull(PagePalettes.barFillFor(context, "b", darkTheme = true, appBackground = Color.Black))
    }
}
