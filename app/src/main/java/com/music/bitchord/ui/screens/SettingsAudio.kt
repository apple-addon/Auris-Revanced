package com.music.bitchord.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.ui.audio.AudioEditorTarget
import com.music.bitchord.ui.audio.AudioSettingsHubScreen
import com.music.bitchord.ui.audio.AudioSettingsPage
import com.music.bitchord.ui.audio.PlaybackBasicsSettings
import com.music.bitchord.ui.audiophile.AudiophileAudioPage
import com.music.bitchord.ui.player.ReferenceAudioEditor
import com.music.bitchord.ui.reference.PowerampEqPage
import java.util.Locale

/**
 * The Audio category is one entry: the [AudioSettingsHubScreen]. Everything
 * audio — engine mode, signal path, outputs, editors and diagnostics — lives
 * inside the hub; the old maze of duplicate rows (streaming quality, output
 * precision, loudness and the legacy Equalizer row) is gone.
 */
@Composable
internal fun AudioSettings(
    search: SettingsSearch,
    sheets: SettingsSheets,
    onSources: () -> Unit,
    onAudioEditor: (AudioEditorTarget) -> Unit,
    hubOpen: Boolean,
    hubScroll: Int,
    onHubOpenChange: (Boolean) -> Unit,
    onHubScrollChange: (Int) -> Unit,
) {
    val hubScrollState = androidx.compose.foundation.rememberScrollState(hubScroll)
    DisposableEffect(hubScrollState) {
        onDispose { onHubScrollChange(hubScrollState.value) }
    }
    SearchableSettingsGroup(search, SettingsCategory.AUDIO) {
        row(
            "Audio settings",
            "poweramp layout",
            "audio info",
            "outputs",
            "bit perfect",
            "usb dac",
            "resampler",
            "equalizer",
        ) {
            SettingsRow(
                icon = Icons.Rounded.GraphicEq,
                title = "Audio settings",
                subtitle = "Poweramp-style audio, outputs, DSP and bit-perfect pages",
                onClick = { onAudioEditor(AudioEditorTarget.Page(AudiophileAudioPage.HOME)) },
            )
        }
        row("Engine mode", "signal path", "unified master", "pure bit perfect", "diagnostics") {
            SettingsRow(
                icon = Icons.Rounded.GraphicEq,
                title = "Engine mode & signal path",
                subtitle = "Unified master, pure bit-perfect and the live four-stage path",
                onClick = { onHubOpenChange(true) },
            )
        }
    }
    // Streaming/output basics stay on the Audio quality page; only engine
    // configuration lives behind the Audio hub.
    PlaybackBasicsSettings(
        onSources = onSources,
        onRequestSeamlessUpgrade = { sheets.showSeamlessUpgradeConfirmation = true },
    )
    if (hubOpen) {
        AudioSettingsHubScreen(
            scrollState = hubScrollState,
            onDismiss = { onHubOpenChange(false) },
            // Full-screen editors stay full-screen: the hub only launches them.
            // Each row now opens its own destination; it is no longer collapsed
            // into the single Audiophile home page. Keeping hubOpen true lets
            // back return to the hub instead of the category page.
            onLaunchEditor = { page ->
                page.toTarget()?.let(onAudioEditor)
            },
            onSources = onSources,
            onRequestSeamlessUpgrade = { sheets.showSeamlessUpgradeConfirmation = true },
        )
    }
}

/** Which full-screen destination one Audio hub row owns. */
private fun AudioSettingsPage.toTarget(): AudioEditorTarget? = when (this) {
    AudioSettingsPage.HOME, AudioSettingsPage.ENGINE_MODE -> AudioEditorTarget.Page(AudiophileAudioPage.HOME)
    AudioSettingsPage.AUDIO_INFO -> AudioEditorTarget.Page(AudiophileAudioPage.AUDIO_INFO)
    AudioSettingsPage.OUTPUTS, AudioSettingsPage.OUTPUT_ROUTE ->
        AudioEditorTarget.Page(AudiophileAudioPage.OUTPUTS)
    AudioSettingsPage.EQUALIZER ->
        AudioEditorTarget.Reference(ReferenceAudioEditor.POWERAMP, PowerampEqPage.EQUALIZER)
    AudioSettingsPage.MSEB -> AudioEditorTarget.Reference(ReferenceAudioEditor.MSEB)
    AudioSettingsPage.REVERB ->
        AudioEditorTarget.Reference(ReferenceAudioEditor.POWERAMP, PowerampEqPage.REVERB)
    AudioSettingsPage.BALANCE_TEMPO ->
        AudioEditorTarget.Reference(ReferenceAudioEditor.POWERAMP, PowerampEqPage.PLAYBACK)
    AudioSettingsPage.RESAMPLER -> AudioEditorTarget.Page(AudiophileAudioPage.RESAMPLER)
    AudioSettingsPage.DVC -> AudioEditorTarget.Page(AudiophileAudioPage.DIRECT_VOLUME_CONTROL)
    AudioSettingsPage.CROSSFADE -> AudioEditorTarget.Page(AudiophileAudioPage.CROSSFADE_FADE_GAPLESS)
    AudioSettingsPage.REPLAY_GAIN -> AudioEditorTarget.Page(AudiophileAudioPage.REPLAY_GAIN)
    AudioSettingsPage.AUDIO_FOCUS -> AudioEditorTarget.Page(AudiophileAudioPage.AUDIO_FOCUS)
    AudioSettingsPage.ADVANCED -> AudioEditorTarget.Page(AudiophileAudioPage.ADVANCED_TWEAKS)
    // Diagnostics has its own in-hub dialog; audio pipeline likewise.
    AudioSettingsPage.DIAGNOSTICS -> null
}

/** Which ceiling the open picker is editing. */
internal enum class QualityTarget(val icon: ImageVector) {
    WIFI(Icons.Rounded.Wifi),
    CELLULAR(Icons.Rounded.SignalCellularAlt),
}

@Composable
private fun QualityTarget.localizedTitle(): String = stringResource(
    if (this == QualityTarget.WIFI) R.string.wifi else R.string.mobile_data,
)

@Composable
private fun AudioQuality.localizedLabel(): String = stringResource(
    when (this) {
        AudioQuality.LOW -> R.string.low
        AudioQuality.MEDIUM -> R.string.medium
        AudioQuality.HIGH -> R.string.high
        AudioQuality.LOSSLESS -> R.string.lossless
        AudioQuality.DOLBY -> R.string.dolby_atmos
    },
)

/** The quality options for one connection, with what each costs in data. */
@Composable
internal fun QualitySheet(
    target: QualityTarget,
    selected: AudioQuality,
    onSelect: (AudioQuality) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = target.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(R.string.audio_quality),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(
                        R.string.audio_quality_connection,
                        target.localizedTitle().lowercase(Locale.getDefault()),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

        // Scrolls, so the last option stays reachable in a short window or
        // with large text; the heading above stays put. `fill = false` keeps
        // a short list from stretching the sheet.
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            // Best first — the option most people want shouldn't be last.
            AudioQuality.entries.reversed().forEach { quality ->
                val chosen = quality == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(quality)
                        }
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = quality.localizedLabel(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = stringResource(R.string.quality_hourly, quality.detail, quality.hourly),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (chosen) {
                        Spacer(Modifier.width(12.dp))
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.selected),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}
