package com.music.bitchord.ui.screens

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import org.junit.Assert.assertEquals
import org.junit.Test

/** Library › Songs stood in the colour of its first song (the user's PC, 2026-12-27). */
class CoversOfItsSongsTest {
    private val songs = (1..5).map { Song(videoId = "$it", title = "$it", artist = "", thumbnailUrl = "https://a/$it/cover.jpg") }

    private fun page(id: String, type: BrowseType, cover: String? = null) =
        DetailPage(browseId = id, title = "", subtitle = "", thumbnailUrl = cover, songs = UiState.Success(songs), type = type)

    @Test
    fun `a playlist without a cover has its songs', a list of the library none`() {
        assertEquals(4, coversOfItsSongs(page("apple:p.abc", BrowseType.PLAYLIST), songs).size)
        assertEquals(emptyList<String>(), coversOfItsSongs(page("apple:library:songs", BrowseType.PLAYLIST), songs))
        assertEquals(emptyList<String>(), coversOfItsSongs(page("apple:charts", BrowseType.OTHER), songs))
        assertEquals("its own cover is enough", emptyList<String>(), coversOfItsSongs(page("apple:p.abc", BrowseType.PLAYLIST, "https://b/c.jpg"), songs))
    }
}
