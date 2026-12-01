package com.music.bitchord.playback.usb

import android.app.Application
import android.media.AudioFormat
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutputProvider
import com.decent.usbaudio.UsbAudioStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.nio.ByteBuffer

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DecentUsbAudioOutputTest {

    private class FakeStream : DecentUsbAudioOutput.DecentUsbStreamOps {
        var started = false
        var stopped = false
        var flushed = 0
        var released = false
        var rateCalls = mutableListOf<Int>()
        var lastWireFormat = -1
        var lastBytes: ByteArray? = null
        override val isAlive: Boolean get() = started && !released
        override val framesConsumed: Long get() = 48_000L
        override fun setAltSetting(altSetting: Int): Boolean = true
        override fun setSampleRate(sampleRateHz: Int, clockSourceId: Int): Boolean {
            rateCalls += sampleRateHz
            return true
        }
        override fun start(): Boolean { started = true; return true }
        override fun stop() { stopped = true }
        override fun flush() { flushed++ }
        override fun writeRawFormat(pcmBytes: ByteArray, wireFormat: Int) {
            lastWireFormat = wireFormat
            lastBytes = pcmBytes.copyOf()
        }
        override fun release() { released = true }
    }

    private fun config(
        encoding: Int = AudioFormat.ENCODING_PCM_32BIT,
        bufferSize: Int = 4096,
        sampleRate: Int = 48_000,
    ): AudioOutputProvider.OutputConfig = AudioOutputProvider.OutputConfig.Builder()
        .setEncoding(encoding)
        .setSampleRate(sampleRate)
        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
        .setBufferSize(bufferSize)
        .build()

    private fun output(
        arbiter: UsbExclusiveArbiter,
        fake: FakeStream,
        encoding: Int = AudioFormat.ENCODING_PCM_32BIT,
    ) = DecentUsbAudioOutput(
        RuntimeEnvironment.getApplication(),
        config(encoding),
        arbiter = arbiter,
        streamFactory = { _, _, _ -> fake },
    )

    @Test
    fun `open claims DECENT_UAC2_DRIVER and release hands the USB path back`() {
        val arbiter = UsbExclusiveArbiter()
        val fake = FakeStream()
        val out = output(arbiter, fake)
        out.open()
        assertEquals(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER, arbiter.currentOwner())
        assertEquals(listOf(48_000), fake.rateCalls)
        out.release()
        assertEquals(UsbExclusiveArbiter.Owner.NONE, arbiter.currentOwner())
        assertTrue(fake.released)
    }

    @Test
    fun `open without a granted DAC fails closed and releases the claim`() {
        val arbiter = UsbExclusiveArbiter()
        val out = DecentUsbAudioOutput(
            RuntimeEnvironment.getApplication(),
            config(),
            arbiter = arbiter,
            streamFactory = { _, _, _ -> null },
        )
        assertThrows(IllegalStateException::class.java) { out.open() }
        assertEquals(UsbExclusiveArbiter.Owner.NONE, arbiter.currentOwner())
    }

    @Test
    fun `write forwards raw little-endian bytes in the negotiated wire format`() {
        val arbiter = UsbExclusiveArbiter()
        val fake = FakeStream()
        val out = output(arbiter, fake, AudioFormat.ENCODING_PCM_32BIT).open()
        val payload = ByteArray(16) { (it + 1).toByte() }
        val buffer = ByteBuffer.allocateDirect(16)
        buffer.put(payload)
        buffer.flip()
        assertTrue(out.write(buffer, 1, 0))
        assertEquals(UsbAudioStream.FMT_S32_LE, fake.lastWireFormat)
        assertArrayEquals(payload, fake.lastBytes)
        assertFalse(buffer.hasRemaining())
        assertFalse(out.isStalled)

        val out16 = output(arbiter, FakeStream(), AudioFormat.ENCODING_PCM_16BIT).open()
        assertEquals(UsbAudioStream.FMT_S16_LE, out16.wireFormat)
        val out24 = output(arbiter, FakeStream(), AudioFormat.ENCODING_PCM_24BIT_PACKED).open()
        assertEquals(UsbAudioStream.FMT_S24_3LE, out24.wireFormat)
    }

    @Test
    fun `follows the track rate and never forces 48 kHz`() {
        val arbiter = UsbExclusiveArbiter()
        for (rate in listOf(44_100, 48_000, 96_000, 192_000)) {
            val fake = FakeStream()
            val out = DecentUsbAudioOutput(
                RuntimeEnvironment.getApplication(),
                config(sampleRate = rate),
                arbiter = arbiter,
                streamFactory = { _, _, _ -> fake },
            ).open()
            assertEquals("track rate $rate must be requested", listOf(rate), fake.rateCalls)
            out.release()
        }
    }

    @Test
    fun `Decent ownership is published only after PCM reaches the endpoint`() {
        val arbiter = UsbExclusiveArbiter()
        var owned = 0
        var releasedReason: String? = null
        val fake = FakeStream()
        val out = DecentUsbAudioOutput(
            RuntimeEnvironment.getApplication(),
            config(),
            arbiter = arbiter,
            streamFactory = { _, _, _ -> fake },
            onOwnsEndpoint = { owned++ },
            onReleasedEndpoint = { releasedReason = it },
        ).open()
        // Opening alone is not proof: the AudioTrack/mixer path may still be
        // the one carrying audio, so nothing may claim "Decent UAC2" yet.
        assertEquals(0, owned)

        val buffer = ByteBuffer.allocateDirect(16).apply { put(ByteArray(16)); flip() }
        assertTrue(out.write(buffer, 1, 0))
        assertEquals(1, owned)
        // Repeated writes must not repeat the ownership signal.
        val second = ByteBuffer.allocateDirect(16).apply { put(ByteArray(16)); flip() }
        assertTrue(out.write(second, 1, 0))
        assertEquals(1, owned)

        out.release()
        assertEquals(1, owned)
        assertTrue(releasedReason != null)
    }

    @Test
    fun `open failure surfaces the exact reason`() {
        val arbiter = UsbExclusiveArbiter()
        var releasedReason: String? = null
        val out = DecentUsbAudioOutput(
            RuntimeEnvironment.getApplication(),
            config(sampleRate = 96_000),
            arbiter = arbiter,
            streamFactory = { _, _, _ -> null },
            onReleasedEndpoint = { releasedReason = it },
        )
        val error = assertThrows(IllegalStateException::class.java) { out.open() }
        assertTrue(error.message.orEmpty().contains("96"))
        assertTrue(error.message.orEmpty().contains("no granted UAC2 DAC"))
        assertEquals(error.message, out.lastFailureReason)
        assertTrue(releasedReason.orEmpty().contains("no granted UAC2 DAC"))
        assertEquals(UsbExclusiveArbiter.Owner.NONE, arbiter.currentOwner())
    }

    @Test
    fun `transport controls and position come from the stream`() {
        val arbiter = UsbExclusiveArbiter()
        val fake = FakeStream()
        val out = output(arbiter, fake).open()
        out.play()
        assertTrue(fake.started)
        out.flush()
        assertEquals(1, fake.flushed)
        out.pause()
        assertTrue(fake.stopped)
        // 48000 consumed frames at 48kHz == exactly 1 second.
        assertEquals(1_000_000L, out.getPositionUs())
        assertEquals(48_000, out.getSampleRate())
        // 4096 bytes / (2ch * 4B) == 512 frames.
        assertEquals(512L, out.getBufferSizeInFrames())
        assertFalse(out.isOffloadedPlayback())
    }

    @Test
    fun `reuse requires matching encoding rate and channels`() {
        val arbiter = UsbExclusiveArbiter()
        val out = output(arbiter, FakeStream()).open()
        val same = config()
        val otherRate = config().buildUpon().setSampleRate(96_000).build()
        val pcm16 = config(AudioFormat.ENCODING_PCM_16BIT)
        assertTrue(out.canReuseAudioOutput(config(), formatConfig(), same))
        assertFalse(out.canReuseAudioOutput(config(), formatConfig(), otherRate))
        assertFalse(out.canReuseAudioOutput(config(), formatConfig(), pcm16))
    }

    private fun formatConfig(): AudioOutputProvider.FormatConfig {
        val format = androidx.media3.common.Format.Builder()
            .setSampleMimeType(androidx.media3.common.MimeTypes.AUDIO_RAW)
            .setPcmEncoding(AudioFormat.ENCODING_PCM_32BIT)
            .setSampleRate(48_000)
            .setChannelCount(2)
            .build()
        return AudioOutputProvider.FormatConfig.Builder(format).build()
    }
}
