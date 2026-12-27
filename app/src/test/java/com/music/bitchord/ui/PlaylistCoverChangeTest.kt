package com.music.bitchord.ui

import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** A chosen cover did not show in the open Playlists list until it was opened again (2026-12-27). */
class PlaylistCoverChangeTest {
    private fun row(id: String, url: String?, mosaic: List<String> = emptyList()) =
        ShelfItem(title = id, subtitle = "", thumbnailUrl = url, videoId = null, browseId = id, mosaicArtworkUrls = mosaic)

    @Test
    fun `only the playlist's own rows get the new cover, in every list`() {
        val lists = listOf(
            HomeShelf(title = "Playlists", subtitle = "", items = listOf(row("a", "old", listOf("1", "2", "3", "4")), row("b", "other"))),
            HomeShelf(title = "Albums", subtitle = "", items = listOf(row("c", null))),
        )
        val after = lists.withPlaylistCover("a", "new", emptyList())
        assertEquals("new", after[0].items[0].thumbnailUrl)
        assertEquals("the four small covers would be drawn over it", emptyList<String>(), after[0].items[0].mosaicArtworkUrls)
        assertSame(lists[0].items[1], after[0].items[1])
        assertSame("a list without it is not drawn again", lists[1], after[1])
    }

    @Test
    fun `a reset gives the four small covers back`() {
        val after = listOf(row("a", "new")).withPlaylistCover("a", null, listOf("1", "2", "3", "4"))
        assertEquals(null, after[0].thumbnailUrl)
        assertEquals(4, after[0].mosaicArtworkUrls.size)
    }
}
