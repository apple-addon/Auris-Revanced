package com.music.bitchord.playback.reference

import android.app.Application
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.data.settings.ReferenceEngineMode
import com.music.bitchord.data.settings.UnifiedMasterTopology
import com.music.bitchord.playback.audio.drivers.OutputDriver
import com.music.bitchord.playback.usb.UsbExclusiveArbiter
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampEqState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.nio.ByteBuffer

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AurisAudioOutputProviderTest {
    private var previousQualityOptions = false
    private lateinit var previousMode: ReferenceEngineMode
    private lateinit var previousDriver: OutputDriver
    private var previousFixedRate = 0
    private lateinit var previousEngineMode: AudioEngineMode
    private lateinit var previousTopology: UnifiedMasterTopology
    private lateinit var previousPawsModules: PowerampEqState
    private lateinit var previousMseb: MsebState

    /** Router whose engines are "loaded" so HIBY_ONLY/CASCADE routes resolve. */
    private fun testRouter() = UnifiedAudioGraphRouter(
        arbiter = UsbExclusiveArbiter(),
        usbPresent = { true },
        hibyActive = { true },
        pawsActive = { true },
    )

    private fun provider() = AurisAudioOutputProvider(
        RuntimeEnvironment.getApplication(),
        router = testRouter(),
    )

    @Before
    fun saveSettings() {
        previousQualityOptions = AppSettings.qualityOptions.value
        previousMode = AppSettings.referenceEngineMode.value
        previousDriver = AppSettings.outputDriver.value
        previousFixedRate = AppSettings.hibyFixedOutputRateHz.value
        previousEngineMode = AppSettings.audioEngineMode.value
        previousTopology = AppSettings.unifiedMasterTopology.value
        AppSettings.qualityOptions.value = true
        AppSettings.outputDriver.value = OutputDriver.AUDIO_TRACK
        AppSettings.hibyFixedOutputRateHz.value = 0
        previousPawsModules = AppSettings.powerampEqState.value
        previousMseb = AppSettings.hibyMsebState.value
        AppSettings.audioEngineMode.value = AudioEngineMode.UNIFIED_MASTER
        AppSettings.unifiedMasterTopology.value = UnifiedMasterTopology.HIBY_ONLY
        // The module switches decide the route; these tests exercise the HiBy
        // terminal, so PAWS modules are off and the HiBy PEQ switch is on.
        AppSettings.powerampEqState.value = PowerampEqState(equEnabled = false, toneEnabled = false)
        AppSettings.hibyMsebState.value = MsebState(enabled = false)
    }

    @After
    fun restoreSettings() {
        AppSettings.qualityOptions.value = previousQualityOptions
        AppSettings.referenceEngineMode.value = previousMode
        AppSettings.outputDriver.value = previousDriver
        AppSettings.hibyFixedOutputRateHz.value = previousFixedRate
        AppSettings.audioEngineMode.value = previousEngineMode
        AppSettings.unifiedMasterTopology.value = previousTopology
        AppSettings.powerampEqState.value = previousPawsModules
        AppSettings.hibyMsebState.value = previousMseb
    }

    @Test
    fun `HiBy and Hybrid negotiate PCM16 PCM24 and PCM32 without offload or tunneling`() {
        for (mode in listOf(ReferenceEngineMode.HIBY, ReferenceEngineMode.HYBRID)) {
            AppSettings.unifiedMasterTopology.value = UnifiedMasterTopology.HIBY_ONLY
            for (encoding in listOf(
                AudioFormat.ENCODING_PCM_16BIT,
                AudioFormat.ENCODING_PCM_24BIT_PACKED,
                AudioFormat.ENCODING_PCM_32BIT,
            )) {
                AppSettings.referenceEngineMode.value = mode
                val provider = provider()
                try {
                    val formatConfig = formatConfig(encoding)
                    val support = provider.getFormatSupport(formatConfig)
                    assertEquals("$mode encoding=$encoding", AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY, support.supportLevel)
                    assertFalse(support.isFormatSupportedForOffload)
                    assertFalse(support.isGaplessSupportedForOffload)
                    assertFalse(support.isSpeedChangeSupportedForOffload)

                    val outputConfig = provider.getOutputConfig(formatConfig)
                    // The negotiated encoding is kept so the writer can map it to
                    // createTrack(sampleSize=16/24/32, formatType=1).
                    assertEquals("$mode encoding=$encoding", encoding, outputConfig.encoding)
                    assertFalse("$mode", outputConfig.isOffload)
                    assertFalse("$mode", outputConfig.isTunneling)
                    assertFalse("$mode", outputConfig.useOffloadGapless)
                } finally {
                    provider.release()
                }
            }
        }
    }

    @Test
    fun `HiBy and Hybrid reject PCM float with the unresolved formatType reason`() {
        for (mode in listOf(ReferenceEngineMode.HIBY, ReferenceEngineMode.HYBRID)) {
            AppSettings.referenceEngineMode.value = mode
            AppSettings.unifiedMasterTopology.value = UnifiedMasterTopology.HIBY_ONLY
            val provider = provider()
            try {
                val floatConfig = formatConfig(AudioFormat.ENCODING_PCM_FLOAT)
                assertEquals(
                    "$mode",
                    AudioOutputProvider.FORMAT_UNSUPPORTED,
                    provider.getFormatSupport(floatConfig).supportLevel,
                )
                try {
                    provider.getOutputConfig(floatConfig)
                    fail("$mode must reject float PCM during configuration")
                } catch (expected: AudioOutputProvider.ConfigurationException) {
                    // The official float formatType is UNRESOLVED_NO_OFFICIAL_FLOAT_CALL_SITE.
                    assertTrue(expected.message.orEmpty(), expected.message.orEmpty().contains("UNRESOLVED_NO_OFFICIAL_FLOAT_CALL_SITE"))
                }
            } finally {
                provider.release()
            }
        }
    }

    @Test
    fun `processed PCM never advertises offload across track format changes`() {
        AppSettings.referenceEngineMode.value = ReferenceEngineMode.HIBY
        AppSettings.unifiedMasterTopology.value = UnifiedMasterTopology.HIBY_ONLY
        val provider = provider()
        try {
            // A gapless transition changes rate, depth and channel count; the
            // processed path must answer "no offload" for every one of them.
            for ((rate, encoding) in listOf(
                44_100 to AudioFormat.ENCODING_PCM_16BIT,
                48_000 to AudioFormat.ENCODING_PCM_24BIT_PACKED,
                96_000 to AudioFormat.ENCODING_PCM_32BIT,
                192_000 to AudioFormat.ENCODING_PCM_16BIT,
            )) {
                val config = formatConfig(encoding, rate)
                val support = provider.getFormatSupport(config)
                assertFalse("$rate/$encoding offload", support.isFormatSupportedForOffload)
                assertFalse("$rate/$encoding gapless", support.isGaplessSupportedForOffload)
                assertFalse("$rate/$encoding speed", support.isSpeedChangeSupportedForOffload)
                val output = provider.getOutputConfig(config)
                assertFalse("$rate/$encoding output offload", output.isOffload)
                assertFalse("$rate/$encoding output tunneling", output.isTunneling)
                assertFalse("$rate/$encoding output gapless", output.useOffloadGapless)
                assertEquals("$rate/$encoding", encoding, output.encoding)
            }
        } finally {
            provider.release()
        }
    }

    @Test
    fun `USB exclusive processed route is integer and offload free`() {
        AppSettings.audioEngineMode.value = AudioEngineMode.UNIFIED_MASTER
        AppSettings.unifiedMasterTopology.value = UnifiedMasterTopology.PAWS_ONLY
        val provider = provider()
        try {
            for (encoding in listOf(
                AudioFormat.ENCODING_PCM_16BIT,
                AudioFormat.ENCODING_PCM_24BIT_PACKED,
                AudioFormat.ENCODING_PCM_32BIT,
            )) {
                val config = formatConfig(encoding, 96_000)
                val support = provider.getFormatSupport(config)
                assertEquals(AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY, support.supportLevel)
                assertFalse(support.isFormatSupportedForOffload)
                assertFalse(support.isGaplessSupportedForOffload)
                assertFalse(support.isSpeedChangeSupportedForOffload)
                val output = provider.getOutputConfig(config)
                assertEquals(encoding, output.encoding)
                assertFalse(output.isOffload)
                assertFalse(output.isTunneling)
                assertFalse(output.useOffloadGapless)
            }
        } finally {
            provider.release()
        }
    }

    @Test
    fun `HiBy rejects non-raw formats before output creation`() {
        AppSettings.referenceEngineMode.value = ReferenceEngineMode.HIBY
        AppSettings.unifiedMasterTopology.value = UnifiedMasterTopology.HIBY_ONLY
        val provider = provider()
        try {
            val aac = Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_AAC)
                .setSampleRate(48_000)
                .setChannelCount(2)
                .build()
            val formatConfig = AudioOutputProvider.FormatConfig.Builder(aac).build()
            assertEquals(
                AudioOutputProvider.FORMAT_UNSUPPORTED,
                provider.getFormatSupport(formatConfig).supportLevel,
            )
            try {
                provider.getOutputConfig(formatConfig)
                fail("HiBy must reject non-raw formats during configuration")
            } catch (_: AudioOutputProvider.ConfigurationException) {
                // Expected: getAudioOutput must never receive an advertised non-raw config.
            }
        } finally {
            provider.release()
        }
    }

    @Test
    fun `PCM write uses remaining bytes and preserves partial-write backpressure`() {
        var offeredBytes = -1
        val output = HibyAudioOutput(outputConfig(), owner = 7) { buffer, owner ->
            assertEquals(7, owner)
            offeredBytes = buffer.remaining()
            val consumed = buffer.remaining() / 2
            buffer.position(buffer.position() + consumed)
            buffer.remaining()
        }
        val buffer = ByteBuffer.allocateDirect(4096)
        buffer.position(256)

        assertFalse(output.write(buffer, 1, 0))
        assertEquals(3840, offeredBytes)
        assertEquals(256 + 1920, buffer.position())
        assertEquals(1920, buffer.remaining())
        assertTrue(output.isStalled)
    }

    @Test
    fun `PCM write completes only when native consumed the whole buffer`() {
        val output = HibyAudioOutput(outputConfig(), owner = 7) { buffer, _ ->
            buffer.position(buffer.limit())
            0
        }
        val buffer = ByteBuffer.allocateDirect(4096)

        assertTrue(output.write(buffer, 1, 0))
        assertFalse(buffer.hasRemaining())
        assertFalse(output.isStalled)
    }

    @Test
    fun `negative native result after the retry ceiling is thrown as WriteException`() {
        val output = HibyAudioOutput(outputConfig(), owner = 7) { _, _ -> -7 }
        val buffer = ByteBuffer.allocateDirect(64)
        try {
            output.write(buffer, 1, 0)
            fail("a negative writer result must surface as WriteException")
        } catch (expected: AudioOutput.WriteException) {
            assertEquals(-7, expected.errorCode)
        }
    }

    @Test
    fun `flush delegates the full format and a same-format flush never reconfigures`() {
        var flushCalls = 0
        var lastArgs: List<Int> = emptyList()
        val output = HibyAudioOutput(
            outputConfig(AudioFormat.ENCODING_PCM_24BIT_PACKED),
            owner = 7,
            flushNative = { owner, rate, ch, bits, fmt ->
                flushCalls++
                lastArgs = listOf(owner, rate, ch, bits, fmt)
                true
            },
        )
        output.flush()
        output.flush()
        assertEquals(2, flushCalls)
        // PCM24_PACKED maps to createTrack(sampleSize=24, formatType=1).
        assertEquals(listOf(7, 48_000, 2, 24, 1), lastArgs)
    }

    @Test
    fun `preferred device never throws and reschedules only on a changed id`() {
        val routed = mutableListOf<Int>()
        val output = HibyAudioOutput(
            outputConfig(),
            owner = 7,
            preferredDeviceNative = { _, id -> routed.add(id); true },
        )
        val dac = deviceInfo(31)
        output.setPreferredDevice(dac)
        output.setPreferredDevice(dac) // same id: no reschedule
        output.setPreferredDevice(null) // id 0: changed from 31
        assertEquals(listOf(31, 0), routed)
        output.setPreferredDevice(deviceInfo(32))
        assertEquals(listOf(31, 0, 32), routed)
    }

    @Test
    fun `buffer size fallback is 10ms and frame math uses the configured sample size`() {
        val stereo16 = HibyAudioOutput(outputConfig(bufferSize = 0), owner = 7)
        assertEquals(480L, stereo16.getBufferSizeInFrames()) // 48000 / 100

        val stereo24 = HibyAudioOutput(
            outputConfig(AudioFormat.ENCODING_PCM_24BIT_PACKED, bufferSize = 0),
            owner = 7,
        )
        assertEquals(480L, stereo24.getBufferSizeInFrames()) // 10ms regardless of bit depth

        val sized24 = HibyAudioOutput(
            outputConfig(AudioFormat.ENCODING_PCM_24BIT_PACKED, bufferSize = 4096),
            owner = 7,
        )
        assertEquals(4096L / 6, sized24.getBufferSizeInFrames()) // 3 bytes per sample
    }

    @Test
    fun `canReuse requires matching format and honours the forced output rate`() {
        val output = HibyAudioOutput(outputConfig(), owner = 7)
        val same = outputConfig()
        val otherRate = outputConfig().buildUpon().setSampleRate(96_000).build()
        val pcm24 = outputConfig(AudioFormat.ENCODING_PCM_24BIT_PACKED)

        assertTrue(output.canReuseAudioOutput(outputConfig(), formatConfig(AudioFormat.ENCODING_PCM_16BIT), same))
        assertFalse(output.canReuseAudioOutput(outputConfig(), formatConfig(AudioFormat.ENCODING_PCM_16BIT), otherRate))
        assertFalse(output.canReuseAudioOutput(outputConfig(), formatConfig(AudioFormat.ENCODING_PCM_16BIT), pcm24))

        // Forced rate: reuse only when both streams sit at the forced rate.
        AppSettings.hibyFixedOutputRateHz.value = 44_100
        assertFalse(output.canReuseAudioOutput(outputConfig(), formatConfig(AudioFormat.ENCODING_PCM_16BIT), same))
        val forced = outputConfig().buildUpon().setSampleRate(44_100).build()
        val forcedFormat = formatConfig(AudioFormat.ENCODING_PCM_16BIT, sampleRate = 44_100)
        assertTrue(output.canReuseAudioOutput(forced, forcedFormat, forced))
    }

    @Test
    fun `setOffloadEndOfStream does not stop the stream`() {
        var stopped = false
        val output = HibyAudioOutput(outputConfig(), owner = 7, stopNative = { stopped = true })
        output.setOffloadEndOfStream()
        assertFalse(stopped)
    }

    @Test
    fun `setVolume routes through the native volume path without software gain`() {
        var routedOwner = -1
        var routedVolume = -1f
        val output = HibyAudioOutput(
            outputConfig(),
            owner = 7,
            volumeNative = { owner, volume -> routedOwner = owner; routedVolume = volume },
        )
        output.setVolume(0.25f)
        assertEquals(7, routedOwner)
        assertEquals(0.25f, routedVolume)
    }

    @Test
    fun `buffer telemetry stays inside the 10 to 80 ms transport band`() {
        assertEquals(0, AurisAudioOutputProvider.clampBufferTelemetryMs(0))
        assertEquals(10, AurisAudioOutputProvider.clampBufferTelemetryMs(4))
        assertEquals(10, AurisAudioOutputProvider.clampBufferTelemetryMs(10))
        assertEquals(37, AurisAudioOutputProvider.clampBufferTelemetryMs(37))
        assertEquals(80, AurisAudioOutputProvider.clampBufferTelemetryMs(80))
        // A decoder/prefetch buffer (e.g. 4000 ms) must never leak into the
        // sink row as a 4-second "buffer".
        assertEquals(80, AurisAudioOutputProvider.clampBufferTelemetryMs(4000))
    }

    @Test
    fun `PURE_BIT_PERFECT route negotiates integer PCM for the decent UAC2 driver and rejects float`() {
        AppSettings.audioEngineMode.value = AudioEngineMode.PURE_BIT_PERFECT
        val provider = provider()
        try {
            for (encoding in listOf(
                AudioFormat.ENCODING_PCM_16BIT,
                AudioFormat.ENCODING_PCM_24BIT_PACKED,
                AudioFormat.ENCODING_PCM_32BIT,
            )) {
                val support = provider.getFormatSupport(formatConfig(encoding))
                assertEquals("encoding=$encoding", AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY, support.supportLevel)
                assertFalse(support.isFormatSupportedForOffload)
                assertFalse(support.isGaplessSupportedForOffload)
                assertFalse(support.isSpeedChangeSupportedForOffload)

                val outputConfig = provider.getOutputConfig(formatConfig(encoding))
                assertEquals("encoding=$encoding", encoding, outputConfig.encoding)
                assertFalse(outputConfig.isOffload)
                assertFalse(outputConfig.isTunneling)
                assertFalse(outputConfig.useOffloadGapless)
            }
            // Float has no raw wire path on the decent endpoint: fail-closed.
            assertEquals(
                AudioOutputProvider.FORMAT_UNSUPPORTED,
                provider.getFormatSupport(formatConfig(AudioFormat.ENCODING_PCM_FLOAT)).supportLevel,
            )
            try {
                provider.getOutputConfig(formatConfig(AudioFormat.ENCODING_PCM_FLOAT))
                fail("decent route must reject float during configuration")
            } catch (expected: AudioOutputProvider.ConfigurationException) {
                assertTrue(expected.message.orEmpty(), expected.message.orEmpty().contains("PCM_FLOAT"))
            }
        } finally {
            provider.release()
        }
    }

    @Test
    fun `decent route falls back to AudioTrack when no DAC is granted`() {
        AppSettings.audioEngineMode.value = AudioEngineMode.PURE_BIT_PERFECT
        // usbPresent=true but the default factory finds no USB device under
        // Robolectric, so open() must fail closed and the provider must hand
        // back the stock AudioTrack output instead of a half-open USB session.
        val provider = provider()
        try {
            val outputConfig = provider.getOutputConfig(formatConfig(AudioFormat.ENCODING_PCM_16BIT))
            val output = provider.getAudioOutput(outputConfig)
            assertFalse(output is com.music.bitchord.playback.usb.DecentUsbAudioOutput)
            output.release()
        } finally {
            provider.release()
        }
    }

    @Test
    fun `CASCADE route forces S32_LE on the output config and keeps float fail-closed`() {
        AppSettings.unifiedMasterTopology.value = UnifiedMasterTopology.CASCADE
        // Both engines have modules ON: the only honest route is the cascade.
        AppSettings.powerampEqState.value = PowerampEqState(equEnabled = true, toneEnabled = false)
        AppSettings.hibyMsebState.value = MsebState(enabled = true)
        val provider = provider()
        try {
            // The cascade transport is S32_LE: whatever integer PCM Media3
            // negotiates, the output config is forced to PCM32 so the HiBy
            // terminal runs write(sampleBits=32, formatType=1).
            val config16 = provider.getOutputConfig(formatConfig(AudioFormat.ENCODING_PCM_16BIT))
            assertEquals(AudioFormat.ENCODING_PCM_32BIT, config16.encoding)
            assertFalse(config16.isOffload)
            assertFalse(config16.isTunneling)
            assertFalse(config16.useOffloadGapless)

            val support32 = provider.getFormatSupport(formatConfig(AudioFormat.ENCODING_PCM_32BIT))
            assertEquals(AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY, support32.supportLevel)
            assertFalse(support32.isFormatSupportedForOffload)

            // Float32 stays fail-closed for the HiBy terminal on the cascade.
            assertEquals(
                AudioOutputProvider.FORMAT_UNSUPPORTED,
                provider.getFormatSupport(formatConfig(AudioFormat.ENCODING_PCM_FLOAT)).supportLevel,
            )
        } finally {
            provider.release()
        }
    }

    private fun outputConfig(
        encoding: Int = AudioFormat.ENCODING_PCM_16BIT,
        bufferSize: Int = 4096,
    ): AudioOutputProvider.OutputConfig =
        AudioOutputProvider.OutputConfig.Builder()
            .setEncoding(encoding)
            .setSampleRate(48_000)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .setBufferSize(bufferSize)
            .build()

    private fun formatConfig(encoding: Int, sampleRate: Int = 48_000): AudioOutputProvider.FormatConfig {
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(encoding)
            .setSampleRate(sampleRate)
            .setChannelCount(2)
            .build()
        return AudioOutputProvider.FormatConfig.Builder(format)
            .setEnableHighResolutionPcmOutput(true)
            .setEnableOffload(true)
            .setEnableTunneling(true)
            .setPreferredBufferSize(4096)
            .build()
    }

    private fun deviceInfo(id: Int): AudioDeviceInfo {
        // AudioDeviceInfo is final with a package-private constructor in the
        // compile-time stub; under Robolectric the instrumented class exposes
        // the public constructor and the id chain mPort.mHandle.mId.
        val handleCtor = Class.forName("android.media.AudioHandle")
            .getDeclaredConstructor(Int::class.javaPrimitiveType)
        handleCtor.isAccessible = true
        val handle = handleCtor.newInstance(id)
        val portCtor = Class.forName("android.media.AudioDevicePort").getDeclaredConstructor()
        portCtor.isAccessible = true
        val port = portCtor.newInstance()
        setField(port, "mHandle", handle)
        val infoCtor = AudioDeviceInfo::class.java.getDeclaredConstructor()
        infoCtor.isAccessible = true
        val info = infoCtor.newInstance()
        setField(info, "mPort", port)
        return info
    }

    private fun setField(target: Any, name: String, value: Any?) {
        var cls: Class<*>? = target.javaClass
        while (cls != null) {
            try {
                val field = cls.getDeclaredField(name)
                field.isAccessible = true
                field.set(target, value)
                return
            } catch (_: NoSuchFieldException) {
                cls = cls.superclass
            }
        }
        throw NoSuchFieldException(name)
    }
}
