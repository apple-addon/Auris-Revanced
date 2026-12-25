package com.music.bitchord

import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.screens.songsStillComing
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A page without songs: still loading, or simply empty. */
class EmptyPlaylistTest {
    private fun page(id: String, count: Int?) =
        DetailPage(id, "Road trip", "", null, UiState.Success(emptyList()), BrowseType.PLAYLIST, appleCatalogue = true, trackCount = count)

    @Test
    fun `a new playlist of the listener's own is empty, not loading`() {
        assertFalse(page(AppleSources.PAGE_PREFIX + "p.dl0kQgYczOgBE88", null).songsStillComing())
    }

    @Test
    fun `a catalogue page whose head came first is loading`() {
        assertTrue(page(AppleSources.PAGE_PREFIX + "pl.c0e98d2423e54c39b3df955c24df3cc5", null).songsStillComing())
        assertTrue(page(AppleSources.ALBUM_PREFIX + "1441164426", 18).songsStillComing())
        assertFalse(page(AppleSources.ALBUM_PREFIX + "1441164426", 0).songsStillComing())
    }
}
