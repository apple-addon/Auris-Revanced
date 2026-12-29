package com.music.bitchord.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The name of a page beside the back button, on a phone lying on its side: over its page, and never under the button. */
class PageTitlePlaceTest {
    @Test
    fun `over a page in the middle it begins where the page does`() {
        assertEquals(20, titleStart(window = 904, page = 680, inset = 20, wayBack = 76))
        assertEquals(4, titleStart(window = 904, page = 620, inset = 4, wayBack = 76))
    }

    @Test
    fun `over a page as wide as the window it begins after the button`() {
        assertEquals(76, titleStart(window = 640, page = 640, inset = 20, wayBack = 76))
        for (window in 640..1000 step 20) for (page in 480..window step 20) for (inset in listOf(4, 20)) {
            val from = titleStart(window, page, inset, 76)
            assertTrue("$window $page", (window - page) / 2 + from >= 76 && from >= inset)
        }
    }
}
