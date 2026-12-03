package com.music.bitchord.playback.dsd

import com.music.bitchord.playback.audio.drivers.DsdOutputMode
import com.music.bitchord.playback.audio.drivers.DsdPackingMode
import com.music.bitchord.playback.audio.drivers.withPacking
import com.music.bitchord.playback.decoder.SacdIsoExtractor
import org.junit.Assert.assertEquals
import org.junit.Test

class SacdTransportSelectionTest {
    @Test
    fun `exclusive raw request selects the exact requested wire transport`() {
        assertEquals(SacdIsoExtractor.Transport.PCM, sacdTransportFor(DsdOutputMode.PCM, true))
        assertEquals(SacdIsoExtractor.Transport.DOP, sacdTransportFor(DsdOutputMode.DOP, true))
        assertEquals(SacdIsoExtractor.Transport.RAW_UAC2, sacdTransportFor(DsdOutputMode.NATIVE_RAW, true))
    }

    @Test
    fun `non exclusive output always falls back to PCM`() {
        DsdOutputMode.entries.forEach { mode ->
            assertEquals(SacdIsoExtractor.Transport.PCM, sacdTransportFor(mode, false))
        }
    }

    @Test
    fun `DoP only overrides Native Raw without touching the other modes`() {
        assertEquals(
            DsdOutputMode.DOP,
            DsdOutputMode.NATIVE_RAW.withPacking(DsdPackingMode.DOP_ONLY),
        )
        assertEquals(
            DsdOutputMode.NATIVE_RAW,
            DsdOutputMode.NATIVE_RAW.withPacking(DsdPackingMode.U32_LE),
        )
        assertEquals(DsdOutputMode.DOP, DsdOutputMode.DOP.withPacking(DsdPackingMode.DOP_ONLY))
        assertEquals(DsdOutputMode.PCM, DsdOutputMode.PCM.withPacking(DsdPackingMode.U32_BE))
    }
}
