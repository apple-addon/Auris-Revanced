package com.music.bitchord.ui.audiophile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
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
    val deviceDriver = effectiveDriver(control, profile)
    val activeDriver = deviceDriver ?: selectedDriver
    val flags = if (control == OutputControlProfile.CHROMECAST) {
        castControlFlags()
    } else {
        driverControlFlags(control, activeDriver)
    }
    var showBufferDialog by remember { mutableStateOf(false) }
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item { OutputDriverSection(routeId, control, profile, callbacks) }
        item { OutputDeviceStatusSection(routeId, profile, callbacks) }
        if (flags.sampleRate || flags.sampleFormat) {
            item { OutputDeviceFormatSection(routeId, profile, control, activeDriver, flags, callbacks) }
        }
        if (flags.float32) {
            item { OutputDeviceFloat32Section(routeId, profile, callbacks) }
        }
        if (flags.dolbyWarning) {
            item {
                AudioLeftBarCallout(
                    paragraphs = listOf(
                        "Global sound effects, like Dolby, may force standard definition audio (48 kHz/16 bit).",
                    ),
                    isWarning = true,
                )
            }
        }
        if (flags.pipeline64 || flags.followTrack || flags.perfectBitPerfect || flags.dsd) {
            item {
                OutputDeviceBitPerfectSection(
                    routeId = routeId,
                    profile = profile,
                    flags = flags,
                    callbacks = callbacks,
                )
            }
        }
        if (flags.usbHardware) {
            item { UsbDacHardwareSection(advancedTweaks, advancedCallbacks) }
        }
        if (flags.buffer) {
            item {
                AudioSettingNavRow(
                    title = "Buffer Size",
                    subtitle = "Preset: ${profile.bufferPreset.label}, ${profile.bufferMs} ms" +
                        if (control != OutputControlProfile.CHROMECAST) " × ${profile.bufferCount}" else "",
                    onClick = { showBufferDialog = true },
                    showChevron = false,
                    showDivider = false,
                )
            }
        }
        if (flags.processing) {
            item { OutputDeviceProcessingSection(routeId, profile, callbacks, control) }
        }
        if (control.showsEqualizerPreset) {
            item { OutputDeviceEqualizerPresetSection(routeId, profile, callbacks) }
        }
        item {
            AudiophileRestoreButton(
                onClick = { callbacks.onRestoreProfileDefaults(routeId, profile.id) },
                label = "Restore Defaults",
            )
        }
    }
    if (showBufferDialog) {
        BufferSizeDialog(
            profile = profile,
            routeId = routeId,
            simplified = control == OutputControlProfile.CHROMECAST,
            callbacks = callbacks,
            onDismiss = { showBufferDialog = false },
        )
    }
}

@Composable
private fun OutputDriverSection(
    routeId: AudioOutputRouteId,
    control: OutputControlProfile,
    profile: OutputDeviceProfile,
    callbacks: OutputSettingsCallbacks,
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
            val effective = effectiveDriver(control, profile)
            AudiophileChoiceChips(
                label = "Output Driver",
                subtitle = "Drivers that physically work on this output.",
                options = control.allowedDrivers,
                selected = effective ?: control.allowedDrivers.first(),
                onSelect = { driver -> callbacks.onProfileDriverChange(routeId, profile.id, driver) },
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
    selectedDriver: OutputDriver,
    flags: DriverControlFlags,
    callbacks: OutputSettingsCallbacks,
) {
    AudiophileSection(title = "Sample rate & format") {
        if (flags.sampleRate) {
            val rates = when {
                control == OutputControlProfile.CHROMECAST -> listOf(44_100, 48_000, 96_000)
                selectedDriver == OutputDriver.OPENSL_ES -> listOf(44_100, 48_000)
                control == OutputControlProfile.SPEAKER -> listOf(44_100, 48_000, 96_000, 192_000)
                control == OutputControlProfile.OTHER -> listOf(44_100, 48_000)
                control == OutputControlProfile.BLUETOOTH -> listOf(
                    44_100, 48_000, 88_200, 96_000, 176_400, 192_000,
                )
                else -> profile.supportedSampleRatesHz
            }.distinct()
            AudiophileChoiceChips(
                label = "Sample Rate",
                subtitle = "The sample rate Auris uses for this output.",
                options = listOf(0) + rates,
                selected = profile.sampleRateHz,
                onSelect = { callbacks.onSampleRateHzChange(routeId, profile.id, it) },
                optionLabel = ::formatSampleRate,
                enabled = !profile.bitPerfect.followTrackSampleRate,
            )
            if (profile.bitPerfect.followTrackSampleRate) {
                Text(
                    text = "Selected: Follow Track - Bit Perfect Option",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (flags.sampleFormat) {
            val formats = when {
                control == OutputControlProfile.CHROMECAST -> listOf(
                    OutputSampleFormat.AUTO,
                    OutputSampleFormat.PCM_16,
                    OutputSampleFormat.PCM_24_PACKED,
                    OutputSampleFormat.PCM_24,
                )
                selectedDriver == OutputDriver.HI_RES || control == OutputControlProfile.USB_DAC -> listOf(
                    OutputSampleFormat.AUTO,
                    OutputSampleFormat.PCM_16,
                    OutputSampleFormat.PCM_32,
                    OutputSampleFormat.FLOAT_32,
                    OutputSampleFormat.PCM_24,
                    OutputSampleFormat.PCM_24_PACKED,
                ) + if (control == OutputControlProfile.USB_DAC) listOf(
                    OutputSampleFormat.DSD_NATIVE,
                    OutputSampleFormat.DSD_OVER_PCM,
                ) else emptyList()
                else -> listOf(
                    OutputSampleFormat.AUTO,
                    OutputSampleFormat.PCM_16,
                    OutputSampleFormat.PCM_24,
                    OutputSampleFormat.FLOAT_32,
                )
            }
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
    control: OutputControlProfile,
) {
    AudiophileSection(title = "Per-output processing") {
        AudiophileSwitchRow(
            label = "No DVC",
            subtitle = if (control == OutputControlProfile.CHROMECAST) {
                "DVC not supported"
            } else {
                "Disable Direct Volume Control for this device only."
            },
            checked = profile.noDvc,
            enabled = control != OutputControlProfile.CHROMECAST,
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
        if (control == OutputControlProfile.CHROMECAST) {
            AudiophileSwitchRow(
                label = "Ignore Audio Focus",
                subtitle = "Keep the Cast stream running through short audio-focus changes.",
                checked = profile.noDuck,
                onCheckedChange = { callbacks.onNoDuckChange(routeId, profile.id, it) },
            )
        } else if (control != OutputControlProfile.USB_DAC) {
            AudiophileSwitchRow(
                label = "No Duck",
                subtitle = "Do not lower volume for short audio-focus changes on this device.",
                checked = profile.noDuck,
                onCheckedChange = { callbacks.onNoDuckChange(routeId, profile.id, it) },
            )
        }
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
    flags: DriverControlFlags,
    callbacks: OutputSettingsCallbacks,
) {
    val engineMode by AppSettings.audioEngineMode.collectAsStateWithLifecycle()
    val effectiveBitPerfect = profile.bitPerfect.copy(
        perfectBitPerfectEnabled = engineMode == AudioEngineMode.PURE_BIT_PERFECT,
    )
    AudiophileSection(title = "Bit Perfect for this device") {
        if (flags.perfectBitPerfect) {
            AudioLeftBarCallout(
                title = "Volume Warning!",
                paragraphs = listOf(
                    "Perfect Bit Perfect sends the stream untouched. The app cannot change loudness " +
                        "on the samples, so use the DAC's own volume control.",
                ),
                isWarning = true,
            )
        }
        BitPerfectControls(
            settings = effectiveBitPerfect,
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
            onPerfectBitPerfectEnabledChange = { enabled ->
                callbacks.onPerfectBitPerfectEnabledChange(routeId, profile.id, enabled)
                AppSettings.setAudioEngineMode(
                    if (enabled) AudioEngineMode.PURE_BIT_PERFECT else AudioEngineMode.UNIFIED_MASTER,
                )
            },
            showPipeline64 = flags.pipeline64,
            showFollowTrack = flags.followTrack,
            showDsd = flags.dsd,
            showPerfect = flags.perfectBitPerfect,
        )
    }
}

@Composable
private fun BufferSizeDialog(
    profile: OutputDeviceProfile,
    routeId: AudioOutputRouteId,
    simplified: Boolean,
    callbacks: OutputSettingsCallbacks,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Buffer Size") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = if (simplified) {
                        "Chromecast buffer for ${profile.name}"
                    } else {
                        "Buffer options for ${profile.name}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!simplified) {
                    AudiophileChoiceChips(
                        label = "Preset",
                        options = OutputBufferPreset.entries,
                        selected = profile.bufferPreset,
                        onSelect = { callbacks.onBufferPresetChange(routeId, profile.id, it) },
                        optionLabel = OutputBufferPreset::label,
                    )
                    AudiophileIntSliderRow(
                        label = "Buffers",
                        value = profile.bufferCount,
                        range = 1..16,
                        valueText = "${profile.bufferCount}",
                        onValueChange = { callbacks.onBufferCountChange(routeId, profile.id, it) },
                    )
                    AudiophileIntSliderRow(
                        label = "Post-fade",
                        value = profile.postFadeBufferCount,
                        range = 1..16,
                        valueText = "${profile.postFadeBufferCount}",
                        onValueChange = { callbacks.onPostFadeBufferCountChange(routeId, profile.id, it) },
                    )
                }
                AudiophileIntSliderRow(
                    label = "Buffer ms",
                    value = profile.bufferMs,
                    range = 10..2_000,
                    step = 10,
                    valueText = "${profile.bufferMs} ms",
                    onValueChange = { callbacks.onBufferMsChange(routeId, profile.id, it) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
