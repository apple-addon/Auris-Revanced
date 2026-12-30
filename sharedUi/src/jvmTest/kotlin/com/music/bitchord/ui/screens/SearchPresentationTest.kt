package com.music.bitchord.ui.screens

import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class SearchPresentationTest {

    private fun song(id: String) = Song(
        videoId = id,
        title = id,
        artist = "Artist",
        thumbnailUrl = null,
    )

    private fun browse(id: String, type: BrowseType) = SearchResult.Browse(
        BrowseItem(
            browseId = id,
            title = id,
            subtitle = "",
            thumbnailUrl = null,
            type = type,
        ),
    )

    @Test
    fun `apple top results lead the all page in apple's order`() {
        val artist = browse("artist", BrowseType.ARTIST)
        val album = browse("album", BrowseType.ALBUM)
        val track = SearchResult.Track(song("track"))
        val topSong = SearchResult.Track(song("top-only"))
        val presentation = searchPresentation(
            rows = listOf(track, album, artist),
            filter = SearchFilter.ALL,
            topResults = listOf(artist, album, topSong),
        )
        // One list of every kind, as Apple's; what it does not name itself comes after, once.
        assertEquals(listOf("Top Results"), presentation.sections.map { it.title })
        assertEquals(listOf(artist, album, topSong, track), presentation.sections[0].rows)
        // A top song outside the song list can still be played.
        assertEquals(listOf("track", "top-only"), presentation.tracks.map(Song::videoId))
    }

    @Test
    fun `all results are partitioned without losing their order`() {
        val top = SearchResult.TopTrack(song("top"))
        val first = SearchResult.Track(song("first"))
        val second = SearchResult.Track(song("second"))
        val artist = browse("artist", BrowseType.ARTIST)
        val album = browse("album", BrowseType.ALBUM)
        val playlist = browse("playlist", BrowseType.PLAYLIST)
        val other = browse("other", BrowseType.OTHER)
        val podcast = browse("podcast", BrowseType.PODCAST)
        val rows = listOf(top, artist, first, album, second, playlist, other, podcast)

        val presentation = searchPresentation(rows, SearchFilter.ALL)

        assertEquals(listOf("top", "first", "second"), presentation.tracks.map(Song::videoId))
        assertSame(top, presentation.topResult)
        // The All page's sections follow the tabs: Songs, Albums, Artists, Playlists…
        assertEquals(listOf("Songs", "Albums", "Artists", "Playlists", "More"), presentation.sections.map { it.title })
        assertEquals(listOf(first, second), presentation.sections[0].rows)
        assertEquals(listOf(album), presentation.sections[1].rows)
        assertEquals(listOf(artist), presentation.sections[2].rows)
        assertEquals(listOf(playlist), presentation.sections[3].rows)
        assertEquals(listOf(other), presentation.sections[4].rows)
    }

    @Test
    fun `a filtered result snapshot keeps every original row in one section`() {
        val top = SearchResult.TopTrack(song("top"))
        val podcast = browse("podcast", BrowseType.PODCAST)
        val track = SearchResult.Track(song("track"))
        val rows = listOf(top, podcast, track)

        val presentation = searchPresentation(rows, SearchFilter.PODCASTS)

        assertEquals(listOf(SearchSection(null, rows)), presentation.sections)
        assertEquals(listOf("top", "track"), presentation.tracks.map(Song::videoId))
        assertSame(top, presentation.topResult)
    }

    @Test
    fun `empty all sections stay absent`() {
        val track = SearchResult.Track(song("track"))

        val presentation = searchPresentation(listOf(track), SearchFilter.ALL)

        assertEquals(listOf(SearchSection("Songs", listOf(track))), presentation.sections)
    }

    @Test
    fun `an exact title match of any kind leads the All page`() {
        val artist = browse("Sleep Songs", BrowseType.ARTIST)
        val playlist = browse("Sleep Songs Hindi", BrowseType.PLAYLIST)
        val other = browse("Bollywood Chill", BrowseType.PLAYLIST)
        val rows = listOf(artist, other, playlist)

        val presentation = searchPresentation(rows, SearchFilter.ALL, query = "sleep songs  HINDI!")

        assertEquals("Top Results", presentation.sections.first().title)
        assertEquals(listOf<SearchResult>(playlist), presentation.sections.first().rows)
        // It is still listed in its own section too.
        assertEquals(listOf<SearchResult>(other, playlist), presentation.sections.first { it.title == "Playlists" }.rows)
    }

    @Test
    fun `no exact match leaves the sections as they were`() {
        val artist = browse("Arijit Singh", BrowseType.ARTIST)
        val presentation = searchPresentation(listOf(artist), SearchFilter.ALL, query = "sleep")
        assertEquals(listOf("Artists"), presentation.sections.map { it.title })
    }

    @Test
    fun `a song of that title beats artists that are named after it`() {
        val tribute = browse("Blinding Lights", BrowseType.ARTIST)
        val single = browse("Blinding Lights", BrowseType.ALBUM)
        val song = SearchResult.Track(song("Blinding Lights"))
        val rows = listOf(tribute, single, song)

        val presentation = searchPresentation(rows, SearchFilter.ALL, query = "blinding lights")

        assertEquals("Top Results", presentation.sections.first().title)
        assertEquals(listOf<SearchResult>(song), presentation.sections.first().rows)
    }

    @Test
    fun `an artist whose songs were found beats an album of the same name`() {
        val band = browse("Coldplay", BrowseType.ARTIST)
        val album = browse("Coldplay", BrowseType.ALBUM)
        val songs = listOf("Yellow", "Paradise", "Clocks").map { SearchResult.Track(song(it).copy(artist = "Coldplay")) }

        val found = searchPresentation(songs + album + band, SearchFilter.ALL, query = "coldplay")
        assertEquals(listOf<SearchResult>(band), found.sections.first().rows)

        // Somebody else's songs: the name is all the artist has.
        val others = songs.map { SearchResult.Track(it.song.copy(artist = "Adele")) }
        assertEquals(listOf<SearchResult>(album), searchPresentation(others + album + band, SearchFilter.ALL, query = "coldplay").sections.first().rows)
    }

    @Test
    fun `an artist is promoted only when nothing else has the name`() {
        val tribute = browse("Blinding Lights", BrowseType.ARTIST)
        val single = browse("Blinding Lights", BrowseType.ALBUM)
        assertEquals(
            listOf<SearchResult>(single),
            searchPresentation(listOf(tribute, single), SearchFilter.ALL, query = "Blinding Lights").sections.first().rows,
        )
        assertEquals(
            listOf<SearchResult>(tribute),
            searchPresentation(listOf(tribute), SearchFilter.ALL, query = "Blinding Lights").sections.first().rows,
        )
    }

    @Test
    fun `nothing is repeated when the promoted song already is the match`() {
        val top = SearchResult.TopTrack(song("Blinding Lights"))
        val tribute = browse("Blinding Lights", BrowseType.ARTIST)
        val presentation = searchPresentation(listOf(top, tribute), SearchFilter.ALL, query = "Blinding Lights")
        assertEquals(listOf("Artists"), presentation.sections.map { it.title })
    }
}
