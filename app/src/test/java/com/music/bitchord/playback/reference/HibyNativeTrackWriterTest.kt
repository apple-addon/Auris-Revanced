package com.music.bitchord.playback.reference

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.music.bitchord.data.settings.AppSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HibyNativeTrackWriterTest {

    private class FakeOps : HibyNativeOps() {
        data class CreateTrackCall(val sampleRate: Int, val channels: Int, val sampleBits: Int, val formatType: Int)

        val createTrackCalls = mutableListOf<CreateTrackCall>()
        var createTrackResult = 0
        val writeResults = ArrayDeque<Int>()
        var defaultWriteResult = 0
        var writeCalls = 0
        var streamStartCalls = 0
        var streamEndCalls = 0
        var prepareBufferCalls = 0
        var consumed = 0L

        override fun ensureLoaded() = Unit
        override fun prepareBuffer(capacityBytes: Int): Int {
            prepareBufferCalls++
            return 0
        }
        override fun createTrack(sampleRate: Int, channels: Int, sampleBits: Int, formatType: Int): Int {
            createTrackCalls += CreateTrackCall(sampleRate, channels, sampleBits, formatType)
            return createTrackResult
        }
        override fun writePcm(buffer: ByteBuffer, byteCount: Int): Int {
            // Like the real JNI entry point, this does not move the Java
            // buffer position; HibyNativeTrackWriter owns that.
            writeCalls++
            return if (writeResults.isNotEmpty()) writeResults.removeFirst() else defaultWriteResult
        }
        override fun streamStart(): Int {
            streamStartCalls++
            return 0
        }
        override fun streamEnd(): Int {
            streamEndCalls++
            return 0
        }
        override fun release(): Int = 0
        override fun destruct(): Int = 0
        override fun nowConsumed(output: LongArray): Long {
            output[0] = consumed
            return consumed
        }
        override fun closeHiby() = Unit
    }

    private lateinit var ops: FakeOps
    private var nowNanos = 0L
    private var previousLock = false

    @Before
    fun setUp() {
        previousLock = AppSettings.hibyUsbVolumeLock.value
        AppSettings.hibyUsbVolumeLock.value = false
        ops = FakeOps()
        nowNanos = 0L
        HibyNativeTrackWriter.ops = ops
        HibyNativeTrackWriter.nanoClock = { nowNanos }
        HibyNativeTrackWriter.sleeper = { ms -> nowNanos += ms * 1_000_000L }
    }

    @After
    fun tearDown() {
        HibyNativeTrackWriter.resetForTests()
        AppSettings.hibyUsbVolumeLock.value = previousLock
    }

    @Test
    fun `configure maps PCM24 and PCM32 to createTrack sampleSize with formatType 1`() {
        assertTrue(HibyNativeTrackWriter.configure(48_000, 2, 24, HibyPcmFormat.OFFICIAL_PCM_FORMAT_TYPE, 7))
        assertEquals(FakeOps.CreateTrackCall(48_000, 2, 24, 1), ops.createTrackCalls.last())
        assertEquals(HibyPcmFormat(24, 1), HibyNativeTrackWriter.currentFormat)

        assertTrue(HibyNativeTrackWriter.configure(96_000, 2, 32, 1, 7))
        assertEquals(FakeOps.CreateTrackCall(96_000, 2, 32, 1), ops.createTrackCalls.last())
        assertEquals(HibyPcmFormat(32, 1), HibyNativeTrackWriter.currentFormat)
    }

    @Test
    fun `createTrack zero is not success and the stream stays OPEN until positive nowConsumed`() {
        ops.createTrackResult = 0 // returnZeroMeansSuccess=false
        assertTrue(HibyNativeTrackWriter.configure(48_000, 2, 16, 1, 7))
        assertEquals(NativeStreamState.OPEN, ReferenceEngineLoader.status.value.hibyOutput.state)

        val buffer = ByteBuffer.allocateDirect(400) // 400 bytes / 4 bytes per frame = 100 frames
        assertEquals(0, HibyNativeTrackWriter.write(buffer, 7))
        assertEquals(0L, HibyNativeTrackWriter.positionUs())
        assertEquals(NativeStreamState.OPEN, ReferenceEngineLoader.status.value.hibyOutput.state)

        ops.consumed = 100
        assertEquals(100L * 1_000_000L / 48_000, HibyNativeTrackWriter.positionUs())
        val status = ReferenceEngineLoader.status.value.hibyOutput
        assertEquals(NativeStreamState.ACTIVE, status.state)
        assertEquals(100L, status.producedFrames)
    }

    @Test
    fun `negative createTrack result fails with the mapped error code`() {
        ops.createTrackResult = -5
        assertFalse(HibyNativeTrackWriter.configure(48_000, 2, 16, 1, 7))
        val status = ReferenceEngineLoader.status.value.hibyOutput
        assertEquals(NativeStreamState.FAILED, status.state)
        assertTrue(status.detail.orEmpty(), status.detail.orEmpty().contains("native error -5"))
    }

    @Test
    fun `write retries partial consumption with 1ms backoff inside the ceiling`() {
        assertTrue(HibyNativeTrackWriter.configure(48_000, 2, 16, 1, 7))
        ops.writeResults.addAll(listOf(600, 300, 0)) // positive result = bytes remaining
        val buffer = ByteBuffer.allocateDirect(1000)

        assertEquals(0, HibyNativeTrackWriter.write(buffer, 7))
        assertEquals(0, buffer.remaining())
        assertEquals(3, ops.writeCalls)
        assertEquals(2L * 1_000_000L, nowNanos) // two 1ms backoffs between three attempts
    }

    @Test
    fun `negative write result is returned only after the 2000ms retry ceiling`() {
        assertTrue(HibyNativeTrackWriter.configure(48_000, 2, 16, 1, 7))
        ops.defaultWriteResult = -9
        val buffer = ByteBuffer.allocateDirect(64)

        assertEquals(-9, HibyNativeTrackWriter.write(buffer, 7))
        assertEquals(2000L * 1_000_000L, nowNanos) // ceiling reached via 1ms backoffs
        assertEquals(2001, ops.writeCalls)
        val status = ReferenceEngineLoader.status.value.hibyOutput
        assertEquals(NativeStreamState.FAILED, status.state)
        assertTrue(status.detail.orEmpty(), status.detail.orEmpty().contains("native error -9"))
    }

    @Test
    fun `atomic cancel aborts the retry and preserves partial consumption`() {
        assertTrue(HibyNativeTrackWriter.configure(48_000, 2, 16, 1, 7))
        ops.writeResults.addAll(listOf(600, 600))
        HibyNativeTrackWriter.sleeper = { ms ->
            nowNanos += ms * 1_000_000L
            HibyNativeTrackWriter.stop(7) // sets the atomic cancel flag
        }
        val buffer = ByteBuffer.allocateDirect(1000)

        val result = HibyNativeTrackWriter.write(buffer, 7)
        assertEquals(600, result) // positive remaining bytes, not a failure
        assertEquals(400, buffer.position())
        assertEquals(600, buffer.remaining())
    }

    @Test
    fun `same-format flush drains ring-resets and restarts without createTrack`() {
        assertTrue(HibyNativeTrackWriter.configure(48_000, 2, 16, 1, 7))
        val createCallsBefore = ops.createTrackCalls.size
        val buffer = ByteBuffer.allocateDirect(400)
        assertEquals(0, HibyNativeTrackWriter.write(buffer, 7))
        ops.consumed = 100 // fully drained: no pending data

        assertTrue(HibyNativeTrackWriter.flush(7, 48_000, 2, 16, 1))
        assertEquals(createCallsBefore, ops.createTrackCalls.size) // no configure/createTrack
        assertEquals(1, ops.streamEndCalls)
        assertEquals(2, ops.prepareBufferCalls) // configure + flush ring reset
        assertEquals(1, ops.streamStartCalls)
        assertEquals(NativeStreamState.OPEN, ReferenceEngineLoader.status.value.hibyOutput.state)
    }

    @Test
    fun `different-format flush reconfigures the track`() {
        assertTrue(HibyNativeTrackWriter.configure(48_000, 2, 16, 1, 7))
        assertTrue(HibyNativeTrackWriter.flush(7, 96_000, 2, 24, 1))
        assertEquals(FakeOps.CreateTrackCall(96_000, 2, 24, 1), ops.createTrackCalls.last())
        assertEquals(HibyPcmFormat(24, 1), HibyNativeTrackWriter.currentFormat)
    }

    @Test
    fun `pause watchdog ends the stream and freezes the clock after a 250ms stall`() {
        assertTrue(HibyNativeTrackWriter.configure(48_000, 2, 16, 1, 7))
        val buffer = ByteBuffer.allocateDirect(400)
        assertEquals(0, HibyNativeTrackWriter.write(buffer, 7))
        ops.consumed = 100
        val active = HibyNativeTrackWriter.positionUs()
        assertEquals(100L * 1_000_000L / 48_000, active)
        assertEquals(NativeStreamState.ACTIVE, ReferenceEngineLoader.status.value.hibyOutput.state)

        HibyNativeTrackWriter.pause(7)
        nowNanos += 300L * 1_000_000L // stall longer than the 250ms watchdog
        assertEquals(active, HibyNativeTrackWriter.positionUs()) // streamEnd fired, clock frozen
        assertEquals(1, ops.streamEndCalls)
        nowNanos += 5_000L * 1_000_000L
        assertEquals(active, HibyNativeTrackWriter.positionUs()) // still frozen

        HibyNativeTrackWriter.start(7) // resume -> streamStart
        assertEquals(1, ops.streamStartCalls)
        val more = ByteBuffer.allocateDirect(400)
        assertEquals(0, HibyNativeTrackWriter.write(more, 7))
        ops.consumed = 150
        val resumed = HibyNativeTrackWriter.positionUs()
        assertEquals(150L * 1_000_000L / 48_000, resumed)
        assertTrue(resumed > active)
    }

    @Test
    fun `preferred device is stored and reschedules only on a changed id`() {
        assertTrue(HibyNativeTrackWriter.configure(48_000, 2, 16, 1, 7))
        assertFalse(HibyNativeTrackWriter.setPreferredDevice(7, 0)) // unchanged default id
        assertTrue(HibyNativeTrackWriter.setPreferredDevice(7, 31))
        assertEquals(31, HibyNativeTrackWriter.pendingDeviceId)
        assertTrue(HibyNativeTrackWriter.reconfigurePending)
        assertFalse(HibyNativeTrackWriter.setPreferredDevice(7, 31)) // same id: no reschedule
        assertTrue(HibyNativeTrackWriter.consumeReconfigurePending())
        assertFalse(HibyNativeTrackWriter.reconfigurePending)
        assertTrue(HibyNativeTrackWriter.setPreferredDevice(7, 32))
        assertFalse(HibyNativeTrackWriter.setPreferredDevice(99, 55)) // foreign owner
    }

    @Test
    fun `setVolume routes by the USB volume lock and publishes the domain with readback`() {
        assertTrue(HibyNativeTrackWriter.configure(48_000, 2, 16, 1, 7))
        var routedKey: String? = null
        var routedValue = -1
        HibyNativeTrackWriter.volumeSink = { key, value -> routedKey = key; routedValue = value; value }

        AppSettings.hibyUsbVolumeLock.value = true
        HibyNativeTrackWriter.setVolume(7, 0.5f)
        assertEquals("set_hardware_vol", routedKey)
        assertEquals(50, routedValue)
        assertEquals(HibyVolumeState(HibyVolumeDomain.HARDWARE, 50, 50), HibyNativeTrackWriter.volumeState.value)

        AppSettings.hibyUsbVolumeLock.value = false
        HibyNativeTrackWriter.setVolume(7, 1f)
        assertEquals("set_digital_vol", routedKey)
        assertEquals(100, routedValue)
        assertEquals(HibyVolumeState(HibyVolumeDomain.DIGITAL, 100, 100), HibyNativeTrackWriter.volumeState.value)
    }

    @Test
    fun `setVolume without a loaded host publishes NONE and never touches PCM`() {
        assertTrue(HibyNativeTrackWriter.configure(48_000, 2, 16, 1, 7))
        HibyNativeTrackWriter.volumeSink = { _, _ -> null } // ReferenceEngineLoader.hibyHost == null
        HibyNativeTrackWriter.setVolume(7, 0.5f)
        assertEquals(HibyVolumeDomain.NONE, HibyNativeTrackWriter.volumeState.value.domain)
        assertEquals(-1, HibyNativeTrackWriter.volumeState.value.readback)
    }

    @Test
    fun `frame math uses bytesPerSample from sampleBits`() {
        assertTrue(HibyNativeTrackWriter.configure(48_000, 2, 24, 1, 7))
        val buffer = ByteBuffer.allocateDirect(600) // 600 / (2ch * 3B) = 100 frames
        assertEquals(0, HibyNativeTrackWriter.write(buffer, 7))
        ops.consumed = 100
        assertEquals(100L * 1_000_000L / 48_000, HibyNativeTrackWriter.positionUs())
    }

    @Test
    fun `write with a foreign owner returns the no-track sentinel`() {
        assertTrue(HibyNativeTrackWriter.configure(48_000, 2, 16, 1, 7))
        val buffer = ByteBuffer.allocateDirect(64)
        assertEquals(HibyErrorCodes.NO_TRACK_FOR_OWNER, HibyNativeTrackWriter.write(buffer, 8))
    }

    @Test
    fun `error codes describe zero and negatives without inventing vendor codes`() {
        assertFalse(HibyErrorCodes.isFailure(0))
        assertTrue(HibyErrorCodes.isFailure(-1))
        assertTrue(HibyErrorCodes.describe(0).contains("not success"))
        assertTrue(HibyErrorCodes.describe(-42).contains("-42"))
        assertEquals("no HiBy track configured for this owner", HibyErrorCodes.describe(HibyErrorCodes.NO_TRACK_FOR_OWNER))
    }
}
