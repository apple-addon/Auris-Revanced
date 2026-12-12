package com.music.bitchord.ui.audiophile

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.music.bitchord.playback.audio.drivers.DsdPackingMode
import com.music.bitchord.playback.usb.UsbAsyncFeedbackMode
import com.music.bitchord.playback.usb.UsbRateSwitchSequence

@Composable
fun AdvancedTweaksSettingsPage(
    settings: AdvancedTweaksState,
    callbacks: AdvancedTweaksCallbacks,
    modifier: Modifier = Modifier,
) {
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item { SystemWorkaroundsSection(settings, callbacks) }
        item { PresetResetSection(callbacks) }
        item { AudiophileRestoreButton(callbacks.onRestoreDefaults) }
    }
}

@Composable
private fun SystemWorkaroundsSection(
    settings: AdvancedTweaksState,
    callbacks: AdvancedTweaksCallbacks,
) {
    AudiophileSection(title = "System workarounds") {
        // One control: Poweramp's Volume Levels list and the custom step count
        // set the same thing (steps win when both are set), so they were two
        // rows fighting over one value.
        val effectiveSteps = if (settings.volumeSteps > 0) settings.volumeSteps else settings.volumeLevels
        AudiophileIntSliderRow(
            label = "Volume steps",
            value = effectiveSteps,
            range = 0..256,
            valueText = if (effectiveSteps == 0) "System default" else "$effectiveSteps steps",
            subtitle = "How many steps the volume keys and slider have. 0 uses the system default.",
            onValueChange = { steps ->
                callbacks.onVolumeStepsChange(steps)
                if (settings.volumeLevels != 0) callbacks.onVolumeLevelsChange(0)
            },
        )
        AudiophileSwitchRow(
            label = "MusicFX",
            subtitle = "Offer the playback session to Android system audio effects (MusicFX, Dolby, SoundAlive).",
            checked = settings.musicFxEnabled,
            onCheckedChange = callbacks.onMusicFxEnabledChange,
        )
        AudiophileSwitchRow(
            label = "Pause/Resume on Volume",
            subtitle = "Pause when volume is set to 0, resume when volume increased from 0.",
            checked = settings.pauseOnVolume,
            onCheckedChange = callbacks.onPauseOnVolumeChange,
        )
        AudiophileChoiceChips(
            label = "Audio thread priority",
            options = (-2..3).toList(),
            selected = settings.audioThreadPriority,
            onSelect = callbacks.onAudioThreadPriorityChange,
            optionLabel = ::threadPriorityLabel,
        )
        AudiophileSwitchRow(
            label = "Force Audio On Focus Change",
            subtitle = "Keep audio running on devices which incorrectly route focus changes.",
            checked = settings.forceAudioOnFocusChange,
            onCheckedChange = callbacks.onForceAudioOnFocusChange,
        )
    }
}

@Composable
private fun PresetResetSection(callbacks: AdvancedTweaksCallbacks) {
    AudiophileSection(title = "Preset maintenance") {
        AudiophileRestoreButton(
            onClick = callbacks.onResetEqualizerPresets,
            label = "Reset Equalizer Presets",
        )
        AudiophileRestoreButton(
            onClick = callbacks.onResetReverbPresets,
            label = "Reset Reverb Presets",
        )
    }
}

private fun threadPriorityLabel(value: Int): String = when (value) {
    -2 -> "Lowest"
    -1 -> "Low"
    0 -> "Normal"
    1 -> "High"
    2 -> "Higher"
    else -> "Highest"
}
