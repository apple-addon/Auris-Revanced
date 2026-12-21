package com.music.bitchord.ui.audiophile

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.audio.audioText
import java.util.Locale

@Composable
fun EqualizerSettingsPage(
    settings: EqualizerSettingsState,
    callbacks: EqualizerSettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item { EqualizerModeSection(settings, callbacks) }
        item { EqualizerBandsSection(settings, callbacks) }
        item { EqualizerFrequencySection(settings, callbacks) }
        item { EqualizerToneSection(settings, callbacks) }
        item { EqualizerBehaviourSection(settings, callbacks) }
        item { AudiophileRestoreButton(callbacks.onRestoreDefaults) }
    }
}

@Composable
private fun EqualizerModeSection(settings: EqualizerSettingsState, callbacks: EqualizerSettingsCallbacks) {
    AudiophileSection(title = "Mode & layout") {
        AudiophileChoiceChips(
            label = "Equalizer mode",
            options = AudiophileEqualizerMode.entries,
            selected = settings.mode,
            onSelect = callbacks.onModeChange,
            optionLabel = AudiophileEqualizerMode::label,
        )
        AudiophileChoiceChips(
            label = "Layout",
            options = EqualizerLayout.entries,
            selected = settings.layout,
            onSelect = callbacks.onLayoutChange,
            optionLabel = EqualizerLayout::label,
        )
    }
}

@Composable
private fun EqualizerBandsSection(settings: EqualizerSettingsState, callbacks: EqualizerSettingsCallbacks) {
    AudiophileSection(title = "Graphic bands") {
        AudiophileSwitchRow(
            label = "Enable custom bands",
            subtitle = "Choose any count from 5 to 32 instead of a fixed layout.",
            checked = settings.customBandsEnabled,
            onCheckedChange = callbacks.onCustomBandsEnabledChange,
            enabled = settings.mode == AudiophileEqualizerMode.GRAPHIC,
        )
        if (settings.customBandsEnabled) {
            AudiophileIntSliderRow(
                label = "Custom number of bands",
                value = settings.customBandCount,
                range = 5..32,
                valueText = audioText("%1\$s bands", settings.customBandCount),
                enabled = settings.mode == AudiophileEqualizerMode.GRAPHIC,
                onValueChange = callbacks.onCustomBandCountChange,
            )
        } else {
            AudiophileChoiceChips(
                label = "Number of bands",
                options = AudiophileAudioDefaults.fixedBandCounts,
                selected = settings.bandCount,
                onSelect = callbacks.onBandCountChange,
                optionLabel = { "$it" },
                enabled = settings.mode == AudiophileEqualizerMode.GRAPHIC,
            )
        }
    }
}

@Composable
private fun EqualizerFrequencySection(
    settings: EqualizerSettingsState,
    callbacks: EqualizerSettingsCallbacks,
) {
    // Poweramp: First/Last Frequency belong to Custom Bands.
    val enabled = settings.mode == AudiophileEqualizerMode.GRAPHIC && settings.customBandsEnabled
    AudiophileSection(title = "Frequency range") {
        AudiophileIntSliderRow(
            label = "First frequency",
            value = settings.firstFrequencyHz.coerceIn(5, 400),
            range = 5..400,
            step = 5,
            steps = 0,
            valueText = formatFrequency(settings.firstFrequencyHz),
            enabled = enabled,
            onValueChange = callbacks.onFirstFrequencyHzChange,
        )
        AudiophileIntSliderRow(
            label = "Last frequency",
            value = settings.lastFrequencyHz.coerceIn(10_000, 24_000),
            range = 10_000..24_000,
            step = 100,
            steps = 0,
            valueText = formatFrequency(settings.lastFrequencyHz),
            enabled = enabled,
            onValueChange = callbacks.onLastFrequencyHzChange,
        )
    }
}

@Composable
fun ResamplerSettingsPage(
    settings: ResamplerSettingsState,
    callbacks: ResamplerSettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item {
            Text(
                text = audioText("SoX VHQ runs live at L6, after EQ, tone, sound character, spatial, reverb, " +
                    "compressor and the true-peak limiter, and before integer quantization. " +
                    "Bypass keeps the source rate and modifies zero bits."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        item { ResamplerTypeSection(settings, callbacks) }
        item { ResamplerFilterSection(settings, callbacks) }
        item { ResamplerDitherSection(settings, callbacks) }
        item {
            Text(
                text = audioText("Dither is applied by libaurisdsp only on integer USB exclusive " +
                    "output. Float32 speaker/Bluetooth output and no-dither bit-perfect " +
                    "paths add zero dither."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        item { AudiophileRestoreButton(callbacks.onRestoreDefaults) }
    }
}

@Composable
private fun ResamplerTypeSection(settings: ResamplerSettingsState, callbacks: ResamplerSettingsCallbacks) {
    AudiophileSection(title = "Resampler") {
        AudiophileChoiceChips(
            label = "Type",
            options = ResamplerType.entries,
            selected = settings.type,
            onSelect = callbacks.onTypeChange,
            optionLabel = ResamplerType::label,
        )
        AudiophileChoiceChips(
            label = "Target sample rate",
            options = ResamplerSettingsState.TARGET_RATES_HZ,
            selected = settings.targetRateHz,
            onSelect = callbacks.onTargetRateHzChange,
            optionLabel = ResamplerSettingsState::targetRateLabel,
            enabled = settings.type == ResamplerType.SOX,
            subtitle = "Source keeps the decoder rate. USB exclusive and the phone speaker " +
                "open AudioTrack at the selected rate.",
        )
    }
}

@Composable
private fun ResamplerFilterSection(settings: ResamplerSettingsState, callbacks: ResamplerSettingsCallbacks) {
    val sox = settings.type == ResamplerType.SOX
    AudiophileSection(title = "SoX filter") {
        AudiophileFloatSliderRow(
            label = "Cutoff frequency ratio",
            value = settings.cutoffFrequencyPercent,
            range = 95f..99.7f,
            steps = 46,
            valueText = String.format(Locale.US, "%.1f%%", settings.cutoffFrequencyPercent),
            enabled = sox,
            subtitle = "Factory default: 97.0%. Higher values retain more bandwidth near Nyquist.",
            onValueChange = callbacks.onCutoffFrequencyPercentChange,
        )
        AudiophileChoiceChips(
            label = "Phase response",
            options = listOf(ResamplerPhase.LINEAR, ResamplerPhase.MINIMUM),
            selected = if (settings.phase == ResamplerPhase.MINIMUM) {
                ResamplerPhase.MINIMUM
            } else {
                ResamplerPhase.LINEAR
            },
            onSelect = callbacks.onPhaseChange,
            optionLabel = ResamplerPhase::label,
            enabled = sox,
        )
    }
}

@Composable
private fun ResamplerDitherSection(settings: ResamplerSettingsState, callbacks: ResamplerSettingsCallbacks) {
    AudiophileSection(title = "Dither") {
        AudiophileSelectionGroup(
            label = "Dither mode",
            options = DitherMode.entries,
            selected = settings.dither,
            onSelect = callbacks.onDitherChange,
            optionLabel = DitherMode::label,
        )
    }
}

@Composable
fun DirectVolumeControlSettingsPage(
    settings: DirectVolumeControlState,
    callbacks: DirectVolumeControlCallbacks,
    modifier: Modifier = Modifier,
) {
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item { DirectVolumeSection(settings, callbacks) }
        item { BluetoothVolumeSection(settings, callbacks) }
        item { AudiophileRestoreButton(callbacks.onRestoreDefaults) }
    }
}

@Composable
private fun DirectVolumeSection(
    settings: DirectVolumeControlState,
    callbacks: DirectVolumeControlCallbacks,
) {
    AudiophileSection(title = "Direct Volume Control") {
        AudiophileSwitchRow(
            label = "Direct Volume Control (DVC)",
            subtitle = "Equalizer boosts play at full level and the limiter catches the peaks. Off: the song is " +
                "lowered first to make room for them.",
            checked = settings.dvcEnabled,
            onCheckedChange = callbacks.onDvcEnabledChange,
        )
        AudiophileSwitchRow(
            label = "Volume Compensation",
            subtitle = "With DVC on, lower the song by the loudness your boosts add, so the equalizer " +
                "on and off sound equally loud.",
            checked = settings.volumeCompensationEnabled,
            onCheckedChange = callbacks.onVolumeCompensationEnabledChange,
        )
        AudiophileFloatSliderRow(
            label = "No DVC Headroom Gain",
            value = settings.noDvcHeadroomGainDb,
            range = -12f..0f,
            steps = 119,
            valueText = formatDb(settings.noDvcHeadroomGainDb),
            subtitle = "Factory default: -6.0 dB. The most the song is lowered for equalizer boosts when DVC is " +
                "inactive.",
            onValueChange = callbacks.onNoDvcHeadroomGainDbChange,
        )
    }
}

@Composable
private fun BluetoothVolumeSection(
    settings: DirectVolumeControlState,
    callbacks: DirectVolumeControlCallbacks,
) {
    AudiophileSection(title = "Bluetooth Absolute Volume") {
        AudiophileSwitchRow(
            label = "Bluetooth Absolute Volume / Media Sync",
            subtitle = "Turn on if your Bluetooth device's volume moves together with the phone's.",
            checked = settings.bluetoothAbsoluteVolumeEnabled,
            onCheckedChange = callbacks.onBluetoothAbsoluteVolumeEnabledChange,
        )
        AudiophileSwitchRow(
            label = "No DVC for Bluetooth Absolute Volume",
            subtitle = "Disable DVC on Bluetooth while the option above is on.",
            checked = settings.noDvcForBluetoothAbsoluteVolume,
            onCheckedChange = callbacks.onNoDvcForBluetoothAbsoluteVolumeChange,
        )
    }
}

private fun formatFrequency(value: Int): String = if (value >= 1_000) {
    String.format(Locale.US, "%.1f kHz", value / 1_000f)
} else {
    "$value Hz"
}


/** Poweramp › Equalizer › Tone: shelf frequencies and Q (vendor gq1 ranges). */
@Composable
private fun EqualizerToneSection(settings: EqualizerSettingsState, callbacks: EqualizerSettingsCallbacks) {
    fun send(
        bassHz: Int = settings.toneBassHz,
        bassQ: Float = settings.toneBassQ,
        trebleHz: Int = settings.toneTrebleHz,
        trebleQ: Float = settings.toneTrebleQ,
    ) = callbacks.onToneChange(bassHz, (Math.round(bassQ * 100f) / 100f), trebleHz, (Math.round(trebleQ * 100f) / 100f))
    AudiophileSection(title = "Tone") {
        AudiophileIntSliderRow(
            label = "Bass frequency",
            value = settings.toneBassHz,
            range = 20..250,
            steps = 0,
            valueText = "${settings.toneBassHz} Hz",
            onValueChange = { send(bassHz = it) },
        )
        AudiophileFloatSliderRow(
            label = "Bass Q",
            value = settings.toneBassQ,
            range = 0.1f..2f,
            valueText = String.format(Locale.US, "%.2f", settings.toneBassQ),
            onValueChange = { send(bassQ = it) },
        )
        AudiophileIntSliderRow(
            label = "Treble frequency",
            value = settings.toneTrebleHz,
            range = 5_000..15_000,
            step = 100,
            steps = 0,
            valueText = formatFrequency(settings.toneTrebleHz),
            onValueChange = { send(trebleHz = it) },
        )
        AudiophileFloatSliderRow(
            label = "Treble Q",
            value = settings.toneTrebleQ,
            range = 0.1f..2f,
            valueText = String.format(Locale.US, "%.2f", settings.toneTrebleQ),
            onValueChange = { send(trebleQ = it) },
        )
        Text(
            text = audioText("Defaults: bass 90 Hz Q 0.80, treble 10 kHz Q 0.60."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun EqualizerBehaviourSection(settings: EqualizerSettingsState, callbacks: EqualizerSettingsCallbacks) {
    AudiophileSection(title = "Display & behaviour") {
        AudiophileChoiceChips(
            label = "Equalizer values",
            options = EqValueLabels.entries,
            selected = settings.eqValueLabels,
            onSelect = callbacks.onEqValueLabelsChange,
            optionLabel = EqValueLabels::label,
        )
        AudiophileChoiceChips(
            label = "Tone values",
            options = EqValueLabels.entries,
            selected = settings.toneValueLabels,
            onSelect = callbacks.onToneValueLabelsChange,
            optionLabel = EqValueLabels::label,
        )
        AudiophileSwitchRow(
            label = "Auto save",
            subtitle = "Auto save current preset: edits are written to the selected saved preset.",
            checked = settings.autoSave,
            onCheckedChange = callbacks.onAutoSaveChange,
        )
        AudiophileSwitchRow(
            label = "Smooth equalizer/tone gains",
            subtitle = "Ease Equalizer/Tone boosts above 70% volume, down to half of them at " +
                "maximum, to avoid overloading.",
            checked = settings.smoothGains,
            onCheckedChange = callbacks.onSmoothGainsChange,
        )
    }
}
