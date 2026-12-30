package com.music.bitchord.ui

import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabCoversTest {
    private fun song(n: Int) = SearchResult.Track(Song(videoId = "s$n", title = "S$n", artist = "A", thumbnailUrl = "https://x.invalid/s$n.jpg"))
    private fun row(kind: String, type: BrowseType, n: Int, cover: String? = "https://x.invalid/$kind$n.jpg") =
        SearchResult.Browse(BrowseItem("apple:$kind:$n", "T$n", "", cover, type))

    @Test
    fun `every tab gets the covers of its first rows, however far down the page they stand`() {
        val rows = (1..20).map(::song) + (1..20).map { row("album", BrowseType.ALBUM, it) } + (1..3).map { row("cpage", BrowseType.PLAYLIST, it) }
        val covers = tabCovers(rows)
        assertEquals(7 + 7 + 3, covers.size)
        assertTrue(covers.any { "cpage3" in it })
        assertTrue(covers.none { "album8" in it })
    }

    @Test
    fun `videos and stations are tabs of their own, a row without a cover asks for nothing`() {
        val rows = (1..9).map { row("video", BrowseType.PLAYLIST, it) } + (1..9).map { row("station", BrowseType.PLAYLIST, it) } +
            row("album", BrowseType.ALBUM, 1, cover = null)
        assertEquals(14, tabCovers(rows).size)
        assertEquals(emptyList<String>(), tabCovers(emptyList()))
    }
}
