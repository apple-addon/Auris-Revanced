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

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AurisAudioOutputProviderTest {
    private var previousQualityOptions = false
    private lateinit var previousDriver: OutputDriver
    private var previousFixedRate = 0
    private lateinit var previousEngineMode: AudioEngineMode
    private lateinit var previousPawsModules: PowerampEqState
    private lateinit var previousMseb: MsebState

    /** Router with a USB DAC present, so the USB routes resolve. */
    private fun testRouter() = UnifiedAudioGraphRouter(
        arbiter = UsbExclusiveArbiter(),
        usbPresent = { true },
    )

    private fun provider() = AurisAudioOutputProvider(
        RuntimeEnvironment.getApplication(),
        router = testRouter(),
    )

    @Before
    fun saveSettings() {
        previousQualityOptions = AppSettings.qualityOptions.value
        previousDriver = AppSettings.outputDriver.value
        previousFixedRate = AppSettings.hibyFixedOutputRateHz.value
        previousEngineMode = AppSettings.audioEngineMode.value
        AppSettings.qualityOptions.value = true
        AppSettings.outputDriver.value = OutputDriver.AUDIO_TRACK
        AppSettings.hibyFixedOutputRateHz.value = 0
        previousPawsModules = AppSettings.powerampEqState.value
        previousMseb = AppSettings.hibyMsebState.value
        AppSettings.audioEngineMode.value = AudioEngineMode.UNIFIED_MASTER
        AppSettings.powerampEqState.value = PowerampEqState(equEnabled = false, toneEnabled = false)
        AppSettings.hibyMsebState.value = MsebState(enabled = false)
    }

    @After
    fun restoreSettings() {
        AppSettings.qualityOptions.value = previousQualityOptions
        AppSettings.outputDriver.value = previousDriver
        AppSettings.hibyFixedOutputRateHz.value = previousFixedRate
        AppSettings.audioEngineMode.value = previousEngineMode
        AppSettings.powerampEqState.value = previousPawsModules
        AppSettings.hibyMsebState.value = previousMseb
    }

    @Test
    fun `DSP to USB keeps each source depth as is and is offload free`() {
        AppSettings.audioEngineMode.value = AudioEngineMode.UNIFIED_MASTER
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
