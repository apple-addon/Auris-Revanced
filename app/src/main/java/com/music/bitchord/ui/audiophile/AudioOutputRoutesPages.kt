package com.music.bitchord.ui.audiophile

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.SettingsInputComponent
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.music.bitchord.playback.audio.drivers.OutputDriver
import com.music.bitchord.ui.audio.components.AudioLeftBarCallout
import com.music.bitchord.ui.audio.components.AudioSettingNavRow

@Composable
fun AudioOutputsSettingsPage(
    settings: AudiophileAudioState,
    navigation: AudiophileNavigationCallbacks,
    callbacks: OutputSettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    // Device rows are canonical, independent of which driver is selected:
    // AudioTrack owns the Speaker/Wired/Bluetooth/Other profiles, USB Exclusive
    // owns the DAC profile, and Cast owns its own route.
    val localRoute = settings.outputs.firstOrNull { it.id == AudioOutputRouteId.AUDIO_TRACK }
    val usbRoute = settings.outputs.firstOrNull { it.id == AudioOutputRouteId.USB_EXCLUSIVE }
    val castRoute = settings.outputs.firstOrNull { it.id == AudioOutputRouteId.CHROMECAST }
    val deviceRows = buildList {
        fun addKind(route: AudioOutputRouteState?, kind: OutputDeviceKind) {
            if (route == null) return
            val profile = route.profiles.firstOrNull { it.kind == kind } ?: return
            add(Triple(route, profile, outputDeviceIcon(kind)))
        }
        addKind(localRoute, OutputDeviceKind.SPEAKER)
        addKind(localRoute, OutputDeviceKind.WIRED_HEADSET)
        addKind(localRoute, OutputDeviceKind.BLUETOOTH)
        addKind(usbRoute, OutputDeviceKind.USB_DAC)
        addKind(castRoute, OutputDeviceKind.CHROMECAST)
        addKind(localRoute, OutputDeviceKind.OTHER)
    }
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item {
            AudioLeftBarCallout(
                title = "Per-output profiles",
                paragraphs = listOf(
                    "Auris may use different audio output drivers depending on the connected output device. " +
                        "Each output keeps its own independent driver, sample rate and bit-perfect profile.",
                ),
            )
        }
        item {
            deviceRows.forEach { (route, profile, icon) ->
                AudioSettingNavRow(
                    title = profile.name,
                    subtitle = "${outputRouteDriverLabel(route, settings.outputDriver)} · ${profile.connectionStatus.label}",
                    leadingIcon = icon,
                    badgeText = if (profile.enabled) "Active" else null,
                    onClick = {
                        if (profile.id.isNotBlank()) {
                            navigation.onOpenOutputProfile(route.id, profile.id)
                        } else {
                            navigation.onOpenOutputRoute(route.id)
                        }
                    },
                )
            }
        }
        item {
            AudiophileSection(title = "Output Drivers") {
                settings.outputs
                    .filter { it.id != AudioOutputRouteId.CHROMECAST }
                    .forEach { route ->
                        AudiophileSelectionRow(
                            label = "Use ${outputRouteDriverLabel(route, settings.outputDriver)}",
                            subtitle = route.id.description,
                            selected = route.enabled,
                            onSelect = { callbacks.onRouteSelected(route.id) },
                        )
                    }
            }
        }
        item {
            AudiophileSection(title = "Other") {
                AudioSettingNavRow(
                    title = "Advanced Tweaks",
                    subtitle = "Volume levels, USB quirks, audio focus force and preset resets",
                    onClick = navigation.onOpenAdvancedTweaks,
                )
                AudiophileRestoreButton(
                    onClick = callbacks.onRestoreAllOutputs,
                    label = "Restore Defaults",
                )
            }
        }
    }
}

private fun outputDeviceIcon(kind: OutputDeviceKind) = when (kind) {
    OutputDeviceKind.SPEAKER -> Icons.Rounded.Speaker
    OutputDeviceKind.WIRED_HEADSET -> Icons.Rounded.Headphones
    OutputDeviceKind.BLUETOOTH -> Icons.Rounded.Bluetooth
    OutputDeviceKind.USB_DAC -> Icons.Rounded.SettingsInputComponent
    OutputDeviceKind.CHROMECAST -> Icons.Rounded.Cast
    OutputDeviceKind.OTHER,
    OutputDeviceKind.NAMED,
    -> Icons.Rounded.MoreHoriz
}

@Composable
private fun AudioOutputRouteSummary(
    route: AudioOutputRouteState,
    selectedDriver: OutputDriver,
    navigation: AudiophileNavigationCallbacks,
    callbacks: OutputSettingsCallbacks,
) {
    AudiophileSection(
        title = if (route.id == AudioOutputRouteId.CHROMECAST) {
            route.id.label
        } else {
            outputRouteDriverLabel(route, selectedDriver)
        },
    ) {
        if (route.id == AudioOutputRouteId.CHROMECAST) {
            AudiophileSwitchRow(
                label = "Use ${route.id.label}",
                subtitle = "Independent Cast route; does not change the local output driver.",
                checked = route.enabled,
                enabled = route.available,
                onCheckedChange = callbacks.onChromecastEnabledChange,
            )
        } else {
            AudiophileSelectionRow(
                label = "Use ${outputRouteDriverLabel(route, selectedDriver)}",
                subtitle = outputRouteDriverDescription(route, selectedDriver),
                selected = route.enabled,
                enabled = route.available,
                onSelect = { callbacks.onRouteSelected(route.id) },
            )
        }
        AudiophileBadges(listOf(outputStatusBadge(route.status)))
        if (route.statusDetail.isNotBlank()) {
            AudiophileValueRow(label = "Status", value = route.statusDetail)
        }
        AudiophileNavigationRow(
            title = "Configure ${route.id.label}",
            subtitle = "Independent settings for every output device",
            value = "${route.pageProfiles.count(OutputDeviceProfile::enabled)} of ${route.pageProfiles.size} devices",
            enabled = route.available,
            onClick = { navigation.onOpenOutputRoute(route.id) },
        )
    }
}

@Composable
fun AudioOutputRouteSettingsPage(
    route: AudioOutputRouteState,
    selectedDriver: OutputDriver,
    namedDeviceName: String,
    navigation: AudiophileNavigationCallbacks,
    callbacks: OutputSettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item { OutputRouteStatusSection(route, selectedDriver, callbacks) }
        // USB Exclusive lists USB DAC profiles only; other routes list all kinds.
        route.pageProfiles.forEach { profile ->
            item(key = "${route.id.name}:${profile.id}") {
                OutputDeviceSummary(route.id, profile, navigation, callbacks)
            }
        }
        item { NamedDeviceSection(route.id, namedDeviceName, callbacks) }
        item {
            AudiophileRestoreButton(
                onClick = { callbacks.onRestoreRouteDefaults(route.id) },
                label = "Restore ${route.id.label} defaults",
            )
        }
    }
}

@Composable
private fun OutputRouteStatusSection(
    route: AudioOutputRouteState,
    selectedDriver: OutputDriver,
    callbacks: OutputSettingsCallbacks,
) {
    AudiophileSection(title = "Output status") {
        AudiophileBadges(listOf(outputStatusBadge(route.status)))
        if (route.id == AudioOutputRouteId.CHROMECAST) {
            AudiophileSwitchRow(
                label = "Chromecast enabled",
                subtitle = "Independent Cast route; not a local OutputDriver.",
                checked = route.enabled,
                enabled = route.available,
                onCheckedChange = callbacks.onChromecastEnabledChange,
            )
        } else {
            AudiophileSelectionRow(
                label = "Use ${outputRouteDriverLabel(route, selectedDriver)}",
                selected = route.enabled,
                enabled = route.available,
                onSelect = { callbacks.onRouteSelected(route.id) },
            )
        }
        AudiophileValueRow(label = "Method", value = route.id.description)
        if (route.enabled && route.id != AudioOutputRouteId.CHROMECAST) {
            AudiophileValueRow(label = "Canonical driver", value = selectedDriver.label)
        }
        if (route.statusDetail.isNotBlank()) {
            AudiophileValueRow(label = "Detail", value = route.statusDetail)
        }
    }
}

@Composable
private fun OutputDeviceSummary(
    routeId: AudioOutputRouteId,
    profile: OutputDeviceProfile,
    navigation: AudiophileNavigationCallbacks,
    callbacks: OutputSettingsCallbacks,
) {
    AudiophileSection(title = profile.name) {
        AudiophileSwitchRow(
            label = "Use this output device",
            subtitle = profile.kind.label,
            checked = profile.enabled,
            onCheckedChange = { callbacks.onProfileEnabledChange(routeId, profile.id, it) },
        )
        AudiophileBadges(outputProfileBadges(profile))
        if (profile.statusDetail.isNotBlank()) {
            AudiophileValueRow(label = "Status", value = profile.statusDetail)
        }
        AudiophileNavigationRow(
            title = "Device settings",
            subtitle = "Format, buffer, delay, processing, and Bit Perfect",
            value = "${formatSampleRate(profile.sampleRateHz)} · ${profile.sampleFormat.label}",
            onClick = { navigation.onOpenOutputProfile(routeId, profile.id) },
        )
    }
}

@Composable
private fun NamedDeviceSection(
    routeId: AudioOutputRouteId,
    name: String,
    callbacks: OutputSettingsCallbacks,
) {
    AudiophileSection(title = "Named device profile") {
        OutlinedTextField(
            value = name,
            onValueChange = callbacks.onNamedDeviceNameChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Device name") },
            supportingText = { Text("Creates an independent profile for a named Bluetooth, USB, or other device.") },
            singleLine = true,
        )
        Button(
            onClick = { callbacks.onAddNamedDevice(routeId, name) },
            enabled = name.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("+ Named device")
        }
    }
}

private fun outputRouteDriverLabel(
    route: AudioOutputRouteState,
    selectedDriver: OutputDriver,
): String = if (
    route.id == AudioOutputRouteId.USB_EXCLUSIVE &&
    route.enabled &&
    selectedDriver == OutputDriver.USB_SYSTEM_BIT_PERFECT
) {
    selectedDriver.label
} else {
    route.id.label
}

private fun outputRouteDriverDescription(
    route: AudioOutputRouteState,
    selectedDriver: OutputDriver,
): String = if (
    route.id == AudioOutputRouteId.USB_EXCLUSIVE &&
    route.enabled &&
    selectedDriver == OutputDriver.USB_SYSTEM_BIT_PERFECT
) {
    "Android system direct USB output; userspace USB Exclusive is not active."
} else {
    route.id.description
}

internal fun outputStatusBadge(status: OutputConnectionStatus): AudioStatusBadge = AudioStatusBadge(
    label = status.label,
    tone = when (status) {
        OutputConnectionStatus.UNKNOWN,
        OutputConnectionStatus.AVAILABLE,
        OutputConnectionStatus.DISCONNECTED,
        -> AudioStatusBadgeTone.NEUTRAL
        OutputConnectionStatus.CONNECTED -> AudioStatusBadgeTone.ACTIVE
        OutputConnectionStatus.ACTIVE -> AudioStatusBadgeTone.SUCCESS
        OutputConnectionStatus.UNSUPPORTED -> AudioStatusBadgeTone.WARNING
        OutputConnectionStatus.ERROR -> AudioStatusBadgeTone.ERROR
    },
)

internal fun outputProfileBadges(profile: OutputDeviceProfile): List<AudioStatusBadge> = buildList {
    add(outputStatusBadge(profile.connectionStatus))
    addAll(bitPerfectBadges(profile.bitPerfect).filterNot { it.label == "Standard PCM pipeline" })
    if (profile.noDvc) add(AudioStatusBadge("No DVC", AudioStatusBadgeTone.WARNING))
    if (profile.noHeadroomGain) add(AudioStatusBadge("No Headroom", AudioStatusBadgeTone.WARNING))
    if (profile.noEquTone) add(AudioStatusBadge("No Equ / Tone"))
    if (profile.noDuck) add(AudioStatusBadge("No Duck"))
}.distinctBy(AudioStatusBadge::label)
