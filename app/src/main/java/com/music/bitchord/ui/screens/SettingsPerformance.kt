package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.music.bitchord.words.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.icons.BitChordIcons

/** The Performance category: high performance mode and its refresh rate. */
@Composable
internal fun PerformanceSettings(
    search: SettingsSearch,
    sheets: SettingsSheets,
    selectedPerformanceRefreshRate: Int,
    supportedRefreshRates: List<Int>,
) {
    val highPerformanceMode by AppSettings.highPerformanceMode.collectAsStateWithLifecycle()
    // Re-read on any change to the settings a tier covers, so the picker
    // shows "Custom" the moment one of them is changed on its own.
    val tierKeys = listOf(
        AppSettings.animatedArtwork.collectAsStateWithLifecycle().value,
        AppSettings.liquidGlass.collectAsStateWithLifecycle().value,
        AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle().value,
        AppSettings.liveBlur.collectAsStateWithLifecycle().value,
        AppSettings.lyricsBlur.collectAsStateWithLifecycle().value,
        AppSettings.textGlow.collectAsStateWithLifecycle().value,
        highPerformanceMode,
    )
    val currentTier = androidx.compose.runtime.remember(tierKeys) { AppSettings.matchingPerformanceTier() }
    SearchableSettingsGroup(search, SettingsCategory.PERFORMANCE) {
        row("Graphics preset", "performance", "preset", "light", "balanced", "full", "smooth", "battery") {
            SettingsRow(
                icon = BitChordIcons.Performance,
                title = com.music.bitchord.ui.audio.audioText("Graphics preset"),
                value = stringResource(R.string.preset_custom).takeIf { currentTier == null },
                subtitle = when (currentTier) {
                    com.music.bitchord.data.settings.PerformanceTier.LIGHT ->
                        "Light: smoothest on 60 Hz and budget phones. Motion covers, glass, live blur, glow and looping motion off"
                    com.music.bitchord.data.settings.PerformanceTier.BALANCED ->
                        "Balanced: glass on its fast path, covers move where Apple moves them"
                    com.music.bitchord.data.settings.PerformanceTier.FULL ->
                        "Full: every effect on, all motion covers, top refresh rate"
                    null -> "Custom: your own mix of the settings below and in Appearance"
                },
            )
            val tiers = com.music.bitchord.data.settings.PerformanceTier.entries
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.preset_light),
                    stringResource(R.string.preset_balanced),
                    stringResource(R.string.preset_full),
                ),
                selectedIndex = currentTier?.let { tiers.indexOf(it) } ?: -1,
                onSelect = { index ->
                    AppSettings.applyPerformanceTier(tiers[index], supportedRefreshRates.maxOrNull() ?: 60)
                },
                modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val highPerformanceModeTitle = stringResource(R.string.high_performance_mode)
        row(highPerformanceModeTitle, "frame rate", "refresh rate", "hz", "battery", "smooth") {
            SettingsRow(
                icon = BitChordIcons.Performance,
                title = highPerformanceModeTitle,
                subtitle = if (highPerformanceMode) {
                    stringResource(R.string.high_performance_active, selectedPerformanceRefreshRate)
                } else {
                    stringResource(R.string.high_performance_subtitle)
                },
                trailing = {
                    SettingsSwitch(
                        checked = highPerformanceMode,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                sheets.showPerformanceWarning = true
                            } else {
                                AppSettings.setHighPerformanceMode(false)
                            }
                        },
                    )
                },
                onClick = {
                    if (highPerformanceMode) {
                        AppSettings.setHighPerformanceMode(false)
                    } else {
                        sheets.showPerformanceWarning = true
                    }
                },
            )
        }
        if (highPerformanceMode) {
            val refreshRateTitle = stringResource(R.string.refresh_rate)
            row(refreshRateTitle, "hz", "frame rate") {
                SettingsRow(
                    icon = BitChordIcons.FrameRate,
                    title = refreshRateTitle,
                )
                SegmentedControl(
                    options = supportedRefreshRates.map { "$it Hz" },
                    selectedIndex = supportedRefreshRates.indexOf(selectedPerformanceRefreshRate),
                    onSelect = { index ->
                        AppSettings.setPerformanceRefreshRate(supportedRefreshRates[index])
                    },
                    modifier = Modifier.padding(
                        start = TEXT_INSET,
                        end = ROW_INSET,
                        bottom = 14.dp,
                    ),
                )
            }
        }
    }
}
