package com.music.bitchord

import com.music.bitchord.data.apple.PartyAppleSongs
import com.music.bitchord.data.listentogether.PartyTrack
import com.music.bitchord.playback.toSong
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** A song between two Appix phones, and the same party with an app that has never heard of Apple's numbers. */
class PartyAppleSongsTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    @Test
    fun `a party song keeps its place in the party and is known by its number`() {
        val track = PartyTrack("src:theirs::1440871420", "Starboy", "The Weeknd", appleId = "1440871420")
        assertEquals("src:theirs::1440871420", track.toSong().videoId)
        assertEquals("1440871420", PartyAppleSongs.appleId("src:theirs::1440871420"))
    }

    @Test
    fun `only a number is a number`() {
        for (bad in listOf("", "12", "abc", "1440871420 ", "../1440871420", "1".repeat(21))) {
            PartyTrack("src:bad::$bad", "x", "y", appleId = bad).toSong()
            assertNull(bad, PartyAppleSongs.appleId("src:bad::$bad"))
        }
    }

    @Test
    fun `without one nothing is said and nothing is missed`() {
        assertFalse(json.encodeToString(PartyTrack.serializer(), PartyTrack("kJQP7kiw5Fk", "Despacito")).contains("appleId"))
        val old = json.decodeFromString(PartyTrack.serializer(), """{"videoId":"kJQP7kiw5Fk","title":"Despacito"}""")
        assertNull(old.appleId)
        old.toSong()
        assertNull(PartyAppleSongs.appleId("kJQP7kiw5Fk"))
    }
}
