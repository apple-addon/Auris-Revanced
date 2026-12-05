package com.music.bitchord.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.OutputPcmMode
import com.music.bitchord.playback.audio.drivers.DsdOutputMode
import com.music.bitchord.ui.screens.audioQualityLabel

/**
 * Streaming and format basics shown on the Audio quality page. Driver
 * selection belongs to each output's own page, so this block deliberately has
 * no global output-driver row.
 */
@Composable
internal fun PlaybackBasicsSettings(
    onSources: () -> Unit,
    onRequestSeamlessUpgrade: () -> Unit,
    onPickQuality: (com.music.bitchord.ui.screens.QualityTarget) -> Unit,
) {
    val offlineOn by AppSettings.offlineMode.collectAsStateWithLifecycle()
    val detectedOffline by AppSettings.effectiveOffline.collectAsStateWithLifecycle()
    val loudness by AppSettings.loudnessNormalization.collectAsStateWithLifecycle()
    val loudnessSpeaker by AppSettings.loudnessOffOnSpeaker.collectAsStateWithLifecycle()
    val seamless by AppSettings.seamlessQualityUpgrade.collectAsStateWithLifecycle()
    val autoUpgrade by AppSettings.effectiveAutoUpgradeLocalStorage.collectAsStateWithLifecycle()
    val wifiQuality by AppSettings.audioQualityWifi.collectAsStateWithLifecycle()
    val cellularQuality by AppSettings.audioQualityCellular.collectAsStateWithLifecycle()
    val metered by AppSettings.meteredConnection.collectAsStateWithLifecycle()
    val outputPcmMode by AppSettings.outputPcmMode.collectAsStateWithLifecycle()
    val dsdOutputMode by AppSettings.dsdOutputMode.collectAsStateWithLifecycle()
    val bitPerfect by AppSettings.bitPerfect.collectAsStateWithLifecycle()
    val outputDriver by AppSettings.outputDriver.collectAsStateWithLifecycle()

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
            icon = Icons.Rounded.Wifi,
            title = stringResource(R.string.on_wifi),
            badge = stringResource(R.string.in_use).takeIf { metered == false },
            value = wifiQuality.audioQualityLabel(),
            onClick = { onPickQuality(com.music.bitchord.ui.screens.QualityTarget.WIFI) },
        )
        com.music.bitchord.ui.screens.RowDivider()
        com.music.bitchord.ui.screens.SettingsRow(
            icon = Icons.Rounded.SignalCellularAlt,
            title = stringResource(R.string.on_mobile_data),
            badge = stringResource(R.string.in_use).takeIf { metered == true },
            value = cellularQuality.audioQualityLabel(),
            onClick = { onPickQuality(com.music.bitchord.ui.screens.QualityTarget.CELLULAR) },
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
                text = if (bitPerfect || outputDriver == com.music.bitchord.playback.audio.drivers.OutputDriver.USB_EXCLUSIVE) {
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
