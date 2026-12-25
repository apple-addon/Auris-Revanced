package com.music.bitchord.playback

import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.model.ShelfItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppleBrowseTest {
    private fun card(title: String, browseId: String?, videoId: String? = null, stationId: String? = null) =
        ShelfItem(title = title, subtitle = "", thumbnailUrl = null, videoId = videoId, browseId = browseId, stationId = stationId)

    @Test
    fun `the car is offered what it can play and nothing twice`() {
        val home = listOf(
            card("Album", AppleSources.ALBUM_PREFIX + "1"),
            card("Playlist", AppleSources.CPAGE_PREFIX + "pl.1"),
            card("Mine", AppleSources.PAGE_PREFIX + "p.1"),
            card("Station", null, stationId = "ra.1"),
            card("Song", null, videoId = "x:1"),
            // A page of pages, a film: nothing to play behind either.
            card("Genre", AppleSources.GENRE_PREFIX + "1"),
            card("Film", AppleSources.TV_MOVIE_PREFIX + "1"),
            card("Album again", AppleSources.ALBUM_PREFIX + "1"),
        )
        assertEquals(listOf("Album", "Playlist", "Mine", "Station", "Song"), AppleBrowse.cards(home).map { it.title })
    }

    @Test
    fun `a station is asked for by its own page`() {
        assertEquals(AppleSources.STATION_PREFIX + "ra.1", AppleBrowse.pageOf(card("Station", null, stationId = "ra.1")))
        assertTrue(AppleBrowse.pageOf(card("Album", AppleSources.ALBUM_PREFIX + "1"))!!.startsWith("apple:"))
    }
}
