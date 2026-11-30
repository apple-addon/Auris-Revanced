package com.music.bitchord.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.playback.AudioOutputStatus

internal val AudioEngineMode.title: String
    get() = when (this) {
        AudioEngineMode.PURE_BIT_PERFECT -> "Pure bit-perfect"
        AudioEngineMode.UNIFIED_MASTER -> "Unified master"
    }

internal val AudioEngineMode.description: String
    get() = when (this) {
        AudioEngineMode.PURE_BIT_PERFECT ->
            "Every DSP stage bypassed; the stream reaches the output untouched. " +
                "Volume is applied outside the app — read the warning first."
        AudioEngineMode.UNIFIED_MASTER ->
            "PAWS and/or HiBy native modules in the path, with full processing."
    }

/** Hub rows that open a full-screen editor rather than a dialog. */
private val EDITOR_PAGES: List<Pair<AudioSettingsPage, String>> = listOf(
    AudioSettingsPage.ENGINE_MODE to "Engine mode",
    AudioSettingsPage.AUDIO_INFO to "Audio info",
    AudioSettingsPage.OUTPUTS to "Outputs",
    AudioSettingsPage.OUTPUT_ROUTE to "Output route",
    AudioSettingsPage.EQUALIZER to "Equalizer",
    AudioSettingsPage.MSEB to "MSEB",
    AudioSettingsPage.PEQ to "PEQ",
    AudioSettingsPage.REVERB to "Reverb",
    AudioSettingsPage.BALANCE_TEMPO to "Balance & tempo",
    AudioSettingsPage.RESAMPLER to "Resampler",
    AudioSettingsPage.DVC to "Direct volume control",
    AudioSettingsPage.CROSSFADE to "Crossfade",
    AudioSettingsPage.REPLAY_GAIN to "Replay gain",
    AudioSettingsPage.AUDIO_FOCUS to "Audio focus",
    AudioSettingsPage.ADVANCED to "Advanced",
)

/**
 * The single audio hub: 2-mode engine picker, the frozen four-stage signal
 * path, native readback badges, and entries into the full-screen editors.
 * Pure function of [state]; every change goes through [onEvent].
 */
@Composable
fun AudioSettingsHub(
    state: AudioSettingsUiState,
    onEvent: (AudioSettingsHubEvent) -> Unit,
    onLaunchEditor: (AudioSettingsPage) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Audio hub",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = "Close")
            }
        }

        EngineModePicker(state = state, onEvent = onEvent)

        HorizontalDivider()
        SignalPathSection(stages = state.signalPath)

        HorizontalDivider()
        NativeSettingBadges(states = state.nativeStates)

        HorizontalDivider()
        EDITOR_PAGES.forEach { (page, title) ->
            HubEntryRow(title = title, onClick = { onLaunchEditor(page) })
        }
        HubEntryRow(title = "Audio pipeline") {
            onEvent(AudioSettingsHubEvent.OpenDialog(AudioSettingsDialog.AudioPipeline))
        }
        HubEntryRow(title = "Diagnostics") {
            onEvent(AudioSettingsHubEvent.OpenDialog(AudioSettingsDialog.Diagnostics))
        }
    }

    AudioSettingsHubDialogs(
        state = state,
        onEvent = onEvent,
        onLaunchEditor = onLaunchEditor,
    )
}

@Composable
private fun EngineModePicker(
    state: AudioSettingsUiState,
    onEvent: (AudioSettingsHubEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Engine mode",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AudioEngineMode.entries.forEach { mode ->
                val selected = mode == state.mode
                Surface(
                    onClick = { onEvent(AudioSettingsHubEvent.SelectMode(mode)) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    contentColor = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = mode.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                )
                            }
                        }
                        Text(
                            text = mode.description,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HubEntryRow(
    title: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Full-screen hub. Owns the hub's [AudioSettingsUiState] and feeds it the live
 * signal path; editors stay full-screen launches via [onLaunchEditor].
 */
@Composable
fun AudioSettingsHubScreen(
    onDismiss: () -> Unit,
    onLaunchEditor: (AudioSettingsPage) -> Unit,
    initialState: AudioSettingsUiState = AudioSettingsUiState(),
) {
    var state by remember { mutableStateOf(initialState) }
    val outputStatus by AudioOutputStatus.current.collectAsStateWithLifecycle()
    LaunchedEffect(outputStatus) {
        state = state.reduce(
            AudioSettingsHubEvent.SignalPathUpdated(outputStatus.toSignalPathStages()),
        )
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            AudioSettingsHub(
                state = state,
                onEvent = { state = state.reduce(it) },
                onLaunchEditor = onLaunchEditor,
                onDismiss = onDismiss,
            )
        }
    }
}
