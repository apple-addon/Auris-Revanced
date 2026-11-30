package com.music.bitchord.playback.reference.paws

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PawsOfflineRendererTest {

    /** In-memory ring transport implementing the bridge-shaped [PawsTransport]. */
    private class FakeTransport(val ringCapacity: Int = 1 shl 20) : PawsTransport {
        override var generation: Long = 0L
            private set
        var prepareResult = 0
        var writeError: Int? = null
        var readHook: ((ByteBuffer) -> Int)? = null
        var onWrite: ((Int) -> Unit)? = null
        var closed = false
        var writeCalls = 0
        var lastSampleRate = 0
        var lastChannels = 0
        private val ring = ByteArray(ringCapacity)
        private var head = 0L
        private var tail = 0L

        override fun prepare(): Int = prepareResult

        override fun open(sampleRate: Int, channels: Int): Int {
            generation++
            lastSampleRate = sampleRate
            lastChannels = channels
            head = 0
            tail = 0
            return 7
        }

        override fun write(buffer: ByteBuffer, byteOffset: Int, byteCount: Int): Int {
            writeError?.let { return it }
            writeCalls++
            onWrite?.invoke(writeCalls)
            val count = minOf(byteCount.toLong(), ringCapacity - (head - tail)).toInt()
            if (count <= 0) return 0
            val dup = buffer.duplicate()
            dup.position(byteOffset)
            val tmp = ByteArray(count)
            dup.get(tmp)
            var off = 0
            while (off < count) {
                val ringPos = (head % ringCapacity).toInt()
                val chunk = minOf(count - off, ringCapacity - ringPos)
                System.arraycopy(tmp, off, ring, ringPos, chunk)
                off += chunk
                head += chunk
            }
            return count
        }

        override fun read(nativeRef: Long, destination: ByteBuffer): Int {
            readHook?.let { return it(destination) }
            val count = minOf(destination.remaining().toLong(), head - tail).toInt()
            if (count <= 0) return 0
            var off = 0
            while (off < count) {
                val ringPos = (tail % ringCapacity).toInt()
                val chunk = minOf(count - off, ringCapacity - ringPos)
                destination.put(ring, ringPos, chunk)
                tail += chunk
                off += chunk
            }
            return count
        }

        override fun close() {
            closed = true
        }
    }

    private fun wavFile(sampleRate: Int, channels: Int, format: Int, data: ByteArray): File {
        val file = File.createTempFile("paws-in", ".wav")
        file.writeBytes(PawsWavCodec.encode(sampleRate, channels, format, data))
        file.deleteOnExit()
        return file
    }

    private fun outFile(): File {
        val file = File.createTempFile("paws-out", ".wav")
        file.deleteOnExit()
        return file
    }

    private fun floatData(frames: Int, channels: Int): ByteArray {
        val buf = ByteBuffer.allocate(frames * channels * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames * channels) buf.putFloat(i * 0.001f)
        return buf.array()
    }

    private fun sha256Hex(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    private fun defaultConfig(clock: () -> Long = { 0L }) = PawsRenderConfig(
        sampleRate = 44_100,
        channels = 2,
        framesPerWrite = 256,
        framesPerPull = 512,
        maxEmptyPulls = 8,
        clock = clock,
    )

    @Test
    fun `pass through render is hash verified and bit exact`() {
        val data = floatData(2048, 2)
        val inWav = wavFile(44_100, 2, PawsAbi.PCM_FLOAT32, data)
        val outWav = outFile()
        var nanos = 0L
        val config = defaultConfig { nanos += 1_000_000; nanos }
        val transport = FakeTransport()
        val result = PawsOfflineRenderer(transport).renderToWav(inWav, outWav, config)

        assertTrue(result.message, result.success)
        assertEquals(0, result.errorCode)
        assertEquals("OK", result.errorText)
        assertEquals(2048L, result.inputFrames)
        assertEquals(2048L, result.outputFrames)
        assertEquals(sha256Hex(data), result.inputSha256)
        assertEquals(sha256Hex(data), result.outputSha256)
        assertTrue(result.bitExact)
        assertArrayEquals(data, PawsWavCodec.parse(outWav.readBytes()).data)

        val tel = result.telemetry
        assertEquals(1L, tel.generation)
        assertEquals(data.size.toLong(), tel.bytesWritten)
        assertEquals(data.size.toLong(), tel.bytesRead)
        assertEquals(data.size.toLong(), tel.ringHighWaterBytes)
        assertEquals(4L, tel.pullCount) // 16384 bytes in 4096-byte pulls
        assertEquals(0L, tel.xrunCount)
        assertEquals(4L, tel.pullLatencyMsTotal) // fake clock advances 1 ms per call
        assertEquals(1L, tel.pullLatencyMsMax)
        assertTrue(transport.closed)
        assertEquals(44_100, transport.lastSampleRate)
        assertEquals(2, transport.lastChannels)
    }

    @Test
    fun `write error propagates the bridge code and table text`() {
        val transport = FakeTransport()
        transport.writeError = -2
        val data = floatData(64, 2)
        val result = PawsOfflineRenderer(transport).renderToWav(
            wavFile(44_100, 2, PawsAbi.PCM_FLOAT32, data),
            outFile(),
            defaultConfig(),
        )
        assertFalse(result.success)
        assertEquals(-2, result.errorCode)
        assertEquals(PawsErrorTable.text(-2), result.errorText)
        assertFalse(result.bitExact)
        assertNotNull(result.inputSha256)
        assertNull(result.outputSha256)
        assertTrue(transport.closed)
    }

    @Test
    fun `read error propagates the bridge code and table text`() {
        val transport = FakeTransport()
        transport.readHook = { -6 }
        val result = PawsOfflineRenderer(transport).renderToWav(
            wavFile(44_100, 2, PawsAbi.PCM_FLOAT32, floatData(64, 2)),
            outFile(),
            defaultConfig(),
        )
        assertFalse(result.success)
        assertEquals(-6, result.errorCode)
        assertEquals(PawsErrorTable.text(-6), result.errorText)
        assertFalse(result.bitExact)
        assertTrue(transport.closed)
    }

    @Test
    fun `stalled output fails with -40 and counts every empty pull as an xrun`() {
        val transport = FakeTransport()
        transport.readHook = { 0 }
        val result = PawsOfflineRenderer(transport).renderToWav(
            wavFile(44_100, 2, PawsAbi.PCM_FLOAT32, floatData(64, 2)),
            outFile(),
            defaultConfig().copy(maxEmptyPulls = 4),
        )
        assertFalse(result.success)
        assertEquals(-40, result.errorCode)
        assertEquals(PawsErrorTable.text(-40), result.errorText)
        assertEquals(5L, result.telemetry.xrunCount) // maxEmptyPulls + 1
        assertFalse(result.bitExact)
        assertTrue(transport.closed)
    }

    @Test
    fun `read that is not a whole frame fails with -6`() {
        val transport = FakeTransport()
        transport.readHook = { dest -> dest.put(byteArrayOf(1, 2, 3, 4, 5, 6)); 6 } // frame is 8 bytes
        val result = PawsOfflineRenderer(transport).renderToWav(
            wavFile(44_100, 2, PawsAbi.PCM_FLOAT32, floatData(64, 2)),
            outFile(),
            defaultConfig(),
        )
        assertFalse(result.success)
        assertEquals(-6, result.errorCode)
        assertEquals(PawsErrorTable.text(-6), result.errorText)
        assertTrue(result.message.contains("6 bytes"))
        assertTrue(transport.closed)
    }

    @Test
    fun `stale generation is fenced out with -50`() {
        val transport = FakeTransport()
        transport.onWrite = { call -> if (call == 2) transport.open(44_100, 2) } // concurrent re-open
        val result = PawsOfflineRenderer(transport).renderToWav(
            wavFile(44_100, 2, PawsAbi.PCM_FLOAT32, floatData(2048, 2)),
            outFile(),
            defaultConfig(),
        )
        assertFalse(result.success)
        assertEquals(-50, result.errorCode)
        assertEquals(PawsErrorTable.text(-50), result.errorText)
        assertEquals(1L, result.telemetry.generation)
        assertFalse(result.bitExact)
        assertTrue(transport.closed)
    }

    @Test
    fun `sample rate and format mismatch fail with -31 before open`() {
        val transport = FakeTransport()
        val renderer = PawsOfflineRenderer(transport)
        val wrongRate = renderer.renderToWav(
            wavFile(48_000, 2, PawsAbi.PCM_FLOAT32, floatData(16, 2)),
            outFile(),
            defaultConfig(),
        )
        assertFalse(wrongRate.success)
        assertEquals(-31, wrongRate.errorCode)
        assertEquals(PawsErrorTable.text(-31), wrongRate.errorText)

        val wrongFormat = renderer.renderToWav(
            wavFile(44_100, 2, PawsAbi.PCM_S16, ByteArray(16)),
            outFile(),
            defaultConfig(), // expects Float32 input
        )
        assertFalse(wrongFormat.success)
        assertEquals(-31, wrongFormat.errorCode)
        assertEquals(0L, transport.generation) // never opened
    }

    @Test
    fun `invalid wav input fails with -30`() {
        val garbage = File.createTempFile("paws-bad", ".wav")
        garbage.writeBytes(ByteArray(64) { 0x5A })
        garbage.deleteOnExit()
        val result = PawsOfflineRenderer(FakeTransport()).renderToWav(garbage, outFile(), defaultConfig())
        assertFalse(result.success)
        assertEquals(-30, result.errorCode)
        assertEquals(PawsErrorTable.text(-30), result.errorText)
        assertNull(result.inputSha256)
        assertFalse(result.bitExact)
    }

    @Test
    fun `s16 input renders exact float32 samples to the output wav`() {
        val shorts = shortArrayOf(0, 16384, -16384, 32767)
        val s16Buf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        shorts.forEach { s16Buf.putShort(it) }
        val data = s16Buf.array()
        val outWav = outFile()
        val config = PawsRenderConfig(
            sampleRate = 48_000,
            channels = 1,
            inputFormat = PawsAbi.PCM_S16,
            outputFormat = PawsAbi.PCM_FLOAT32,
            framesPerWrite = 2,
            framesPerPull = 4,
        )
        val result = PawsOfflineRenderer(FakeTransport()).renderToWav(
            wavFile(48_000, 1, PawsAbi.PCM_S16, data),
            outWav,
            config,
        )
        assertTrue(result.message, result.success)
        assertEquals(4L, result.inputFrames)
        assertEquals(4L, result.outputFrames)
        assertEquals(sha256Hex(data), result.inputSha256)
        assertFalse(result.bitExact) // different formats, different hashes
        assertNotNull(result.outputSha256)

        val parsed = PawsWavCodec.parse(outWav.readBytes())
        assertEquals(PawsAbi.PCM_FLOAT32, parsed.format)
        assertEquals(48_000, parsed.sampleRate)
        val f = ByteBuffer.wrap(parsed.data).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0f, f.getFloat(0), 0f)
        assertEquals(0.5f, f.getFloat(4), 0f)
        assertEquals(-0.5f, f.getFloat(8), 0f)
        assertEquals(32767 / 32768f, f.getFloat(12), 0f)
    }

    @Test
    fun `float32 input encodes clamped s16 samples to the output wav`() {
        val floats = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        floatArrayOf(1f, -1f, 0.5f, 2f).forEach { floats.putFloat(it) }
        val data = floats.array()
        val outWav = outFile()
        val config = PawsRenderConfig(
            sampleRate = 44_100,
            channels = 1,
            inputFormat = PawsAbi.PCM_FLOAT32,
            outputFormat = PawsAbi.PCM_S16,
            framesPerWrite = 2,
            framesPerPull = 4,
        )
        val result = PawsOfflineRenderer(FakeTransport()).renderToWav(
            wavFile(44_100, 1, PawsAbi.PCM_FLOAT32, data),
            outWav,
            config,
        )
        assertTrue(result.message, result.success)
        val parsed = PawsWavCodec.parse(outWav.readBytes())
        assertEquals(PawsAbi.PCM_S16, parsed.format)
        val s = ByteBuffer.wrap(parsed.data).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(32767, s.getShort(0).toInt())
        assertEquals(-32767, s.getShort(2).toInt())
        assertEquals(16384, s.getShort(4).toInt())
        assertEquals(32767, s.getShort(6).toInt()) // 2f clamped to 1
        assertFalse(result.bitExact)
    }

    @Test
    fun `second render gets a fresh generation and fresh counters`() {
        val data = floatData(512, 2)
        val inWav = wavFile(44_100, 2, PawsAbi.PCM_FLOAT32, data)
        val transport = FakeTransport()
        val renderer = PawsOfflineRenderer(transport)
        val first = renderer.renderToWav(inWav, outFile(), defaultConfig())
        val second = renderer.renderToWav(inWav, outFile(), defaultConfig())
        assertTrue(first.success)
        assertTrue(second.success)
        assertEquals(1L, first.telemetry.generation)
        assertEquals(2L, second.telemetry.generation)
        assertEquals(first.telemetry.pullCount, second.telemetry.pullCount) // not accumulated
        assertEquals(first.telemetry.ringHighWaterBytes, second.telemetry.ringHighWaterBytes)
        assertTrue(second.bitExact)
        assertEquals(second.inputSha256, second.outputSha256)
    }

    @Test
    fun `prepare failure propagates with -1 and never opens`() {
        val transport = FakeTransport()
        transport.prepareResult = -1
        val result = PawsOfflineRenderer(transport).renderToWav(
            wavFile(44_100, 2, PawsAbi.PCM_FLOAT32, floatData(16, 2)),
            outFile(),
            defaultConfig(),
        )
        assertFalse(result.success)
        assertEquals(-1, result.errorCode)
        assertEquals(PawsErrorTable.text(-1), result.errorText)
        assertEquals(0L, transport.generation)
        assertFalse(transport.closed)
        assertFalse(result.bitExact)
    }
}
