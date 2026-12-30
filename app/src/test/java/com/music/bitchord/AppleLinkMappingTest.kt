package com.music.bitchord

import com.music.bitchord.data.apple.APPLE_DESTINATION_BROWSE_PREFIX
import com.music.bitchord.data.apple.AppleEditorialItem
import com.music.bitchord.data.apple.AppleItem
import com.music.bitchord.data.apple.AppleLinkTarget
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.apple.appleDestinationFromBrowseId
import com.music.bitchord.data.apple.browseItem
import com.music.bitchord.data.apple.parseAppleLinkTarget
import com.music.bitchord.data.apple.shelfItem
import com.music.bitchord.data.apple.toShelfItem
import com.music.bitchord.data.sources.addon.AddonManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Same-class Apple links: external links that name pages the app draws itself. */
class AppleLinkMappingTest {
    private val handle = AppleSources.Handle(
        configId = "apple-test",
        baseUrl = "http://localhost",
        manifest = AddonManifest(),
    )

    private fun externalHome(url: String) = AppleItem(
        type = "external",
        id = "editorial",
        title = "An Apple page",
        url = url,
    ).shelfItem(handle.configId)

    private fun externalEditorial(url: String) = AppleEditorialItem(
        type = "external",
        id = "editorial",
        name = "An Apple page",
        url = url,
    ).toShelfItem(handle)

    @Test
    fun `themed multi-room and room cards open the in-app room`() {
        listOf(
            "https://music.apple.com/in/multi-room/6456176470",
            "https://music.apple.com/us/room/6456176470",
        ).forEach { url ->
            val home = externalHome(url)
            val editorial = externalEditorial(url)
            assertEquals(url, AppleSources.MULTIROOM_PREFIX + "6456176470", home?.browseId)
            assertEquals(url, AppleSources.MULTIROOM_PREFIX + "6456176470", editorial?.browseId)
            assertNull(url, home?.externalUrl)
            assertNull(url, editorial?.externalUrl)
        }
    }

    @Test
    fun `legacy WebObjects multi-room links open the in-app room`() {
        val urls = listOf(
            "https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewMultiRoom?cc=in&fcId=1671703549&mt=1",
            "https://music.apple.com/WebObjects/MZStore.woa/wa/viewMultiRoom?fcId=1671703549",
            "https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewMultiRoom?FcId=1671703549&cc=in",
        )
        urls.forEach { url ->
            val home = externalHome(url)
            val editorial = externalEditorial(url)
            val target = parseAppleLinkTarget(url)

            assertTrue(url, target is AppleLinkTarget.Destination)
            val destination = (target as? AppleLinkTarget.Destination)?.destination
            assertEquals("room", destination?.kind)
            assertEquals("1671703549", destination?.id)
            assertEquals(url, AppleSources.MULTIROOM_PREFIX + "1671703549", home?.browseId)
            assertEquals(url, AppleSources.MULTIROOM_PREFIX + "1671703549", editorial?.browseId)
            assertNull(url, home?.videoId)
            assertNull(url, editorial?.videoId)
            assertNull(url, home?.externalUrl)
            assertNull(url, editorial?.externalUrl)
        }
    }

    @Test
    fun `legacy WebObjects grouping charts and collection forms stay in-app`() {
        listOf(
            "https://music.apple.com/WebObjects/MZStore.woa/wa/viewGrouping?cc=in&id=134579",
            "https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewGenre?id=188744&cc=in",
            "https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewTop?genreId=34&popId=11&cc=in",
            "https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewTopTensList?genreId=34&popId=11",
            "https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewTopFifty?genreId=34",
            "https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewFeature?id=6467837753&cc=jp",
            "https://itunes.apple.com/in/collection/dance/id171952?fcId=6737578221&mt=14",
        ).forEach { url ->
            val home = externalHome(url)
            val editorial = externalEditorial(url)
            assertNull(url, home?.externalUrl)
            assertNull(url, editorial?.externalUrl)
            assertNull(url, home?.videoId)
            assertNull(url, editorial?.videoId)
            assertEquals(url, home?.browseId, editorial?.browseId)
            assertTrue(url, home?.browseId?.startsWith(APPLE_DESTINATION_BROWSE_PREFIX) == true ||
                home?.browseId?.startsWith(AppleSources.MULTIROOM_PREFIX) == true)
        }
        assertEquals(
            AppleSources.MULTIROOM_PREFIX + "6737578221",
            externalHome("https://itunes.apple.com/in/collection/dance/id171952?fcId=6737578221&mt=14")?.browseId,
        )
        assertEquals(
            APPLE_DESTINATION_BROWSE_PREFIX + "charts:34:11",
            externalHome("https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewTopTensList?genreId=34&popId=11")?.browseId,
        )
        assertEquals(
            APPLE_DESTINATION_BROWSE_PREFIX + "charts:34:",
            externalHome("https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewTopFifty?genreId=34")?.browseId,
        )
        assertEquals(
            APPLE_DESTINATION_BROWSE_PREFIX + "grouping:188744:",
            externalHome("https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewGenre?id=188744&cc=in")?.browseId,
        )
        assertEquals(
            APPLE_DESTINATION_BROWSE_PREFIX + "feature:6467837753:",
            externalHome("https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewFeature?id=6467837753&cc=jp")?.browseId,
        )
    }

    @Test
    fun `legacy multi-room without numeric fcId stays unsupported`() {
        listOf(
            "https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewMultiRoom?cc=in&mt=1",
            "https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewMultiRoom?fcId=not-an-id",
        ).forEach { url ->
            assertNull(url, parseAppleLinkTarget(url))
            assertNull(url, externalHome(url)?.browseId)
            assertNull(url, externalEditorial(url)?.browseId)
            assertEquals(url, externalEditorial(url)?.externalUrl)
        }
    }

    @Test
    fun `curator cards keep their ordinary curator page`() {
        val url = "https://music.apple.com/in/curator/apple-music-hits/123456"
        val home = externalHome(url)
        val editorial = externalEditorial(url)

        assertEquals(AppleSources.CURATOR_PREFIX + "123456", home?.browseId)
        assertEquals(AppleSources.CURATOR_PREFIX + "123456", editorial?.browseId)
        assertNull(home?.externalUrl)
        assertNull(editorial?.externalUrl)
    }

    @Test
    fun `collection links resolve their fcId room from either Apple host`() {
        listOf(
            "https://itunes.apple.com/in/collection/browse-by-genre/id178644?fcId=6456176470&mt=1",
            "https://music.apple.com/in/collection/dance/id171952?fcId=6737578221&mt=14",
        ).forEach { url ->
            val home = externalHome(url)
            val editorial = externalEditorial(url)
            assertEquals(AppleSources.MULTIROOM_PREFIX + url.substringAfter("fcId=").substringBefore("&"), home?.browseId)
            assertEquals(home?.browseId, editorial?.browseId)
            assertNull(url, home?.externalUrl)
            assertNull(url, editorial?.externalUrl)
        }
    }

    @Test
    fun `grouping links resolve typed grouping destinations`() {
        listOf(
            "https://music.apple.com/WebObjects/MZStore.woa/wa/viewGrouping?cc=in&id=134579" to "134579",
            "https://itunes.apple.com/in/viewGenre?id=188744" to "188744",
        ).forEach { (url, id) ->
            val home = externalHome(url)
            val editorial = externalEditorial(url)
            val destination = appleDestinationFromBrowseId(home?.browseId.orEmpty())
            assertEquals(APPLE_DESTINATION_BROWSE_PREFIX + "grouping:$id:", home?.browseId)
            assertEquals("grouping", destination?.kind)
            assertEquals(id, destination?.id)
            assertEquals(home?.browseId, editorial?.browseId)
            assertNull(url, home?.externalUrl)
            assertNull(url, editorial?.externalUrl)
        }
    }

    @Test
    fun `chart links keep genre and pop ids`() {
        val url = "https://itunes.apple.com/WebObjects/MZStore.woa/wa/viewTop?genreId=34&popId=11"
        val home = externalHome(url)
        val editorial = externalEditorial(url)
        val destination = appleDestinationFromBrowseId(home?.browseId.orEmpty())

        assertEquals("charts", destination?.kind)
        assertEquals("34", destination?.id)
        assertEquals("11", destination?.popId)
        assertEquals(APPLE_DESTINATION_BROWSE_PREFIX + "charts:34:11", home?.browseId)
        assertEquals(home?.browseId, editorial?.browseId)
        assertNull(home?.externalUrl)
    }

    @Test
    fun `concert and replay links stay inside the app`() {
        val concert = externalHome("https://music.apple.com/concerts")
        val replay = externalEditorial("https://music.apple.com/in/replay")

        assertEquals(APPLE_DESTINATION_BROWSE_PREFIX + "concerts::", concert?.browseId)
        assertNull(concert?.externalUrl)
        assertEquals(AppleSources.REPLAY_URL, replay?.externalUrl)
        assertNull(replay?.browseId)
        assertEquals(AppleLinkTarget.Replay, parseAppleLinkTarget("https://replay.music.apple.com/"))
    }

    @Test
    fun `playlist links open catalogue playlists and library ids keep their own page`() {
        val catalogue = externalHome("https://music.apple.com/in/playlist/halloween-essentials/pl.abc-123")
        val library = externalEditorial("https://music.apple.com/in/playlist/my-list/pl.u-xyz")

        assertEquals(AppleSources.CPAGE_PREFIX + "pl.abc-123", catalogue?.browseId)
        assertNull(catalogue?.externalUrl)
        assertEquals(AppleSources.PAGE_PREFIX + "pl.u-xyz", library?.browseId)
        assertNull(library?.externalUrl)
    }

    @Test
    fun `unsupported links stay external and malformed links do nothing`() {
        val movie = externalEditorial("https://music.apple.com/in/movie/some-film/123")
        val fake = externalHome("https://example.com/search?q=Charts")

        assertEquals("https://music.apple.com/in/movie/some-film/123", movie?.externalUrl)
        assertNull(movie?.browseId)
        assertNull(fake?.externalUrl)
        assertNull(fake?.browseId)
        assertNull(parseAppleLinkTarget("not a url"))
        assertNull(parseAppleLinkTarget("javascript:alert(1)"))
    }

    @Test
    fun `browse items never set external precedence over tv pages`() {
        listOf(
            "tv-show" to (AppleSources.TV_SHOW_PREFIX + "umc.cmc.show"),
            "movie" to (AppleSources.TV_MOVIE_PREFIX + "umc.cmc.movie"),
        ).forEach { (type, browseId) ->
            val item = AppleItem(
                type = type,
                id = browseId.substringAfterLast(":"),
                title = "Title",
                url = "https://music.apple.com/in/collection/title/id123?fcId=6456176470",
            ).browseItem()

            assertEquals(browseId, item.browseId)
            assertNull(item.externalUrl)
        }
    }

    @Test
    fun `links people share open their page`() {
        fun page(url: String) =
            ((com.music.bitchord.data.apple.parseSharedAppleLink(url)
                as? com.music.bitchord.data.apple.SharedAppleLink.Opens)?.target as? AppleLinkTarget.Page)?.browseId
        assertEquals(AppleSources.ALBUM_PREFIX + "1440873107", page("https://music.apple.com/in/album/starboy/1440873107"))
        assertEquals(AppleSources.ALBUM_PREFIX + "1440873107", page("https://music.apple.com/album/1440873107"))
        assertEquals(AppleSources.ALBUM_PREFIX + "1440873107", page("https://itunes.apple.com/us/album/starboy/id1440873107"))
        assertEquals(AppleSources.ARTIST_PREFIX + "479756766", page("https://geo.music.apple.com/us/artist/the-weeknd/479756766"))
        assertEquals(AppleSources.MUSIC_VIDEO_PREFIX + "1440874000", page("https://music.apple.com/us/music-video/starboy/1440874000"))
        assertEquals(AppleSources.STATION_PREFIX + "ra.978194965", page("https://music.apple.com/us/station/apple-music-1/ra.978194965"))
        assertEquals(AppleSources.CPAGE_PREFIX + "pl.f4d106fed2bd41149aaacabb233eb5eb", page("https://music.apple.com/us/playlist/todays-hits/pl.f4d106fed2bd41149aaacabb233eb5eb"))
        listOf("https://music.apple.com/", "https://music.apple.com/us/song/blinding-lights", "https://music.apple.com/us/album/x/abc", "https://example.com/us/album/x/1").forEach {
            assertNull(it, com.music.bitchord.data.apple.parseSharedAppleLink(it))
        }
    }

    /** A shared song is that song, by its number, in both ways Apple writes it. */
    @Test
    fun `a shared song is one song`() {
        fun song(url: String) = com.music.bitchord.data.apple.parseSharedAppleLink(url)
        val one = com.music.bitchord.data.apple.SharedAppleLink.OneSong("1440873515", "1440873107", "starboy")
        assertEquals(one, song("https://music.apple.com/in/album/starboy/1440873107?i=1440873515"))
        assertEquals(one, song("https://music.apple.com/in/album/starboy/1440873107?i=1440873515&uo=4"))
        assertEquals(one.copy(albumId = null, words = "blinding lights"), song("https://music.apple.com/us/song/blinding-lights/1440873515"))
        assertEquals(one.copy(albumId = null, words = ""), song("https://music.apple.com/us/song/1440873515"))
    }

    /** What the Share row sends opens the same thing in this app again. */
    @Test
    fun `a sent link comes back as what was sent`() {
        val song = com.music.bitchord.data.model.Song(
            videoId = com.music.bitchord.data.sources.SourceRegistry.trackKey("c", "1440873515"),
            title = "Starboy (feat. Daft Punk)", artist = "The Weeknd", thumbnailUrl = null,
            albumId = AppleSources.ALBUM_PREFIX + "1440873107", albumName = "Starboy",
        )
        val sent = com.music.bitchord.data.MusicShare.link(song)
        assertEquals(
            com.music.bitchord.data.apple.SharedAppleLink.OneSong("1440873515", "1440873107", "starboy"),
            com.music.bitchord.data.apple.parseSharedAppleLink(sent),
        )
        mapOf(
            AppleSources.ALBUM_PREFIX + "1440873107" to "Starboy",
            AppleSources.ARTIST_PREFIX + "479756766" to "The Weeknd",
            AppleSources.CPAGE_PREFIX + "pl.f4d106fed2bd41149aaacabb233eb5eb" to "Today's Hits",
            AppleSources.STATION_PREFIX + "ra.978194965" to "Apple Music 1",
        ).forEach { (browseId, title) ->
            val target = com.music.bitchord.data.apple.parseSharedAppleLink(com.music.bitchord.data.MusicShare.link(browseId, title))
            assertEquals(browseId, ((target as com.music.bitchord.data.apple.SharedAppleLink.Opens).target as AppleLinkTarget.Page).browseId)
        }
        // A playlist of one's own has no public address.
        assertNull(com.music.bitchord.data.MusicShare.link(AppleSources.PAGE_PREFIX + "p.abc123", "Mine"))
    }

    /** A link brings no cover, so the page takes it from its own answer. */
    @Test
    fun aPageOpenedFromALinkFindsItsCover() {
        val art = "https://is1-ssl.mzstatic.com/image/thumb/Music/a.jpg"
        fun meta(own: String? = null, hero: String? = null, editorial: Boolean = false) =
            com.music.bitchord.data.apple.ApplePageMeta(artworkURL = own, heroArtworkURL = hero, heroIsEditorial = editorial)
        val cover = { m: com.music.bitchord.data.apple.ApplePageMeta?, s: String? -> com.music.bitchord.data.apple.pageCover(m, s) }
        assertEquals("$art/600x600bb.jpg", cover(meta(own = "$art/600x600bb.jpg", hero = "x"), "song"))
        assertEquals("$art/600x600bb.jpg", cover(meta(hero = "$art/1200x1600bb.jpg"), "song"))
        // The tall page picture is never squeezed into a square cover.
        assertEquals("song", cover(meta(hero = "$art/1200x1600bb.jpg", editorial = true), "song"))
        assertNull(cover(null, null))
    }
}
