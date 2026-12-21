package com.music.bitchord.ui.player

import com.music.bitchord.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame

/**
 * The credits crossfade's key: it is the words, and each instance draws the
 * song it belongs to.
 */
class CreditsKeyTest {

    private fun song(id: String, title: String, artist: String, albumId: String? = null) =
        Song(videoId = id, title = title, artist = artist, thumbnailUrl = null, albumId = albumId)

    @Test
    fun twoCutsWithTheSameWordsAreOneKey() {
        val audio = CreditsKey(song("a", "Song", "Artist", albumId = "album"))
        val video = CreditsKey(song("b", "Song", "Artist", albumId = null))
        assertEquals(audio, video)
        assertEquals(audio.hashCode(), video.hashCode())
    }

    @Test
    fun aRenamedCutIsANewKey() {
        assertNotEquals(
            CreditsKey(song("a", "Song", "Artist")),
            CreditsKey(song("b", "Song (Live)", "Artist")),
        )
    }

    @Test
    fun theOutgoingInstanceDrawsItsOwnSong() {
        val outgoing = CreditsKey(song("a", "First", "Artist"))
        val current = CreditsKey(song("b", "Second", "Artist"))
        val payloads = CreditsPayloads()
        payloads.record(outgoing)
        payloads.record(current)
        val drawn = payloads.shown(outgoing, current)
        assertSame(outgoing.song, drawn.song)
    }

    @Test
    fun theCurrentInstanceDrawsTheNewestSong() {
        // Same words, different cut: the instance on screen is the old key, but
        // the album link must be the newest song's.
        val before = CreditsKey(song("a", "Song", "Artist", albumId = "old"))
        val current = CreditsKey(song("b", "Song", "Artist", albumId = "new"))
        val payloads = CreditsPayloads()
        payloads.record(before)
        val drawn = payloads.shown(before, current)
        assertSame(current.song, drawn.song)
    }

    @Test
    fun anOutgoingInstanceFadesOutTheNewestCutOfItsWords() {
        // A, then A2 with the same words (new album link), then B.
        // The crossfade still holds A as the outgoing key; what it fades out
        // must be A2, the cut that was on screen.
        val a = CreditsKey(song("a", "Song", "Artist", albumId = "old"))
        val a2 = CreditsKey(song("a2", "Song", "Artist", albumId = "new"))
        val b = CreditsKey(song("b", "Other", "Artist"))
        val payloads = CreditsPayloads()
        payloads.record(a)
        payloads.record(a2)
        payloads.record(b)
        val drawn = payloads.shown(a, current = b)
        assertEquals("new", drawn.song.albumId)
    }

    @Test
    fun anOutgoingKeyNeverRecordedDrawsItself() {
        val a = CreditsKey(song("a", "Song", "Artist"))
        val b = CreditsKey(song("b", "Other", "Artist"))
        assertSame(a, CreditsPayloads().shown(a, current = b))
    }
}
