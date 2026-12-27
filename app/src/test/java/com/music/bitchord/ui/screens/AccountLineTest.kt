package com.music.bitchord.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/** The line under the name on Settings' first page. */
class AccountLineTest {
    private val about = listOf("listener@example.org", "Expires Jan 8, 2027")

    @Test
    fun `beside one another where there is room, and never cut off where there is none`() {
        assertEquals(listOf("listener@example.org · Expires Jan 8, 2027"), aboutLines(about, room = true, rtl = false))
        assertEquals(about, aboutLines(about, room = false, rtl = false))
    }

    @Test
    fun `in Urdu a line each`() = assertEquals(about, aboutLines(about, room = true, rtl = true))
}
