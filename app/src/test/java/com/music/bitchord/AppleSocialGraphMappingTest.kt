package com.music.bitchord

import com.music.bitchord.data.apple.AppleSocialProfile
import com.music.bitchord.data.apple.AppleSocialProfileEnvelope
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppleSocialGraphMappingTest {
    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    @Test
    fun `signed profile keeps counts lists pagination and shared playlists`() {
        val envelope = json.decodeFromString(
            AppleSocialProfileEnvelope.serializer(),
            """
            {"profile":{"id":"sp.abc","handle":"a_handle","name":"Ann",
             "isPrivate":true,
             "followerCount":2,"followingCount":1,"sharedPlaylistCount":1,
             "followers":[{"id":"sp.one","handle":"one","name":"One"},
                          {"id":"sp.two","handle":"two","name":"Two"}],
             "following":[{"id":"sp.three","handle":"three","name":"Three"}],
             "sharedPlaylists":[{"id":"pl.abc","title":"Road trip",
               "artworkURL":"https://example.invalid/a.jpg",
               "url":"https://music.apple.com/in/playlist/road-trip/pl.abc",
               "curatorName":"Ann"}],
             "followersNext":"/v1/me/social/profile/followers?offset=2",
             "followersAvailable":true,"followingAvailable":true,
             "sharedPlaylistsAvailable":true},
             "needsAppleFriends":true}
            """.trimIndent(),
        )
        val profile = envelope.profile
        assertEquals("sp.abc", profile.id)
        assertEquals(2, profile.followerCount)
        assertEquals(1, profile.followingCount)
        assertEquals(1, profile.sharedPlaylistCount)
        assertEquals(listOf("One", "Two"), profile.followers.map { it.name })
        assertEquals("Three", profile.following.single().name)
        assertEquals("pl.abc", profile.sharedPlaylists.single().id)
        assertEquals("/v1/me/social/profile/followers?offset=2", profile.followersNext)
        assertTrue(envelope.needsAppleFriends)
    }

    @Test
    fun `unavailable graph stays null and empty instead of inventing counts`() {
        val profile = json.decodeFromString(
            AppleSocialProfile.serializer(),
            """{"id":"sp.abc","handle":"a_handle"}""",
        )
        assertNull(profile.followerCount)
        assertNull(profile.followingCount)
        assertNull(profile.sharedPlaylistCount)
        assertTrue(profile.followers.isEmpty())
        assertTrue(profile.following.isEmpty())
        assertTrue(profile.sharedPlaylists.isEmpty())
        assertFalse(profile.followersAvailable)
        assertFalse(profile.followingAvailable)
        assertFalse(profile.sharedPlaylistsAvailable)
    }
}
