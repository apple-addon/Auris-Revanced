package com.music.bitchord.playback.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes

/**
 * The bit depth a song was mastered at, read from its encoded format.
 *
 * The decoders hand the engine Float32, and a float buffer does not say how
 * many bits went into it. The encoded format does: integer PCM names its own
 * encoding, FLAC states it in STREAMINFO and ALAC in its magic cookie. Lossy
 * codecs have no source depth and return null.
 *
 * Read on the playback thread from the renderer's input format, before the
 * decoded audio of the same song reaches [PrecisionAudioSink.configure], so it
 * never describes the previous song.
 */
object SourceBitDepth {
    fun of(format: Format): Int? {
        when (format.pcmEncoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> return 16
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> return 24
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> return 32
        }
        val bits = when (format.sampleMimeType) {
            MimeTypes.AUDIO_FLAC -> flacBits(format.initializationData.firstOrNull())
            MimeTypes.AUDIO_ALAC -> alacBits(format.initializationData.firstOrNull())
            else -> null
        }
        return bits?.takeIf { it in 8..32 }
    }

    /**
     * ALACSpecificConfig, as Media3 carries it: frameLength (4 bytes),
     * compatibleVersion (1), then bitDepth (1).
     */
    internal fun alacBits(config: ByteArray?): Int? {
        if (config == null || config.size < 24) return null
        return config[5].toInt() and 0xFF
    }

    /**
     * The 5-bit sample depth in a FLAC STREAMINFO block, stored one less than
     * it means. The block may come with a `fLaC` marker, a bare block header,
     * or as a bare body.
     */
    internal fun flacBits(data: ByteArray?): Int? {
        if (data == null) return null
        fun byteAt(i: Int) = data[i].toInt() and 0xFF
        fun headerAt(i: Int) = data.size > i + 3 &&
            (byteAt(i) and 0x7F) == 0 &&
            byteAt(i + 1) == 0 && byteAt(i + 2) == 0 && byteAt(i + 3) == STREAM_INFO_BYTES
        val body = when {
            data.size >= 4 && String(data, 0, 4, Charsets.US_ASCII) == "fLaC" ->
                if (headerAt(4)) 8 else 4
            headerAt(0) -> 4
            else -> 0
        }
        if (data.size < body + STREAM_INFO_BYTES) return null
        val b12 = byteAt(body + 12)
        val b13 = byteAt(body + 13)
        return (((b12 and 0x01) shl 4) or (b13 shr 4)) + 1
    }

    private const val STREAM_INFO_BYTES = 34
}
