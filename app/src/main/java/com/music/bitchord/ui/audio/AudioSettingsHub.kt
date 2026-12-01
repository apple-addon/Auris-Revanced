package com.music.bitchord.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.OutputPcmMode
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.audio.drivers.DsdOutputMode
import com.music.bitchord.playback.audio.drivers.OutputDriver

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
    onSources: () -> Unit = {},
    onRequestSeamlessUpgrade: () -> Unit = {},
    modifier: Modifier = Modifier,
    scrollState: androidx.compose.foundation.ScrollState = rememberScrollState(),
) {
    Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 22.dp, end = 22.dp, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Audiophile section",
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
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(top = 14.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
        Column(modifier = Modifier.padding(horizontal = 22.dp)) {
            EngineModePicker(state = state, onEvent = onEvent)
        }

        HorizontalDivider()
        Column(modifier = Modifier.padding(horizontal = 22.dp)) {
            SignalPathSection(stages = state.signalPath)
        }

        HorizontalDivider()
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            NativeSettingBadges(states = state.nativeStates)
        }

        com.music.bitchord.ui.screens.SettingsGroup(header = "Audio editors") {
            EDITOR_PAGES.forEachIndexed { index, (page, title) ->
                if (index > 0) com.music.bitchord.ui.screens.RowDivider()
                com.music.bitchord.ui.screens.SettingsRow(
                    title = title,
                    onClick = { onLaunchEditor(page) },
                )
            }
            com.music.bitchord.ui.screens.RowDivider()
            com.music.bitchord.ui.screens.SettingsRow(
                title = "Audio pipeline",
                onClick = {
                    onEvent(AudioSettingsHubEvent.OpenDialog(AudioSettingsDialog.AudioPipeline))
                },
            )
            com.music.bitchord.ui.screens.RowDivider()
            com.music.bitchord.ui.screens.SettingsRow(
                title = "Diagnostics",
                onClick = {
                    onEvent(AudioSettingsHubEvent.OpenDialog(AudioSettingsDialog.Diagnostics))
                },
            )
        }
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
    subtitle: String? = null,
    value: String? = null,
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (value != null) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Streaming/playback basics shown directly on the Audio quality page, above
 * the Audio hub entry. They are not engine configuration, so they do not
 * belong inside the hub.
 */
@Composable
internal fun PlaybackBasicsSettings(
    onSources: () -> Unit,
    onRequestSeamlessUpgrade: () -> Unit,
) {
    val offlineOn by AppSettings.offlineMode.collectAsStateWithLifecycle()
    val detectedOffline by AppSettings.effectiveOffline.collectAsStateWithLifecycle()
    val loudness by AppSettings.loudnessNormalization.collectAsStateWithLifecycle()
    val loudnessSpeaker by AppSettings.loudnessOffOnSpeaker.collectAsStateWithLifecycle()
    val seamless by AppSettings.seamlessQualityUpgrade.collectAsStateWithLifecycle()
    val autoUpgrade by AppSettings.effectiveAutoUpgradeLocalStorage.collectAsStateWithLifecycle()
    val outputPcmMode by AppSettings.outputPcmMode.collectAsStateWithLifecycle()
    val dsdOutputMode by AppSettings.dsdOutputMode.collectAsStateWithLifecycle()
    val bitPerfect by AppSettings.bitPerfect.collectAsStateWithLifecycle()
    val outputDriver by AppSettings.outputDriver.collectAsStateWithLifecycle()
    var showOutputDrivers by remember { mutableStateOf(false) }

    com.music.bitchord.ui.screens.SettingsGroup(header = "Playback & streaming") {
        com.music.bitchord.ui.screens.SettingsRow(
            title = stringResource(R.string.source),
            subtitle = stringResource(R.string.sources_subtitle),
            onClick = onSources,
        )
        com.music.bitchord.ui.screens.RowDivider()
        com.music.bitchord.ui.screens.SettingsRow(
            title = stringResource(R.string.offline_mode),
            subtitle = stringResource(R.string.offline_mode_subtitle),
            badge = when {
                offlineOn -> stringResource(R.string.in_use)
                detectedOffline -> stringResource(R.string.offline_mode_detected)
                else -> null
            },
            onClick = { AppSettings.setOfflineMode(!offlineOn) },
            trailing = {
                Switch(checked = offlineOn, onCheckedChange = AppSettings::setOfflineMode)
            },
        )
        com.music.bitchord.ui.screens.RowDivider()
        com.music.bitchord.ui.screens.SettingsRow(
            title = stringResource(R.string.loudness_normalization),
            subtitle = stringResource(R.string.loudness_normalization_subtitle),
            onClick = { AppSettings.setLoudnessNormalization(!loudness) },
            trailing = {
                Switch(checked = loudness, onCheckedChange = AppSettings::setLoudnessNormalization)
            },
        )
        com.music.bitchord.ui.screens.RowDivider()
        com.music.bitchord.ui.screens.SettingsRow(
            title = stringResource(R.string.loudness_off_on_speaker),
            onClick = { AppSettings.setLoudnessOffOnSpeaker(!loudnessSpeaker) },
            trailing = {
                Switch(checked = loudnessSpeaker, onCheckedChange = AppSettings::setLoudnessOffOnSpeaker)
            },
        )
        com.music.bitchord.ui.screens.RowDivider()
        com.music.bitchord.ui.screens.SettingsRow(
            title = stringResource(R.string.seamless_quality_upgrades),
            subtitle = stringResource(R.string.seamless_quality_upgrades_subtitle),
            onClick = {
                if (seamless) AppSettings.setSeamlessQualityUpgrade(false)
                else onRequestSeamlessUpgrade()
            },
            trailing = {
                Switch(
                    checked = seamless,
                    onCheckedChange = { enabled ->
                        if (enabled) onRequestSeamlessUpgrade() else AppSettings.setSeamlessQualityUpgrade(false)
                    },
                )
            },
        )
        com.music.bitchord.ui.screens.RowDivider()
        com.music.bitchord.ui.screens.SettingsRow(
            title = stringResource(R.string.auto_upgrade_local_storage),
            subtitle = stringResource(
                if (detectedOffline) R.string.auto_upgrade_local_storage_offline_subtitle
                else R.string.auto_upgrade_local_storage_subtitle,
            ),
            enabled = !detectedOffline,
            onClick = { AppSettings.setAutoUpgradeLocalStorage(!autoUpgrade) },
            trailing = {
                Switch(
                    checked = autoUpgrade,
                    enabled = !detectedOffline,
                    onCheckedChange = AppSettings::setAutoUpgradeLocalStorage,
                )
            },
        )
    }

    com.music.bitchord.ui.screens.SettingsGroup(header = "Output") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.output_precision),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            com.music.bitchord.ui.screens.SegmentedControl(
                options = OutputPcmMode.entries.map(OutputPcmMode::label),
                selectedIndex = OutputPcmMode.entries.indexOf(outputPcmMode),
                onSelect = { AppSettings.setOutputPcmMode(OutputPcmMode.entries[it]) },
            )
        }
        com.music.bitchord.ui.screens.RowDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "DSD output",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            com.music.bitchord.ui.screens.SegmentedControl(
                options = DsdOutputMode.entries.map(DsdOutputMode::label),
                selectedIndex = DsdOutputMode.entries.indexOf(dsdOutputMode),
                onSelect = { AppSettings.setDsdOutputMode(DsdOutputMode.entries[it]) },
            )
            Text(
                text = if (bitPerfect || outputDriver == OutputDriver.USB_EXCLUSIVE) {
                    "SACD ISO: ${dsdOutputMode.label} requested. Unsupported DAC formats fail closed."
                } else {
                    "PCM fallback. Packed DoP/raw DSD requires Bit-perfect or USB Exclusive."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        com.music.bitchord.ui.screens.RowDivider()
        com.music.bitchord.ui.screens.SettingsRow(
            title = "Output driver",
            value = outputDriver.label,
            onClick = { showOutputDrivers = true },
        )
    }

    if (showOutputDrivers) {
        AlertDialog(
            onDismissRequest = { showOutputDrivers = false },
            title = { Text("Output driver") },
            text = {
                Column {
                    OutputDriver.entries.forEach { driver ->
                        TextButton(
                            onClick = {
                                AppSettings.setOutputDriver(driver)
                                showOutputDrivers = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(driver.label)
                                    Text(
                                        driver.sharingLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (driver == outputDriver) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = stringResource(R.string.selected),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOutputDrivers = false }) {
                    Text(stringResource(R.string.done))
                }
            },
        )
    }
}

@Composable
private fun HubSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    badge: String? = null,
    enabled: Boolean = true,
) {
    Surface(
        onClick = { if (enabled) onCheckedChange(!checked) },
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (badge != null) {
                        Text(
                            text = " · $badge",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun HubSegmentedControl(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    subtitle: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { index, option ->
                val selected = index == selectedIndex
                Surface(
                    onClick = { onSelect(index) },
                    shape = RoundedCornerShape(10.dp),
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
                ) {
                    Text(
                        text = option,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Full-screen hub. The engine mode is read from the authoritative persisted
 * [AppSettings.audioEngineMode] every time the hub opens and on every change,
 * so a PURE_BIT_PERFECT choice survives close/reopen/track changes. It also
 * refreshes real diagnostics when opened.
 */
@Composable
fun AudioSettingsHubScreen(
    onDismiss: () -> Unit,
    onLaunchEditor: (AudioSettingsPage) -> Unit,
    onSources: () -> Unit = {},
    onRequestSeamlessUpgrade: () -> Unit = {},
    initialState: AudioSettingsUiState = AudioSettingsUiState(),
    scrollState: androidx.compose.foundation.ScrollState = rememberScrollState(),
) {
    val context = LocalContext.current
    val authoritativeMode by AppSettings.audioEngineMode.collectAsStateWithLifecycle()
    var state by remember {
        mutableStateOf(initialState.copy(mode = authoritativeMode.toUiMode()))
    }
    var diagnosticsRequest by remember { mutableIntStateOf(0) }
    val outputStatus by AudioOutputStatus.current.collectAsStateWithLifecycle()

    LaunchedEffect(authoritativeMode) {
        state = state.copy(mode = authoritativeMode.toUiMode())
    }
    LaunchedEffect(outputStatus) {
        state = state.reduce(
            AudioSettingsHubEvent.SignalPathUpdated(outputStatus.toSignalPathStages()),
        )
    }
    LaunchedEffect(diagnosticsRequest) {
        state = state.reduce(
            AudioSettingsHubEvent.DiagnosticsUpdated(AudioDiagnosticsCollector.collect(context)),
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
                onEvent = { event ->
                    val previousMode = state.mode
                    val next = state.reduce(event)
                    state = next
                    if (next.mode != previousMode) {
                        AppSettings.setAudioEngineMode(next.mode.toSettingsMode())
                    }
                    if (event == AudioSettingsHubEvent.OpenDialog(AudioSettingsDialog.Diagnostics)) {
                        diagnosticsRequest += 1
                    }
                },
                onLaunchEditor = onLaunchEditor,
                onDismiss = onDismiss,
                onSources = onSources,
                onRequestSeamlessUpgrade = onRequestSeamlessUpgrade,
                scrollState = scrollState,
            )
        }
    }
}
