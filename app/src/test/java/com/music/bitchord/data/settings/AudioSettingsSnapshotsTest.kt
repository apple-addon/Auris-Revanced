package com.music.bitchord.data.settings

import com.music.bitchord.playback.audio.drivers.DsdPackingMode
import com.music.bitchord.playback.usb.UsbAsyncFeedbackMode
import com.music.bitchord.playback.usb.UsbRateSwitchSequence
import com.music.bitchord.ui.audiophile.AudioOutputRouteId
import com.music.bitchord.ui.audiophile.AudioOutputRouteState
import com.music.bitchord.ui.audiophile.AudiophileAudioState
import com.music.bitchord.ui.audiophile.AutoAdvanceFading
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampEqState
import com.music.bitchord.ui.reference.normalized
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioSettingsSnapshotsTest {
    @Test
    fun `reference editor snapshots round trip without aliasing bands`() {
        val poweramp = PowerampEqState(
            parametricMode = true,
            preampDb = 2.5f,
            bands = PowerampEqState().bands.mapIndexed { index, band ->
                band.copy(gainDb = index - 4f)
            },
        )
        val decodedPoweramp = decodePowerampEqSnapshot(encodePowerampEqSnapshot(poweramp))
        assertEquals(poweramp.normalized(), decodedPoweramp)

        val mseb = MsebState(enabled = false, presetName = "Night", range = 3, values = List(10) { it - 5f })
        assertEquals(mseb.normalized(), decodeMsebSnapshot(encodeMsebSnapshot(mseb)))

    }

    @Test
    fun `v1 tone decibels migrate to native gains`() {
        val decoded = decodePowerampEqSnapshot(
            "{\"v\":1,\"bass\":6.0,\"treble\":-3.0,\"width\":-1.0,\"tempo\":2.5}",
        )
        assertEquals(0.5f, decoded.bassGain, 0.0001f)
        assertEquals(0f, decoded.trebleGain, 0.0001f)
        assertEquals(0f, decoded.stereoWidth, 0.0001f)
        assertEquals(2.5f, decoded.tempo, 0.0001f)
    }

    @Test
    fun `audiophile snapshot retains policies and route configuration but not runtime status`() {
        val state = AudiophileAudioState(
            qualityOptionsEnabled = true,
            crossfadeFadeGapless = AudiophileAudioState().crossfadeFadeGapless.copy(
                autoAdvanceFading = AutoAdvanceFading.CROSSFADE,
                crossfadeLengthMs = 7_500,
            ),
            outputs = AudiophileAudioState().outputs.map { route ->
                if (route.id == AudioOutputRouteId.AAUDIO) {
                    route.copy(enabled = true)
                } else {
                    route
                }
            },
        )
        val decoded = decodeAudiophileSnapshot(encodeAudiophileSnapshot(state))
        assertTrue(decoded.qualityOptionsEnabled)
        assertEquals(7_500, decoded.crossfadeFadeGapless.crossfadeLengthMs)
        assertTrue(decoded.outputs.first { it.id == AudioOutputRouteId.AAUDIO }.enabled)
        assertTrue(decoded.outputs.all { it.actualIsRuntimeOnly })
    }

    @Test
    fun `usb portability controls round trip with the advanced snapshot`() {
        val base = AudiophileAudioState()
        val state = base.copy(
            advancedTweaks = base.advancedTweaks.copy(
                usbAsyncFeedbackMode = UsbAsyncFeedbackMode.NOMINAL,
                usbRateSwitchSequence = UsbRateSwitchSequence.DROP_ALT_FIRST,
                usbPllSettleMs = 70,
                dsdPackingMode = DsdPackingMode.U32_LE,
            ),
        )
        val decoded = decodeAudiophileSnapshot(encodeAudiophileSnapshot(state))
        assertEquals(UsbAsyncFeedbackMode.NOMINAL, decoded.advancedTweaks.usbAsyncFeedbackMode)
        assertEquals(
            UsbRateSwitchSequence.DROP_ALT_FIRST,
            decoded.advancedTweaks.usbRateSwitchSequence,
        )
        assertEquals(70, decoded.advancedTweaks.usbPllSettleMs)
        assertEquals(DsdPackingMode.U32_LE, decoded.advancedTweaks.dsdPackingMode)
    }

    @Test
    fun `legacy fixed 48k profiles migrate to auto`() {
        val base = AudiophileAudioState()
        val state = base.copy(
            outputs = base.outputs.map { route ->
                if (route.id == AudioOutputRouteId.USB_EXCLUSIVE) {
                    route.copy(
                        profiles = route.profiles.map { profile ->
                            profile.copy(
                                sampleRateHz = 48_000,
                                sampleFormat = com.music.bitchord.ui.audiophile.OutputSampleFormat.PCM_24,
                            )
                        },
                    )
                } else {
                    route
                }
            },
        )
        val legacyJson = encodeAudiophileSnapshot(state).replaceFirst("\"v\":2", "\"v\":1")
        val decoded = decodeAudiophileSnapshot(legacyJson)
        val usb = decoded.outputs.first { it.id == AudioOutputRouteId.USB_EXCLUSIVE }
            .profiles.first()
        assertEquals(0, usb.sampleRateHz)
        assertEquals(com.music.bitchord.ui.audiophile.OutputSampleFormat.AUTO, usb.sampleFormat)
    }

    @Test
    fun ` malformed snapshots fail to neutral defaults`() {
        assertEquals(PowerampEqState(), decodePowerampEqSnapshot("not-json"))
        assertEquals(MsebState(), decodeMsebSnapshot("{\"v\":99}"))
        assertFalse(decodeAudiophileSnapshot(null).qualityOptionsEnabled)
    }

    private val AudioOutputRouteState.actualIsRuntimeOnly: Boolean
        get() = status.name == "UNKNOWN" || status.name == "AVAILABLE"

    @Test
    fun `an old save's dead switches do not change the sound`() {
        // "pipeline64" and "smoothGains" were stored while neither did
        // anything. The engine ran in 64-bit with full boosts, and still does.
        val old = encodeAudiophileSnapshot(AudiophileAudioState())
            .replace("\"engine64\":true", "\"pipeline64\":false")
            .replace("\"smoothBoosts\":false", "\"smoothGains\":true")
        val decoded = decodeAudiophileSnapshot(old)
        assertTrue(decoded.bitPerfect.pipeline64Enabled)
        assertTrue(!decoded.equalizer.smoothGains)
        val off = AudiophileAudioState().let {
            it.copy(
                bitPerfect = it.bitPerfect.copy(pipeline64Enabled = false),
                equalizer = it.equalizer.copy(smoothGains = true),
            )
        }
        val back = decodeAudiophileSnapshot(encodeAudiophileSnapshot(off))
        assertTrue(!back.bitPerfect.pipeline64Enabled)
        assertTrue(back.equalizer.smoothGains)
    }
}
