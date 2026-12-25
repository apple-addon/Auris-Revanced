package com.music.bitchord.playback

import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    private fun song(title: String) = com.music.bitchord.data.model.Song(videoId = title, title = title, artist = "", thumbnailUrl = null, durationText = null)

    private fun found(title: String, type: BrowseType) =
        SearchResult.Browse(BrowseItem(browseId = "apple:album:1", title = title, subtitle = "", thumbnailUrl = null, type = type))

    @Test
    fun `a playlist is known by its spoken name`() {
        assertTrue(AppleBrowse.sameName("Bollywood Romance", "bollywood romance"))
        assertTrue(AppleBrowse.sameName("Bollywood Romance", "my Bollywood romance playlist"))
        assertTrue(AppleBrowse.sameName("Starboy (feat. Daft Punk)", "starboy"))
        assertTrue(AppleBrowse.sameName("तुम ही हो", "तुम ही हो"))
        assertFalse(AppleBrowse.sameName("Bollywood", "bollywood romance"))
        assertFalse(AppleBrowse.sameName("(Untitled)", "!"))
    }

    @Test
    fun `an album is meant only when no song has that name`() {
        val album = listOf(found("Abbey Road", BrowseType.ALBUM))
        assertEquals("apple:album:1", AppleBrowse.collection(album, listOf(song("Come Together")), "abbey road"))
        assertNull(AppleBrowse.collection(album, listOf(song("Abbey Road")), "abbey road"))
        assertNull(AppleBrowse.collection(listOf(found("Arijit Singh", BrowseType.ARTIST)), emptyList(), "arijit singh"))
        assertNull(AppleBrowse.collection(emptyList(), emptyList(), "abbey road"))
    }
}
