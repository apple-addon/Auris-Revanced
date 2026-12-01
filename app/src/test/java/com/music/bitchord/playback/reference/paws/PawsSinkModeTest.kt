package com.music.bitchord.playback.reference.paws

import org.junit.Assert.assertTrue
import org.junit.Test

class PawsSinkModeTest {
    @Test
    fun `both sink modes are explicit and supported`() {
        assertTrue(PawsSinkMode.SINK_TAP.isImplemented)
        PawsSinkMode.SINK_TAP.requireSupported()
        assertTrue(PawsSinkMode.SINK_DIRECT.isImplemented)
        PawsSinkMode.SINK_DIRECT.requireSupported()
    }
}
