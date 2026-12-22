package com.music.bitchord.data.settings

import com.music.bitchord.ui.audiophile.AudiophileAudioState
import com.music.bitchord.ui.audiophile.EqValueLabels
import com.music.bitchord.ui.audiophile.normalized
import org.junit.Assert.assertEquals
import org.junit.Test

class PawsSettingsSnapshotTest {
    @Test fun newPawsSettingsSurviveSaveAndLoad() {
        val base = AudiophileAudioState()
        val state = base.copy(
            equalizer = base.equalizer.copy(
                toneBassHz = 120, toneBassQ = 1.25f, toneTrebleHz = 8_000, toneTrebleQ = 0.4f,
                eqValueLabels = EqValueLabels.PERCENT, toneValueLabels = EqValueLabels.HIDDEN,
                autoSave = true, smoothGains = false,
            ),
            resampler = base.resampler.copy(steepFilterEnabled = true),
            advancedTweaks = base.advancedTweaks.copy(pauseOnVolume = true, musicFxEnabled = true),
        )
        val back = decodeAudiophileSnapshot(encodeAudiophileSnapshot(state))
        assertEquals(state.equalizer, back.equalizer)
        assertEquals(true, back.resampler.steepFilterEnabled)
        assertEquals(true, back.advancedTweaks.pauseOnVolume)
        assertEquals(true, back.advancedTweaks.musicFxEnabled)
    }

    @Test fun toneRangesFollowPoweramp() {
        val eq = AudiophileAudioState().equalizer
            .copy(toneBassHz = 5, toneBassQ = 9f, toneTrebleHz = 30_000, toneTrebleQ = 0.01f, firstFrequencyHz = 1000)
            .normalized()
        assertEquals(20, eq.toneBassHz)
        assertEquals(2f, eq.toneBassQ)
        assertEquals(15_000, eq.toneTrebleHz)
        assertEquals(0.1f, eq.toneTrebleQ)
        assertEquals(400, eq.firstFrequencyHz)
    }
}
