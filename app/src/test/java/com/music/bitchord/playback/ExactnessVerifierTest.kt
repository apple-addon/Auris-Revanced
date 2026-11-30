package com.music.bitchord.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test

class ExactnessVerifierTest {

    /** Encode one signed sample as unsigned little-endian two's complement. */
    private fun packLE(value: Long, bytesPerSample: Int): ByteArray {
        val mask = (1L shl (8 * bytesPerSample)) - 1
        val v = value and mask
        return ByteArray(bytesPerSample) { i -> ((v shr (8 * i)) and 0xFF).toByte() }
    }

    private fun samples(bytesPerSample: Int, vararg values: Long): ByteArray {
        val out = ByteArray(values.size * bytesPerSample)
        values.forEachIndexed { index, value ->
            val packed = packLE(value, bytesPerSample)
            System.arraycopy(packed, 0, out, index * bytesPerSample, bytesPerSample)
        }
        return out
    }

    private fun expectIllegalArgument(block: () -> Unit) {
        try {
            block()
            fail("expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun identicalBuffersPassBitExactAtAllSupportedWidths() {
        for (bytesPerSample in listOf(2, 3, 4)) {
            val pcm = samples(bytesPerSample, -5, 0, 7, Long.MAX_VALUE shr (64 - 8 * bytesPerSample))
            val report = ExactnessVerifier.verify(pcm, pcm.copyOf(), bytesPerSample)
            assertTrue(report.toString(), report.bitExactPass)
            assertEquals(0L, report.maxAbsDiff)
            assertEquals(Double.NEGATIVE_INFINITY, report.rmsDiffDb, 0.0)
            assertTrue(report.sha256Equal)
            assertTrue(report.lengthEqual)
            assertEquals(pcm.size, report.samplesCompared * bytesPerSample)
        }
    }

    @Test
    fun singleSampleDifferenceFailsBitExact() {
        val expected = samples(2, 100, 200, 300)
        val actual = samples(2, 100, 201, 300)
        val report = ExactnessVerifier.verify(expected, actual, 2)
        assertFalse(report.bitExactPass)
        assertEquals(1L, report.maxAbsDiff)
        assertFalse(report.sha256Equal)
        assertFalse(report.rmsDiffDb == Double.NEGATIVE_INFINITY)
        assertTrue(report.rmsDiffDb < 0.0)
    }

    @Test
    fun decodeSignExtendsAtEverySupportedWidth() {
        assertArrayEquals(
            longArrayOf(-32768L, -1L, 0L, 32767L),
            ExactnessVerifier.decodeSignedLE(samples(2, -32768L, -1L, 0L, 32767L), 2),
        )
        assertArrayEquals(
            longArrayOf(-8388608L, -1L, 8388607L),
            ExactnessVerifier.decodeSignedLE(samples(3, -8388608L, -1L, 8388607L), 3),
        )
        assertArrayEquals(
            longArrayOf(-2147483648L, -1L, 2147483647L),
            ExactnessVerifier.decodeSignedLE(samples(4, -2147483648L, -1L, 2147483647L), 4),
        )
    }

    @Test
    fun maxAbsDiffDoesNotOverflowAt32BitExtremes() {
        val min = samples(4, -2147483648L, -2147483648L)
        val max = samples(4, 2147483647L, 2147483647L)
        assertEquals(4294967295L, ExactnessVerifier.maxAbsDiff(min, max, 4))
    }

    @Test
    fun rmsDiffDbIsFiniteWhenSamplesDiffer() {
        // Constant offset of half full scale on 16-bit: rms = 0.5 FS -> -6.0206 dB.
        val expected = samples(2, 0, 0, 0, 0)
        val actual = samples(2, 16384, 16384, 16384, 16384)
        assertEquals(-6.020599913279624, ExactnessVerifier.rmsDiffDb(expected, actual, 2), 1e-9)
    }

    @Test
    fun lengthMismatchFailsBitExactEvenWithIdenticalPrefix() {
        val expected = samples(2, 1, 2, 3)
        val actual = samples(2, 1, 2, 3, 4)
        val report = ExactnessVerifier.verify(expected, actual, 2)
        assertFalse(report.lengthEqual)
        assertFalse(report.bitExactPass)
        assertEquals(0L, report.maxAbsDiff)
        // Only the common prefix is compared: min(6, 8) bytes / 2 bytes per sample = 3.
        assertEquals(3, report.samplesCompared)
    }

    @Test
    fun unsupportedSampleWidthsThrow() {
        expectIllegalArgument { ExactnessVerifier.verify(ByteArray(4), ByteArray(4), 1) }
        expectIllegalArgument { ExactnessVerifier.verify(ByteArray(5), ByteArray(5), 5) }
        expectIllegalArgument { ExactnessVerifier.decodeSignedLE(ByteArray(3), 3 - 1) }
    }

    @Test
    fun truncatedPcmThrows() {
        expectIllegalArgument { ExactnessVerifier.decodeSignedLE(ByteArray(3), 2) }
    }

    @Test
    fun sha256MatchesKnownVectors() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            ExactnessVerifier.sha256Hex(ByteArray(0)),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            ExactnessVerifier.sha256Hex("abc".toByteArray(Charsets.UTF_8)),
        )
    }

    private fun makeWav(pcm: ByteArray, sampleRate: Int, channels: Int, bytesPerSample: Int): ByteArray {
        val bits = 8 * bytesPerSample
        val blockAlign = channels * bytesPerSample
        val header = ByteArray(44)
        fun putFourCC(offset: Int, tag: String) {
            for (i in 0 until 4) header[offset + i] = tag[i].code.toByte()
        }
        fun putU32(offset: Int, value: Long) {
            for (i in 0 until 4) header[offset + i] = ((value shr (8 * i)) and 0xFF).toByte()
        }
        fun putU16(offset: Int, value: Int) {
            header[offset] = (value and 0xFF).toByte()
            header[offset + 1] = ((value shr 8) and 0xFF).toByte()
        }
        putFourCC(0, "RIFF")
        putU32(4, (36 + pcm.size).toLong())
        putFourCC(8, "WAVE")
        putFourCC(12, "fmt ")
        putU32(16, 16)
        putU16(20, 1)
        putU16(22, channels)
        putU32(24, sampleRate.toLong())
        putU32(28, (sampleRate * blockAlign).toLong())
        putU16(32, blockAlign)
        putU16(34, bits)
        putFourCC(36, "data")
        putU32(40, pcm.size.toLong())
        return header + pcm
    }

    @Test
    fun parseWavReadsCanonicalHeaderAndPayloadExcludesHeader() {
        val pcm = samples(2, -32768L, 0L, 32767L)
        val wav = makeWav(pcm, 44100, 2, 2)
        val format = ExactnessVerifier.parseWav(wav)
        assertEquals(1, format.audioFormat)
        assertEquals(2, format.channels)
        assertEquals(44100, format.sampleRate)
        assertEquals(176400, format.byteRate)
        assertEquals(4, format.blockAlign)
        assertEquals(16, format.bitsPerSample)
        assertEquals(2, format.bytesPerSample)
        assertEquals(44, format.dataOffset)
        assertEquals(pcm.size, format.dataSize)
        assertTrue(ExactnessVerifier.pcmPayload(wav).contentEquals(pcm))
    }

    @Test
    fun parseWavRejectsNonRiffInput() {
        expectIllegalArgument { ExactnessVerifier.parseWav(ByteArray(3)) }
        expectIllegalArgument { ExactnessVerifier.parseWav(ByteArray(64)) }
    }

    private val fixtureSpecs = listOf(
        Triple("fixture_44100_s16_stereo.wav", 44100, 2),
        Triple("fixture_96000_s24_stereo.wav", 96000, 3),
        Triple("fixture_192000_s32_stereo.wav", 192000, 4),
    )

    private fun resourceBytes(path: String): ByteArray? =
        ExactnessVerifierTest::class.java.getResource(path)?.readBytes()

    /** Read the scalar JSON value of [field] inside the block starting at [fromIndex]. */
    private fun jsonValueAfter(json: String, fromIndex: Int, field: String): String? {
        val key = json.indexOf("\"$field\"", fromIndex)
        if (key < 0) return null
        val colon = json.indexOf(':', key + field.length + 2)
        if (colon < 0) return null
        var i = colon + 1
        while (i < json.length && json[i].isWhitespace()) i++
        if (i >= json.length) return null
        return if (json[i] == '"') {
            val end = json.indexOf('"', i + 1)
            if (end < 0) null else json.substring(i + 1, end)
        } else {
            var end = i
            while (end < json.length && json[end] != ',' && json[end] != '}' && !json[end].isWhitespace()) end++
            json.substring(i, end)
        }
    }

    @Test
    fun generatedFixturesMatchExpectedHashesWhenResourcesAreReadable() {
        val jsonBytes = resourceBytes("/exact/expected_hashes.json")
        assumeTrue("expected_hashes.json is not on the test classpath", jsonBytes != null)
        val json = String(jsonBytes!!, Charsets.UTF_8)
        for ((name, sampleRate, bytesPerSample) in fixtureSpecs) {
            val wav = resourceBytes("/exact/$name")
            assumeTrue("$name is not on the test classpath", wav != null)
            val block = json.indexOf("\"$name\"")
            assertTrue("fixture block missing from expected_hashes.json: $name", block >= 0)
            val expectedFileSha256 = jsonValueAfter(json, block, "fileSha256")
            val expectedPcmSha256 = jsonValueAfter(json, block, "pcmSha256")
            val expectedFileSize = jsonValueAfter(json, block, "fileSizeBytes")?.toLong()
            assertEquals(expectedFileSha256, ExactnessVerifier.sha256Hex(wav!!))
            assertEquals(expectedFileSize, wav.size.toLong())
            val format = ExactnessVerifier.parseWav(wav)
            assertEquals(1, format.audioFormat)
            assertEquals(2, format.channels)
            assertEquals(sampleRate, format.sampleRate)
            assertEquals(8 * bytesPerSample, format.bitsPerSample)
            assertEquals(bytesPerSample, format.bytesPerSample)
            assertEquals(44, format.dataOffset)
            val pcm = ExactnessVerifier.pcmPayload(wav)
            assertEquals(expectedPcmSha256, ExactnessVerifier.sha256Hex(pcm))
            val self = ExactnessVerifier.verify(pcm, pcm.copyOf(), bytesPerSample)
            assertTrue(self.toString(), self.bitExactPass)
        }
    }

    @Test
    fun tamperedFixtureCopyFailsBitExact() {
        val jsonBytes = resourceBytes("/exact/expected_hashes.json")
        val wav = resourceBytes("/exact/fixture_44100_s16_stereo.wav")
        assumeTrue("fixtures are not on the test classpath", jsonBytes != null && wav != null)
        val pcm = ExactnessVerifier.pcmPayload(wav!!)
        val tampered = pcm.copyOf()
        // 16-bit little-endian: the low byte of the last sample sits at size - 2.
        // Flipping its LSB changes the sample value by exactly 1 (the last byte,
        // size - 1, is the high byte and would change the sample by 256).
        tampered[tampered.size - 2] = (tampered[tampered.size - 2].toInt() xor 0x01).toByte()
        val report = ExactnessVerifier.verify(pcm, tampered, 2)
        assertFalse(report.bitExactPass)
        assertEquals(1L, report.maxAbsDiff)
        assertFalse(report.sha256Equal)
    }
}
