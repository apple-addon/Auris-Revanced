package com.music.bitchord.playback.audio

import com.music.bitchord.ui.audiophile.AudioOutputRouteId
import com.music.bitchord.ui.audiophile.AudiophileAudioDefaults
import com.music.bitchord.ui.audiophile.AudiophileAudioState
import com.music.bitchord.ui.audiophile.OutputDeviceKind
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampEqState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What each Audiophile option does to the numbers the engine is given. */
class EngineOptionsTest {
    private val profile = AudiophileAudioDefaults.defaultProfile(AudioOutputRouteId.AUDIO_TRACK, OutputDeviceKind.SPEAKER)
    private val base = AudiophileAudioState()

    private fun options(
        state: AudiophileAudioState = base,
        bluetooth: Boolean = false,
        level: Float = 1f,
        profile: com.music.bitchord.ui.audiophile.OutputDeviceProfile? = this.profile,
    ) = EngineOptions.from(state, profile, bluetooth, level)

    private fun volume(change: com.music.bitchord.ui.audiophile.DirectVolumeControlState.() -> com.music.bitchord.ui.audiophile.DirectVolumeControlState) =
        base.copy(directVolumeControl = base.directVolumeControl.change())

    private fun config(options: EngineOptions, bass: Float = 0.4f) = AurisDspProcessor().buildConfig(
        PowerampEqState(equEnabled = false, toneEnabled = true, bassGain = bass),
        MsebState(),
        48_000,
        2,
        options,
    )

    @Test
    fun `untouched settings leave the engine as it was`() {
        assertEquals(EngineOptions(), options())
        assertEquals(EngineOptions(), options(bluetooth = true))
        assertEquals(0.0, config(options())[HEADROOM], 0.0)
        assertEquals(1.0, config(options())[PRECISION], 0.0)
    }

    @Test
    fun `64-bit off asks for the 32-bit engine`() {
        val off = base.copy(bitPerfect = base.bitPerfect.copy(pipeline64Enabled = false))
        assertFalse(options(off).precision64)
        assertEquals(0.0, config(options(off))[PRECISION], 0.0)
    }

    @Test
    fun `smooth gains eases boosts near full volume only`() {
        val on = base.copy(equalizer = base.equalizer.copy(smoothGains = true))
        assertEquals(1.0, options(on, level = 0.3f).boostScale, 1e-9)
        assertEquals(1.0, options(on, level = 0.7f).boostScale, 1e-6)
        assertEquals(0.75, options(on, level = 0.85f).boostScale, 1e-6)
        assertEquals(0.5, options(on, level = 1f).boostScale, 1e-9)
        // 0.4 of a 22.5 dB knob is 9 dB; half of that at the top.
        assertEquals(9.0, config(options(on, level = 0.2f))[FIRST_BAND_GAIN], 1e-5)
        assertEquals(4.5, config(options(on, level = 1f))[FIRST_BAND_GAIN], 1e-5)
    }

    @Test
    fun `no DVC makes room for boosts and nothing else`() {
        val off = volume { copy(dvcEnabled = false) }
        assertEquals(-6.0, config(options(off))[HEADROOM], 1e-9)
        // A small boost needs less, and a flat equalizer none at all.
        assertEquals(-2.25, config(options(off), bass = 0.1f)[HEADROOM], 1e-5)
        assertEquals(0.0, config(options(off), bass = 0f)[HEADROOM], 0.0)
        // The slider sets how much.
        assertEquals(-3.0, config(options(volume { copy(dvcEnabled = false, noDvcHeadroomGainDb = -3f) }))[HEADROOM], 1e-9)
        // The listener's own preamp cut already made the room.
        assertEquals(0.0, EngineOptions(boostHeadroomDb = -6.0).headroomDb(5.0, -5.0) { error("unused") }, 1e-9)
    }

    @Test
    fun `an output can refuse DVC and the headroom on its own`() {
        assertEquals(-6.0, options(profile = profile.copy(noDvc = true)).boostHeadroomDb, 1e-9)
        assertEquals(0.0, options(profile = profile.copy(noDvc = true, noHeadroomGain = true)).boostHeadroomDb, 1e-9)
    }

    @Test
    fun `bluetooth loses DVC only when its volume is synced and the option says so`() {
        val synced = volume { copy(bluetoothAbsoluteVolumeEnabled = true) }
        assertEquals(-6.0, options(synced, bluetooth = true).boostHeadroomDb, 1e-9)
        assertEquals(0.0, options(synced, bluetooth = false).boostHeadroomDb, 1e-9)
        val allowed = volume { copy(bluetoothAbsoluteVolumeEnabled = true, noDvcForBluetoothAbsoluteVolume = false) }
        assertEquals(0.0, options(allowed, bluetooth = true).boostHeadroomDb, 1e-9)
    }

    @Test
    fun `volume compensation takes back the loudness a boost adds`() {
        val on = volume { copy(volumeCompensationEnabled = true) }
        assertTrue(options(on).matchLoudness)
        assertFalse(options(volume { copy(volumeCompensationEnabled = true, dvcEnabled = false) }).matchLoudness)
        val lowered = config(options(on))[HEADROOM]
        assertTrue("$lowered", lowered < -0.5 && lowered > -9.0)
        assertEquals(0.0, config(options(on), bass = 0f)[HEADROOM], 0.0)
        // The same boost everywhere is exactly that much louder.
        val everywhere = listOf(doubleArrayOf(20.0, 6.0, 0.7, 1.0, 0.0, 1.0), doubleArrayOf(20.0, 6.0, 0.7, 2.0, 0.0, 1.0))
        assertEquals(6.0, loudnessRiseDb(everywhere, 48_000), 0.5)
    }

    private companion object {
        const val HEADROOM = 3
        const val PRECISION = 26
        const val FIRST_BAND_GAIN = 29
    }
}
