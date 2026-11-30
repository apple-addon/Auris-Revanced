package com.music.bitchord.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.reference.AurisAudioOutputProvider
import com.music.bitchord.playback.reference.ReferenceEngineLoader
import com.music.bitchord.playback.reference.describe
import com.music.bitchord.ui.policy.AudioPipelineExtension
import com.music.bitchord.ui.policy.buildAudioPipelineExtension

/**
 * The hub's own dialogs. The editor dialogs of the frozen contract
 * (EqualizerHub, HibyMseb, HibyPeq, Reverb) are never drawn here: they launch
 * the matching full-screen editor instead.
 */
@Composable
internal fun AudioSettingsHubDialogs(
    state: AudioSettingsUiState,
    onEvent: (AudioSettingsHubEvent) -> Unit,
    onLaunchEditor: (AudioSettingsPage) -> Unit,
) {
    LaunchedEffect(state.activeDialog) {
        when (state.activeDialog) {
            AudioSettingsDialog.EqualizerHub -> onLaunchEditor(AudioSettingsPage.EQUALIZER)
            AudioSettingsDialog.HibyMseb -> onLaunchEditor(AudioSettingsPage.MSEB)
            AudioSettingsDialog.HibyPeq -> onLaunchEditor(AudioSettingsPage.PEQ)
            AudioSettingsDialog.Reverb -> onLaunchEditor(AudioSettingsPage.REVERB)
            else -> Unit
        }
    }
    when (val dialog = state.activeDialog) {
        null -> Unit
        is AudioSettingsDialog.VolumeWarning -> VolumeWarningDialog(
            mode = dialog.mode,
            onAcknowledge = { onEvent(AudioSettingsHubEvent.AcknowledgeVolumeWarning) },
            onCancel = { onEvent(AudioSettingsHubEvent.CancelDialog) },
        )
        is AudioSettingsDialog.ConfirmModeSwitch -> ConfirmModeSwitchDialog(
            dialog = dialog,
            onConfirm = { onEvent(AudioSettingsHubEvent.ConfirmModeSwitch) },
            onCancel = { onEvent(AudioSettingsHubEvent.CancelDialog) },
        )
        AudioSettingsDialog.AudioPipeline -> HubAudioPipelineDialog(
            onDismiss = { onEvent(AudioSettingsHubEvent.CancelDialog) },
        )
        AudioSettingsDialog.Diagnostics -> HubDiagnosticsDialog(
            state = state,
            onDismiss = { onEvent(AudioSettingsHubEvent.CancelDialog) },
        )
        AudioSettingsDialog.EqualizerHub,
        AudioSettingsDialog.HibyMseb,
        AudioSettingsDialog.HibyPeq,
        AudioSettingsDialog.Reverb,
        -> Unit
    }
}

/**
 * Mode 1 leaves volume to the system mixer or the DAC's own control, so the
 * slider can stop changing loudness. Asked once; the acknowledgement is kept
 * in the frozen state.
 */
@Composable
private fun VolumeWarningDialog(
    mode: AudioEngineMode,
    onAcknowledge: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Volume warning") },
        text = {
            Text(
                "${mode.title} sends the stream to the output untouched, so the app cannot " +
                    "change loudness on the samples. Volume is applied by the system mixer " +
                    "or the DAC's own control — the slider may behave differently.",
            )
        },
        confirmButton = {
            TextButton(onClick = onAcknowledge) { Text("I understand") }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text("Cancel") }
        },
    )
}

@Composable
private fun ConfirmModeSwitchDialog(
    dialog: AudioSettingsDialog.ConfirmModeSwitch,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Switch engine mode") },
        text = {
            Text("Switch from ${dialog.from.title} to ${dialog.to.title}? " +
                "The change applies to the playback path from here on.")
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Switch") }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text("Cancel") }
        },
    )
}

/** Live native pipeline facts, reusing the policy extension card. */
@Composable
private fun HubAudioPipelineDialog(onDismiss: () -> Unit) {
    val qualityOptions by AppSettings.qualityOptions.collectAsStateWithLifecycle()
    val referenceMode by AppSettings.referenceEngineMode.collectAsStateWithLifecycle()
    val engines by ReferenceEngineLoader.status.collectAsStateWithLifecycle()
    val nativeOutput by AurisAudioOutputProvider.nativeOutputTelemetry.collectAsStateWithLifecycle()
    val axes by AppSettings.providerAxes.collectAsStateWithLifecycle()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Audio pipeline",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                AudioPipelineExtension(
                    model = buildAudioPipelineExtension(
                        qualityOptions = qualityOptions,
                        mode = referenceMode,
                        engines = engines,
                        nativeOutput = nativeOutput,
                    ),
                    provider = axes.ui,
                )
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Close")
                }
            }
        }
    }
}

/** Diagnostics: the four stages with their details, plus every native readback. */
@Composable
private fun HubDiagnosticsDialog(
    state: AudioSettingsUiState,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Diagnostics",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Engine mode: ${state.mode.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider()
                Text(
                    text = "Signal path",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                val stages = with(state.signalPath) { listOf(source, decoder, engine, sink) }
                stages.forEach { stage ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stage.label,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stage.status.label(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = stage.status.color(),
                        )
                    }
                    stage.format?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    stage.detail?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider()
                Text(
                    text = "Native readbacks",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                if (state.nativeStates.isEmpty()) {
                    Text(
                        text = "No native control written this session.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.nativeStates.toSortedMap().forEach { (_, setting) ->
                        Text(
                            text = setting.describe(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Close")
                }
            }
        }
    }
}
