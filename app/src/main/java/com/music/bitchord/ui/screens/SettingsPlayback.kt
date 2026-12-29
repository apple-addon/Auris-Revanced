package com.music.bitchord.ui.screens

import androidx.compose.material.icons.rounded.VisibilityOff
import android.media.AudioFormat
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
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.music.bitchord.words.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.CrossfadeMode
import com.music.bitchord.playback.AppleCrossfade
import com.music.bitchord.playback.AudioOutputStatus
import kotlin.math.roundToInt

/** The Playback category: crossfade, the home provider, and how the queue behaves. */
@Composable
internal fun PlaybackSettings(
    search: SettingsSearch,
    sheets: SettingsSheets,
) {
    val crossfade by AppSettings.crossfadeSeconds.collectAsStateWithLifecycle()
    val crossfadeMode by AppSettings.crossfadeMode.collectAsStateWithLifecycle()
    val skipSilence by AppSettings.skipSilence.collectAsStateWithLifecycle()
    val showUpgradeBadge by AppSettings.showUpgradeBadge.collectAsStateWithLifecycle()
    val outputStatus by AudioOutputStatus.current.collectAsStateWithLifecycle()
    val stopOnTaskRemoved by AppSettings.stopOnTaskRemoved.collectAsStateWithLifecycle()
    val swipeToPlayNext by AppSettings.swipeToPlayNext.collectAsStateWithLifecycle()
    val dontRepeatSuggestions by AppSettings.dontRepeatSuggestions.collectAsStateWithLifecycle()
    val preferMusicOnly by AppSettings.preferMusicOnly.collectAsStateWithLifecycle()
    val smartVersionAlignment by AppSettings.smartVersionAlignment.collectAsStateWithLifecycle()
    SearchableSettingsGroup(search, SettingsCategory.PLAYBACK, header = "Between songs") {
        // Most-used first: how songs join, then sound, then the queue.
        // Apple Music's Crossfade: Automatic, Manual or Off, and the
        // length only while Manual is chosen.
        val crossfadeTitle = stringResource(R.string.crossfade)
        row(crossfadeTitle, "fade", "gapless", "automatic", "manual") {
            SettingsRow(
                icon = Icons.Rounded.Waves,
                title = crossfadeTitle,
                subtitle = crossfadeMode.localizedSummary(),
                value = crossfadeMode.localizedLabel(),
                onClick = { sheets.pickingCrossfade = true },
            )
        }
        if (crossfadeMode == CrossfadeMode.MANUAL) {
            val durationTitle = stringResource(R.string.crossfade_duration)
            row(durationTitle, "crossfade", "length", "seconds") {
                SliderRow(
                    icon = Icons.Rounded.Tune,
                    title = durationTitle,
                    value = "${crossfade}s",
                    sliderValue = crossfade.toFloat(),
                    onSliderValue = { AppSettings.setCrossfadeSeconds(it.roundToInt()) },
                    valueRange = AppleCrossfade.MIN_SECONDS.toFloat()..AppleCrossfade.MAX_SECONDS.toFloat(),
                    steps = AppleCrossfade.MAX_SECONDS - AppleCrossfade.MIN_SECONDS - 1,
                )
            }
        }
        val skipSilenceTitle = stringResource(R.string.skip_silence)
        row(skipSilenceTitle, "silence") {
            SettingsRow(
                icon = Icons.AutoMirrored.Rounded.VolumeOff,
                title = skipSilenceTitle,
                // Silence skipping is Media3's own processor, and
                // `DefaultAudioSink.configure` appends that processor list
                // only on its 16-bit branch — the float branch gets the
                // format converter and nothing else. So on a float track
                // this switch really does nothing, and the row says so
                // rather than letting someone toggle it and wonder. The
                // equaliser is unaffected: it runs upstream of that sink.
                subtitle = if (outputStatus.actualEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                    stringResource(R.string.skip_silence_float_subtitle)
                } else {
                    stringResource(R.string.skip_silence_subtitle)
                },
                trailing = {
                    SettingsSwitch(
                        checked = skipSilence,
                        onCheckedChange = AppSettings::setSkipSilence,
                    )
                },
                onClick = { AppSettings.setSkipSilence(!skipSilence) },
            )
        }
        val upgradeBadgeTitle = stringResource(R.string.custom_upgrade_badge)
        row(upgradeBadgeTitle, "upgrade", "badge", "indicator") {
            SettingsRow(
                icon = Icons.Rounded.AutoAwesome,
                title = upgradeBadgeTitle,
                subtitle = stringResource(R.string.custom_upgrade_badge_help),
                trailing = {
                    SettingsSwitch(
                        checked = showUpgradeBadge,
                        onCheckedChange = AppSettings::setShowUpgradeBadge,
                    )
                },
                onClick = { AppSettings.setShowUpgradeBadge(!showUpgradeBadge) },
            )
        }
    }
    SearchableSettingsGroup(search, SettingsCategory.PLAYBACK, header = "Buttons & gestures") {
        val skipStepTitle = com.music.bitchord.ui.audio.audioText("Skip buttons")
        row(skipStepTitle, "skip", "seconds", "podcast", "episode", "interview", "video", "forward", "back") {
            val seekStep by AppSettings.seekStepSeconds.collectAsStateWithLifecycle()
            var picking by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            SettingsRow(
                icon = Icons.Rounded.Forward10,
                title = skipStepTitle,
                subtitle = "Back and forward by $seekStep seconds in episodes, interviews and videos",
                value = stringResource(R.string.seconds_short, seekStep),
                onClick = { picking = true },
            )
            if (picking) {
                SeekStepDialog(
                    current = seekStep,
                    onPick = {
                        AppSettings.setSeekStepSeconds(it)
                        picking = false
                    },
                    onDismiss = { picking = false },
                )
            }
        }
        val playNextOnSwipeTitle = stringResource(R.string.play_next_on_swipe)
        row(playNextOnSwipeTitle, "swipe", "queue") {
            SettingsRow(
                icon = Icons.Rounded.PlaylistPlay,
                title = playNextOnSwipeTitle,
                subtitle = if (swipeToPlayNext) {
                    stringResource(R.string.swipe_plays_next)
                } else {
                    stringResource(R.string.swipe_adds_to_queue)
                },
                trailing = {
                    SettingsSwitch(
                        checked = swipeToPlayNext,
                        onCheckedChange = AppSettings::setSwipeToPlayNext,
                    )
                },
                onClick = { AppSettings.setSwipeToPlayNext(!swipeToPlayNext) },
            )
        }
    }
    SearchableSettingsGroup(search, SettingsCategory.PLAYBACK, header = "What plays next") {
        val dontRepeatSongsTitle = stringResource(R.string.dont_repeat_songs)
        row(dontRepeatSongsTitle, "radio", "suggestions") {
            SettingsRow(
                icon = Icons.Rounded.History,
                title = dontRepeatSongsTitle,
                subtitle = stringResource(R.string.dont_repeat_songs_subtitle),
                trailing = {
                    SettingsSwitch(
                        checked = dontRepeatSuggestions,
                        onCheckedChange = AppSettings::setDontRepeatSuggestions,
                    )
                },
                onClick = { AppSettings.setDontRepeatSuggestions(!dontRepeatSuggestions) },
            )
        }
        val preferMusicOnlyTitle = stringResource(R.string.prefer_music_only)
        row(preferMusicOnlyTitle, "video", "audio", "music video") {
            SettingsRow(
                icon = Icons.Rounded.SmartDisplay,
                title = preferMusicOnlyTitle,
                subtitle = stringResource(R.string.prefer_music_only_subtitle),
                trailing = {
                    SettingsSwitch(
                        checked = preferMusicOnly,
                        onCheckedChange = AppSettings::setPreferMusicOnly,
                    )
                },
                onClick = { AppSettings.setPreferMusicOnly(!preferMusicOnly) },
            )
        }
        val smartAlignmentTitle = stringResource(R.string.smart_version_alignment)
        row(smartAlignmentTitle, "alignment", "sync", "waveform", "video", "audio", "skit", "intro") {
            SettingsRow(
                icon = Icons.Rounded.GraphicEq,
                title = smartAlignmentTitle,
                subtitle = stringResource(R.string.smart_version_alignment_subtitle),
                trailing = {
                    SettingsSwitch(
                        checked = smartVersionAlignment,
                        onCheckedChange = AppSettings::setSmartVersionAlignment,
                    )
                },
                onClick = { AppSettings.setSmartVersionAlignment(!smartVersionAlignment) },
            )
        }
    }
    SearchableSettingsGroup(search, SettingsCategory.PLAYBACK, header = "Closing the app") {
        val stopMusicOnCloseTitle = stringResource(R.string.stop_music_on_close)
        row(stopMusicOnCloseTitle, "notification", "background") {
            SettingsRow(
                icon = Icons.Rounded.MusicOff,
                title = stopMusicOnCloseTitle,
                subtitle = stringResource(R.string.stop_music_on_close_subtitle),
                trailing = {
                    SettingsSwitch(
                        checked = stopOnTaskRemoved,
                        onCheckedChange = AppSettings::setStopOnTaskRemoved,
                    )
                },
                onClick = { AppSettings.setStopOnTaskRemoved(!stopOnTaskRemoved) },
            )
        }
    }
}

@Composable
private fun CrossfadeMode.localizedLabel(): String = stringResource(
    when (this) {
        CrossfadeMode.AUTOMATIC -> R.string.crossfade_automatic
        CrossfadeMode.MANUAL -> R.string.crossfade_manual
        CrossfadeMode.OFF -> R.string.off
    },
)

@Composable
private fun CrossfadeMode.localizedSummary(): String = stringResource(
    when (this) {
        CrossfadeMode.AUTOMATIC -> R.string.crossfade_automatic_summary
        CrossfadeMode.MANUAL -> R.string.crossfade_manual_summary
        CrossfadeMode.OFF -> R.string.crossfade_off_summary
    },
)

/** Apple Music's Crossfade choices, in Apple's order: Automatic, Manual, Off. */
@Composable
internal fun CrossfadeModeSheet(
    selected: CrossfadeMode,
    onSelect: (CrossfadeMode) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Waves,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = stringResource(R.string.crossfade),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            listOf(CrossfadeMode.AUTOMATIC, CrossfadeMode.MANUAL, CrossfadeMode.OFF).forEach { mode ->
                val chosen = mode == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(mode)
                        }
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = mode.localizedLabel(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = mode.localizedSummary(),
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

/**
 * The skip step: 5, 10, 20, 30 or 60 seconds, or a number of the
 * listener's own (1-600).
 */
@Composable
private fun SeekStepDialog(
    current: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val choices = AppSettings.SEEK_STEP_CHOICES
    var custom by androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableStateOf(if (current in choices) "" else current.toString())
    }
    val customSeconds = custom.trim().toIntOrNull()
        ?.takeIf { it in AppSettings.MIN_SEEK_STEP_SECONDS..AppSettings.MAX_SEEK_STEP_SECONDS }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { androidx.compose.material3.Text(com.music.bitchord.ui.audio.audioText("Skip buttons")) },
        text = {
            androidx.compose.foundation.layout.Column {
                choices.forEach { seconds ->
                    androidx.compose.foundation.layout.Row(
                        modifier = androidx.compose.ui.Modifier
                            .fillMaxWidth()
                            .clickable { onPick(seconds) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(
                            selected = current == seconds && custom.isBlank(),
                            onClick = { onPick(seconds) },
                        )
                        androidx.compose.material3.Text(com.music.bitchord.ui.audio.audioText("%1\$s seconds", seconds.toString()))
                    }
                }
                androidx.compose.material3.OutlinedTextField(
                    value = custom,
                    onValueChange = { value -> custom = value.filter { it.isDigit() }.take(3) },
                    label = { androidx.compose.material3.Text(com.music.bitchord.ui.audio.audioText("Your own (1-600 seconds)")) },
                    singleLine = true,
                    isError = custom.isNotBlank() && customSeconds == null,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                    ),
                    modifier = androidx.compose.ui.Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = { customSeconds?.let(onPick) },
                enabled = customSeconds != null,
            ) { androidx.compose.material3.Text(com.music.bitchord.ui.audio.audioText("Use")) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { androidx.compose.material3.Text(com.music.bitchord.ui.audio.audioText("Cancel")) }
        },
    )
}

/** The artists the listener has blocked, to have them back: this row is the only way to them. */
@Composable
internal fun BlockedArtistsSetting(search: SettingsSearch, sheets: SettingsSheets) {
    val blocked by AppSettings.blockedArtists.collectAsStateWithLifecycle()
    SearchableSettingsGroup(search, SettingsCategory.PLAYBACK, header = "Hide music") {
        val title = stringResource(R.string.blocked_artists)
        row(title, "block", "hide", "artist") {
            SettingsRow(
                icon = Icons.Rounded.VisibilityOff,
                title = title,
                subtitle = if (blocked.isEmpty()) {
                    stringResource(R.string.blocked_artists_subtitle)
                } else {
                    stringResource(R.string.blocked_artists_count, blocked.size)
                },
                value = blocked.size.takeIf { it > 0 }?.toString(),
                onClick = { sheets.showBlockedArtists = true },
            )
        }
    }
}
