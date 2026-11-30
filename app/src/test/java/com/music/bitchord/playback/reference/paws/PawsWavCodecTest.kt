package com.music.bitchord.playback.reference.paws

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class PawsWavCodecTest {
    @Test
    fun `encode produces canonical deterministic bytes`() {
        val data = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val first = PawsWavCodec.encode(44_100, 2, PawsAbi.PCM_S16, data)
        val second = PawsWavCodec.encode(44_100, 2, PawsAbi.PCM_S16, data)
        assertArrayEquals(first, second)
        assertEquals(44 + data.size, first.size)
        val h = ByteBuffer.wrap(first).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46464952, h.getInt(0)) // RIFF
        assertEquals(36 + data.size, h.getInt(4))
        assertEquals(0x45564157, h.getInt(8)) // WAVE
        assertEquals(0x20746D66, h.getInt(12)) // "fmt "
        assertEquals(16, h.getInt(16))
        assertEquals(1, h.getShort(20).toInt()) // PCM tag
        assertEquals(2, h.getShort(22).toInt())
        assertEquals(44_100, h.getInt(24))
        assertEquals(44_100 * 4, h.getInt(28))
        assertEquals(4, h.getShort(32).toInt())
        assertEquals(16, h.getShort(34).toInt())
        assertEquals(0x61746164, h.getInt(36)) // "data"
        assertEquals(data.size, h.getInt(40))
        assertArrayEquals(data, first.copyOfRange(44, first.size))
    }

    @Test
    fun `float32 uses the IEEE float tag`() {
        val wav = PawsWavCodec.encode(48_000, 1, PawsAbi.PCM_FLOAT32, ByteArray(8))
        val h = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(3, h.getShort(20).toInt())
        assertEquals(32, h.getShort(34).toInt())
    }

    @Test
    fun `round trip preserves fields and data for all four formats`() {
        val formats = listOf(PawsAbi.PCM_S16, PawsAbi.PCM_S24_PACKED, PawsAbi.PCM_S32, PawsAbi.PCM_FLOAT32)
        for (format in formats) {
            val frameBytes = PawsWavCodec.frameBytes(2, format)
            val data = ByteArray(frameBytes * 5) { (it * 31 + 7).toByte() }
            val parsed = PawsWavCodec.parse(PawsWavCodec.encode(48_000, 2, format, data))
            assertEquals(48_000, parsed.sampleRate)
            assertEquals(2, parsed.channels)
            assertEquals(format, parsed.format)
            assertArrayEquals(data, parsed.data)
            assertEquals(5L, parsed.frames)
        }
    }

    @Test
    fun `extensible float header parses as float32`() {
        val data = ByteArray(8)
        val fmt = ByteBuffer.allocate(40).order(ByteOrder.LITTLE_ENDIAN)
        fmt.putShort(0xFFFE.toShort()) // extensible
        fmt.putShort(1) // channels
        fmt.putInt(48_000)
        fmt.putInt(48_000 * 4)
        fmt.putShort(4) // blockAlign
        fmt.putShort(32) // bits
        fmt.putShort(22) // cbSize
        fmt.putShort(32) // valid bits
        fmt.putInt(0) // channel mask
        fmt.put(byteArrayOf(3, 0, 0, 0, 0, 0, 0x10, 0, 0x80.toByte(), 0, 0xAA.toByte(), 0, 0x38.toByte(), 0x9B.toByte(), 0x71)) // float GUID
        val file = ByteBuffer.allocate(12 + 8 + 40 + 8 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        file.putInt(0x46464952).putInt(4 + 8 + 40 + 8 + data.size).putInt(0x45564157)
        file.putInt(0x20746D66).putInt(40).put(fmt.array())
        file.putInt(0x61746164).putInt(data.size).put(data)
        val parsed = PawsWavCodec.parse(file.array())
        assertEquals(PawsAbi.PCM_FLOAT32, parsed.format)
        assertEquals(48_000, parsed.sampleRate)
        assertArrayEquals(data, parsed.data)
    }

    @Test
    fun `parse rejects malformed input with -30`() {
        expectWavFailure { PawsWavCodec.parse(ByteArray(8)) }
        expectWavFailure { PawsWavCodec.parse(ByteArray(64) { 0x7F }) } // no RIFF
        val truncated = PawsWavCodec.encode(44_100, 1, PawsAbi.PCM_S16, ByteArray(8))
        expectWavFailure { PawsWavCodec.parse(truncated.copyOfRange(0, 30)) } // cut inside data
        // data chunk claims 3 bytes for a 4-byte stereo S16 frame: not whole frames.
        val oddFrame = ByteBuffer.wrap(
            PawsWavCodec.encode(44_100, 2, PawsAbi.PCM_S16, ByteArray(4)),
        ).order(ByteOrder.LITTLE_ENDIAN)
        oddFrame.putInt(40, 3)
        expectWavFailure { PawsWavCodec.parse(oddFrame.array().copyOfRange(0, 47)) }
        expectWavFailure { PawsWavCodec.encode(44_100, 1, PawsAbi.PCM_S16, ByteArray(3)) } // not whole frames
    }

    @Test
    fun `parse rejects unsupported formats and blockAlign mismatch with -30`() {
        // PCM 8-bit is not one of the four supported formats.
        val u8 = ByteBuffer.allocate(44 + 4).order(ByteOrder.LITTLE_ENDIAN)
        u8.putInt(0x46464952).putInt(36 + 4).putInt(0x45564157)
        u8.putInt(0x20746D66).putInt(16).putShort(1).putShort(1).putInt(44_100)
        u8.putInt(44_100).putShort(1).putShort(8)
        u8.putInt(0x61746164).putInt(4).put(byteArrayOf(0, 0, 0, 0))
        expectWavFailure { PawsWavCodec.parse(u8.array()) }
        // blockAlign disagrees with channels*sampleBytes.
        val wrongAlign = ByteBuffer.wrap(
            PawsWavCodec.encode(44_100, 1, PawsAbi.PCM_S16, ByteArray(4)),
        ).order(ByteOrder.LITTLE_ENDIAN)
        wrongAlign.putShort(32, 9.toShort()) // blockAlign 9, expected 2
        expectWavFailure { PawsWavCodec.parse(wrongAlign.array()) }
    }

    @Test
    fun `s16 s24 s32 decode to exact float32 values`() {
        val s16 = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        s16.putShort(0).putShort(32767).putShort((-32768).toShort()).putShort(16384)
        val f = ByteBuffer.wrap(PawsWavCodec.toFloat32(PawsAbi.PCM_S16, s16.array())).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0f, f.getFloat(0), 0f)
        assertEquals(32767 / 32768f, f.getFloat(4), 0f)
        assertEquals(-1f, f.getFloat(8), 0f)
        assertEquals(0.5f, f.getFloat(12), 0f)

        val s24 = byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0x7F, 0, 0, 0x80.toByte())
        val f24 = ByteBuffer.wrap(PawsWavCodec.toFloat32(PawsAbi.PCM_S24_PACKED, s24)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(8388607 / 8388608f, f24.getFloat(0), 0f)
        assertEquals(-1f, f24.getFloat(4), 0f)

        val s32 = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        s32.putInt(Int.MAX_VALUE).putInt(Int.MIN_VALUE)
        val f32 = ByteBuffer.wrap(PawsWavCodec.toFloat32(PawsAbi.PCM_S32, s32.array())).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(2147483647 / 2147483648f, f32.getFloat(0), 0f)
        assertEquals(-1f, f32.getFloat(4), 0f)
    }

    @Test
    fun `float32 encode clamps and rounds deterministically for integer targets`() {
        val floats = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
        floats.putFloat(1f).putFloat(-1f).putFloat(0.5f).putFloat(2f).putFloat(Float.NaN)
        val src = floats.array()

        val s16 = ByteBuffer.wrap(PawsWavCodec.fromFloat32(PawsAbi.PCM_S16, src)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(32767, s16.getShort(0).toInt())
        assertEquals(-32767, s16.getShort(2).toInt())
        assertEquals(16384, s16.getShort(4).toInt()) // round(0.5 * 32767) = round(16383.5)
        assertEquals(32767, s16.getShort(6).toInt()) // clamped
        assertEquals(0, s16.getShort(8).toInt()) // NaN -> 0

        val s24 = PawsWavCodec.fromFloat32(PawsAbi.PCM_S24_PACKED, src.copyOfRange(0, 8))
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0x7F), s24.copyOfRange(0, 3)) // 8388607
        assertArrayEquals(byteArrayOf(0x01, 0x00, 0x80.toByte()), s24.copyOfRange(3, 6)) // -8388607

        val s32 = ByteBuffer.wrap(PawsWavCodec.fromFloat32(PawsAbi.PCM_S32, src.copyOfRange(0, 8))).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(Int.MAX_VALUE, s32.getInt(0))
        assertEquals(-2147483647, s32.getInt(4))
    }

    @Test
    fun `float32 conversion is a bit identical pass through`() {
        val data = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        data.putFloat(0.25f).putFloat(Float.fromBits(0x7FC00001)) // NaN payload
        val src = data.array()
        assertSame(src, PawsWavCodec.toFloat32(PawsAbi.PCM_FLOAT32, src))
        assertSame(src, PawsWavCodec.fromFloat32(PawsAbi.PCM_FLOAT32, src))
        assertArrayEquals(src, PawsWavCodec.toFloat32(PawsAbi.PCM_FLOAT32, src.copyOf()))
    }

    private fun expectWavFailure(body: () -> Unit) {
        try {
            body()
            fail("expected PawsOfflineException with code -30")
        } catch (error: PawsOfflineException) {
            assertEquals(PawsErrorTable.ERR_WAV_INVALID, error.code)
        }
    }
}
