package com.music.bitchord.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioOutputStatusTest {
    @Test
    fun `exclusive usb label reports the actual wire depth`() {
        val snapshot = AudioOutputStatus.Snapshot(
            exclusiveUsbActive = true,
            exclusiveUsbDetail = "24-bit / 44100 Hz via usbdevfs, AudioFlinger not in the path",
            actualEncoding = android.media.AudioFormat.ENCODING_PCM_16BIT,
        )
        assertEquals("24-bit PCM", AudioOutputStatus.encodingLabel(snapshot))
    }
}
