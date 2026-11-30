package com.music.bitchord.playback.reference.paws

import org.junit.Assert.assertEquals
import org.junit.Test

class PawsErrorTableTest {
    @Test
    fun `error texts are exact for every documented code`() {
        assertEquals("PAWS native error -1: generic failure", PawsErrorTable.text(-1))
        assertEquals("PAWS native error -2: null buffer or no data", PawsErrorTable.text(-2))
        assertEquals(
            "PAWS native error -6: output copy failed or not a whole frame",
            PawsErrorTable.text(-6),
        )
        assertEquals("PAWS offline error -30: invalid or truncated WAV", PawsErrorTable.text(-30))
        assertEquals("PAWS offline error -31: WAV does not match render config", PawsErrorTable.text(-31))
        assertEquals("PAWS offline error -40: output stalled; xrun limit exceeded", PawsErrorTable.text(-40))
        assertEquals("PAWS offline error -50: stale generation fenced out", PawsErrorTable.text(-50))
    }

    @Test
    fun `known codes are exactly the seven documented values`() {
        assertEquals(setOf(-1, -2, -6, -30, -31, -40, -50), PawsErrorTable.KNOWN_CODES)
        assertEquals(-1, PawsErrorTable.ERR_NATIVE_GENERIC)
        assertEquals(-2, PawsErrorTable.ERR_NO_BUFFER_OR_DATA)
        assertEquals(-6, PawsErrorTable.ERR_OUTPUT_COPY_OR_FRAME)
        assertEquals(-30, PawsErrorTable.ERR_WAV_INVALID)
        assertEquals(-31, PawsErrorTable.ERR_CONFIG_MISMATCH)
        assertEquals(-40, PawsErrorTable.ERR_OUTPUT_STALL)
        assertEquals(-50, PawsErrorTable.ERR_GENERATION_FENCED)
    }

    @Test
    fun `zero is OK and unknown codes get an explicit fallback`() {
        assertEquals("OK", PawsErrorTable.text(0))
        assertEquals("PAWS unknown error -99", PawsErrorTable.text(-99))
        assertEquals("PAWS unknown error 7", PawsErrorTable.text(7))
    }
}
