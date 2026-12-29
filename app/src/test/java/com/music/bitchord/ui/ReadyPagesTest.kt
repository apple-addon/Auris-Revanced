package com.music.bitchord.ui

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ReadyPagesTest {
    private fun page(stands: () -> Boolean = { true }) =
        ReadyPages.Page("addon", emptyList(), emptyList(), meta = null, songsRoomId = null, stands)

    @Test
    fun `a page of the library is ready only while its copy is the last one`() {
        var written = 1
        val own = page { written == 1 }
        ReadyPages.keep("me", "apple:page:p.1", own)
        assertSame(own, ReadyPages.of("me", "apple:page:p.1"))
        // A song was taken out of the playlist: the copy was written anew, and what is in memory still has it.
        written = 2
        assertNull(ReadyPages.of("me", "apple:page:p.1"))
        written = 1
        assertNull("once old it stays away", ReadyPages.of("me", "apple:page:p.1"))
    }

    @Test
    fun `one listener's pages are not another's`() {
        ReadyPages.keep("me", "apple:cpage:pl.1", page())
        assertNotNull(ReadyPages.of("me", "apple:cpage:pl.1"))
        assertNull(ReadyPages.of("you", "apple:cpage:pl.1"))
    }
}
