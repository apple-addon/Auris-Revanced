package com.music.bitchord

import com.music.bitchord.data.discord.DiscordRPC
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.presence.PlayLedger
import com.music.bitchord.data.presence.PresenceSong
import com.music.bitchord.data.presence.songId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Robolectric for the real org.json. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PlayLedgerTest {
    private var next = 0
    private val ledger = PlayLedger { "p${++next}" }

    private fun at(second: Int, song: String, playing: Boolean = true, again: Boolean = false, position: Int = second) =
        ledger.update(
            key = song, song = PresenceSong(song, "T$song", "A"), positionMs = position * 1000L, durationMs = 200_000,
            playing = playing, audio = null, speed = 1f, again = again, now = second * 1000L, wall = 1_000_000L + second * 1000L,
        )

    @Test
    fun `pauses and seeks add nothing to the time heard`() {
        assertTrue(at(0, "a"))
        assertFalse(at(5, "a"))
        assertTrue(at(8, "a", playing = false))
        assertTrue(at(500, "a"))
        at(504, "a", position = 190)
        val now = ledger.report(504_000L, 1_504_000L).getJSONObject("now")
        assertEquals(12.0, now.getDouble("heard"), 0.01)
        assertEquals(190.0, now.getDouble("position"), 0.01)
        assertEquals(504.0, now.getDouble("age"), 0.01)
    }

    @Test
    fun `a skipped-past song is not a play and a finished one waits until delivered`() {
        at(0, "a"); at(6, "a"); at(10, "b"); at(12, "c")
        val report = ledger.report(12_000L, 1_012_000L)
        assertEquals("playing", report.getString("state"))
        assertEquals(1, report.getJSONArray("done").length())
        val done = report.getJSONArray("done").getJSONObject(0)
        assertEquals("a", done.getString("song_id"))
        assertEquals(10.0, done.getDouble("heard"), 0.01)
        assertEquals(12.0, done.getDouble("age"), 0.01)

        val later = PlayLedger { "x" }.apply { restore(ledger.save()) }
        assertEquals(1, later.finishedCount)
        later.delivered(1)
        assertEquals("stopped", later.report(0L, 0L).getString("state"))
        assertEquals(0, later.finishedCount)
    }

    @Test
    fun `repeat-one counts again but a doubled callback does not`() {
        at(0, "a"); at(6, "a")
        assertTrue(at(7, "a", again = true))
        assertFalse(at(7, "a", again = true))
        assertEquals(1, ledger.finishedCount)
        assertTrue(ledger.stop(20_000L))
        assertFalse(ledger.stop(21_000L))
        assertEquals(2, ledger.finishedCount)
    }

    @Test
    fun `song ids and Discord links follow the source`() {
        assertEquals("1440857781", songId("src:cfg::1440857781") { it == "cfg" })
        assertEquals("src.99", songId("src:other::99") { it == "cfg" })
        assertEquals("yt.dQw4w9WgXcQ", songId("dQw4w9WgXcQ") { false })
        val song = Song(videoId = "dQw4w9WgXcQ", title = "T", artist = "A", thumbnailUrl = null)
        assertEquals("https://music.youtube.com/watch?v=dQw4w9WgXcQ", DiscordRPC.watchUrl(song))
        assertEquals("Listen on YouTube Music", DiscordRPC.defaultButton1(song))
        // A source without its own page opens ours, never a dead YouTube link.
        assertEquals(DiscordRPC.PROJECT_URL, DiscordRPC.watchUrl(song.copy(videoId = "src:x::9")))
        assertEquals("Listen on Appix", DiscordRPC.defaultButton1(song.copy(videoId = "src:x::9")))
    }
}
