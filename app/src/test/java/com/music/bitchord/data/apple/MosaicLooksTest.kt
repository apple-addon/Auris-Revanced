package com.music.bitchord.data.apple

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.screens.fourCovers
import org.junit.Assert.assertEquals
import org.junit.Test

/** A playlist without artwork opens with the four covers its card had. */
class MosaicLooksTest {
    private val four = List(4) { "https://a/$it.jpg" }
    private fun page(cover: String?) = DetailPage(
        browseId = "p", title = "BGM", subtitle = "", thumbnailUrl = cover, songs = UiState.Loading,
        mosaicArtworkUrls = four, type = BrowseType.PLAYLIST, appleCatalogue = true,
    )

    @Test
    fun `it remembers four, and nothing less`() {
        MosaicLooks.remember("a", four)
        MosaicLooks.remember("b", four.take(3))
        assertEquals(four, MosaicLooks.of("a"))
        assertEquals(emptyList<String>(), MosaicLooks.of("b"))
        MosaicLooks.forget("a")
        assertEquals(emptyList<String>(), MosaicLooks.of("a"))
    }

    @Test
    fun `a cover of its own goes before them`() {
        assertEquals(four, page("https://x/image/thumb/gen/bgm.jpg").fourCovers())
        assertEquals(four, page(null).fourCovers())
        assertEquals(emptyList<String>(), page("https://x/mine.jpg").fourCovers())
    }
}
