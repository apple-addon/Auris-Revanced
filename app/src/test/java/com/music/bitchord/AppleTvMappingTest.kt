package com.music.bitchord

import com.music.bitchord.data.apple.AppleEditorialItem
import com.music.bitchord.data.apple.AppleItem
import com.music.bitchord.data.apple.ApplePlaylistCollaboration
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.apple.AppleTvPlaybackResponse
import com.music.bitchord.data.apple.AppleTvShow
import com.music.bitchord.data.apple.shelfItem
import com.music.bitchord.data.apple.toShelfItem
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.sources.addon.AddonManifest
import com.music.bitchord.ui.screens.matchingAppleLibrary
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppleTvMappingTest {
    private val handle = AppleSources.Handle(
        configId = "apple-test",
        baseUrl = "http://localhost",
        manifest = AddonManifest(),
    )

    @Test
    fun `tv show rows open the in-app episode browser`() {
        val item = AppleItem(
            type = "tv-show",
            id = "umc.cmc.show",
            title = "Ted Lasso",
            url = "https://tv.apple.com/in/show/ted-lasso/umc.cmc.show",
        ).shelfItem("apple-test")

        assertNotNull(item)
        assertNull(item?.videoId)
        assertEquals(AppleSources.TV_SHOW_PREFIX + "umc.cmc.show", item?.browseId)
        assertNull(item?.externalUrl)
    }

    @Test
    fun `movie rows start the in-app player instead of opening Apple`() {
        val item = AppleItem(
            type = "movie",
            id = "umc.cmc.movie",
            title = "Greyhound",
            url = "https://tv.apple.com/in/movie/greyhound/umc.cmc.movie",
        ).shelfItem("apple-test")

        assertNotNull(item)
        assertNull(item?.videoId)
        assertEquals(AppleSources.TV_MOVIE_PREFIX + "umc.cmc.movie", item?.browseId)
        assertNull(item?.externalUrl)
    }

    @Test
    fun `catalogue tv rows keep their store id and artist credit`() {
        val item = AppleItem(
            type = "tv-show",
            id = "1324419603",
            title = "The Show",
            artist = "The Creator",
        ).shelfItem("apple-test")

        assertNotNull(item)
        assertEquals(AppleSources.TV_SHOW_PREFIX + "1324419603", item?.browseId)
        assertEquals("The Creator", item?.subtitle)
    }

    @Test
    fun `library search matches the artist credit inside tv and movies`() {
        val rows = listOf(
            ShelfItem(
                title = "Oppenheimer",
                subtitle = "Christopher Nolan",
                thumbnailUrl = null,
                videoId = null,
                browseId = AppleSources.TV_MOVIE_PREFIX + "1",
            ),
            ShelfItem(
                title = "Ted Lasso",
                subtitle = "Warner Bros. Television",
                thumbnailUrl = null,
                videoId = null,
                browseId = AppleSources.TV_SHOW_PREFIX + "2",
            ),
        )

        assertEquals(
            listOf("Oppenheimer"),
            rows.matchingAppleLibrary("nolan").map { it.title },
        )
        assertEquals(
            listOf("Ted Lasso"),
            rows.matchingAppleLibrary("warner").map { it.title },
        )
    }

    @Test
    fun `editorial tv shelves use their catalogue ids`() {
        val show = AppleEditorialItem(
            id = "umc.cmc.show",
            type = "tv-shows",
            name = "Ted Lasso",
        ).toShelfItem(handle)
        val movie = AppleEditorialItem(
            id = "umc.cmc.movie",
            type = "movies",
            name = "Greyhound",
        ).toShelfItem(handle)

        assertEquals(AppleSources.TV_SHOW_PREFIX + "umc.cmc.show", show?.browseId)
        assertEquals(AppleSources.TV_MOVIE_PREFIX + "umc.cmc.movie", movie?.browseId)
        assertNull(show?.externalUrl)
        assertNull(movie?.externalUrl)
    }

    @Test
    fun `playback descriptor reads the addon manifest and license urls`() {
        val playback = json.decodeFromString(
            AppleTvPlaybackResponse.serializer(),
            """
            {"playback":{"type":"hls","drm":"widevine",
            "manifestURL":"https://addon/tv/session/s1/master.m3u8",
            "licenseURL":"https://addon/tv/session/s1/license",
            "durationMs":1855000,"title":"Pilot","showTitle":"Ted Lasso",
            "seasonNumber":1,"episodeNumber":1}}
            """.trimIndent(),
        ).playback

        assertEquals("hls", playback.type)
        assertEquals("widevine", playback.drm)
        assertEquals("https://addon/tv/session/s1/master.m3u8", playback.manifestURL)
        assertEquals("https://addon/tv/session/s1/license", playback.licenseURL)
        assertEquals("Pilot", playback.title)
        assertEquals(1, playback.seasonNumber)
        assertEquals(1, playback.episodeNumber)
    }

    @Test
    fun `music video descriptor carries the artist and a widevine license`() {
        val playback = json.decodeFromString(
            AppleTvPlaybackResponse.serializer(),
            """
            {"playback":{"type":"hls","drm":"widevine",
            "manifestURL":"https://addon/tv/session/s3/master.m3u8",
            "licenseURL":"https://addon/tv/session/s3/license",
            "durationMs":96637,"title":"Surprise Announcement (Taylor's Version)",
            "artist":"Taylor Swift","showTitle":""}}
            """.trimIndent(),
        ).playback

        assertEquals("widevine", playback.drm)
        assertEquals("Taylor Swift", playback.artist)
        assertEquals("Surprise Announcement (Taylor's Version)", playback.title)
        assertEquals(96637L, playback.durationMs)
        assertTrue(playback.licenseURL.isNotBlank())
    }

    @Test
    fun `clear music-movie descriptor carries no license url`() {
        val playback = json.decodeFromString(
            AppleTvPlaybackResponse.serializer(),
            """
            {"playback":{"type":"hls","drm":"none",
            "manifestURL":"https://addon/tv/session/s2/master.m3u8",
            "licenseURL":"","durationMs":3548219,
            "title":"A Carpool Karaoke Christmas"}}
            """.trimIndent(),
        ).playback

        assertEquals("none", playback.drm)
        assertEquals("", playback.licenseURL)
        assertEquals("A Carpool Karaoke Christmas", playback.title)
    }

    @Test
    fun `show descriptor keeps episode ids and numbering`() {
        val show = json.decodeFromString(
            AppleTvShow.serializer(),
            """
            {"id":"umc.cmc.show","title":"Ted Lasso",
            "episodes":[{"id":"umc.cmc.episode","type":"tv-episode",
            "title":"Pilot","showTitle":"Ted Lasso","seasonNumber":1,
            "episodeNumber":1,"durationMs":1800000}]}
            """.trimIndent(),
        )

        assertEquals("Ted Lasso", show.title)
        assertEquals(1, show.episodes.size)
        assertEquals("umc.cmc.episode", show.episodes.single().id)
        assertEquals(1, show.episodes.single().episodeNumber)
    }

    @Test
    fun `collaboration status keeps apples invitation link and open invitation`() {
        val status = json.decodeFromString(
            ApplePlaylistCollaboration.serializer(),
            """
            {"playlist":{"id":"p.abc","type":"playlist","title":"Road trip",
            "canEdit":true,"hasCollaboration":true,"isCollaborativeHost":true,
            "approvalRequired":true,
            "invitationURL":"https://music.apple.com/in/playlist/road-trip/pl.abc?a=join"},
            "profile":{"id":"me","handle":"a_mastim","canCollaborate":true},
            "needsAppleFriends":false,"canCollaborate":true}
            """.trimIndent(),
        )

        assertTrue(status.playlist.hasCollaboration)
        assertTrue(status.playlist.isCollaborativeHost)
        assertTrue(status.playlist.approvalRequired)
        assertTrue(status.canCollaborate)
        assertTrue(!status.needsAppleFriends)
        assertEquals(
            "https://music.apple.com/in/playlist/road-trip/pl.abc?a=join",
            status.playlist.invitationURL,
        )
    }

    @Test
    fun `collaboration gate does not invent an invitation link`() {
        val status = json.decodeFromString(
            ApplePlaylistCollaboration.serializer(),
            """
            {"playlist":{"id":"p.abc","title":"Arcane favs","canEdit":true,
            "hasCollaboration":false,"invitationURL":null},
            "profile":{"id":"me","handle":"a_mastim","canCollaborate":false},
            "needsAppleFriends":true,"canCollaborate":false}
            """.trimIndent(),
        )

        assertTrue(status.needsAppleFriends)
        assertTrue(!status.canCollaborate)
        assertNull(status.playlist.invitationURL)
    }

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }
}
