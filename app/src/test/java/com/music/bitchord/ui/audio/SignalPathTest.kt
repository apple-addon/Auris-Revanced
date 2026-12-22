package com.music.bitchord.ui.audio

import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.audio.TransportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalPathTest {

    @Test
    fun `default snapshot maps onto the frozen four stage labels with honest statuses`() {
        val stages = AudioOutputStatus.Snapshot().toSignalPathStages()

        assertEquals(
            listOf("Source", "Decoder", "Sound processing", "Final sink"),
            with(stages) { listOf(source.label, decoder.label, engine.label, sink.label) },
        )
        assertEquals(AudioOutputStatus.StageStatus.UNKNOWN, stages.source.status)
        assertEquals(AudioOutputStatus.StageStatus.UNKNOWN, stages.decoder.status)
        // dspAvailable defaults to true, so the engine is ready, not unknown.
        assertEquals(AudioOutputStatus.StageStatus.READY, stages.engine.status)
        assertEquals(AudioOutputStatus.StageStatus.UNKNOWN, stages.sink.status)
    }

    @Test
    fun `a decoded track readies the source and activates the decoder`() {
        val stages = AudioOutputStatus.Snapshot(
            decoderName = "ffmpeg",
            decoderOutputEncoding = "Float32",
        ).toSignalPathStages()

        assertEquals(AudioOutputStatus.StageStatus.READY, stages.source.status)
        assertEquals(AudioOutputStatus.StageStatus.ACTIVE, stages.decoder.status)
        assertEquals("Float32", stages.decoder.format)
        assertEquals("ffmpeg", stages.decoder.detail)
    }

    @Test
    fun `bypassed dsp marks the engine stage bypassed`() {
        val stages = AudioOutputStatus.Snapshot(
            dspAvailable = true,
            dspBypassed = true,
        ).toSignalPathStages()

        assertEquals(AudioOutputStatus.StageStatus.BYPASSED, stages.engine.status)
    }

    @Test
    fun `unavailable dsp leaves the engine unknown rather than ready`() {
        val stages = AudioOutputStatus.Snapshot(dspAvailable = false).toSignalPathStages()
        assertEquals(AudioOutputStatus.StageStatus.UNKNOWN, stages.engine.status)
    }

    @Test
    fun `direct or usb transport activates the final sink`() {
        val direct = AudioOutputStatus.Snapshot(directPlaybackActual = true).toSignalPathStages()
        assertEquals(AudioOutputStatus.StageStatus.ACTIVE, direct.sink.status)

        val usb = AudioOutputStatus.Snapshot(transportType = TransportType.DIRECT_USB).toSignalPathStages()
        assertEquals(AudioOutputStatus.StageStatus.ACTIVE, usb.sink.status)
    }

    @Test
    fun `sink detail carries the device and any fallback reason`() {
        val stages = AudioOutputStatus.Snapshot(
            deviceName = "USB DAC",
            fallbackDetail = "Route does not advertise Float32",
        ).toSignalPathStages()

        val detail = stages.sink.detail.orEmpty()
        assertTrue(detail.contains("USB DAC"))
        assertTrue(detail.contains("Route does not advertise Float32"))
    }

    @Test
    fun `sink format names the negotiated encoding and rate`() {
        val stages = AudioOutputStatus.Snapshot(
            actualEncoding = android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED,
            actualSampleRateHz = 96_000,
        ).toSignalPathStages()

        assertEquals(AudioOutputStatus.StageStatus.ACTIVE, stages.sink.status)
        val format = stages.sink.format.orEmpty()
        assertTrue(format.contains("24-bit PCM"))
        assertTrue(format.contains("96.0 kHz"))
    }
}
