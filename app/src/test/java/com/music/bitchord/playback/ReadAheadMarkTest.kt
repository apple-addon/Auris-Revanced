package com.music.bitchord.playback

import com.music.bitchord.data.Rescue
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class ReadAheadMarkTest {
    private val server = MockWebServer()

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    /** The mark [path] arrives with, through the same client chain read-ahead uses. */
    private fun markOn(path: String): String? {
        server.enqueue(MockResponse().setBody("x"))
        val client = Rescue.over(OkHttpClient.Builder().addInterceptor(ReadAheadMark).build())
        client.newCall(
            Request.Builder().url(server.url(path)).header("Range", "bytes=0-2097151").build(),
        ).execute().close()
        val seen = server.takeRequest()
        assertEquals("bytes=0-2097151", seen.getHeader("Range"))
        return seen.getHeader(ReadAheadMark.HEADER)
    }

    @Test
    fun `an addon song read ahead is marked`() {
        assertEquals("1", markOn("/a/token/media/1831237608?q=lossless&v=2"))
        assertEquals("1", markOn("/legacy/a/token/media/1831237608?q=lossless&v=2"))
    }

    @Test
    fun `other addresses are left alone`() {
        assertNull(markOn("/videoplayback?clen=1000"))
        assertNull(markOn("/media/song.flac"))
        assertNull(markOn("/a/token/stream/1831237608"))
    }
}
