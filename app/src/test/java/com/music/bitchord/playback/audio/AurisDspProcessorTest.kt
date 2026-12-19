package com.music.bitchord.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class AurisDspProcessorTest {
    @Test
    fun `stereo expand zero is identity and one is double width`() {
        assertEquals(1.0, engineStereoWidth(0f), 1e-9)
        assertEquals(1.5, engineStereoWidth(0.5f), 1e-9)
        assertEquals(2.0, engineStereoWidth(1f), 1e-9)
        assertEquals(1.0, engineStereoWidth(-1f), 1e-9)
        assertEquals(2.0, engineStereoWidth(2f), 1e-9)
    }
}
