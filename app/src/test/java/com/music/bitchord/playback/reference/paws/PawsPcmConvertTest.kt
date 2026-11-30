package com.music.bitchord.playback.reference.paws

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.ByteOrder

class PawsPcmConvertTest {
    @Test
    fun `float to S32 saturates at full scale and maps NaN to zero`() {
        assertEquals(0, PawsPcmConvert.floatToS32(0f))
        assertEquals(Int.MAX_VALUE, PawsPcmConvert.floatToS32(1f))
        assertEquals(Int.MIN_VALUE, PawsPcmConvert.floatToS32(-1f))
        assertEquals(Int.MAX_VALUE, PawsPcmConvert.floatToS32(2.5f)) // clamped, not wrapped
        assertEquals(1 shl 30, PawsPcmConvert.floatToS32(0.5f))
        assertEquals(0, PawsPcmConvert.floatToS32(Float.NaN))
    }

    @Test
    fun `S32 to float round trips into the normalized range`() {
        assertEquals(0f, PawsPcmConvert.s32ToFloat(0), 0f)
        // Int.MAX_VALUE rounds to 2^31f as a float, so the ratio lands exactly on 1.0f.
        assertTrue(PawsPcmConvert.s32ToFloat(Int.MAX_VALUE) <= 1f)
        assertTrue(PawsPcmConvert.s32ToFloat(Int.MAX_VALUE) > 0.9999999f)
        assertEquals(-1f, PawsPcmConvert.s32ToFloat(Int.MIN_VALUE), 0f)
        val samples = floatArrayOf(-1f, -0.5f, 0f, 0.25f, 0.9999f, 1f)
        for (value in samples) {
            val roundTrip = PawsPcmConvert.s32ToFloat(PawsPcmConvert.floatToS32(value))
            assertTrue("round trip of $value", kotlin.math.abs(roundTrip - value.coerceIn(-1f, 1f)) < 1e-7f)
        }
    }

    @Test
    fun `Float32 encode and decode are bit-exact`() {
        val samples = floatArrayOf(0f, 0.5f, -0.5f, 1f, -1f, 1.234e-3f)
        val buffer = PawsPcmConvert.directBuffer(64)
        PawsPcmConvert.encodeFloats(samples, 0, samples.size, PawsAbi.PCM_FLOAT32, buffer)
        assertEquals(samples.size * 4, buffer.position())
        buffer.flip()
        val out = FloatArray(samples.size)
        assertEquals(samples.size, PawsPcmConvert.decodeToFloats(buffer, samples.size * 4, PawsAbi.PCM_FLOAT32, out, 0))
        assertTrue(samples.contentEquals(out))
    }

    @Test
    fun `S32 encode and decode round trip through the pipe format`() {
        val samples = floatArrayOf(0f, 0.5f, -0.5f, 1f, -1f, 0.123f)
        val buffer = PawsPcmConvert.directBuffer(64)
        PawsPcmConvert.encodeFloats(samples, 0, samples.size, PawsAbi.PCM_S32, buffer)
        assertEquals(samples.size * 4, buffer.position())
        buffer.flip()
        val out = FloatArray(samples.size)
        assertEquals(samples.size, PawsPcmConvert.decodeToFloats(buffer, samples.size * 4, PawsAbi.PCM_S32, out, 0))
        samples.forEachIndexed { index, value ->
            assertTrue(kotlin.math.abs(out[index] - value.coerceIn(-1f, 1f)) < 1e-7f)
        }
    }

    @Test
    fun `unsupported formats fail explicit in encode and decode`() {
        val buffer = PawsPcmConvert.directBuffer(64)
        for (format in listOf(PawsAbi.PCM_FLOAT64, PawsAbi.PCM_S24_PACKED, 999)) {
            try {
                PawsPcmConvert.encodeFloats(floatArrayOf(0f), 0, 1, format, buffer)
                fail("encode of format $format must fail")
            } catch (_: PawsReferenceException) {
            }
            try {
                PawsPcmConvert.decodeToFloats(buffer, 4, format, FloatArray(1), 0)
                fail("decode of format $format must fail")
            } catch (_: PawsReferenceException) {
            }
        }
    }

    @Test
    fun `direct buffers are little endian`() {
        val buffer = PawsPcmConvert.directBuffer(16)
        assertEquals(ByteOrder.LITTLE_ENDIAN, buffer.order())
        assertTrue(buffer.isDirect)
    }
}
