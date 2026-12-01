package com.music.bitchord.ui.audiophile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Stateful-host entry point: persist both snapshots and handle exit when already at Audio home. */
@Composable
fun AudiophileAudioSettingsScreen(
    settings: AudiophileAudioState,
    audioInfo: AudioInfoState,
    uiState: AudiophileAudioUiState,
    launchRoot: AudiophileAudioPage = AudiophileAudioPage.HOME,
    onSettingsChange: (AudiophileAudioState) -> Unit,
    onUiStateChange: (AudiophileAudioUiState) -> Unit,
    onExit: () -> Unit,
    onResetEqualizerPresets: () -> Unit,
    onResetReverbPresets: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val callbacks = remember(
        settings,
        uiState,
        launchRoot,
        onSettingsChange,
        onUiStateChange,
        onExit,
        onResetEqualizerPresets,
        onResetReverbPresets,
    ) {
        audiophileReducerCallbacks(
            settings,
            uiState,
            launchRoot,
            onSettingsChange,
            onUiStateChange,
            onExit,
            onResetEqualizerPresets,
            onResetReverbPresets,
        )
    }
    AudiophileAudioSettingsScreen(
        settings = settings,
        audioInfo = audioInfo,
        uiState = uiState,
        callbacks = callbacks,
        modifier = modifier,
    )
}

/** Fully explicit-callback entry point for hosts with their own persistence or navigation. */
@Composable
fun AudiophileAudioSettingsScreen(
    settings: AudiophileAudioState,
    audioInfo: AudioInfoState,
    uiState: AudiophileAudioUiState,
    callbacks: AudiophileAudioCallbacks,
    modifier: Modifier = Modifier,
) {
    // Hardware back follows the same stack as the top-bar arrow: child ->
    // launch root -> Settings, never straight to the app home tab.
    BackHandler { callbacks.navigation.onBack() }
    val route = settings.outputs.firstOrNull { it.id == uiState.selectedRouteId }
    val profile = route?.profiles?.firstOrNull { it.id == uiState.selectedProfileId }
    val title = when (uiState.page) {
        AudiophileAudioPage.HOME -> "Audio"
        AudiophileAudioPage.AUDIO_INFO -> "Audio Info"
        AudiophileAudioPage.CROSSFADE_FADE_GAPLESS -> "Crossfade, Fade, and Gapless"
        AudiophileAudioPage.REPLAY_GAIN -> "Replay Gain"
        AudiophileAudioPage.AUDIO_FOCUS -> "Audio Focus"
        AudiophileAudioPage.EQUALIZER -> "Equalizer Settings"
        AudiophileAudioPage.RESAMPLER -> "Resampler"
        AudiophileAudioPage.DIRECT_VOLUME_CONTROL -> "Direct Volume Control"
        AudiophileAudioPage.OUTPUTS -> "Audio Outputs"
        AudiophileAudioPage.OUTPUT_ROUTE -> when {
            route == null -> "Audio Output"
            route.id == AudioOutputRouteId.USB_EXCLUSIVE &&
                settings.outputDriver == com.music.bitchord.playback.audio.drivers.OutputDriver.USB_SYSTEM_BIT_PERFECT ->
                settings.outputDriver.label
            else -> route.id.label
        }
        AudiophileAudioPage.OUTPUT_PROFILE -> profile?.name ?: "Output Device"
        AudiophileAudioPage.BIT_PERFECT -> "Bit Perfect"
        AudiophileAudioPage.ADVANCED_TWEAKS -> "Advanced Tweaks"
    }
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = { AudiophileTopBar(title, callbacks.navigation.onBack) },
    ) { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .navigationBarsPadding(),
        ) {
            when (uiState.page) {
                AudiophileAudioPage.HOME -> AudiophileHomePage(callbacks.navigation)
                AudiophileAudioPage.AUDIO_INFO -> AudioInfoPage(
                    info = audioInfo,
                    qualityOptionsEnabled = settings.qualityOptionsEnabled,
                )
                AudiophileAudioPage.CROSSFADE_FADE_GAPLESS -> CrossfadeFadeGaplessSettingsPage(
                    settings = settings.crossfadeFadeGapless,
                    callbacks = callbacks.crossfadeFadeGapless,
                )
                AudiophileAudioPage.REPLAY_GAIN -> ReplayGainSettingsPage(
                    settings = settings.replayGain,
                    callbacks = callbacks.replayGain,
                )
                AudiophileAudioPage.AUDIO_FOCUS -> AudioFocusSettingsPage(
                    settings = settings.audioFocus,
                    callbacks = callbacks.audioFocus,
                )
                AudiophileAudioPage.EQUALIZER -> EqualizerSettingsPage(
                    settings = settings.equalizer,
                    callbacks = callbacks.equalizer,
                )
                AudiophileAudioPage.RESAMPLER -> ResamplerSettingsPage(
                    settings = settings.resampler,
                    callbacks = callbacks.resampler,
                )
                AudiophileAudioPage.DIRECT_VOLUME_CONTROL -> DirectVolumeControlSettingsPage(
                    settings = settings.directVolumeControl,
                    callbacks = callbacks.directVolumeControl,
                )
                AudiophileAudioPage.OUTPUTS -> AudioOutputsSettingsPage(
                    settings = settings,
                    navigation = callbacks.navigation,
                    callbacks = callbacks.outputs,
                )
                AudiophileAudioPage.OUTPUT_ROUTE -> if (route != null) {
                    AudioOutputRouteSettingsPage(
                        route = route,
                        selectedDriver = settings.outputDriver,
                        namedDeviceName = uiState.namedDeviceName,
                        navigation = callbacks.navigation,
                        callbacks = callbacks.outputs,
                    )
                } else {
                    UnavailableOutputPage(callbacks.navigation.onBack)
                }
                AudiophileAudioPage.OUTPUT_PROFILE -> if (route != null && profile != null) {
                    OutputDeviceProfileSettingsPage(
                        routeId = route.id,
                        profile = profile,
                        callbacks = callbacks.outputs,
                    )
                } else {
                    UnavailableOutputPage(callbacks.navigation.onBack)
                }
                AudiophileAudioPage.BIT_PERFECT -> BitPerfectSettingsPage(
                    settings = settings.bitPerfect,
                    info = audioInfo,
                    showMore = uiState.bitPerfectShowMore,
                    callbacks = callbacks.bitPerfect,
                )
                AudiophileAudioPage.ADVANCED_TWEAKS -> AdvancedTweaksSettingsPage(
                    settings = settings.advancedTweaks,
                    callbacks = callbacks.advancedTweaks,
                    qualityOptionsEnabled = settings.qualityOptionsEnabled,
                    qualityCallbacks = callbacks.qualityOptions,
                )
            }
        }
    }
}

@Composable
private fun AudiophileTopBar(title: String, onBack: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = title,
                modifier = Modifier.weight(1f).padding(end = 16.dp),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
            )
        }
    }
}

@Composable
internal fun AudiophileHomePage(navigation: AudiophileNavigationCallbacks) {
    AudiophilePageList(modifier = Modifier.fillMaxSize()) {
        item {
            AudiophileSection {
                AudiophileNavigationRow(
                    title = "Audio Info",
                    subtitle = "Detailed info about the audio processing",
                    onClick = navigation.onOpenAudioInfo,
                )
                AudiophileNavigationRow(
                    title = "Crossfade, Fade, and Gapless",
                    subtitle = "Crossfade options, fade type and length, gapless",
                    onClick = navigation.onOpenCrossfadeFadeGapless,
                )
                AudiophileNavigationRow(
                    title = "Replay Gain",
                    subtitle = "Enable RG, set source, preamp values",
                    onClick = navigation.onOpenReplayGain,
                )
                AudiophileNavigationRow(
                    title = "Audio Focus",
                    subtitle = "Pause/Resume/Duck volume on calls/notifications/start",
                    onClick = navigation.onOpenAudioFocus,
                )
                AudiophileNavigationRow(
                    title = "Equalizer",
                    subtitle = "Equalizer settings, number of bands, frequencies",
                    onClick = navigation.onOpenEqualizer,
                )
                AudiophileNavigationRow(
                    title = "Resampler",
                    subtitle = "Resampling/dither settings",
                    onClick = navigation.onOpenResampler,
                )
                AudiophileNavigationRow(
                    title = "Direct Volume Control (DVC)",
                    subtitle = "DVC options, DVC for Bluetooth",
                    onClick = navigation.onOpenDirectVolumeControl,
                )
                AudiophileNavigationRow(
                    title = "Audio Outputs",
                    subtitle = "Wired Headset, Bluetooth, USB, Chromecast, and other outputs",
                    onClick = navigation.onOpenOutputs,
                )
                AudiophileNavigationRow(
                    title = "Bit Perfect",
                    subtitle = "64-bit audio pipeline, Perfect Bit Perfect",
                    onClick = navigation.onOpenBitPerfect,
                )
                AudiophileNavigationRow(
                    title = "Advanced Tweaks",
                    subtitle = "Volume levels, MusicFX, equalizer/reverb presets reset",
                    onClick = navigation.onOpenAdvancedTweaks,
                )
            }
        }
    }
}

@Composable
fun AudioInfoPage(
    info: AudioInfoState,
    qualityOptionsEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item {
            AudiophileSection(title = info.trackTitle) {
                AudiophileValueRow(
                    label = "Quality Options",
                    value = if (qualityOptionsEnabled) "Enabled" else "Disabled",
                )
                if (info.badges.isNotEmpty()) AudiophileBadges(info.badges)
            }
        }
        if (info.source.isNotEmpty()) {
            item { AudioInfoSection("Source", info.source) }
        }
        if (info.processing.isNotEmpty()) {
            item { AudioInfoSection("Processing", info.processing) }
        }
        if (info.output.isNotEmpty()) {
            item { AudioInfoSection("Output", info.output) }
        }
    }
}

@Composable
private fun AudioInfoSection(title: String, entries: List<AudioInfoEntry>) {
    AudiophileSection(title = title) {
        entries.forEach { entry -> AudiophileValueRow(label = entry.label, value = entry.value) }
    }
}

@Composable
private fun UnavailableOutputPage(onBack: () -> Unit) {
    AudiophilePageList(modifier = Modifier.fillMaxSize()) {
        item {
            AudiophileSection(title = "Output unavailable") {
                Text(
                    text = "This route or device is no longer available. Return to the output list and choose another device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onBack) { Text("Back to outputs") }
            }
        }
    }
}
