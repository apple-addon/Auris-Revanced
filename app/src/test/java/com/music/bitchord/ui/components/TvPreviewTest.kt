package com.music.bitchord.ui.components

import com.music.bitchord.ui.components.TvPreviewState.Companion.mayPlay
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvPreviewTest {
    @Test
    fun `a clip plays only where its title stands, in front and seen enough`() {
        assertTrue(mayPlay(front = true, seen = 0.4f, stands = true, ended = false, covered = false))
        assertFalse("too little of it is seen", mayPlay(true, 0.39f, true, false, false))
        assertFalse("another page or app is in front", mayPlay(false, 1f, true, false, false))
        assertFalse("its page turns", mayPlay(true, 1f, false, false, false))
        assertFalse("it ran to its end", mayPlay(true, 1f, true, true, false))
        assertFalse("a menu or a film lies over it", mayPlay(true, 1f, true, false, true))
    }

    @Test
    fun `the clips' addresses are read, and an addon without them is as before`() {
        val json = Json { ignoreUnknownKeys = true }
        val with = json.decodeFromString(
            com.music.bitchord.data.apple.AppleTvPlusItem.serializer(),
            """{"id":"umc.cmc.1","previewTallURL":"https://play.itunes.apple.com/t.m3u8","previewWideURL":"https://play.itunes.apple.com/w.m3u8"}""",
        )
        assertEquals("https://play.itunes.apple.com/t.m3u8", with.previewTallURL)
        assertNull(json.decodeFromString(com.music.bitchord.data.apple.AppleTvPlusItem.serializer(), """{"id":"umc.cmc.1"}""").previewTallURL)
        val page = json.decodeFromString(com.music.bitchord.data.apple.AppleTvMovieDetail.serializer(), """{"id":"umc.cmc.1","previewWideURL":"w"}""")
        assertEquals("w", page.previewWideURL)
    }
}
