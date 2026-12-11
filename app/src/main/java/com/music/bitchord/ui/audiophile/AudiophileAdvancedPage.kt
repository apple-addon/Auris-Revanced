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
        AudiophileChoiceChips(
            label = "Volume Levels",
            // Poweramp's list (pref_volume_levels_values); an older stored
            // value stays selectable so it is never shown as unset.
            options = (listOf(0, 30, 51, 76, 101) + settings.volumeLevels).distinct().sorted(),
            selected = settings.volumeLevels,
            onSelect = callbacks.onVolumeLevelsChange,
            optionLabel = { value -> if (value == 0) "Default" else "$value steps" },
        )
        AudiophileIntSliderRow(
            label = "Volume steps",
            value = settings.volumeSteps,
            range = 0..256,
            valueText = if (settings.volumeSteps == 0) "System default" else "${settings.volumeSteps} steps",
            subtitle = "Independent custom hardware-volume granularity; 0 uses the system default.",
            onValueChange = callbacks.onVolumeStepsChange,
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
            label = "Force Speaker Off (for Hi-Res Output)",
            checked = settings.forceSpeakerOff,
            onCheckedChange = callbacks.onForceSpeakerOffChange,
        )
        AudiophileSwitchRow(
            label = "Force Audio On Focus Change",
            subtitle = "Keep audio running on devices which incorrectly route focus changes.",
            checked = settings.forceAudioOnFocusChange,
            onCheckedChange = callbacks.onForceAudioOnFocusChange,
        )
        AudiophileSwitchRow(
            label = "Emulated Media Stream",
            subtitle = "Use the compatibility media stream for devices with a broken music stream.",
            checked = settings.emulatedMediaStream,
            onCheckedChange = callbacks.onEmulatedMediaStreamChange,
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
