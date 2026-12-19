package com.music.bitchord.playback.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceBitDepthTest {

    /** A 34-byte STREAMINFO body for [bits] at 44.1 kHz stereo. */
    private fun streamInfo(bits: Int): ByteArray {
        val b = ByteArray(34)
        val rate = 44_100
        val ch = 2 - 1
        val bps = bits - 1
        b[10] = (rate shr 12).toByte()
        b[11] = (rate shr 4).toByte()
        b[12] = (((rate and 0x0F) shl 4) or (ch shl 1) or (bps shr 4)).toByte()
        b[13] = ((bps and 0x0F) shl 4).toByte()
        return b
    }

    private fun alacConfig(bits: Int): ByteArray = ByteArray(24).also {
        it[3] = 0x10 // frameLength 4096
        it[5] = bits.toByte()
        it[9] = 2
    }

    private fun format(mime: String, init: ByteArray? = null, pcm: Int = Format.NO_VALUE) =
        Format.Builder()
            .setSampleMimeType(mime)
            .setPcmEncoding(pcm)
            .setInitializationData(init?.let { listOf(it) } ?: emptyList())
            .build()

    @Test
    fun `FLAC depth is read from STREAMINFO in all three shapes`() {
        for (bits in listOf(16, 24, 32)) {
            val body = streamInfo(bits)
            val header = byteArrayOf(0, 0, 0, 34)
            val marker = "fLaC".toByteArray(Charsets.US_ASCII)
            assertEquals(bits, SourceBitDepth.of(format(MimeTypes.AUDIO_FLAC, body)))
            assertEquals(bits, SourceBitDepth.of(format(MimeTypes.AUDIO_FLAC, header + body)))
            assertEquals(bits, SourceBitDepth.of(format(MimeTypes.AUDIO_FLAC, marker + header + body)))
        }
    }

    @Test
    fun `ALAC depth is read from the magic cookie`() {
        for (bits in listOf(16, 20, 24, 32)) {
            assertEquals(bits, SourceBitDepth.of(format(MimeTypes.AUDIO_ALAC, alacConfig(bits))))
        }
        assertNull(SourceBitDepth.of(format(MimeTypes.AUDIO_ALAC, ByteArray(10))))
    }

    @Test
    fun `integer PCM names its own depth and lossy has none`() {
        assertEquals(16, SourceBitDepth.of(format(MimeTypes.AUDIO_RAW, pcm = C.ENCODING_PCM_16BIT)))
        assertEquals(24, SourceBitDepth.of(format(MimeTypes.AUDIO_RAW, pcm = C.ENCODING_PCM_24BIT)))
        assertEquals(32, SourceBitDepth.of(format(MimeTypes.AUDIO_RAW, pcm = C.ENCODING_PCM_32BIT)))
        assertNull(SourceBitDepth.of(format(MimeTypes.AUDIO_RAW, pcm = C.ENCODING_PCM_FLOAT)))
        assertNull(SourceBitDepth.of(format(MimeTypes.AUDIO_AAC)))
        assertNull(SourceBitDepth.of(format(MimeTypes.AUDIO_MPEG)))
    }
}
