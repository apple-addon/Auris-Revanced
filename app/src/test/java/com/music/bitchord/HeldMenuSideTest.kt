package com.music.bitchord

import com.music.bitchord.ui.components.heldMenuOnTheRight
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeldMenuSideTest {
    private fun row(button: Float? = null, rtl: Boolean = false) = heldMenuOnTheRight(540f, 1040f, button, 1080f, rtl)

    @Test
    fun `the dots of a row open the menu at the dots`() {
        assertTrue(row(button = 1010f))
        assertFalse("in Urdu the dots are on the left", row(button = 70f, rtl = true))
    }

    @Test
    fun `a held row has its menu where its text begins`() {
        assertFalse(row())
        assertTrue(row(rtl = true))
    }

    @Test
    fun `a card has its menu under itself`() {
        assertFalse(heldMenuOnTheRight(270f, 500f, null, 1080f, false))
        assertTrue(heldMenuOnTheRight(810f, 500f, null, 1080f, false))
    }
}
