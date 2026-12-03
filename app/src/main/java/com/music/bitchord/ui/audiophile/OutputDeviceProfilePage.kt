package com.music.bitchord.ui.audiophile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.SettingsInputComponent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.music.bitchord.playback.audio.drivers.DsdPackingMode
import com.music.bitchord.playback.audio.drivers.OutputDriver
import com.music.bitchord.playback.usb.UsbAsyncFeedbackMode
import com.music.bitchord.playback.usb.UsbRateSwitchSequence
import com.music.bitchord.ui.audio.components.AudioLeftBarCallout
import com.music.bitchord.ui.audio.components.AudioSettingNavRow
import com.music.bitchord.ui.audio.components.AudioTelemetryRow

@Composable
fun OutputDeviceProfileSettingsPage(
    routeId: AudioOutputRouteId,
    profile: OutputDeviceProfile,
    selectedDriver: OutputDriver,
    advancedTweaks: AdvancedTweaksState,
    advancedCallbacks: AdvancedTweaksCallbacks,
    callbacks: OutputSettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    val control = outputControlProfile(routeId, profile.kind)
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item { OutputDriverSection(control, selectedDriver, callbacks.onRouteSelected) }
        item { OutputDeviceStatusSection(routeId, profile, callbacks) }
        if (control.showsSampleRate || control.showsSampleFormat) {
            item { OutputDeviceFormatSection(routeId, profile, control, callbacks) }
        }
        if (control.showsFloat32Switch) {
            item { OutputDeviceFloat32Section(routeId, profile, callbacks) }
        }
        if (control.showsUsbHardware) {
            item { UsbDacHardwareSection(advancedTweaks, advancedCallbacks) }
        }
        if (control.showsBufferAndDelay) {
            item { OutputDeviceBufferSection(routeId, profile, callbacks) }
        }
        if (control.showsProcessing) {
            item { OutputDeviceProcessingSection(routeId, profile, callbacks) }
        }
        if (control.showsEqualizerPreset) {
            item { OutputDeviceEqualizerPresetSection(routeId, profile, callbacks) }
        }
        if (control.showsBitPerfectControls) {
            item { OutputDeviceBitPerfectSection(routeId, profile, callbacks) }
        }
        item {
            AudiophileRestoreButton(
                onClick = { callbacks.onRestoreProfileDefaults(routeId, profile.id) },
                label = "Restore Defaults",
            )
        }
    }
}

@Composable
private fun OutputDriverSection(
    control: OutputControlProfile,
    selectedDriver: OutputDriver,
    onSelectRoute: (AudioOutputRouteId) -> Unit,
) {
    AudiophileSection(title = "Output Driver") {
        if (control == OutputControlProfile.CHROMECAST) {
            AudiophileChoiceChips(
                label = "Chromecast",
                subtitle = "Network Cast output. Local hardware drivers do not apply.",
                options = listOf("Chromecast"),
                selected = "Chromecast",
                onSelect = {},
                enabled = false,
            )
        } else {
            AudiophileChoiceChips(
                label = "Output Driver",
                subtitle = "Drivers that physically work on this output.",
                options = control.allowedDrivers,
                selected = selectedDriver,
                onSelect = { driver -> onSelectRoute(AudiophileOutputRouting.routeFor(driver)) },
                optionLabel = OutputDriver::label,
            )
        }
    }
}

@Composable
private fun OutputDeviceStatusSection(
    routeId: AudioOutputRouteId,
    profile: OutputDeviceProfile,
    callbacks: OutputSettingsCallbacks,
) {
    val usbDisconnected = routeId == AudioOutputRouteId.USB_EXCLUSIVE &&
        profile.connectionStatus == OutputConnectionStatus.DISCONNECTED
    AudiophileSection(title = profile.name) {
        AudiophileSwitchRow(
            label = "Use this output device",
            subtitle = profile.kind.label,
            checked = profile.enabled,
            onCheckedChange = { callbacks.onProfileEnabledChange(routeId, profile.id, it) },
        )
        AudiophileBadges(outputProfileBadges(profile))
        AudioTelemetryRow(
            icon = Icons.Rounded.CheckCircle,
            label = "Status",
            value = if (usbDisconnected || profile.connectionStatus == OutputConnectionStatus.DISCONNECTED) {
                "Inactive"
            } else {
                profile.connectionStatus.label
            },
        )
        AudioTelemetryRow(
            icon = Icons.Rounded.SettingsInputComponent,
            label = "Output Device",
            value = if (usbDisconnected) "No USB DAC connected" else profile.name,
        )
        AudioTelemetryRow(
            icon = Icons.Rounded.GraphicEq,
            label = "Sample Format",
            value = "${formatSampleRate(profile.sampleRateHz)} · ${profile.sampleFormat.label}",
        )
        profile.actualSampleRateHz?.let { actualRate ->
            AudioTelemetryRow(
                icon = Icons.Rounded.GraphicEq,
                label = "Actual Sample Rate",
                value = formatSampleRate(actualRate),
            )
        }
        profile.actualSampleFormat?.let { actualFormat ->
            AudioTelemetryRow(
                icon = Icons.Rounded.GraphicEq,
                label = "Actual Format",
                value = actualFormat.label,
            )
        }
        if (profile.statusDetail.isNotBlank() && !usbDisconnected) {
            AudiophileValueRow(label = "Status detail", value = profile.statusDetail)
        }
    }
}

@Composable
private fun OutputDeviceFormatSection(
    routeId: AudioOutputRouteId,
    profile: OutputDeviceProfile,
    control: OutputControlProfile,
    callbacks: OutputSettingsCallbacks,
) {
    AudiophileSection(title = "Sample rate & format") {
        if (control.showsSampleRate) {
            val rates = when (control) {
                OutputControlProfile.WIRED_HEADSET,
                OutputControlProfile.BLUETOOTH,
                -> AudiophileAudioDefaults.highResolutionSampleRates.filter { it <= 192_000 }
                else -> profile.supportedSampleRatesHz
            }
            AudiophileChoiceChips(
                label = "Sample Rate",
                subtitle = "Follow Track uses the stream's own rate. A fixed rate is resampled.",
                options = listOf(0) + rates,
                selected = profile.sampleRateHz,
                onSelect = { callbacks.onSampleRateHzChange(routeId, profile.id, it) },
                optionLabel = ::formatSampleRate,
                enabled = rates.isNotEmpty(),
            )
        }
        if (control.showsSampleFormat) {
            val formats = when (control) {
                OutputControlProfile.WIRED_HEADSET -> listOf(
                    OutputSampleFormat.AUTO,
                    OutputSampleFormat.PCM_16,
                    OutputSampleFormat.PCM_24,
                    OutputSampleFormat.FLOAT_32,
                )
                OutputControlProfile.USB_DAC -> OutputSampleFormat.entries
                else -> emptyList()
            }
            if (formats.isNotEmpty()) {
                AudiophileChoiceChips(
                    label = "Sample Format",
                    subtitle = "The sample format Auris uses for this output.",
                    options = formats,
                    selected = profile.sampleFormat,
                    onSelect = { callbacks.onSampleFormatChange(routeId, profile.id, it) },
                    optionLabel = OutputSampleFormat::label,
                )
            }
        }
    }
}

@Composable
private fun OutputDeviceFloat32Section(
    routeId: AudioOutputRouteId,
    profile: OutputDeviceProfile,
    callbacks: OutputSettingsCallbacks,
) {
    AudiophileSection {
        AudiophileSwitchRow(
            label = "Float32 Sample Format",
            subtitle = "Use 32-bit floating-point samples for this output.",
            checked = profile.sampleFormat == OutputSampleFormat.FLOAT_32,
            onCheckedChange = { enabled ->
                callbacks.onSampleFormatChange(
                    routeId,
                    profile.id,
                    if (enabled) OutputSampleFormat.FLOAT_32 else OutputSampleFormat.AUTO,
                )
            },
        )
    }
}

@Composable
private fun UsbDacHardwareSection(
    settings: AdvancedTweaksState,
    callbacks: AdvancedTweaksCallbacks,
) {
    AudiophileSection(title = "USB DAC hardware") {
        AudiophileSwitchRow(
            label = "USB Volume Lock",
            subtitle = "Keep the DAC hardware volume fixed while the player controls digital volume.",
            checked = settings.usbVolumeLockEnabled,
            onCheckedChange = callbacks.onUsbVolumeLockEnabledChange,
        )
        AudiophileSwitchRow(
            label = "Software volume",
            subtitle = "Apply the player level to the samples and keep the DAC knob fixed. Off uses the DAC's own control.",
            checked = settings.usbSoftwareVolumeEnabled,
            onCheckedChange = callbacks.onUsbSoftwareVolumeEnabledChange,
        )
        AudiophileSwitchRow(
            label = "USB Gain Compensation",
            subtitle = "Compensate for fixed DAC or amplifier gain without changing per-output headroom.",
            checked = settings.usbGainCompensationEnabled,
            onCheckedChange = callbacks.onUsbGainCompensationEnabledChange,
        )
        AudiophileFloatSliderRow(
            label = "Gain compensation",
            value = settings.usbGainCompensationDb,
            range = -12f..12f,
            steps = 239,
            valueText = formatDb(settings.usbGainCompensationDb),
            enabled = settings.usbGainCompensationEnabled,
            onValueChange = callbacks.onUsbGainCompensationDbChange,
        )
        AudiophileChoiceChips(
            label = "Async Feedback Mode",
            options = UsbAsyncFeedbackMode.entries,
            selected = settings.usbAsyncFeedbackMode,
            onSelect = callbacks.onUsbAsyncFeedbackModeChange,
            optionLabel = UsbAsyncFeedbackMode::label,
            subtitle = "Auto uses continuous feedback for a UAC2 DAC with an explicit async endpoint.",
        )
        AudiophileChoiceChips(
            label = "Native DSD Byte Order",
            options = DsdPackingMode.entries,
            selected = settings.dsdPackingMode,
            onSelect = callbacks.onDsdPackingModeChange,
            optionLabel = DsdPackingMode::label,
            subtitle = "U32_BE is the verified default. DoP only never sends raw DSD.",
        )
        AudiophileIntSliderRow(
            label = "PLL Settle Delay",
            value = settings.usbPllSettleMs,
            range = 0..100,
            valueText = "${settings.usbPllSettleMs} ms",
            subtitle = "Wait after SET_CUR before GET_CUR verification. Default 35 ms.",
            onValueChange = callbacks.onUsbPllSettleMsChange,
        )
        AudiophileChoiceChips(
            label = "Drop Alt-0 Quirk",
            options = UsbRateSwitchSequence.entries,
            selected = settings.usbRateSwitchSequence,
            onSelect = callbacks.onUsbRateSwitchSequenceChange,
            optionLabel = UsbRateSwitchSequence::label,
            subtitle = "Drop Alt-0 first for DACs that reject SET_CUR while a streaming alternate is active.",
        )
    }
}

@Composable
private fun OutputDeviceBufferSection(
    routeId: AudioOutputRouteId,
    profile: OutputDeviceProfile,
    callbacks: OutputSettingsCallbacks,
) {
    val custom = profile.bufferPreset == OutputBufferPreset.CUSTOM
    AudiophileSection(title = "Buffer & delay") {
        AudiophileChoiceChips(
            label = "Buffer Size",
            subtitle = "Tweak if audio skips",
            options = OutputBufferPreset.entries,
            selected = profile.bufferPreset,
            onSelect = { callbacks.onBufferPresetChange(routeId, profile.id, it) },
            optionLabel = OutputBufferPreset::label,
        )
        AudiophileIntSliderRow(
            label = "Buffer",
            value = profile.bufferMs,
            range = 10..2_000,
            step = 10,
            steps = 0,
            valueText = formatMilliseconds(profile.bufferMs),
            enabled = custom,
            onValueChange = { callbacks.onBufferMsChange(routeId, profile.id, it) },
        )
        AudiophileIntSliderRow(
            label = "Visualization / Lyrics Delay",
            value = profile.visualizationLyricsDelayMs,
            range = -5_000..5_000,
            step = 10,
            steps = 0,
            valueText = formatMilliseconds(profile.visualizationLyricsDelayMs),
            subtitle = "Negative values display earlier; positive values display later.",
            onValueChange = { callbacks.onVisualizationLyricsDelayMsChange(routeId, profile.id, it) },
        )
    }
}

@Composable
private fun OutputDeviceProcessingSection(
    routeId: AudioOutputRouteId,
    profile: OutputDeviceProfile,
    callbacks: OutputSettingsCallbacks,
) {
    AudiophileSection(title = "Per-output processing") {
        AudiophileSwitchRow(
            label = "No DVC",
            subtitle = "Disable Direct Volume Control for this device only.",
            checked = profile.noDvc,
            onCheckedChange = { callbacks.onNoDvcChange(routeId, profile.id, it) },
        )
        AudiophileSwitchRow(
            label = "No Headroom Gain",
            subtitle = "Disable the non-DVC equalizer headroom reduction for this device only.",
            checked = profile.noHeadroomGain,
            onCheckedChange = { callbacks.onNoHeadroomGainChange(routeId, profile.id, it) },
        )
        AudiophileSwitchRow(
            label = "No Equ / Tone",
            subtitle = "Bypass equalizer and tone processing for this device only.",
            checked = profile.noEquTone,
            onCheckedChange = { callbacks.onNoEquToneChange(routeId, profile.id, it) },
        )
        AudiophileSwitchRow(
            label = "No Duck",
            subtitle = "Do not lower volume for short audio-focus changes on this device.",
            checked = profile.noDuck,
            onCheckedChange = { callbacks.onNoDuckChange(routeId, profile.id, it) },
        )
    }
}

@Composable
private fun OutputDeviceEqualizerPresetSection(
    routeId: AudioOutputRouteId,
    profile: OutputDeviceProfile,
    callbacks: OutputSettingsCallbacks,
) {
    var picking by remember { mutableStateOf(false) }
    val assigned = profile.availableEqualizerPresets.firstOrNull {
        it.id == profile.equalizerPresetId
    }
    val customAssigned = if (profile.equalizerPresetId != null && assigned == null) {
        EqualizerPresetOption(profile.equalizerPresetId, profile.equalizerPresetId)
    } else {
        null
    }
    val selected = assigned ?: customAssigned
    AudiophileSection(title = "Equalizer Preset") {
        AudioSettingNavRow(
            title = "Equalizer Preset",
            subtitle = selected?.name ?: "Global preset",
            onClick = { picking = true },
        )
    }
    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Equalizer Preset") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    AudiophileSelectionRow(
                        label = "Global preset",
                        selected = selected == null,
                        onSelect = {
                            callbacks.onEqualizerPresetIdChange(routeId, profile.id, null)
                            picking = false
                        },
                    )
                    profile.availableEqualizerPresets.forEach { preset ->
                        AudiophileSelectionRow(
                            label = preset.name,
                            selected = selected?.id == preset.id,
                            onSelect = {
                                callbacks.onEqualizerPresetIdChange(routeId, profile.id, preset.id)
                                picking = false
                            },
                        )
                    }
                    customAssigned?.let { custom ->
                        AudiophileSelectionRow(
                            label = custom.name,
                            selected = selected?.id == custom.id,
                            onSelect = {
                                callbacks.onEqualizerPresetIdChange(routeId, profile.id, custom.id)
                                picking = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { picking = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun OutputDeviceBitPerfectSection(
    routeId: AudioOutputRouteId,
    profile: OutputDeviceProfile,
    callbacks: OutputSettingsCallbacks,
) {
    AudiophileSection(title = "Bit Perfect for this device") {
        AudioLeftBarCallout(
            title = "Volume Warning!",
            paragraphs = listOf(
                "Perfect Bit Perfect sends the stream untouched. The app cannot change loudness " +
                    "on the samples, so use the DAC's own volume control.",
            ),
            isWarning = true,
        )
        BitPerfectControls(
            settings = profile.bitPerfect,
            onPipeline64EnabledChange = {
                callbacks.onPipeline64EnabledChange(routeId, profile.id, it)
            },
            onFollowTrackSampleRateChange = {
                callbacks.onFollowTrackSampleRateChange(routeId, profile.id, it)
            },
            onDsdRemasteringEnabledChange = {
                callbacks.onDsdRemasteringEnabledChange(routeId, profile.id, it)
            },
            onDsdRateChange = { callbacks.onDsdRateChange(routeId, profile.id, it) },
            onDsdRemaster48kFamilyEnabledChange = {
                callbacks.onDsdRemaster48kFamilyEnabledChange(routeId, profile.id, it)
            },
            onDsdRemasterGainDbChange = {
                callbacks.onDsdRemasterGainDbChange(routeId, profile.id, it)
            },
            onPerfectBitPerfectEnabledChange = {
                callbacks.onPerfectBitPerfectEnabledChange(routeId, profile.id, it)
            },
        )
    }
}
