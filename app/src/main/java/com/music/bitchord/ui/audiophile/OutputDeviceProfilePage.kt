package com.music.bitchord.ui.audiophile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.SettingsInputComponent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.playback.audio.drivers.DsdPackingMode
import com.music.bitchord.playback.audio.drivers.OutputDriver
import com.music.bitchord.playback.audio.drivers.DsdOutputMode
import com.music.bitchord.playback.usb.UsbAsyncFeedbackMode
import com.music.bitchord.playback.usb.UsbRateSwitchSequence
import com.music.bitchord.ui.audio.components.AudioLeftBarCallout
import com.music.bitchord.ui.audio.components.AudioSettingNavRow
import com.music.bitchord.ui.audio.components.AudioTelemetryRow
import com.music.bitchord.ui.reference.OutputEqPresets

@Composable
fun OutputDeviceProfileSettingsPage(
    routeId: AudioOutputRouteId,
    profile: OutputDeviceProfile,
    selectedDriver: OutputDriver,
    advancedTweaks: AdvancedTweaksState,
    advancedCallbacks: AdvancedTweaksCallbacks,
    callbacks: OutputSettingsCallbacks,
    bitPerfect: BitPerfectSettingsState,
    bitPerfectCallbacks: BitPerfectSettingsCallbacks,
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
    val update: ((OutputDeviceProfile) -> OutputDeviceProfile) -> Unit = { f ->
        callbacks.onProfileUpdate(routeId, profile.id, f)
    }
    val usb = control == OutputControlProfile.USB_DAC && flags.usbHardware
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item { OutputDeviceEqualizerPresetSection(routeId, profile, callbacks) }
        item { OutputDriverSection(routeId, control, profile, callbacks) }
        item { OutputDeviceStatusSection(routeId, profile, callbacks) }
        if (flags.sampleRate || flags.sampleFormat) {
            item {
                OutputDeviceFormatSection(
                    routeId, profile, control, activeDriver, flags, callbacks,
                    followTrackGlobal = bitPerfect.followTrackSampleRate,
                    update = update,
                )
            }
        }
        if (flags.dolbyWarning) {
            item {
                AudioLeftBarCallout(
                    paragraphs = listOf(
                        "Global sound effects, like Dolby, may force standard definition audio (48 kHz/16 bit)",
                    ),
                    isWarning = true,
                )
            }
        }
        if (flags.float32) {
            item { OutputDeviceFloat32Section(routeId, profile, callbacks) }
        }
        if (flags.pipeline64 || flags.followTrack || flags.perfectBitPerfect || flags.dsd) {
            item {
                OutputDeviceBitPerfectSection(
                    bitPerfect = bitPerfect,
                    flags = flags,
                    callbacks = bitPerfectCallbacks,
                )
            }
        }
        if (usb) {
            item { UsbVolumeSection(profile, advancedTweaks, advancedCallbacks, update) }
        }
        if (flags.buffer) {
            item {
                AudioSettingNavRow(
                    title = "Buffer Size",
                    subtitle = if (profile.bufferPreset == OutputBufferPreset.NORMAL) {
                        "Preset: Normal (Android default)"
                    } else {
                        "Preset: ${profile.bufferPreset.label}, ${profile.bufferMs} ms" +
                            if (control != OutputControlProfile.CHROMECAST) " x ${profile.bufferCount}" else ""
                    },
                    onClick = { showBufferDialog = true },
                    showChevron = false,
                    showDivider = false,
                )
            }
        }
        item { OutputDeviceDelaySection(profile, usb, update, routeId, callbacks) }
        if (usb) {
            item { UsbDeviceOptionsSection(profile, advancedTweaks, advancedCallbacks, update) }
        }
        if (flags.processing) {
            item { OutputDeviceProcessingSection(routeId, profile, callbacks, control) }
        }
        if (usb) {
            item { UsbDacHardwareSection(advancedTweaks, advancedCallbacks) }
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
    followTrackGlobal: Boolean,
    update: ((OutputDeviceProfile) -> OutputDeviceProfile) -> Unit,
) {
    val using = profile.actualSampleRateHz?.let(::formatSampleRate) ?: "-"
    AudiophileSection {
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
            val options = (if (flags.followTrack) listOf(OUTPUT_RATE_FOLLOW_TRACK) else emptyList()) +
                listOf(0) + rates
            val selected = if (followTrackGlobal && flags.followTrack) OUTPUT_RATE_FOLLOW_TRACK else profile.sampleRateHz
            AudiophileChoiceChips(
                label = "Sample Rate",
                subtitle = "The sample rate Auris uses for the output",
                options = options,
                selected = selected,
                onSelect = { callbacks.onSampleRateHzChange(routeId, profile.id, it) },
                optionLabel = ::formatSampleRate,
                enabled = !(followTrackGlobal && flags.followTrack),
            )
            OutputSelectedUsingRow(
                selected = formatSampleRate(selected) +
                    if (followTrackGlobal && flags.followTrack) " - Bit Perfect Option" else "",
                using = using,
            )
            if (flags.followTrack && (selected == OUTPUT_RATE_FOLLOW_TRACK)) {
                AudioLeftBarCallout(
                    paragraphs = listOf(
                        "In Follow Track mode the output switches to each track's own sample rate when the " +
                            "output allows it; otherwise the nearest allowed rate is used",
                        "This option is intended for devices with broad sample rate support",
                    ),
                )
            }
            if (flags.followTrack && control == OutputControlProfile.USB_DAC) {
                OutputMultiRateChips(
                    label = "Allowed Sample Rates",
                    subtitle = "The set of sample rates Auris is allowed to use in Follow Track mode",
                    options = profile.supportedSampleRatesHz,
                    selected = profile.allowedSampleRatesHz.toSet(),
                    onToggle = { hz ->
                        update { p ->
                            val now = p.allowedSampleRatesHz.toMutableSet()
                            if (!now.remove(hz)) now += hz
                            // At least one rate stays allowed.
                            if (now.isEmpty()) p else p.copy(allowedSampleRatesHz = now.sorted())
                        }
                    },
                )
                AudioLeftBarCallout(
                    paragraphs = listOf(
                        "Gapless playback and crossfade may be affected when switching between different sample rates",
                        "Sample rates that are not in the allowed list are resampled to the closest higher allowed rate",
                        "Perfect Bit Perfect never resamples: a track whose rate the DAC can't take is " +
                            "played by the system mixer instead",
                    ),
                )
                AudiophileSwitchRow(
                    label = "Base-Rate Synchronous Scaling",
                    subtitle = "Prioritize integer multiples of the source sample rate " +
                        "(44.1 kHz family to 88.2/176.4 kHz, 48 kHz family to 96/192 kHz)",
                    checked = profile.baseRateSynchronousScaling,
                    onCheckedChange = { v -> update { it.copy(baseRateSynchronousScaling = v) } },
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
                subtitle = "The sample format Auris uses for the output",
                options = formats,
                selected = profile.sampleFormat,
                onSelect = { callbacks.onSampleFormatChange(routeId, profile.id, it) },
                optionLabel = OutputSampleFormat::label,
            )
            OutputSelectedUsingRow(
                selected = profile.sampleFormat.label,
                using = profile.actualSampleFormat?.label ?: "-",
            )
            AudioLeftBarCallout(
                paragraphs = listOf(
                    "Sample rate/format may be detected only when playback is active",
                    "Sample format is ignored in DSD mode",
                ),
            )
        }
    }
}

@Composable
private fun OutputSelectedUsingRow(selected: String, using: String) {
    Text(
        text = "Selected: $selected\nUsing: $using",
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OutputMultiRateChips(
    label: String,
    subtitle: String,
    options: List<Int>,
    selected: Set<Int>,
    onToggle: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { hz ->
                FilterChip(
                    selected = hz in selected,
                    onClick = { onToggle(hz) },
                    shape = CircleShape,
                    label = { Text(formatSampleRate(hz)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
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
            subtitle = "Hi-Res sample format. Disables dithering. Usually converted by Android to 16 bit except for Hi-Res DACs and BT codecs",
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
private fun UsbVolumeSection(
    profile: OutputDeviceProfile,
    settings: AdvancedTweaksState,
    callbacks: AdvancedTweaksCallbacks,
    update: ((OutputDeviceProfile) -> OutputDeviceProfile) -> Unit,
) {
    AudiophileSection {
        AudiophileChoiceChips(
            label = "Volume Type",
            subtitle = "Hardware volume is used when supported; otherwise, software volume is used",
            options = listOf(false, true),
            selected = settings.usbSoftwareVolumeEnabled,
            onSelect = callbacks.onUsbSoftwareVolumeEnabledChange,
            optionLabel = { if (it) "Software" else "Auto/Hardware" },
        )
        AudioLeftBarCallout(
            paragraphs = listOf(
                "USB DACs typically have an independent on-device volume control that Hardware Volume does not affect",
                "Software volume is not applied in Perfect Bit Perfect mode",
            ),
        )
        AudiophileSwitchRow(
            label = "Synchronize Hardware Volume",
            subtitle = "Restores the previously saved volume. If disabled, the device's current hardware volume " +
                "is used, which is typically MAXIMUM",
            checked = profile.syncHardwareVolume,
            onCheckedChange = { v -> update { it.copy(syncHardwareVolume = v) } },
        )
        AudioLeftBarCallout(
            paragraphs = listOf(
                "Enable this option for devices that lack on-device volume controls or do not retain their " +
                    "volume setting. Disable it for devices with volume controls that preserve their level " +
                    "between connections",
                "Applied on the new connection",
            ),
        )
        AudiophileSwitchRow(
            label = "Restore Hardware Volume On Release",
            subtitle = "Restore the USB DAC hardware volume when USB is released",
            checked = profile.restoreHardwareVolumeOnRelease,
            onCheckedChange = { v -> update { it.copy(restoreHardwareVolumeOnRelease = v) } },
        )
    }
}

@Composable
private fun OutputDeviceDelaySection(
    profile: OutputDeviceProfile,
    usb: Boolean,
    update: ((OutputDeviceProfile) -> OutputDeviceProfile) -> Unit,
    routeId: AudioOutputRouteId,
    callbacks: OutputSettingsCallbacks,
) {
    AudiophileSection {
        if (usb) {
            AudiophileIntSliderRow(
                label = "Reconfiguration Delay",
                subtitle = "An additional delay between output reconfigurations. Required for devices that fail " +
                    "to reconfigure quickly. Increases track change delay",
                value = profile.reconfigurationDelayMs,
                range = 0..500,
                step = 10,
                steps = 0,
                valueText = if (profile.reconfigurationDelayMs == 0) "Default" else "${profile.reconfigurationDelayMs} ms",
                onValueChange = { v -> update { it.copy(reconfigurationDelayMs = v) } },
            )
            AudioLeftBarCallout(
                paragraphs = listOf(
                    "Increasing this delay increases the short pause between tracks with different sample rates",
                ),
            )
        }
        AudiophileIntSliderRow(
            label = "Visualization/Lyrics Delay",
            subtitle = "Extra delay to apply to visualization/lyrics for a better sync: " +
                "${profile.visualizationLyricsDelayMs} ms",
            value = profile.visualizationLyricsDelayMs,
            range = 0..1_000,
            step = 10,
            steps = 0,
            valueText = "${profile.visualizationLyricsDelayMs} ms",
            onValueChange = { callbacks.onVisualizationLyricsDelayMsChange(routeId, profile.id, it) },
        )
    }
}

@Composable
private fun UsbDeviceOptionsSection(
    profile: OutputDeviceProfile,
    settings: AdvancedTweaksState,
    callbacks: AdvancedTweaksCallbacks,
    update: ((OutputDeviceProfile) -> OutputDeviceProfile) -> Unit,
) {
    val keepAlive by AppSettings.usbKeepAlive.collectAsStateWithLifecycle()
    val dsdMode by AppSettings.dsdOutputMode.collectAsStateWithLifecycle()
    AudiophileSection {
        AudiophileSwitchRow(
            label = "Release USB DAC while paused",
            subtitle = "Return the USB DAC to Android while Auris is paused or stopped so other apps can use it",
            checked = profile.releaseUsbWhilePaused,
            onCheckedChange = { v -> update { it.copy(releaseUsbWhilePaused = v) } },
        )
        AudioLeftBarCallout(
            paragraphs = listOf("This option stresses the USB DAC a bit more, and may cause glitches for some DACs"),
        )
        AudiophileSwitchRow(
            label = "Play silence in background",
            subtitle = "Keeps the USB stream running with silence while nothing plays, so the DAC never " +
                "sleeps and the player stays uninterrupted. Increases battery usage",
            checked = keepAlive,
            onCheckedChange = { AppSettings.setUsbKeepAlive(it) },
        )
        AudioLeftBarCallout(
            paragraphs = listOf(
                "Prefer allowing Auris to work in the background in the system settings as an alternative to this option",
            ),
        )
        // DSD transport for this DAC. Off/off converts DSD to PCM.
        val allowDop = dsdMode != DsdOutputMode.PCM
        val preferRaw = dsdMode == DsdOutputMode.NATIVE_RAW
        AudiophileSwitchRow(
            label = "Allow DSD DOP",
            subtitle = "Allow the DSD-over-PCM protocol for this device",
            checked = allowDop,
            onCheckedChange = { v ->
                AppSettings.setDsdOutputMode(
                    when {
                        preferRaw -> DsdOutputMode.NATIVE_RAW
                        v -> DsdOutputMode.DOP
                        else -> DsdOutputMode.PCM
                    },
                )
            },
        )
        AudiophileSwitchRow(
            label = "Prefer DSD Raw",
            subtitle = "Prefer raw (native) DSD if available for this device",
            checked = preferRaw,
            onCheckedChange = { v ->
                AppSettings.setDsdOutputMode(if (v) DsdOutputMode.NATIVE_RAW else DsdOutputMode.DOP)
            },
        )
        if (!allowDop) {
            AudioLeftBarCallout(
                paragraphs = listOf("With both off, DSD tracks are converted to PCM for this DAC"),
                isWarning = true,
            )
        }
        AudiophileSwitchRow(
            label = "USB DAC Warmup on Startup",
            subtitle = "Send a short burst of silence before the first playback. Enable this if the device " +
                "tends to produce distorted audio or silence immediately after connecting",
            checked = profile.usbWarmupOnStartup,
            onCheckedChange = { v -> update { it.copy(usbWarmupOnStartup = v) } },
        )
        AudiophileSwitchRow(
            label = "USB DAC PCM/DSD Warmups",
            subtitle = "Send PCM/DSD warm-up silence for USB DACs that may produce distorted audio after " +
                "format or sample-rate changes",
            checked = profile.usbFormatWarmups,
            onCheckedChange = { v -> update { it.copy(usbFormatWarmups = v) } },
        )
        AudiophileSwitchRow(
            label = "USB DAC Sample Rate Quirk",
            subtitle = "Set the USB sample rate with the streaming interface dropped to Alt-0 first. Enable " +
                "this for USB DACs that play silence or distorted audio after a connection",
            checked = settings.usbRateSwitchSequence == UsbRateSwitchSequence.DROP_ALT_FIRST,
            onCheckedChange = { v ->
                callbacks.onUsbRateSwitchSequenceChange(
                    if (v) UsbRateSwitchSequence.DROP_ALT_FIRST else UsbRateSwitchSequence.STANDARD,
                )
            },
        )
        AudiophileSwitchRow(
            label = "Force USB 1.1",
            subtitle = "Not available: Android's USB host sets the bus speed and apps cannot force a " +
                "full-speed connection",
            checked = false,
            enabled = false,
            onCheckedChange = {},
        )
    }
}

@Composable
private fun UsbDacHardwareSection(
    settings: AdvancedTweaksState,
    callbacks: AdvancedTweaksCallbacks,
) {
    AudiophileSection(title = "USB DAC advanced") {
        AudiophileSwitchRow(
            label = "USB Gain Compensation",
            subtitle = "Compensate for fixed DAC or amplifier gain without changing per-output headroom",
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
        AudiophileSwitchRow(
            label = "USB Volume Lock (HiBy engine)",
            subtitle = "HiBy engine only: keep the DAC hardware volume fixed and control the level digitally",
            checked = settings.usbVolumeLockEnabled,
            onCheckedChange = callbacks.onUsbVolumeLockEnabledChange,
        )
        AudiophileChoiceChips(
            label = "Async Feedback Mode",
            options = UsbAsyncFeedbackMode.entries,
            selected = settings.usbAsyncFeedbackMode,
            onSelect = callbacks.onUsbAsyncFeedbackModeChange,
            optionLabel = UsbAsyncFeedbackMode::label,
            subtitle = "Auto uses continuous feedback for a UAC2 DAC with an explicit async endpoint",
        )
        AudiophileChoiceChips(
            label = "Native DSD Byte Order",
            options = DsdPackingMode.entries,
            selected = settings.dsdPackingMode,
            onSelect = callbacks.onDsdPackingModeChange,
            optionLabel = DsdPackingMode::label,
            subtitle = "U32_BE is the verified default. DoP only never sends raw DSD",
        )
        AudiophileIntSliderRow(
            label = "PLL Settle Delay",
            value = settings.usbPllSettleMs,
            range = 0..100,
            valueText = "${settings.usbPllSettleMs} ms",
            subtitle = "Wait after setting the rate before verifying it. Default 35 ms",
            onValueChange = callbacks.onUsbPllSettleMsChange,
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
                "Disable Direct Volume Control (DVC) for this output/device. Disabling DVC may be required " +
                    "for Hi-Res and other advanced output options to work"
            },
            checked = profile.noDvc,
            enabled = control != OutputControlProfile.CHROMECAST,
            onCheckedChange = { callbacks.onNoDvcChange(routeId, profile.id, it) },
        )
        AudiophileSwitchRow(
            label = "No Headroom Gain Reduction",
            subtitle = "Don't reduce output gain when DVC is disabled. May cause distortion for high equ/tone gains",
            checked = profile.noHeadroomGain,
            onCheckedChange = { callbacks.onNoHeadroomGainChange(routeId, profile.id, it) },
        )
        AudiophileSwitchRow(
            label = "No Equ/Tone",
            subtitle = "Disable equalizer/tone DSP for this output/device",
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
        } else {
            AudiophileSwitchRow(
                label = "No Duck",
                subtitle = "Disable volume ducking for this output, e.g. when notifications cause issues with " +
                    "this output. Temporarily pause the player instead",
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
    val context = LocalContext.current
    val presets = remember(picking) { OutputEqPresets.options(context) }
    val assigned = presets.firstOrNull { it.id == profile.equalizerPresetId }
    val customAssigned = if (profile.equalizerPresetId != null && assigned == null) {
        EqualizerPresetOption(profile.equalizerPresetId, profile.equalizerPresetId.removePrefix("u:") + " (missing)")
    } else {
        null
    }
    val selected = assigned ?: customAssigned
    AudiophileSection {
        AudioSettingNavRow(
            title = "Equalizer Preset: " + (selected?.name ?: "-"),
            subtitle = "Loaded automatically when this output becomes active. \"-\" keeps the current equalizer",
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
                        label = "- (keep current equalizer)",
                        selected = selected == null,
                        onSelect = {
                            callbacks.onEqualizerPresetIdChange(routeId, profile.id, null)
                            picking = false
                        },
                    )
                    presets.forEach { preset ->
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
    bitPerfect: BitPerfectSettingsState,
    flags: DriverControlFlags,
    callbacks: BitPerfectSettingsCallbacks,
) {
    val engineMode by AppSettings.audioEngineMode.collectAsStateWithLifecycle()
    val effective = bitPerfect.copy(
        perfectBitPerfectEnabled = engineMode == AudioEngineMode.PURE_BIT_PERFECT,
    )
    AudiophileSection(title = "Bit Perfect") {
        AudioLeftBarCallout(
            paragraphs = listOf(
                "These are the same settings as Audio › Bit Perfect; changing them here changes them for every output",
                "These settings are only supported by compatible drivers",
            ),
        )
        BitPerfectControls(
            settings = effective,
            onPipeline64EnabledChange = callbacks.onPipeline64EnabledChange,
            onFollowTrackSampleRateChange = callbacks.onFollowTrackSampleRateChange,
            onDsdRemasteringEnabledChange = callbacks.onDsdRemasteringEnabledChange,
            onDsdRateChange = callbacks.onDsdRateChange,
            onDsdRemaster48kFamilyEnabledChange = callbacks.onDsdRemaster48kFamilyEnabledChange,
            onDsdRemasterGainDbChange = callbacks.onDsdRemasterGainDbChange,
            onPerfectBitPerfectEnabledChange = { enabled ->
                callbacks.onPerfectBitPerfectEnabledChange(enabled)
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
                    text = "Tweak if audio skips",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val normal = profile.bufferPreset == OutputBufferPreset.NORMAL
                AudiophileChoiceChips(
                    label = "Preset",
                    options = OutputBufferPreset.entries,
                    selected = profile.bufferPreset,
                    onSelect = { callbacks.onBufferPresetChange(routeId, profile.id, it) },
                    optionLabel = OutputBufferPreset::label,
                )
                Text(
                    text = if (normal) {
                        "Normal uses the output's own default buffer (Android's choice)"
                    } else {
                        "Latency: about ${profile.bufferMs * (if (simplified) 1 else profile.bufferCount)} ms"
                    },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AudiophileIntSliderRow(
                    label = "Buffer ms",
                    subtitle = "Desired buffer size in milliseconds. Larger buffers help when audio skips; " +
                        "smaller ones react faster",
                    value = profile.bufferMs,
                    range = 10..2_000,
                    step = 10,
                    valueText = "${profile.bufferMs} ms",
                    onValueChange = { callbacks.onBufferMsChange(routeId, profile.id, it) },
                )
                if (!simplified) {
                    AudiophileIntSliderRow(
                        label = "Buffers",
                        subtitle = "Number of buffers. The output buffer holds Buffer ms x Buffers of audio",
                        value = profile.bufferCount,
                        range = 1..16,
                        valueText = "${profile.bufferCount}",
                        onValueChange = { callbacks.onBufferCountChange(routeId, profile.id, it) },
                    )
                }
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
