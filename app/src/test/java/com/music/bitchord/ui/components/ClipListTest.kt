package com.music.bitchord.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shape of Apple's list of a clip (30 Dec 2026), cut to one of each kind. */
class ClipListTest {
    private val apple = """
        #EXTM3U
        #EXT-X-VERSION:7
        #EXT-X-SESSION-DATA:DATA-ID="com.apple.hls.title",VALUE="The Morning Show",LANGUAGE="en-GB"
        #EXT-X-CONTENT-STEERING:PATHWAY-ID="fa",SERVER-URI="data:application/vnd.apple.steering-list;base64,e30="
        #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="subs-fa",LANGUAGE="ar",NAME="ar",PATHWAY-ID="fa",URI="https://fa/s.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="stereo-fa",LANGUAGE="en",NAME="English",PATHWAY-ID="fa",URI="https://fa/a.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="stereo-ap",LANGUAGE="en",NAME="English",PATHWAY-ID="ap",URI="https://ap/a.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=360777,VIDEO-RANGE=SDR,CODECS="avc1.64001f,mp4a.40.2",AUDIO="stereo-fa",RESOLUTION=310x414,PATHWAY-ID="fa"
        https://fa/small.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=360777,VIDEO-RANGE=SDR,CODECS="avc1.64001f,mp4a.40.2",AUDIO="stereo-ap",RESOLUTION=310x414,PATHWAY-ID="ap"
        https://ap/small.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=4998851,VIDEO-RANGE=SDR,CODECS="avc1.640028,mp4a.40.2",AUDIO="stereo-fa",RESOLUTION=1080x1440,PATHWAY-ID="fa"
        https://fa/large.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2924596,VIDEO-RANGE=PQ,CODECS="dvh1.05.01,mp4a.40.2",AUDIO="stereo-fa",RESOLUTION=1080x1440,PATHWAY-ID="fa"
        https://fa/dolby.m3u8
        #EXT-X-I-FRAME-STREAM-INF:BANDWIDTH=36077,CODECS="avc1.64001f",RESOLUTION=310x414,URI="https://fa/i.m3u8",PATHWAY-ID="fa"
    """.trimIndent()

    @Test
    fun `one network is left, whole, and nothing speaks of another`() {
        val read = oneNetwork(apple)
        assertFalse("PATHWAY" in read)
        assertFalse("STEERING" in read)
        assertFalse("https://ap/" in read)
        assertEquals(listOf("https://fa/small.m3u8", "https://fa/large.m3u8"), read.lines().filter { it.startsWith("https") })
        // Its sound stays, for the button that turns it on.
        assertTrue("https://fa/a.m3u8" in read)
        assertTrue(read.startsWith("#EXTM3U\n"))
    }

    @Test
    fun `without a picture every phone shows, what there is stays`() {
        val read = oneNetwork(apple.replace("avc1.64001f", "hvc1.2.20000000.L123.B0").replace("avc1.640028", "hvc1.2.20000000.L123.B0"))
        assertEquals(3, read.lines().count { it.startsWith("https") })
    }

    @Test
    fun `any other list is not touched`() {
        val plain = apple.replace(Regex(""",?PATHWAY-ID="[^"]*""""), "")
        assertEquals(plain, oneNetwork(plain))
    }
}
