package com.music.bitchord.ui.audiophile

import com.music.bitchord.ui.audio.components.AudioRotaryKnobRow
import com.music.bitchord.ui.audio.components.AudioLeftBarCallout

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
    val engineMode by AppSettings.audioEngineMode.collectAsStateWithLifecycle()
    val pure = engineMode == AudioEngineMode.PURE_BIT_PERFECT
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item { CrossfadeChoicesSection(settings, callbacks, pure) }
        item { FadeSettingsSection(settings, callbacks, pure) }
        item { GaplessSettingsSection(settings, callbacks) }
        item { FadeLengthsSection(settings, callbacks, pure) }
        item { AudiophileRestoreButton(callbacks.onRestoreDefaults) }
    }
}

@Composable
private fun CrossfadeChoicesSection(
    settings: CrossfadeFadeGaplessState,
    callbacks: CrossfadeFadeGaplessCallbacks,
    pure: Boolean,
) {
    AudiophileSection {
        AudiophileChoiceChips(
            label = "Auto-advance Fading",
            subtitle = "Applied when the song is changed automatically",
            options = AutoAdvanceFading.entries,
            selected = settings.autoAdvanceFading,
            onSelect = callbacks.onAutoAdvanceFadingChange,
            optionLabel = AutoAdvanceFading::label,
            enabled = !pure,
        )
        AudiophileChoiceChips(
            label = "Manual Track Change Fading",
            subtitle = "Applied when the song is changed manually",
            options = ManualTrackChangeFading.entries,
            selected = settings.manualTrackChangeFading,
            onSelect = callbacks.onManualTrackChangeFadingChange,
            optionLabel = ManualTrackChangeFading::label,
            enabled = !pure,
        )
        AudioLeftBarCallout(
            paragraphs = listOf(
                "Perfect Bit Perfect mode disables all fading effects",
                "Crossfades need two tracks playing at once. While a PAWS equalizer or effect " +
                    "is in the Hybrid chain it runs a single native session, so crossfades fall " +
                    "back: automatic changes join gaplessly, manual changes fade out and back in",
            ),
        )
    }
}

@Composable
private fun FadeSettingsSection(
    settings: CrossfadeFadeGaplessState,
    callbacks: CrossfadeFadeGaplessCallbacks,
    pure: Boolean,
) {
    AudiophileSection {
        AudiophileSwitchRow(
            label = "Fade Play/Pause/Stop",
            checked = settings.fadeOnPlayPauseStop,
            onCheckedChange = callbacks.onFadeOnPlayPauseStopChange,
            enabled = !pure,
        )
        AudiophileSwitchRow(
            label = "Fade on Seek",
            checked = settings.fadeOnSeek,
            onCheckedChange = callbacks.onFadeOnSeekChange,
            enabled = !pure,
        )
    }
}

@Composable
private fun GaplessSettingsSection(
    settings: CrossfadeFadeGaplessState,
    callbacks: CrossfadeFadeGaplessCallbacks,
) {
    AudiophileSection {
        AudiophileIntSliderRow(
            label = "Preload Gapless Tracks",
            value = settings.preloadGaplessTracksMs,
            range = 0..5_000,
            step = 100,
            valueText = when {
                settings.preloadGaplessTracksMs == 0 -> "None"
                settings.preloadGaplessTracksMs < 2_500 -> "${settings.preloadGaplessTracksMs} ms"
                settings.preloadGaplessTracksMs == 2_500 -> "Normal"
                else -> "${settings.preloadGaplessTracksMs} ms (More)"
            },
            subtitle = "Increase (to Normal or more) for slow storages to improve gapless",
            onValueChange = callbacks.onPreloadGaplessTracksMsChange,
        )
        AudioLeftBarCallout(
            paragraphs = listOf(
                "Tracks with different sample rates may not be stitched together gaplessly",
            ),
        )
        AudiophileIntSliderRow(
            label = "Silence Between Tracks",
            value = settings.silenceBetweenTracksMs,
            range = 0..5_000,
            step = 100,
            valueText = formatMilliseconds(settings.silenceBetweenTracksMs),
            subtitle = "Applied to all tracks excluding CUE tracks. Elapsed time may go beyond track duration",
            onValueChange = callbacks.onSilenceBetweenTracksMsChange,
        )
        AudiophileSwitchRow(
            label = "Cut Silence",
            subtitle = "Trim leading and trailing silence supported by the decoder",
            checked = settings.cutSilenceEnabled,
            onCheckedChange = callbacks.onCutSilenceEnabledChange,
        )
    }
}

@Composable
private fun FadeLengthsSection(
    settings: CrossfadeFadeGaplessState,
    callbacks: CrossfadeFadeGaplessCallbacks,
    pure: Boolean,
) {
    AudiophileSection {
        AudiophileIntSliderRow(
            label = "Crossfade Length",
            value = settings.crossfadeLengthMs,
            range = 1_000..15_000,
            step = 100,
            valueText = formatMilliseconds(settings.crossfadeLengthMs),
            enabled = !pure && (settings.autoAdvanceFading == AutoAdvanceFading.CROSSFADE ||
                settings.manualTrackChangeFading == ManualTrackChangeFading.CROSSFADE),
            onValueChange = callbacks.onCrossfadeLengthMsChange,
        )
        AudiophileIntSliderRow(
            label = "Short Manual Crossfade Length",
            value = settings.shortManualCrossfadeLengthMs,
            range = 10..1_000,
            step = 10,
            valueText = formatMilliseconds(settings.shortManualCrossfadeLengthMs),
            enabled = !pure && settings.manualTrackChangeFading == ManualTrackChangeFading.SHORT_CROSSFADE,
            onValueChange = callbacks.onShortManualCrossfadeLengthMsChange,
        )
        AudiophileIntSliderRow(
            label = "Play/Pause/Stop Fade Length",
            value = settings.playPauseStopFadeLengthMs,
            range = 10..1_000,
            step = 10,
            valueText = formatMilliseconds(settings.playPauseStopFadeLengthMs),
            enabled = !pure && settings.fadeOnPlayPauseStop,
            onValueChange = callbacks.onPlayPauseStopFadeLengthMsChange,
        )
        AudiophileIntSliderRow(
            label = "Seek Fade Length",
            value = settings.seekFadeLengthMs,
            range = 10..500,
            step = 10,
            valueText = formatMilliseconds(settings.seekFadeLengthMs),
            enabled = !pure && settings.fadeOnSeek,
            onValueChange = callbacks.onSeekFadeLengthMsChange,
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
