package com.music.bitchord.data.canvas

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipWeightTest {
    private val master = """
        #EXTM3U
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=2138957,BANDWIDTH=2461482,CODECS="avc1.64001f",RESOLUTION=664x886
        light.m3u8
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=3929150,BANDWIDTH=4569327,CODECS="avc1.640028",RESOLUTION=1078x1438
        same-size.m3u8
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=9934669,BANDWIDTH=10932174,CODECS="avc1.640028",RESOLUTION=1080x1440
        best.m3u8
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=14186128,BANDWIDTH=15644373,CODECS="hvc1.2.20000000.H150.B0",RESOLUTION=1662x2216
        other.m3u8
    """.trimIndent()

    @Test
    fun `the best on a good line, the same size lighter on a slower one`() {
        assertEquals("best.m3u8", CanvasCache.listClipRendition(master, CanvasCache.PLAYER_CLIP_PX))
        assertEquals("same-size.m3u8", CanvasCache.listClipRendition(master, CanvasCache.PLAYER_CLIP_PX, 1))
        assertEquals("light.m3u8", CanvasCache.listClipRendition(master, CanvasCache.PLAYER_CLIP_PX, ClipWeight.LIGHTEST))
    }

    @Test
    fun `a card's clip has its own rule`() {
        assertEquals("light.m3u8", CanvasCache.listClipRendition(master, 900, 0))
    }

    @Test
    fun `what the line could not carry is remembered for a while, and forgotten with the line`() {
        ClipWeight.forget()
        assertEquals(0, ClipWeight.now(at = 0))
        assertEquals(1, ClipWeight.tooHeavy(0, at = 1_000))
        assertEquals(2, ClipWeight.tooHeavy(1, at = 2_000))
        assertEquals(2, ClipWeight.tooHeavy(2, at = 3_000))
        assertEquals(2, ClipWeight.now(at = 60_000))
        assertEquals(0, ClipWeight.now(at = 3_000 + 11 * 60_000))
        ClipWeight.tooHeavy(0, at = 5_000)
        ClipWeight.forget()
        assertEquals(0, ClipWeight.now(at = 6_000))
    }
}
