package com.music.bitchord.ui.audiophile

import com.music.bitchord.ui.audio.components.AudioRotaryKnobRow

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode

@Composable
fun CrossfadeFadeGaplessSettingsPage(
    settings: CrossfadeFadeGaplessState,
    callbacks: CrossfadeFadeGaplessCallbacks,
    modifier: Modifier = Modifier,
) {
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item {
            Text(
                text = "On the phone speaker with the PAWS graph, automatic crossfades and " +
                    "manual blends are off to keep one PAWS session; gapless and cut-silence " +
                    "still apply. Crossfade settings apply on USB/HiBy output.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        item { CrossfadeChoicesSection(settings, callbacks) }
        item { FadeSettingsSection(settings, callbacks) }
        item { GaplessSettingsSection(settings, callbacks) }
        item { AudiophileRestoreButton(callbacks.onRestoreDefaults) }
    }
}

@Composable
private fun CrossfadeChoicesSection(
    settings: CrossfadeFadeGaplessState,
    callbacks: CrossfadeFadeGaplessCallbacks,
) {
    AudiophileSection(title = "Crossfade") {
        AudiophileChoiceChips(
            label = "Auto-advance fading",
            options = AutoAdvanceFading.entries,
            selected = settings.autoAdvanceFading,
            onSelect = callbacks.onAutoAdvanceFadingChange,
            optionLabel = AutoAdvanceFading::label,
        )
        AudiophileChoiceChips(
            label = "Manual track-change fading",
            options = ManualTrackChangeFading.entries,
            selected = settings.manualTrackChangeFading,
            onSelect = callbacks.onManualTrackChangeFadingChange,
            optionLabel = ManualTrackChangeFading::label,
        )
        AudiophileIntSliderRow(
            label = "Crossfade length",
            value = settings.crossfadeLengthMs,
            range = 1_000..15_000,
            step = 100,
            valueText = formatMilliseconds(settings.crossfadeLengthMs),
            enabled = settings.autoAdvanceFading == AutoAdvanceFading.CROSSFADE ||
                settings.manualTrackChangeFading == ManualTrackChangeFading.CROSSFADE,
            onValueChange = callbacks.onCrossfadeLengthMsChange,
        )
        AudiophileIntSliderRow(
            label = "Short manual crossfade length",
            value = settings.shortManualCrossfadeLengthMs,
            range = 10..5_000,
            step = 10,
            valueText = formatMilliseconds(settings.shortManualCrossfadeLengthMs),
            enabled = settings.manualTrackChangeFading == ManualTrackChangeFading.SHORT_CROSSFADE,
            onValueChange = callbacks.onShortManualCrossfadeLengthMsChange,
        )
    }
}

@Composable
private fun FadeSettingsSection(
    settings: CrossfadeFadeGaplessState,
    callbacks: CrossfadeFadeGaplessCallbacks,
) {
    AudiophileSection(title = "Fade") {
        AudiophileSwitchRow(
            label = "Fade on play/pause/stop",
            checked = settings.fadeOnPlayPauseStop,
            onCheckedChange = callbacks.onFadeOnPlayPauseStopChange,
        )
        AudiophileIntSliderRow(
            label = "Play/pause/stop fade length",
            value = settings.playPauseStopFadeLengthMs,
            range = 0..500,
            step = 10,
            valueText = formatMilliseconds(settings.playPauseStopFadeLengthMs),
            enabled = settings.fadeOnPlayPauseStop,
            onValueChange = callbacks.onPlayPauseStopFadeLengthMsChange,
        )
        AudiophileSwitchRow(
            label = "Fade on seek",
            checked = settings.fadeOnSeek,
            onCheckedChange = callbacks.onFadeOnSeekChange,
        )
        AudiophileIntSliderRow(
            label = "Seek fade length",
            value = settings.seekFadeLengthMs,
            range = 0..500,
            step = 10,
            valueText = formatMilliseconds(settings.seekFadeLengthMs),
            enabled = settings.fadeOnSeek,
            onValueChange = callbacks.onSeekFadeLengthMsChange,
        )
    }
}

@Composable
private fun GaplessSettingsSection(
    settings: CrossfadeFadeGaplessState,
    callbacks: CrossfadeFadeGaplessCallbacks,
) {
    AudiophileSection(title = "Gapless") {
        AudiophileSwitchRow(
            label = "Gapless playback",
            subtitle = "Preserve continuous albums without adding silence between tracks.",
            checked = settings.gaplessEnabled,
            onCheckedChange = callbacks.onGaplessEnabledChange,
        )
        AudiophileSwitchRow(
            label = "Cut silence",
            subtitle = "Trim leading and trailing silence supported by the decoder.",
            checked = settings.cutSilenceEnabled,
            onCheckedChange = callbacks.onCutSilenceEnabledChange,
            enabled = settings.gaplessEnabled,
        )
        AudiophileIntSliderRow(
            label = "Preload gapless tracks",
            value = settings.preloadGaplessTracksMs,
            range = 0..10_000,
            step = 100,
            valueText = formatMilliseconds(settings.preloadGaplessTracksMs),
            enabled = settings.gaplessEnabled,
            subtitle = "Use a larger preload for slow storage; 0 ms is the factory default.",
            onValueChange = callbacks.onPreloadGaplessTracksMsChange,
        )
    }
}

@Composable
fun ReplayGainSettingsPage(
    settings: ReplayGainState,
    callbacks: ReplayGainCallbacks,
    modifier: Modifier = Modifier,
) {
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item { ReplayGainModeSection(settings, callbacks) }
        item { ReplayGainPreampSection(settings, callbacks) }
        item { AudiophileRestoreButton(callbacks.onRestoreDefaults) }
    }
}

@Composable
private fun ReplayGainModeSection(settings: ReplayGainState, callbacks: ReplayGainCallbacks) {
    AudiophileSection(title = "Replay Gain") {
        AudiophileSelectionGroup(
            label = "Mode",
            options = ReplayGainMode.entries,
            selected = settings.mode,
            onSelect = callbacks.onModeChange,
            optionLabel = ReplayGainMode::label,
        )
        AudiophileChoiceChips(
            label = "Source",
            options = ReplayGainSource.entries,
            selected = settings.source,
            onSelect = callbacks.onSourceChange,
            optionLabel = ReplayGainSource::label,
            enabled = settings.mode != ReplayGainMode.OFF,
        )
    }
}

@Composable
private fun ReplayGainPreampSection(settings: ReplayGainState, callbacks: ReplayGainCallbacks) {
    val enabled = settings.mode != ReplayGainMode.OFF
    AudiophileSection(title = "Preamp") {
        AudioRotaryKnobRow(
            title = "RG preamp",
            subtitle = "Applied to songs which contain Replay Gain information.",
            value = settings.rgPreampDb,
            valueRange = -15f..15f,
            valueLabel = formatDb(settings.rgPreampDb),
            enabled = enabled,
            onValueChange = callbacks.onRgPreampDbChange,
            onReset = { callbacks.onRgPreampDbChange(0f) },
        )
        AudioRotaryKnobRow(
            title = "Preamp for songs without RG info",
            value = settings.noRgPreampDb,
            valueRange = -15f..15f,
            valueLabel = formatDb(settings.noRgPreampDb),
            enabled = enabled,
            onValueChange = callbacks.onNoRgPreampDbChange,
            onReset = { callbacks.onNoRgPreampDbChange(0f) },
        )
    }
}

@Composable
fun AudioFocusSettingsPage(
    settings: AudioFocusState,
    callbacks: AudioFocusCallbacks,
    modifier: Modifier = Modifier,
) {
    val engineMode by AppSettings.audioEngineMode.collectAsStateWithLifecycle()
    val pureBitPerfect = engineMode == AudioEngineMode.PURE_BIT_PERFECT
    val presented = settings.effectiveInPureBitPerfect(pureBitPerfect)
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        if (pureBitPerfect) item { PureModeDuckingNotice() }
        item { TemporaryFocusSection(presented, callbacks, duckLocked = pureBitPerfect) }
        item { PermanentFocusSection(presented, callbacks) }
        item { AudiophileRestoreButton(callbacks.onRestoreDefaults) }
    }
}

/** The forced pure-mode policy, stated instead of silently differing from the switch. */
@Composable
private fun PureModeDuckingNotice() {
    AudiophileSection(title = "Pure bit-perfect") {
        AudiophileValueRow(
            label = "Short-focus ducking",
            value = "Forced to Pause",
            subtitle = "Pure mode leaves the PCM untouched, so a short focus loss pauses instead of lowering the level.",
        )
        AudiophileValueRow(
            label = "Volume duck",
            value = "No duck (forced)",
            subtitle = "Notification and navigation duck policies are also forced to no duck.",
        )
    }
}

@Composable
private fun TemporaryFocusSection(
    settings: AudioFocusState,
    callbacks: AudioFocusCallbacks,
    duckLocked: Boolean = false,
) {
    AudiophileSection(title = "Temporary focus changes") {
        AudiophileSwitchRow(
            label = "Pause in Call",
            subtitle = "Pause playback whenever a telephone call is active.",
            checked = settings.pauseInCall,
            onCheckedChange = callbacks.onPauseInCallChange,
        )
        AudiophileSwitchRow(
            label = "Short Audio Focus Change / Calls",
            subtitle = "Handle temporary focus losses from notifications and calls.",
            checked = settings.shortAudioFocusChangeCalls,
            onCheckedChange = callbacks.onShortAudioFocusChangeCallsChange,
        )
        AudiophileSwitchRow(
            label = "Duck Volume",
            subtitle = "Enable the configured short-focus, notification, and navigation duck policies.",
            checked = settings.duckVolumeEnabled,
            onCheckedChange = callbacks.onDuckVolumeEnabledChange,
            enabled = settings.shortAudioFocusChangeCalls && !duckLocked,
        )
        AudiophileChoiceChips(
            label = "Short focus duck policy",
            options = AudioFocusDuckPolicy.entries,
            selected = settings.shortFocusDuckPolicy,
            onSelect = callbacks.onShortFocusDuckPolicyChange,
            optionLabel = AudioFocusDuckPolicy::label,
            enabled = settings.shortAudioFocusChangeCalls && settings.duckVolumeEnabled && !duckLocked,
        )
        AudiophileChoiceChips(
            label = "Notification duck policy",
            options = AudioFocusDuckPolicy.entries,
            selected = settings.notificationDuckPolicy,
            onSelect = callbacks.onNotificationDuckPolicyChange,
            optionLabel = AudioFocusDuckPolicy::label,
            enabled = settings.shortAudioFocusChangeCalls && settings.duckVolumeEnabled && !duckLocked,
        )
        AudiophileSwitchRow(
            label = "Navigation Ducking",
            subtitle = "Lower music for spoken navigation instructions.",
            checked = settings.navigationDuckingEnabled,
            onCheckedChange = callbacks.onNavigationDuckingEnabledChange,
            enabled = settings.shortAudioFocusChangeCalls && settings.duckVolumeEnabled && !duckLocked,
        )
        AudiophileIntSliderRow(
            label = "Duck volume",
            value = settings.duckVolumePercent,
            range = 0..100,
            step = 1,
            valueText = "${settings.duckVolumePercent}%",
            enabled = settings.shortAudioFocusChangeCalls && settings.duckVolumeEnabled && !duckLocked,
            onValueChange = callbacks.onDuckVolumePercentChange,
        )
    }
}

@Composable
private fun PermanentFocusSection(settings: AudioFocusState, callbacks: AudioFocusCallbacks) {
    AudiophileSection(title = "Playback resumption") {
        AudiophileSwitchRow(
            label = "Permanent Audio Focus Change",
            subtitle = "Pause when another app takes permanent audio focus.",
            checked = settings.permanentAudioFocusChange,
            onCheckedChange = callbacks.onPermanentAudioFocusChange,
        )
        AudiophileSwitchRow(
            label = "Resume After Call",
            checked = settings.resumeAfterCall,
            onCheckedChange = callbacks.onResumeAfterCallChange,
        )
        AudiophileSwitchRow(
            label = "Resume On Start",
            checked = settings.resumeOnStart,
            onCheckedChange = callbacks.onResumeOnStartChange,
        )
        AudiophileSwitchRow(
            label = "Resume On Reopen",
            checked = settings.resumeOnReopen,
            onCheckedChange = callbacks.onResumeOnReopenChange,
        )
        AudiophileSwitchRow(
            label = "Resume On Focus Gain",
            subtitle = "Resume only if playback was interrupted by a focus loss.",
            checked = settings.resumeOnFocusGain,
            onCheckedChange = callbacks.onResumeOnFocusGainChange,
        )
        AudiophileSwitchRow(
            label = "Wait for Storage",
            subtitle = "Delay playback until removable storage is available after mounting or reopening.",
            checked = settings.waitForStorage,
            onCheckedChange = callbacks.onWaitForStorageChange,
        )
    }
}
