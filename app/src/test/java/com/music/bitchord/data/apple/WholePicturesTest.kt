package com.music.bitchord.data.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class WholePicturesTest {
    private val host = "https://is1-ssl.mzstatic.com/image/thumb/Music1/v4/44/4d/d2/x/cover.jpg"

    @Test
    fun `an address without its kind gets one`() {
        assertEquals("{\"a\":\"$host/900x900bb.jpg\",\"b\":\"$host/900x900mv.jpg\"}", withWholePictures("{\"a\":\"$host/900x900bb.{f}\",\"b\":\"$host/900x900mv.{f}\"}"))
    }

    @Test
    fun `a template stays one, and an ordinary answer is not touched`() {
        val template = "$host/{w}x{h}bb.{f}"
        assertEquals(template, withWholePictures(template))
        val plain = "$host/600x600bb.jpg"
        assertSame(plain, withWholePictures(plain))
    }
}
