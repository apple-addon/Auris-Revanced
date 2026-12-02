package com.music.bitchord.playback.reference.paws

import org.junit.Assert.assertEquals
import org.junit.Test

class PawsDspMessagesTest {
    @Test
    fun `band structure has exact header and twenty byte records`() {
        val bands = listOf(
            PawsEqBand(31, -1.5f, 0.7f, enabled = true),
            PawsEqBand(16_000, 2f, 1.2f, enabled = false, parametric = true),
        )
        val buffer = PawsDspMessages.eqStructure(42, bands)
        buffer.position(0)
        assertEquals(42, buffer.int)
        assertEquals(0, buffer.int)
        assertEquals(0, buffer.int)
        assertEquals(0, buffer.int)
        assertEquals(PawsAbi.PA_PLUGIN_MSG_TAG, buffer.int)
        assertEquals(0x14, buffer.int)
        assertEquals(0, buffer.int)
        assertEquals(48, buffer.int)
        assertEquals(3, buffer.int) // dsp_border_gain bit0 + parametric bit1
        assertEquals(2, buffer.int)
        assertEquals(0, buffer.int)
        assertEquals(31, buffer.int)
        assertEquals(0.7f, buffer.float, 0f)
        assertEquals(1, buffer.get().toInt())
        assertEquals(0, buffer.get().toInt()) // channels: linked/both, not 3
        assertEquals(0, buffer.get().toInt())
        assertEquals(0, buffer.get().toInt())
        assertEquals(0, buffer.int)
        assertEquals(0, buffer.int)
        assertEquals(16_000, buffer.int)
        assertEquals(1.2f, buffer.float, 0f)
        assertEquals(0, buffer.get().toInt())
        assertEquals(0, buffer.get().toInt())
        assertEquals(0, buffer.get().toInt())
        assertEquals(0, buffer.get().toInt())
        assertEquals(1, buffer.int)
        assertEquals(0, buffer.remaining())
    }

    @Test
    fun `band pass shape clamps to the last native filter type`() {
        val buffer = PawsDspMessages.eqStructure(42, listOf(PawsEqBand(1_000, 3f, 1f, type = 6)))
        buffer.position(40)
        assertEquals(5, buffer.int)
    }

    @Test
    fun `gain pairs carry index and raw float bits`() {
        val bands = listOf(PawsEqBand(31, -1.5f), PawsEqBand(16_000, 2f))
        val message = PawsDspMessages.eqGains(42, bands)
        assertEquals(42, message[0])
        assertEquals(PawsAbi.PA_PLUGIN_MSG_TAG, message[4])
        assertEquals(0x15, message[5])
        // Vendor qq0.y: msg[7] = payloadInts * 4, payload includes the count.
        assertEquals(20, message[7])
        assertEquals(13, message.size)
        assertEquals(2, message[8])
        assertEquals(0, message[9])
        // Native 0x15 gain unit is 12.5 dB (device-calibrated), not Band.y's
        // 15 dB display divisor: +6 dB must arrive as +6.0 dB, not +5.0.
        assertEquals((-1.5f / 12.5f).toRawBits(), message[10])
        assertEquals(1, message[11])
        assertEquals((2f / 12.5f).toRawBits(), message[12])
    }
}
