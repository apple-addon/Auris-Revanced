package com.music.bitchord.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageColourSettledTest {
    @Test
    fun `songs from the first frame do not make an unread colour the page's own`() {
        assertFalse(pageColourSettled(answered = true, read = false, waited = false))
        assertTrue(pageColourSettled(answered = true, read = true, waited = false))
    }

    @Test
    fun `a page without a colour is not waited for for ever, and a page still loading always is`() {
        assertTrue(pageColourSettled(answered = true, read = false, waited = true))
        assertFalse(pageColourSettled(answered = false, read = true, waited = true))
    }
}
