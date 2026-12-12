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

    com.music.bitchord.ui.screens.SettingsGroup(header = "Streaming") {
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
}
