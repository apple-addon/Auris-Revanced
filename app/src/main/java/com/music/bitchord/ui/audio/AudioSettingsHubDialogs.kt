package com.music.bitchord.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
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

/** Diagnostics: real backend facts only; absent fields say "not reported". */
@Composable
private fun HubDiagnosticsDialog(
    state: AudioSettingsUiState,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val diagnostics = state.diagnostics
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 22.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Diagnostics",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                Text(
                    text = "Engine mode: ${state.mode.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider()
                SectionTitle("Native probes")
                if (diagnostics.probes.isEmpty()) {
                    DiagNote("No native probe reported by the backend.")
                } else {
                    diagnostics.probes.forEach { ProbeRow(it) }
                }
                HorizontalDivider()
                SectionTitle("Plugin symlinks (4 locked targets)")
                if (diagnostics.pluginLinks.isEmpty()) {
                    DiagNote("No plugin directory reported.")
                } else {
                    diagnostics.pluginLinks.forEach { PluginLinkRow(it) }
                }
                HorizontalDivider()
                SectionTitle("USB exclusive arbiter")
                val arbiter = diagnostics.arbiter
                if (arbiter == null) {
                    DiagNote(
                        "Not reported by the backend. Handoff: publish " +
                            "UsbExclusiveArbiter.diagnostics() (owner, claim/release/failed counts).",
                    )
                } else {
                    DiagRow("Owner", arbiter.owner ?: "Not reported")
                    DiagRow("Claims", arbiter.claims?.toString() ?: "Not reported")
                    DiagRow("Releases", arbiter.releases?.toString() ?: "Not reported")
                    DiagRow("Failed claims", arbiter.failedClaims?.toString() ?: "Not reported")
                    DiagRow("Backoff", arbiter.backoffRemainingMs?.let { "$it ms" } ?: "Not reported")
                    DiagRow("DAC fingerprint", arbiter.fingerprint ?: "Not reported")
                    arbiter.lastError?.let { DiagRow("Last error", it) }
                }
                HorizontalDivider()
                SectionTitle("Active DAC")
                val dac = diagnostics.dac
                if (dac == null) {
                    DiagNote("No DAC session facts reported.")
                } else {
                    DiagRow("VID:PID", dac.vidPid ?: "Not reported")
                    DiagRow("Device", dac.productName ?: "Not reported")
                    DiagRow("Clock ID", dac.clockId ?: "Not reported by backend")
                    DiagRow(
                        "SET_CUR verified",
                        when (dac.setCurVerified) {
                            true -> "Verified"
                            false -> "Failed"
                            null -> "Not reported by backend"
                        },
                    )
                    DiagRow(
                        "GET_CUR verified",
                        when (dac.getCurVerified) {
                            true -> "Verified"
                            false -> "Failed"
                            null -> "Not reported by backend"
                        },
                    )
                    DiagRow("Rate", dac.rateHz?.let { "$it Hz" } ?: "Not reported")
                    DiagRow("Alt settings", dac.alternateSettings?.toString() ?: "Not reported")
                    DiagRow("Bits", dac.bits?.let { "$it-bit" } ?: "Not reported")
                    DiagRow("XRuns", dac.xruns?.toString() ?: "Not reported")
                    DiagRow(
                        "Buffer (10–80 ms)",
                        dac.bufferMs?.let { "$it ms" } ?: "Not reported",
                    )
                    DiagRow(
                        "Buffer in window",
                        when (dac.bufferInTargetRange) {
                            true -> "Inside 10–80 ms"
                            false -> "Outside 10–80 ms"
                            null -> "Not reported"
                        },
                    )
                }
                HorizontalDivider()
                SectionTitle("Signal path")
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
                SectionTitle("Native readbacks (NativeSettingState)")
                if (diagnostics.nativeStates.isEmpty()) {
                    Text(
                        text = "No native readback reported this session.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    diagnostics.nativeStates.toSortedMap().forEach { (_, setting) ->
                        Text(
                            text = setting.describe(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider()
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        text = "Native log (last 200 lines)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            clipboard.setText(
                                AnnotatedString(diagnostics.nativeLogLines.joinToString("\n")),
                            )
                        },
                        enabled = diagnostics.nativeLogLines.isNotEmpty(),
                    ) {
                        Text("Copy")
                    }
                }
                if (diagnostics.nativeLogLines.isEmpty()) {
                    DiagNote("The native log is not reported by the backend.")
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        diagnostics.nativeLogLines.forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Close")
                }
            }
        }
    }
}
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun DiagNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun DiagRow(label: String, value: String) {
    // A label above its value. Long SHA-256/serial strings used to shove this
    // row sideways because both halves were in one Row with no width contract.
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun ProbeRow(probe: NativeProbeUi) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        DiagRow(
            label = "nativeProbe(${probe.engine})",
            value = probe.probeResult ?: "Not reported",
        )
        DiagRow(
            label = "Expected SHA-256",
            value = probe.expectedSha256 ?: "Not reported",
        )
        DiagRow(
            label = "Installed SHA-256",
            value = probe.actualSha256 ?: "Not reported",
        )
        DiagRow(
            label = "SHA status",
            value = when (probe.shaVerified) {
                true -> "Verified"
                false -> "MISMATCH"
                null -> "Not reported"
            },
        )
        DiagRow(
            label = "VA guard",
            value = probe.vaStatus ?: "Not reported by backend",
        )
    }
}

@Composable
private fun PluginLinkRow(link: PluginLinkUi) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        DiagRow(
            label = link.linkName,
            value = when (link.state) {
                PluginLinkState.SYMLINK_OK -> "Symlink OK"
                PluginLinkState.WRONG_TARGET -> "Wrong target"
                PluginLinkState.REGULAR_FILE -> "Regular file"
                PluginLinkState.MISSING -> "Missing"
                PluginLinkState.ERROR -> "Read error"
            },
        )
        DiagRow(label = "→", value = link.actualTarget ?: link.targetName)
    }
}
