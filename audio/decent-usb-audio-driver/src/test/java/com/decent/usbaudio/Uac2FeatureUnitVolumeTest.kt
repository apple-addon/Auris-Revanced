package com.decent.usbaudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Uac2FeatureUnitVolumeTest {

    private fun descriptor(vararg bytes: Int): ByteArray = bytes.map { it.toByte() }.toByteArray()

    /** AudioControl interface + Feature Unit id=2 fed by Output Terminal (speaker). */
    private fun dacDescriptors(): ByteArray = descriptor(9, 0x04, 0, 0, 1, 1, 1, 0, 0) +
        descriptor(6, 0x24, 0x06, 2, 1, 1, 0) +          // FEATURE_UNIT id=2
        descriptor(9, 0x24, 0x03, 1, 0x01, 0x03, 0, 2, 0) // OUTPUT_TERMINAL speaker ← FU 2

    /**
     * Fake control port emulating a DAC Feature Unit. [uac2Range] null →
     * GET_RANGE unsupported, falls back to UAC1 MIN/MAX/RES.
     */
    private class FakeDac(
        var currentRaw: Int = -2560, // -10 dB
        val uac2Range: Triple<Int, Int, Int>? = Triple(-12800, 0, 128),
        var writable: Boolean = true,
    ) : ControlTransferPort {
        val setCurValues = mutableListOf<Pair<Int, Int>>() // (channel, raw)
        var lastWrittenRaw = 0

        override fun controlTransfer(
            requestType: Int, request: Int, value: Int, index: Int,
            buffer: ByteArray, timeoutMs: Int,
        ): Int {
            val channel = value and 0xFF
            return when {
                // GET_CUR volume (UAC2 0x01, UAC1 0x81)
                requestType == 0xA1 && (request == 0x01 || request == 0x81) && (value and 0xFF00) == 0x0200 -> {
                    val raw = if (writable) lastWrittenRaw.takeIf { it != 0 } ?: currentRaw else currentRaw
                    buffer[0] = (raw and 0xFF).toByte()
                    buffer[1] = ((raw shr 8) and 0xFF).toByte()
                    2
                }
                // SET_CUR volume
                requestType == 0x21 && request == 0x01 && (value and 0xFF00) == 0x0200 -> {
                    if (!writable) return -1
                    val raw = buffer[0].toInt() and 0xFF or ((buffer[1].toInt() and 0xFF) shl 8)
                    val signed = raw.toShort().toInt()
                    setCurValues += channel to signed
                    lastWrittenRaw = signed
                    2
                }
                // UAC2 GET_RANGE
                requestType == 0xA1 && request == 0x02 && (value and 0xFF00) == 0x0200 -> {
                    val r = uac2Range ?: return -1
                    buffer[0] = 1; buffer[1] = 0
                    fun put16(off: Int, v: Int) {
                        buffer[off] = (v and 0xFF).toByte()
                        buffer[off + 1] = ((v shr 8) and 0xFF).toByte()
                    }
                    put16(2, r.first); put16(4, r.second); put16(6, r.third)
                    8
                }
                // UAC1 GET_MIN / GET_MAX / GET_RES
                requestType == 0xA1 && (value and 0xFF00) == 0x0200 && request == 0x82 -> {
                    buffer[0] = 0x00; buffer[1] = 0xC0.toByte() // -16384
                    2
                }
                requestType == 0xA1 && (value and 0xFF00) == 0x0200 && request == 0x83 -> {
                    buffer[0] = 0; buffer[1] = 0
                    2
                }
                requestType == 0xA1 && (value and 0xFF00) == 0x0200 && request == 0x84 -> {
                    buffer[0] = 0; buffer[1] = 1 // res 256 = 1 dB
                    2
                }
                else -> -1
            }
        }
    }

    @Test
    fun `attach discovers playback feature unit via GET_RANGE`() {
        val dac = FakeDac()
        val volume = Uac2FeatureUnitVolume(dac)
        assertTrue(volume.attach(dacDescriptors()))
        assertTrue(volume.available)
        assertEquals(2, volume.featureUnitId)
        assertEquals(intArrayOf(0).toList(), volume.channels.toList())
        assertEquals(-12800, volume.range.minRaw)
        assertEquals(0, volume.range.maxRaw)
        assertEquals(128, volume.range.resRaw)
    }

    @Test
    fun `falls back to UAC1 GET_MIN MAX RES when GET_RANGE unsupported`() {
        val dac = FakeDac(uac2Range = null)
        val volume = Uac2FeatureUnitVolume(dac)
        assertTrue(volume.attach(dacDescriptors()))
        assertEquals(-16384, volume.range.minRaw)
        assertEquals(0, volume.range.maxRaw)
        assertEquals(256, volume.range.resRaw)
    }

    @Test
    fun `non-writable control fails closed`() {
        val dac = FakeDac(writable = false)
        val volume = Uac2FeatureUnitVolume(dac)
        assertFalse(volume.attach(dacDescriptors()))
        assertFalse(volume.available)
    }

    @Test
    fun `offset preserves the DAC's own level as the base`() {
        val dac = FakeDac(currentRaw = -2560) // DAC's own knob: -10 dB
        val volume = Uac2FeatureUnitVolume(dac)
        assertTrue(volume.attach(dacDescriptors()))
        assertEquals(-10.0, volume.originalDb())
        // Slider at -6 dB offset → DAC gets -16 dB absolute, aligned to 0.5 dB.
        assertTrue(volume.setOffsetDb(-6.0))
        assertEquals(-4096, dac.setCurValues.last().second) // -16.0 dB
    }

    @Test
    fun `restoreOriginals puts the listener's own level back`() {
        val dac = FakeDac(currentRaw = -2560)
        val volume = Uac2FeatureUnitVolume(dac)
        assertTrue(volume.attach(dacDescriptors()))
        assertTrue(volume.setOffsetDb(-6.0))
        assertTrue(volume.restoreOriginals())
        assertEquals(-2560, dac.setCurValues.last().second)
    }

    @Test
    fun `encodedDb aligns to the DAC resolution and clamps`() {
        assertEquals(-4096, Uac2FeatureUnitVolume.encodedDb(-16.0, -12800, 0, 128))
        assertEquals(-12800, Uac2FeatureUnitVolume.encodedDb(-100.0, -12800, 0, 128))
        assertEquals(0, Uac2FeatureUnitVolume.encodedDb(3.0, -12800, 0, 128))
        // -10.3 dB aligns to the nearest 0.5 dB step from min: -10.5 dB.
        assertEquals(-2688, Uac2FeatureUnitVolume.encodedDb(-10.3, -12800, 0, 128))
    }
}
