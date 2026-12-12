package com.music.bitchord.ui.audiophile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.SettingsInputComponent
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    val localRoute = settings.outputs.firstOrNull { it.id == AudioOutputRouteId.AUDIO_TRACK }
    val usbRoute = settings.outputs.firstOrNull { it.id == AudioOutputRouteId.USB_EXCLUSIVE }
    val castRoute = settings.outputs.firstOrNull { it.id == AudioOutputRouteId.CHROMECAST }
    var deleteTarget by remember { mutableStateOf<Pair<AudioOutputRouteId, String>?>(null) }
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
                    "Auris may use different audio output drivers depending on the connected output device.",
                    "For the active named Bluetooth or USB device, a separate profile can be created with the + button.",
                ),
            )
        }
        item {
            deviceRows.forEach { (route, profile, icon) ->
                val named = if (
                    route.runtimeDeviceName.isNotBlank() &&
                    (profile.kind == OutputDeviceKind.USB_DAC || profile.kind == OutputDeviceKind.BLUETOOTH)
                ) {
                    route.profiles.firstOrNull {
                        it.kind == OutputDeviceKind.NAMED && it.name == route.runtimeDeviceName
                    }
                } else {
                    null
                }
                if (named != null) {
                    PowerampOutputRow(
                        title = named.name,
                        driver = outputRouteDriverLabel(route, settings.outputDriver),
                        activeLine = activeLine(named),
                        icon = icon,
                        trailing = {
                            CircleAction(
                                icon = Icons.Rounded.Close,
                                description = "Delete output profile",
                                onClick = { deleteTarget = route.id to named.id },
                            )
                        },
                        onClick = { navigation.onOpenOutputProfile(route.id, named.id) },
                    )
                }
                val canCreate = named == null &&
                    route.runtimeDeviceName.isNotBlank() &&
                    profile.connectionStatus == OutputConnectionStatus.ACTIVE &&
                    (profile.kind == OutputDeviceKind.USB_DAC || profile.kind == OutputDeviceKind.BLUETOOTH)
                PowerampOutputRow(
                    title = if (profile.kind == OutputDeviceKind.OTHER) {
                        "Other Output Devices"
                    } else {
                        profile.name
                    },
                    driver = outputRouteDriverLabel(route, settings.outputDriver),
                    activeLine = activeLine(profile),
                    icon = icon,
                    trailing = if (canCreate) {
                        {
                            CircleAction(
                                icon = Icons.Rounded.Add,
                                description = "Create output profile for ${route.runtimeDeviceName}",
                                onClick = { callbacks.onAddNamedDevice(route.id, route.runtimeDeviceName) },
                            )
                        }
                    } else {
                        null
                    },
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
        item { DsdOutputSection(settings) }
        item {
            AudiophileSection(title = "Other") {
                AudioSettingNavRow(
                    title = "Advanced Tweaks",
                    subtitle = "Output detection, speaker override and emulated media stream",
                    onClick = navigation.onOpenOutputsAdvanced,
                    showChevron = false,
                    showDivider = false,
                )
                AudiophileRestoreButton(
                    onClick = callbacks.onRestoreAllOutputs,
                    label = "Restore Defaults",
                )
            }
        }
    }
    deleteTarget?.let { (routeId, profileId) ->
        val name = settings.outputs.firstOrNull { it.id == routeId }
            ?.profiles?.firstOrNull { it.id == profileId }?.name.orEmpty()
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Profile?") },
            text = {
                Text("$name — The output profile will be removed, the generic output settings will be used instead.")
            },
            confirmButton = {
                TextButton(onClick = {
                    callbacks.onRemoveOutputProfile(routeId, profileId)
                    deleteTarget = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }
}

private fun outputDeviceIcon(kind: OutputDeviceKind): ImageVector = when (kind) {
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
private fun PowerampOutputRow(
    title: String,
    driver: String,
    activeLine: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(28.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = driver,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (activeLine != null) {
                Text(
                    text = activeLine,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun CircleAction(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(38.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun activeLine(profile: OutputDeviceProfile): String? {
    if (profile.connectionStatus != OutputConnectionStatus.ACTIVE) return null
    val rate = profile.actualSampleRateHz ?: profile.sampleRateHz.takeIf { it > 0 }
    val format = profile.actualSampleFormat ?: profile.sampleFormat
    if (rate == null || format == OutputSampleFormat.AUTO) return "Active"
    val bits = when (format) {
        OutputSampleFormat.PCM_16 -> "16 bit"
        OutputSampleFormat.PCM_24, OutputSampleFormat.PCM_24_PACKED -> "24 bit"
        OutputSampleFormat.PCM_32, OutputSampleFormat.FLOAT_32 -> "32 bit"
        OutputSampleFormat.DSD_NATIVE, OutputSampleFormat.DSD_OVER_PCM -> "1 bit"
        OutputSampleFormat.AUTO -> return "Active"
    }
    return "Active (${formatSampleRate(rate)} $bits)"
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

/**
 * What DSD becomes on the way out. Here, with the outputs it depends on,
 * rather than in Playback: packed DoP and raw DSD reach a DAC only through
 * Bit-perfect or USB Exclusive, and everything else gets PCM.
 */
@Composable
private fun DsdOutputSection(settings: AudiophileAudioState) {
    val dsdOutputMode by com.music.bitchord.data.settings.AppSettings.dsdOutputMode
        .collectAsStateWithLifecycle()
    val bitPerfect by com.music.bitchord.data.settings.AppSettings.bitPerfect.collectAsStateWithLifecycle()
    AudiophileSection(title = "DSD output") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            com.music.bitchord.ui.screens.SegmentedControl(
                options = com.music.bitchord.playback.audio.drivers.DsdOutputMode.entries.map { it.label },
                selectedIndex = com.music.bitchord.playback.audio.drivers.DsdOutputMode.entries.indexOf(dsdOutputMode),
                onSelect = {
                    com.music.bitchord.data.settings.AppSettings.setDsdOutputMode(
                        com.music.bitchord.playback.audio.drivers.DsdOutputMode.entries[it],
                    )
                },
            )
            Text(
                text = if (bitPerfect || settings.outputDriver == OutputDriver.USB_EXCLUSIVE) {
                    "SACD ISO: ${dsdOutputMode.label} requested. Unsupported DAC formats fail closed."
                } else {
                    "PCM fallback. Packed DoP/raw DSD requires Bit-perfect or USB Exclusive."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
