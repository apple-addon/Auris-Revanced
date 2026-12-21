package com.music.bitchord.ui.audiophile


import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode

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
