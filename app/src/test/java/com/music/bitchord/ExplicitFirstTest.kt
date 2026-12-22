package com.music.bitchord

import com.music.bitchord.data.apple.AppleItem
import com.music.bitchord.data.apple.AppleSearchResponse
import com.music.bitchord.data.apple.explicitFirst
import org.junit.Assert.assertEquals
import org.junit.Test

/** The rows are Apple's own answers for these searches, 2026-12-20. */
class ExplicitFirstTest {
    private fun song(id: String, title: String, artist: String, album: String, rating: String?, seconds: Double) =
        AppleItem(type = "", id = id, title = title, artist = artist, album = album, contentRating = rating, durationSeconds = seconds)

    private fun ids(items: List<AppleItem>) = items.map { it.id }

    @Test fun `starboy is the explicit one, in the clean one's place`() {
        val name = "Starboy (feat. Daft Punk)"
        val clean = song("1440870375", name, "The Weeknd", "Starboy", "clean", 230.461)
        val found = AppleSearchResponse(
            topResults = listOf(clean, AppleItem(type = "music-video", id = "1552374084", title = name, artist = "The Weeknd", contentRating = "explicit")),
            tracks = listOf(
                clean,
                song("1674298552", "Starboy (Live)", "The Weeknd", "Live At SoFi Stadium", "explicit", 245.8),
                song("1440871420", name, "The Weeknd", "Starboy", "explicit", 230.461),
                song("1766435556", "Starboy", "Jass Manak", "Bad Munda", null, 158.3),
                song("1677005489", name, "The Weeknd", "Starboy (Deluxe)", "clean", 230.461),
            ),
            albums = listOf(
                AppleItem(type = "album", id = "1440870373", title = "Starboy", artist = "The Weeknd", contentRating = "clean"),
                AppleItem(type = "album", id = "1440871397", title = "Starboy", artist = "The Weeknd", contentRating = "explicit"),
                AppleItem(type = "album", id = "1484900659", title = "Starboy - Single", artist = "Vladish", contentRating = "clean"),
            ),
        ).explicitFirst()
        assertEquals(listOf("1440871420", "1552374084"), ids(found.topResults))
        assertEquals(listOf("1440871420", "1674298552", "1766435556"), ids(found.tracks))
        assertEquals(listOf("1440871397", "1484900659"), ids(found.albums))
    }

    @Test fun `all the stars and humble`() {
        assertEquals(
            listOf("1440906939", "1680986116"),
            ids(listOf(
                song("1440903307", "All The Stars", "Kendrick Lamar, SZA", "Black Panther: The Album", "clean", 232.19),
                song("1440906939", "All The Stars", "Kendrick Lamar & SZA", "Black Panther: The Album", "explicit", 232.19),
                song("1680986116", "All The Stars (Mixed)", "Kendrick Lamar & SZA", "Trap Invasion 2 (DJ Mix)", "explicit", 93.6),
            ).explicitFirst()),
        )
        assertEquals(
            listOf("1403517305", "1440881684"),
            ids(listOf(
                song("1440907873", "HUMBLE.", "Kendrick Lamar", "DAMN. COLLECTORS EDITION.", "clean", 177.0),
                song("1440882165", "HUMBLE.", "Kendrick Lamar", "DAMN.", "clean", 177.0),
                song("1403517305", "HUMBLE.", "Kendrick Lamar", "DAMN. COLLECTORS EDITION.", "explicit", 177.0),
                song("1440881684", "HUMBLE.", "Kendrick Lamar", "DAMN.", "explicit", 177.0),
            ).explicitFirst()),
        )
    }

    @Test fun `a later list of only the clean one still gets the explicit one`() {
        listOf(song("2", "Later", "Someone", "A", "explicit", 100.0)).explicitFirst()
        assertEquals(listOf("2"), ids(listOf(song("1", "Later", "Someone", "A", "clean", 100.0)).explicitFirst()))
        // Another length is another recording, and one with no twin stays.
        assertEquals(listOf("3"), ids(listOf(song("3", "Later", "Someone", "A", "clean", 60.0)).explicitFirst()))
        assertEquals(listOf("4"), ids(listOf(song("4", "Alone", "Someone", "A", "clean", 60.0)).explicitFirst()))
    }
}
