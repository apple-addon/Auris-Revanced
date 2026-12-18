package com.music.bitchord.playback

import com.music.bitchord.data.sources.SourceResolver
import com.music.bitchord.data.sources.StreamRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenditionTagHoldTest {
    private var tag = "lossless"
    private val hold = RenditionTagHold { tag }

    @Test
    fun `a track keeps the quality it opened as when the setting changes`() {
        assertEquals("lossless", hold.tagFor("src|1"))
        tag = "best"
        assertEquals("lossless", hold.tagFor("src|1"))
        assertEquals("lossless", hold.differing("src|1"))
        assertEquals("best", hold.tagFor("src|2"))
        assertNull(hold.differing("src|2"))
    }

    @Test
    fun `release frees only tracks that are not open and no longer match`() {
        hold.tagFor("playing")
        hold.tagFor("heard")
        tag = "low"
        hold.tagFor("new")
        assertEquals(setOf("heard"), hold.release(setOf("playing")))
        assertEquals("low", hold.tagFor("heard"))
        assertEquals("lossless", hold.of("playing"))
        assertEquals("low", hold.of("new"))
    }

    @Test
    fun `stream requests all have distinct rendition tags`() {
        assertEquals("atmos", StreamRequest.Atmos.renditionTag)
        assertEquals("lossless", StreamRequest.Lossless.renditionTag)
        assertEquals("hires", StreamRequest.HiRes.renditionTag)
        assertEquals("best", StreamRequest.Best.renditionTag)
        assertEquals("low", StreamRequest.Capped(64).renditionTag)
    }

    @Test
    fun `explicit rendition tags resolve back to stream requests`() {
        assertEquals(StreamRequest.Atmos, SourceResolver.renditionRequest("atmos"))
        assertEquals(StreamRequest.Lossless, SourceResolver.renditionRequest("lossless"))
        assertEquals(StreamRequest.HiRes, SourceResolver.renditionRequest("hires"))
        assertEquals(StreamRequest.Best, SourceResolver.renditionRequest("best"))
        assertEquals(StreamRequest.Capped(64), SourceResolver.renditionRequest("low"))
        assertNull(SourceResolver.renditionRequest("anything-else"))
    }

    @Test
    fun `lossless keeps the historical plain cache key while other tiers separate`() {
        assertNull(sourceRenditionCacheTag(qTag = null, uriRend = null, heldTag = "lossless"))
        assertEquals("best", sourceRenditionCacheTag(qTag = null, uriRend = null, heldTag = "best"))
        assertEquals("low", sourceRenditionCacheTag(qTag = null, uriRend = null, heldTag = "low"))
        assertEquals("atmos", sourceRenditionCacheTag(qTag = null, uriRend = null, heldTag = "atmos"))
        assertEquals("hires", sourceRenditionCacheTag(qTag = null, uriRend = "hires", heldTag = "lossless"))
        assertEquals("hifi", sourceRenditionCacheTag(qTag = "hifi", uriRend = "atmos", heldTag = "lossless"))
        assertTrue(
            sourceRenditionCacheTag(null, null, "low") !=
                sourceRenditionCacheTag(null, null, "lossless"),
        )
    }
}
