package com.music.bitchord.ui.audio

import android.media.AudioFormat
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.audio.usb.DirectUsbProbeResult
import com.music.bitchord.playback.output.NativeOutputSharing
import com.music.bitchord.playback.output.NativeOutputTelemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioDiagnosticsTest {

    @Test
    fun `buffer milliseconds are derived only from measured frames and rate`() {
        assertEquals(10, bufferMsFor(480, 48_000))
        assertEquals(80, bufferMsFor(3_840, 48_000))
        assertEquals(10, bufferMsFor(960, 96_000))
        assertNull(bufferMsFor(null, 48_000))
        assertNull(bufferMsFor(0, 48_000))
        assertNull(bufferMsFor(480, null))
        assertNull(bufferMsFor(480, 0))
    }

    @Test
    fun `dac facts come from the probe and endpoint telemetry`() {
        val snapshot = AudioOutputStatus.Snapshot(
            deviceName = "USB DAC",
            directUsbProbe = DirectUsbProbeResult(
                isViable = true,
                productName = "DAC 1",
                vendorId = 0x152a,
                productId = 0x8757,
                altSettingCount = 3,
                diagnosticReason = "viable",
            ),
        )
        val telemetry = NativeOutputTelemetry(
            driverName = "AAudio",
            sharing = NativeOutputSharing.EXCLUSIVE,
            sampleRateHz = 96_000,
            channelCount = 2,
            bitsPerSample = 32,
            bufferSizeFrames = 960,
            bufferCapacityFrames = 1_920,
            xruns = 0,
            outputFrames = 1L,
            positionUs = 1L,
            audioSessionId = 1,
            failure = null,
            released = false,
        )

        val dac = dacStreamDiagnostics(snapshot, telemetry)!!

        assertEquals("152a:8757", dac.vidPid)
        assertEquals("DAC 1", dac.productName)
        assertEquals(96_000, dac.rateHz)
        assertEquals(3, dac.alternateSettings)
        assertEquals(32, dac.bits)
        assertEquals(0L, dac.xruns)
        assertEquals(10, dac.bufferMs)
        assertEquals(true, dac.bufferInTargetRange)
        // Not exposed by the backend yet: must stay unreported, not inferred.
        assertNull(dac.clockId)
        assertNull(dac.setCurVerified)
        assertNull(dac.getCurVerified)
    }

    @Test
    fun `buffer outside the ten to eighty millisecond window is reported as such`() {
        val telemetry = NativeOutputTelemetry(
            driverName = "AAudio",
            sharing = NativeOutputSharing.SHARED,
            sampleRateHz = 48_000,
            channelCount = 2,
            bitsPerSample = 16,
            bufferSizeFrames = 9_600,
            bufferCapacityFrames = null,
            xruns = null,
            outputFrames = null,
            positionUs = null,
            audioSessionId = null,
            failure = null,
            released = false,
        )
        val dac = dacStreamDiagnostics(AudioOutputStatus.Snapshot(), telemetry)!!

        assertEquals(200, dac.bufferMs)
        assertEquals(false, dac.bufferInTargetRange)
        assertNull(dac.xruns)
    }

    @Test
    fun `no measured dac facts means no dac section`() {
        assertNull(dacStreamDiagnostics(AudioOutputStatus.Snapshot(), null))
    }

    @Test
    fun `bits fall back to the snapshot encoding when telemetry omits them`() {
        val snapshot = AudioOutputStatus.Snapshot(
            actualEncoding = AudioFormat.ENCODING_PCM_24BIT_PACKED,
            actualSampleRateHz = 48_000,
        )
        val dac = dacStreamDiagnostics(snapshot, null)!!
        assertEquals(24, dac.bits)
        assertEquals(48_000, dac.rateHz)
    }

    @Test
    fun `sha verification is only claimed when both hashes exist`() {
        val verified = NativeProbeUi(
            engine = "auriscore",
            probeResult = "OK",
            expectedSha256 = "abc",
            actualSha256 = "ABC",
            vaStatus = null,
        )
        assertEquals(true, verified.shaVerified)
        assertEquals(true, verified.probeSucceeded)
        assertNull(verified.vaStatus)

        val mismatch = verified.copy(actualSha256 = "def")
        assertEquals(false, mismatch.shaVerified)

        val missing = verified.copy(actualSha256 = null)
        assertNull(missing.shaVerified)
        assertEquals(false, missing.copy(probeResult = "dlopen failed").probeSucceeded)
    }

    @Test
    fun `empty diagnostics claim nothing`() {
        val empty = AudioDiagnosticsUiState()
        assertFalse(empty.hasAnyReport)
        assertTrue(
            AudioDiagnosticsUiState(nativeLogLines = listOf("x")).hasAnyReport,
        )
    }
}
