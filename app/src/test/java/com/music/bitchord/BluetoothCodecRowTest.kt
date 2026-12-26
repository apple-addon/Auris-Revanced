package com.music.bitchord

import com.music.bitchord.playback.audio.bluetooth.BluetoothTelemetry
import com.music.bitchord.ui.audiophile.codecIsHeavy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothCodecRowTest {
    private fun lhdc(rate: Int, known: Boolean = true) =
        BluetoothTelemetry(isConnected = true, codecName = "LHDC V3", sampleRateHz = rate, bitDepth = 24, isAuthoritative = known)

    @Test
    fun `only a codec known to run above 48 kHz gets the hint`() {
        assertTrue(codecIsHeavy(lhdc(96_000)))
        assertFalse(codecIsHeavy(lhdc(48_000)))
        assertFalse(codecIsHeavy(lhdc(96_000, known = false)))
        assertFalse(codecIsHeavy(null))
    }
}
