package com.music.bitchord.playback.usb

import org.junit.Assert.assertEquals
import org.junit.Test

/** The software volume must only ever turn a sample down, whatever its sign or depth. */
class PcmVolumeScalingTest {
    private fun scaled(sample: Int, bytes: Int, encoding: Int, gain: Float): Int {
        val data = ByteArray(bytes) { (sample shr (8 * it)).toByte() }
        ExclusiveUsbOutput.scalePcmBytes(data, encoding, gain)
        val raw = data.foldIndexed(0) { i, acc, b -> acc or ((b.toInt() and 0xFF) shl (8 * i)) }
        val unused = 32 - 8 * bytes
        return (raw shl unused) shr unused
    }

    @Test
    fun `half gain halves positive and negative samples at every depth`() {
        for ((bytes, encoding) in listOf(
            2 to ExclusiveUsbOutput.RAW_PCM16,
            3 to ExclusiveUsbOutput.RAW_PCM24,
            4 to ExclusiveUsbOutput.RAW_PCM32,
        )) {
            val full = if (bytes == 4) Int.MAX_VALUE else (1 shl (8 * bytes - 1)) - 1
            for (sample in listOf(0, 2, -2, 1000, -1000, full - 1, -full + 1)) {
                assertEquals("$bytes bytes, $sample", sample / 2.0, scaled(sample, bytes, encoding, 0.5f).toDouble(), 1.0)
            }
        }
    }
}
