package com.music.bitchord.playback

import java.security.MessageDigest
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Exact digital-zero null verifier for signed little-endian integer PCM
 * (2-, 3-, and 4-byte samples), implementing the Profile A comparison of
 * `docs/EXACTNESS.md`: decoder integer PCM versus the bytes submitted to the
 * output. A render passes only when every sample is identical
 * (`maxAbsDiff == 0`, RMS difference `-Infinity`) and the raw-PCM SHA-256
 * values match; `bitExactPass` is true only when all of those hold.
 *
 * The verifier also parses the canonical WAV fixtures produced by
 * `scripts/generate_exact_fixtures.py` and hashes their `data` chunk with the
 * header excluded, matching `expected_hashes.json`.
 */
object ExactnessVerifier {

    const val BYTES_PER_SAMPLE_16 = 2
    const val BYTES_PER_SAMPLE_24 = 3
    const val BYTES_PER_SAMPLE_32 = 4

    val SUPPORTED_BYTES_PER_SAMPLE: Set<Int> =
        setOf(BYTES_PER_SAMPLE_16, BYTES_PER_SAMPLE_24, BYTES_PER_SAMPLE_32)

    /** Parsed format fields of a RIFF/WAVE PCM file plus the `data` chunk range. */
    data class WavFormat(
        val audioFormat: Int,
        val channels: Int,
        val sampleRate: Int,
        val byteRate: Int,
        val blockAlign: Int,
        val bitsPerSample: Int,
        val bytesPerSample: Int,
        val dataOffset: Int,
        val dataSize: Int,
    )

    /** Result of comparing two raw PCM buffers sample-by-sample and by hash. */
    data class ExactnessReport(
        val bytesPerSample: Int,
        val expectedBytes: Int,
        val actualBytes: Int,
        val lengthEqual: Boolean,
        val samplesCompared: Int,
        val maxAbsDiff: Long,
        val rmsDiffDb: Double,
        val expectedSha256: String,
        val actualSha256: String,
        val sha256Equal: Boolean,
        val bitExactPass: Boolean,
    )

    fun requireSupported(bytesPerSample: Int): Int {
        require(bytesPerSample in SUPPORTED_BYTES_PER_SAMPLE) {
            "Unsupported PCM sample width: $bytesPerSample bytes (expected 2, 3, or 4)"
        }
        return bytesPerSample
    }

    /** Full-scale magnitude used as the 0 dBFS reference for RMS dB. */
    fun fullScale(bytesPerSample: Int): Double {
        requireSupported(bytesPerSample)
        return (1L shl (8 * bytesPerSample - 1)).toDouble()
    }

    private fun fourCC(wav: ByteArray, offset: Int): String =
        String(wav, offset, 4, Charsets.ISO_8859_1)

    private fun uint32LE(wav: ByteArray, offset: Int): Long =
        (wav[offset].toLong() and 0xFF) or
            ((wav[offset + 1].toLong() and 0xFF) shl 8) or
            ((wav[offset + 2].toLong() and 0xFF) shl 16) or
            ((wav[offset + 3].toLong() and 0xFF) shl 24)

    /**
     * Parse a RIFF/WAVE file by walking its chunks (tolerates extra chunks such
     * as `LIST`), returning the `fmt ` fields and the byte range of `data`.
     */
    fun parseWav(wav: ByteArray): WavFormat {
        require(wav.size >= 12) { "Not a RIFF file: ${wav.size} bytes" }
        require(fourCC(wav, 0) == "RIFF") { "Missing RIFF marker" }
        require(fourCC(wav, 8) == "WAVE") { "Missing WAVE marker" }
        var fmt: WavFormat? = null
        var dataOffset = -1
        var dataSize = -1
        var pos = 12
        while (pos + 8 <= wav.size) {
            val id = fourCC(wav, pos)
            val size = uint32LE(wav, pos + 4).toInt()
            when (id) {
                "fmt " -> {
                    require(pos + 8 + 16 <= wav.size) { "Truncated fmt chunk" }
                    val audioFormat = (wav[pos + 8].toInt() and 0xFF) or ((wav[pos + 9].toInt() and 0xFF) shl 8)
                    val channels = (wav[pos + 10].toInt() and 0xFF) or ((wav[pos + 11].toInt() and 0xFF) shl 8)
                    val sampleRate = uint32LE(wav, pos + 12).toInt()
                    val byteRate = uint32LE(wav, pos + 16).toInt()
                    val blockAlign = (wav[pos + 20].toInt() and 0xFF) or ((wav[pos + 21].toInt() and 0xFF) shl 8)
                    val bitsPerSample = (wav[pos + 22].toInt() and 0xFF) or ((wav[pos + 23].toInt() and 0xFF) shl 8)
                    fmt = WavFormat(
                        audioFormat = audioFormat,
                        channels = channels,
                        sampleRate = sampleRate,
                        byteRate = byteRate,
                        blockAlign = blockAlign,
                        bitsPerSample = bitsPerSample,
                        bytesPerSample = bitsPerSample / 8,
                        dataOffset = -1,
                        dataSize = -1,
                    )
                }
                "data" -> {
                    dataOffset = pos + 8
                    dataSize = minOf(size, wav.size - dataOffset)
                }
            }
            pos += 8 + size + (size and 1)
        }
        require(fmt != null) { "Missing fmt chunk" }
        require(dataOffset >= 0) { "Missing data chunk" }
        return fmt.copy(dataOffset = dataOffset, dataSize = dataSize)
    }

    /** Raw PCM payload of a WAV file: the `data` chunk bytes, header excluded. */
    fun pcmPayload(wav: ByteArray): ByteArray {
        val format = parseWav(wav)
        return wav.copyOfRange(format.dataOffset, format.dataOffset + format.dataSize)
    }

    /**
     * Decode signed little-endian PCM into per-sample values. Works for 2-, 3-,
     * and 4-byte samples; the input size must be a whole number of samples.
     */
    fun decodeSignedLE(pcm: ByteArray, bytesPerSample: Int): LongArray {
        requireSupported(bytesPerSample)
        require(pcm.size % bytesPerSample == 0) {
            "PCM size ${pcm.size} is not a multiple of $bytesPerSample bytes"
        }
        val bits = 8 * bytesPerSample
        val samples = LongArray(pcm.size / bytesPerSample)
        var offset = 0
        var index = 0
        while (offset < pcm.size) {
            var value = 0L
            for (i in bytesPerSample - 1 downTo 0) {
                value = (value shl 8) or (pcm[offset + i].toLong() and 0xFF)
            }
            if (value and (1L shl (bits - 1)) != 0L) {
                value -= 1L shl bits
            }
            samples[index++] = value
            offset += bytesPerSample
        }
        return samples
    }

    /**
     * Maximum absolute per-sample difference between two PCM buffers, compared
     * over the common sample count. Computed in Long so 32-bit extremes cannot
     * overflow. An empty common prefix returns 0.
     */
    fun maxAbsDiff(expected: ByteArray, actual: ByteArray, bytesPerSample: Int): Long {
        val a = decodeSignedLE(expected, bytesPerSample)
        val b = decodeSignedLE(actual, bytesPerSample)
        val count = minOf(a.size, b.size)
        var max = 0L
        for (i in 0 until count) {
            val diff = a[i] - b[i]
            val abs = if (diff < 0) -diff else diff
            if (abs > max) max = abs
        }
        return max
    }

    /**
     * RMS of the per-sample difference in dB relative to full scale
     * (`2^(8*bytesPerSample-1)`). Returns [Double.NEGATIVE_INFINITY] when the
     * compared prefix is empty or every difference is exactly zero.
     */
    fun rmsDiffDb(expected: ByteArray, actual: ByteArray, bytesPerSample: Int): Double {
        val a = decodeSignedLE(expected, bytesPerSample)
        val b = decodeSignedLE(actual, bytesPerSample)
        val count = minOf(a.size, b.size)
        if (count == 0) return Double.NEGATIVE_INFINITY
        var sumSquares = 0.0
        for (i in 0 until count) {
            val diff = (a[i] - b[i]).toDouble()
            sumSquares += diff * diff
        }
        val rms = sqrt(sumSquares / count)
        if (rms == 0.0) return Double.NEGATIVE_INFINITY
        return 20.0 * log10(rms / fullScale(bytesPerSample))
    }

    /** Lowercase hex SHA-256 of a raw byte buffer. */
    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Full Profile A null comparison of two raw PCM buffers. `bitExactPass` is
     * true only when the byte lengths are equal, every compared sample is
     * identical (`maxAbsDiff == 0`, `rmsDiffDb == -Infinity`), and the SHA-256
     * of both buffers is equal.
     */
    fun verify(expected: ByteArray, actual: ByteArray, bytesPerSample: Int): ExactnessReport {
        requireSupported(bytesPerSample)
        val expectedSha256 = sha256Hex(expected)
        val actualSha256 = sha256Hex(actual)
        val lengthEqual = expected.size == actual.size
        val maxAbs = maxAbsDiff(expected, actual, bytesPerSample)
        val rmsDb = rmsDiffDb(expected, actual, bytesPerSample)
        val sha256Equal = expectedSha256 == actualSha256
        val bitExactPass =
            lengthEqual && maxAbs == 0L && rmsDb == Double.NEGATIVE_INFINITY && sha256Equal
        return ExactnessReport(
            bytesPerSample = bytesPerSample,
            expectedBytes = expected.size,
            actualBytes = actual.size,
            lengthEqual = lengthEqual,
            samplesCompared = minOf(expected.size, actual.size) / bytesPerSample,
            maxAbsDiff = maxAbs,
            rmsDiffDb = rmsDb,
            expectedSha256 = expectedSha256,
            actualSha256 = actualSha256,
            sha256Equal = sha256Equal,
            bitExactPass = bitExactPass,
        )
    }
}
