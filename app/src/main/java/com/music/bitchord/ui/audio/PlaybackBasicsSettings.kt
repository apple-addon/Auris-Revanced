package com.music.bitchord.ui.audio

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Upgrade
import androidx.compose.material.icons.rounded.Wifi
import com.music.bitchord.ui.components.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.music.bitchord.words.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.withinPlan
import com.music.bitchord.ui.screens.audioQualityLabel

/**
 * Streaming and format basics shown on the Audio quality page. Driver
 * selection belongs to each output's own page, so this block deliberately has
 * no global output-driver row.
 */
@Composable
internal fun PlaybackBasicsSettings(
    search: com.music.bitchord.ui.screens.SettingsSearch,
    onSources: () -> Unit,
    onRequestSeamlessUpgrade: () -> Unit,
    onPickQuality: (com.music.bitchord.ui.screens.QualityTarget) -> Unit,
) {
    val offlineOn by AppSettings.offlineMode.collectAsStateWithLifecycle()
    val detectedOffline by AppSettings.effectiveOffline.collectAsStateWithLifecycle()
    val seamless by AppSettings.seamlessQualityUpgrade.collectAsStateWithLifecycle()
    val autoUpgrade by AppSettings.effectiveAutoUpgradeLocalStorage.collectAsStateWithLifecycle()
    val wifiQuality by AppSettings.audioQualityWifi.collectAsStateWithLifecycle()
    val cellularQuality by AppSettings.audioQualityCellular.collectAsStateWithLifecycle()
    // Read here so the labels follow a change of plan.
    com.music.bitchord.data.apple.PlanGate.access.collectAsStateWithLifecycle().value
    val metered by AppSettings.meteredConnection.collectAsStateWithLifecycle()

    com.music.bitchord.ui.screens.SearchableSettingsGroup(search = search, header = "Streaming") {
        row(stringResource(R.string.on_wifi), "wifi", "wi-fi", "quality", "lossless", "dolby", "atmos", stringResource(R.string.audio_quality)) {
            com.music.bitchord.ui.screens.SettingsRow(
                icon = Icons.Rounded.Wifi,
                title = stringResource(R.string.on_wifi),
                badge = stringResource(R.string.in_use).takeIf { metered == false },
                value = wifiQuality.withinPlan().audioQualityLabel(),
                onClick = { onPickQuality(com.music.bitchord.ui.screens.QualityTarget.WIFI) },
            )
        }
        row(stringResource(R.string.on_mobile_data), "mobile data", "cellular", "quality", "lossless", "dolby", "atmos", stringResource(R.string.audio_quality)) {
            com.music.bitchord.ui.screens.SettingsRow(
                icon = Icons.Rounded.SignalCellularAlt,
                title = stringResource(R.string.on_mobile_data),
                badge = stringResource(R.string.in_use).takeIf { metered == true },
                value = cellularQuality.withinPlan().audioQualityLabel(),
                onClick = { onPickQuality(com.music.bitchord.ui.screens.QualityTarget.CELLULAR) },
            )
        }
        row(stringResource(R.string.seamless_quality_upgrades), stringResource(R.string.seamless_quality_upgrades_subtitle)) {
            com.music.bitchord.ui.screens.SettingsRow(
                icon = Icons.Rounded.Upgrade,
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
        }
        row(stringResource(R.string.auto_upgrade_local_storage), "local", "upgrade") {
            com.music.bitchord.ui.screens.SettingsRow(
                icon = Icons.Rounded.SdStorage,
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
    com.music.bitchord.ui.screens.SearchableSettingsGroup(search = search) {
        row(stringResource(R.string.source), stringResource(R.string.sources_subtitle), "addon") {
            com.music.bitchord.ui.screens.SettingsRow(
                icon = Icons.Rounded.Hub,
                title = stringResource(R.string.source),
                subtitle = stringResource(R.string.sources_subtitle),
                onClick = onSources,
            )
        }
        row(stringResource(R.string.offline_mode), stringResource(R.string.offline_mode_subtitle)) {
            com.music.bitchord.ui.screens.SettingsRow(
                icon = Icons.Rounded.CloudOff,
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
        }
    }
}
