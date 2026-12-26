package com.music.bitchord

import com.music.bitchord.playback.LiveRadioNowPlaying.Track
import com.music.bitchord.playback.SONG_ON_AIR_BREAK_MS
import com.music.bitchord.playback.awaitSongOnAirOver
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** "After this song" on a station that never ends. */
@OptIn(ExperimentalCoroutinesApi::class)
class SongOnAirTest {
    private val onAir = MutableStateFlow<Track?>(null)
    private var over = false

    private fun song(title: String, id: String? = null, station: String = "ra.1") = Track(station, title, "Someone", adamId = id)

    private fun TestScope.wait() = backgroundScope.launch { awaitSongOnAirOver(onAir); over = true }

    private fun TestScope.then(track: Track?, seconds: Long = 1): Boolean {
        onAir.value = track
        advanceTimeBy(seconds * 1000); runCurrent()
        return over
    }

    @Test
    fun `it is over when the next song comes on`() = runTest {
        onAir.value = song("One", "11")
        wait()
        assertEquals(false, then(song("One", "11"), 200))
        // The same song with its cover come later is still the same song.
        assertEquals(false, then(song("One", "11").copy(artworkUrl = "https://a/b.jpg"), 30))
        assertEquals(true, then(song("Two", "22")))
    }

    @Test
    fun `it is over in the break after it, not at a gap in the stream's words`() = runTest {
        onAir.value = song("One")
        wait()
        assertEquals(false, then(null, SONG_ON_AIR_BREAK_MS / 1000 - 1))
        assertEquals(false, then(song("ONE"), 60))
        assertEquals(true, then(null, SONG_ON_AIR_BREAK_MS / 1000 + 1))
    }

    @Test
    fun `set while somebody talks it means the next song`() = runTest {
        wait()
        assertEquals(false, then(null, 600))
        assertEquals(false, then(song("One"), 180))
        assertEquals(true, then(song("Two")))
    }

    @Test
    fun `another station starts over with its own song`() = runTest {
        onAir.value = song("One")
        wait()
        assertEquals(false, then(song("Other", station = "ra.2"), 100))
        assertEquals(true, then(song("Third", station = "ra.2")))
    }
}
