package com.music.bitchord.data.apple

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoCapabilitiesTest {
    @Test
    fun `pictures need hardware, Dolby sound does not`() {
        assertEquals(false, VideoCapabilities.counts("video/hevc", hardware = false))
        assertEquals(true, VideoCapabilities.counts("video/hevc", hardware = true))
        assertEquals(true, VideoCapabilities.counts("audio/eac3-joc", hardware = false))
        assertEquals(true, VideoCapabilities.counts("audio/ac3", hardware = false))
    }
}
