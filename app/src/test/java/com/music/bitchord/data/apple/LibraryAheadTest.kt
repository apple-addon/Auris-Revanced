package com.music.bitchord.data.apple

import com.music.bitchord.data.model.ShelfItem
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which pages of the library are read before one is tapped. */
class LibraryAheadTest {
    private fun card(at: String?) = ShelfItem("t", "", null, videoId = null, browseId = at)

    @Test
    fun `each card leads to its own list, anything else is left out`() {
        val pages = libraryAhead(
            listOf(
                card(AppleSources.PAGE_PREFIX + "p.one"), card(AppleSources.LIB_ALBUM_PREFIX + "l.two"),
                card(AppleSources.ALBUM_PREFIX + "3"), card(AppleSources.ARTIST_PREFIX + "4"), card(null),
                card(AppleSources.PAGE_PREFIX), card(AppleSources.ALBUM_PREFIX + "3"),
            ),
        )
        assertEquals(
            listOf(LibraryAhead(true, "playlists", "p.one"), LibraryAhead(true, "albums", "l.two"), LibraryAhead(false, "albums", "3")),
            pages,
        )
    }

    @Test
    fun `only what stands first`() {
        assertEquals(LIBRARY_AHEAD_MOST, libraryAhead(List(66) { card(AppleSources.ALBUM_PREFIX + it) }).size)
    }
}
