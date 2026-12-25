package com.music.bitchord

import com.music.bitchord.data.apple.AppleItem
import com.music.bitchord.data.apple.song
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Abbey Road (Documentary)", the eighteenth row of the album: a video, not a song. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class AlbumVideoRowTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
    private fun row(more: String) =
        json.decodeFromString<AppleItem>("""{"id":"1441164605","title":"Abbey Road (Documentary)","artist":"The Beatles","playable":true$more}""").song("c")

    @Test
    fun `a video among the songs never enters the queue`() {
        val video = row(""","video":true""")
        assertTrue(video.musicVideo)
        assertFalse(video.queueable)
        assertEquals("src:c::1441164605", video.videoId)
    }

    @Test
    fun `a song does, unless Apple greys it out`() {
        assertTrue(row("").queueable)
        assertFalse(row("").copy(unavailable = true).queueable)
    }
}
