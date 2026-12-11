package com.music.bitchord.playback.dsd

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import com.music.bitchord.playback.decoder.SacdIsoExtractor
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** DSF to a USB DAC: the DSD bits leave untouched as DoP or raw UAC2 words. */
class DsdNativeTransportTest {
    private val channels = 2
    private val block = 4096
    private val perChannel = block * 2 + 1000 // two whole blocks and a partial one

    /** DSD bytes per channel in time order, LSB-first as DSF stores them. */
    private val dsf: Array<ByteArray> = Array(channels) { ch ->
        ByteArray(perChannel) { i -> ((i * 37 + ch * 101 + (i shr 3)) and 0xFF).toByte() }
    }

    private fun msbFirst(b: Byte): Int = Integer.reverse(b.toInt() and 0xFF) ushr 24

    private fun dsfFile(): ByteArray {
        val blocks = (perChannel + block - 1) / block
        val data = ByteArrayOutputStream()
        for (k in 0 until blocks) for (ch in 0 until channels) {
            val chunk = ByteArray(block)
            val from = k * block
            val n = minOf(block, perChannel - from)
            System.arraycopy(dsf[ch], from, chunk, 0, n)
            data.write(chunk)
        }
        val body = data.toByteArray()
        val fmt = ByteBuffer.allocate(52).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("fmt ".toByteArray()); putLong(52); putInt(1); putInt(0); putInt(2); putInt(channels)
            putInt(2_822_400); putInt(1); putLong(perChannel * 8L); putInt(block); putInt(0)
        }.array()
        val total = 28 + 52 + 12 + body.size
        val head = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("DSD ".toByteArray()); putLong(28); putLong(total.toLong()); putLong(0)
        }.array()
        val dataHead = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("data".toByteArray()); putLong(12L + body.size)
        }.array()
        return head + fmt + dataHead + body
    }

    private class Capture : ExtractorOutput, TrackOutput {
        var format: Format? = null
        val bytes = ByteArrayOutputStream()
        val times = ArrayList<Long>()
        override fun track(id: Int, type: Int): TrackOutput = this
        override fun endTracks() {}
        override fun seekMap(seekMap: SeekMap) {}
        override fun format(format: Format) { this.format = format }
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
            val buf = ByteArray(length)
            val n = input.read(buf, 0, length)
            if (n > 0) bytes.write(buf, 0, n)
            return n
        }
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            bytes.write(data.data, data.position, length); data.setPosition(data.position + length)
        }
        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
            times += timeUs
        }
    }

    private fun run(transport: SacdIsoExtractor.Transport, order: ByteOrder = ByteOrder.BIG_ENDIAN): Capture {
        val file = dsfFile()
        var pos = 0
        val reader = object : DataReader {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (pos >= file.size) return C.RESULT_END_OF_INPUT
                val n = minOf(length, file.size - pos)
                System.arraycopy(file, pos, buffer, offset, n); pos += n; return n
            }
        }
        val out = Capture()
        val extractor = DsdExtractor(transport, order)
        extractor.init(out)
        val holder = PositionHolder()
        var input = DefaultExtractorInput(reader, 0, file.size.toLong())
        while (true) {
            val r = extractor.read(input, holder)
            if (r == Extractor.RESULT_END_OF_INPUT) break
            if (r == Extractor.RESULT_SEEK) {
                pos = holder.position.toInt()
                input = DefaultExtractorInput(reader, holder.position, file.size.toLong())
            }
        }
        return out
    }

    @Test
    fun `DSF leaves as DoP with exact DSD bits and alternating markers`() {
        val out = run(SacdIsoExtractor.Transport.DOP)
        val f = out.format!!
        assertEquals(176_400, f.sampleRate)
        assertEquals(C.ENCODING_PCM_24BIT, f.pcmEncoding)
        assertEquals("dsd-dop", f.codecs)
        val b = out.bytes.toByteArray()
        val words = perChannel / 2 // 2 DSD bytes per channel per word; tail padded
        assertEquals(((perChannel + 1) / 2) * channels * 3, b.size)
        var marker = 0x05
        for (w in 0 until words) {
            for (ch in 0 until channels) {
                val o = (w * channels + ch) * 3
                assertEquals("marker frame $w", marker, b[o + 2].toInt() and 0xFF)
                assertEquals(msbFirst(dsf[ch][2 * w]), b[o + 1].toInt() and 0xFF)
                assertEquals(msbFirst(dsf[ch][2 * w + 1]), b[o].toInt() and 0xFF)
            }
            marker = if (marker == 0x05) 0xFA else 0x05
        }
        assertEquals(0L, out.times.first())
    }

    @Test
    fun `DSF leaves as raw UAC2 32-bit slots with exact DSD bits`() {
        val out = run(SacdIsoExtractor.Transport.RAW_UAC2, ByteOrder.BIG_ENDIAN)
        val f = out.format!!
        assertEquals(88_200, f.sampleRate)
        assertEquals(C.ENCODING_PCM_32BIT, f.pcmEncoding)
        val b = out.bytes.toByteArray()
        for (w in 0 until perChannel / 4) for (ch in 0 until channels) {
            val o = (w * channels + ch) * 4
            val expected = ByteArray(4) { msbFirst(dsf[ch][4 * w + it]).toByte() }
            assertArrayEquals("slot $w ch $ch", expected, b.copyOfRange(o, o + 4))
        }
        // The tail is padded with DSD silence, never cut.
        assertEquals(((perChannel + 3) / 4) * channels * 4, b.size)
    }
}
