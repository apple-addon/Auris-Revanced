package com.music.bitchord.ui.screens

import android.app.Application
import com.music.bitchord.data.apple.AppleItem
import com.music.bitchord.data.apple.song
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.songsAndTime
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What Apple writes around an album's songs: numbers, discs, dots and the foot of the page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AlbumRowsTest {
    private fun song(id: String, track: Int? = null, disc: Int? = null) =
        Song(videoId = id, title = id, artist = "A", thumbnailUrl = null, trackNumber = track, discNumber = disc)

    @Test
    fun `the numbers are the sleeve's own and begin again on the second disc`() {
        val album = listOf(song("a", 1, 1), song("b", 3, 1), song("c", 1, 2))
        assertEquals(mapOf("a" to 1, "b" to 3, "c" to 1), albumNumbers(album))
        assertEquals(mapOf(0 to 1, 2 to 2), discStarts(album))
    }

    @Test
    fun `without numbers of their own they are counted through, and one disc has no heading`() {
        assertEquals(mapOf("a" to 1, "b" to 2), albumNumbers(listOf(song("a", 5), song("b"))))
        assertEquals("two of the same", mapOf("a" to 1, "b" to 2), albumNumbers(listOf(song("a", 4), song("b", 4))))
        assertTrue(discStarts(listOf(song("a", 1, 1), song("b", 2, 1))).isEmpty())
        assertTrue(discStarts(listOf(song("a", 1), song("b", 2))).isEmpty())
        assertTrue(discStarts(emptyList()).isEmpty())
    }

    @Test
    fun `the dot begins at seven tenths, and a server that says nothing has none`() {
        fun popular(more: String) = Json { ignoreUnknownKeys = true }
            .decodeFromString<AppleItem>("""{"id":"1","title":"Tu Mil Jaaye"$more}""").song("apple").popular
        assertTrue(popular(""","popularity":0.7""")); assertTrue(popular(""","popularity":1"""))
        assertFalse(popular(""","popularity":0.69""")); assertFalse(popular(""","popularity":null""")); assertFalse(popular(""))
    }

    @Test
    fun `the foot of the page counts in whole words`() {
        val app = RuntimeEnvironment.getApplication()
        assertEquals("9 songs, 28 minutes", songsAndTime(app, 9, 28))
        assertEquals("31 songs, 1 hour 39 minutes", songsAndTime(app, 31, 99))
        assertEquals("1 song, 1 minute", songsAndTime(app, 1, 1))
        assertEquals("20 songs, 2 hours", songsAndTime(app, 20, 120))
        assertEquals("no time known", "4 songs", songsAndTime(app, 4, 0))
    }

    @Test
    fun `a playlist's notes stop where MORE still fits`() {
        val white = androidx.compose.ui.graphics.Color.White
        assertEquals("short", notesUpToMore("short", "MORE", white) { it.length <= 20 }.text)
        val cut = notesUpToMore("Today's Hits is home to the biggest songs", "MORE", white) { it.length <= 20 }.text
        assertEquals("Today's Hits i\u2026 MORE", cut)
        assertEquals("no room at all", "\u2026 MORE", notesUpToMore("words", "MORE", white) { false }.text)
    }

    @Test
    fun `how long ago is short in English, and in Android's words elsewhere`() {
        fun ago(minutes: Long, language: String = "en") =
            com.music.bitchord.ui.timeAgo(java.time.Instant.now().minusSeconds(minutes * 60 + 5), java.util.Locale(language), short = true)
        assertEquals(listOf(null, "5m ago", "2hr ago", "1d ago", "2w ago", "3mo ago", "1y ago"), listOf(0L, 5, 130, 1500, 20_500, 135_000, 530_000).map { ago(it) })
        assertTrue(ago(1500, "hi")!!.contains("दिन"))
    }

    @Test
    fun `several names in the credit are seen before the songs are there`() {
        assertTrue(namesSeveral("Sachin-Jigar, Anirudh Ravichander, Kumaar & Priya Saraiya")); assertTrue(namesSeveral("Various Artists"))
        assertFalse(namesSeveral("The Weeknd")); assertFalse(namesSeveral(""))
    }
}
