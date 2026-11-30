package com.music.bitchord.playback.reference.paws

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PawsSinkModeTest {
    @Test
    fun `SINK_TAP is the only implemented sink mode`() {
        assertTrue(PawsSinkMode.SINK_TAP.isImplemented)
        PawsSinkMode.SINK_TAP.requireSupported()
        assertFalse(PawsSinkMode.SINK_DIRECT.isImplemented)
    }

    @Test
    fun `SINK_DIRECT fails explicitly as unsupported until Phase 2`() {
        try {
            PawsSinkMode.SINK_DIRECT.requireSupported()
            fail("SINK_DIRECT must fail explicitly")
        } catch (error: PawsReferenceException) {
            assertTrue(error.message!!.contains("SINK_DIRECT"))
            assertTrue(error.message!!.contains("unsupported"))
            assertTrue(error.message!!.contains("Phase 2"))
            assertTrue(error.message!!.contains("SINK_TAP"))
        }
    }
}
