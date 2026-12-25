package com.music.bitchord

import com.music.bitchord.data.Http
import com.music.bitchord.data.OwnNames
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A Chromecast is the phone that sent it, not a device of its own. */
class CastDeviceTest {
    private val before = Http.deviceNumber

    @After
    fun back() {
        Http.deviceNumber = before
    }

    @Test
    fun `our address carries the phone's number`() {
        Http.deviceNumber = "ab12"
        assertTrue(OwnNames.has("music.alac.in"))
        val url = Http.onBehalf("https://music.alac.in/a/t/media/7?q=lossless&v=2").toHttpUrl()
        assertEquals("ab12", url.queryParameter("device"))
        assertEquals("lossless", url.queryParameter("q"))
    }

    @Test
    fun `nobody else is told it`() {
        Http.deviceNumber = "ab12"
        val other = "https://rr3---sn.googlevideo.com/videoplayback?id=1"
        assertEquals(other, Http.onBehalf(other))
        Http.deviceNumber = null
        assertEquals("https://music.alac.in/a/t/media/7", Http.onBehalf("https://music.alac.in/a/t/media/7"))
    }
}
