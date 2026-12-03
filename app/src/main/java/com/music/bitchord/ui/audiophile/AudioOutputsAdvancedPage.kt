package com.music.bitchord.ui.audiophile

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.music.bitchord.ui.audio.AudioDiagnosticsCollector
import com.music.bitchord.ui.audio.AudioDiagnosticsUiState
import com.music.bitchord.ui.audio.components.AudioSettingNavRow

/** Output-specific Advanced Tweaks, separate from the global Audio page. */
@Composable
fun AudioOutputsAdvancedSettingsPage(
    settings: AdvancedTweaksState,
    callbacks: AdvancedTweaksCallbacks,
    outputsCallbacks: OutputSettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showLog by remember { mutableStateOf(false) }
    var diagnostics by remember { mutableStateOf<AudioDiagnosticsUiState?>(null) }
    LaunchedEffect(showLog) {
        if (showLog) diagnostics = AudioDiagnosticsCollector.collect(context)
    }

    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item {
            AudiophileSection(title = "Output detection") {
                // "Show Auris for USB DACs" needs a persisted auto-launch
                // preference that does not exist yet; it stays hidden rather
                // than shipping a placebo switch.
                AudiophileSwitchRow(
                    label = "Force Speaker Off (for Hi-Res Output)",
                    checked = settings.forceSpeakerOff,
                    onCheckedChange = callbacks.onForceSpeakerOffChange,
                )
                AudiophileSwitchRow(
                    label = "Emulate Media Stream (for Hi-Res output)",
                    subtitle = "Use the compatibility media stream for devices with a broken music stream.",
                    checked = settings.emulatedMediaStream,
                    onCheckedChange = callbacks.onEmulatedMediaStreamChange,
                )
                AudioSettingNavRow(
                    title = "Audio Outputs Detection Log",
                    subtitle = "Live AudioDeviceInfo, DAC descriptor and route transition diagnostics",
                    onClick = { showLog = true },
                    showChevron = false,
                    showDivider = false,
                )
            }
        }
        item {
            AudiophileRestoreButton(
                onClick = {
                    callbacks.onForceSpeakerOffChange(false)
                    callbacks.onEmulatedMediaStreamChange(false)
                    outputsCallbacks.onRestoreAllOutputs()
                },
                label = "Restore Defaults",
            )
        }
    }

    if (showLog) {
        AlertDialog(
            onDismissRequest = { showLog = false },
            title = { Text("Audio Outputs Detection Log") },
            text = {
                val state = diagnostics
                Text(
                    text = state?.let(::formatDiagnostics) ?: "Collecting live diagnostics…",
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = { showLog = false }) { Text("Close") }
            },
        )
    }
}

private fun formatDiagnostics(state: AudioDiagnosticsUiState): String = buildString {
    appendLine("Collected: ${state.collectedAtMs ?: "not reported"}")
    state.dac?.let { dac ->
        appendLine("Device: ${dac.productName ?: "not reported"}")
        appendLine("VID:PID: ${dac.vidPid ?: "not reported"}")
        appendLine("Clock: ${dac.clockId ?: "not reported"}")
        appendLine("Rate: ${dac.rateHz?.let { "$it Hz" } ?: "not reported"}")
        appendLine("Bits: ${dac.bits ?: "not reported"}")
        appendLine("Alt settings: ${dac.alternateSettings ?: "not reported"}")
        appendLine("Xruns: ${dac.xruns ?: "not reported"}")
        appendLine("Buffer: ${dac.bufferMs?.let { "$it ms" } ?: "not reported"}")
    } ?: appendLine("DAC session: not active")
    state.arbiter?.let { arbiter ->
        appendLine("USB owner: ${arbiter.owner ?: "not reported"}")
        appendLine("Claims/releases: ${arbiter.claims ?: "?"}/${arbiter.releases ?: "?"}")
    }
    if (state.nativeLogLines.isNotEmpty()) {
        appendLine()
        appendLine("Native log:")
        state.nativeLogLines.takeLast(60).forEach(::appendLine)
    }
}
