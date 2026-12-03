package com.music.bitchord.ui.audiophile

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode

import com.music.bitchord.ui.audio.components.AudioLeftBarCallout

import com.music.bitchord.ui.audio.components.AudioRotaryKnobRow

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier

@Composable
fun BitPerfectSettingsPage(
    settings: BitPerfectSettingsState,
    info: AudioInfoState,
    showMore: Boolean,
    callbacks: BitPerfectSettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    val engineMode by AppSettings.audioEngineMode.collectAsStateWithLifecycle()
    val perfect = engineMode == AudioEngineMode.PURE_BIT_PERFECT
    val effectiveSettings = settings.copy(perfectBitPerfectEnabled = perfect)
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item { EngineSection() }
        item { BitPerfectStatusSection(effectiveSettings, info, showMore, callbacks.onShowMoreChange) }
        item {
            AudiophileSection(title = "Bit Perfect Modes") {
                BitPerfectControls(
                    settings = effectiveSettings,
                    onPipeline64EnabledChange = callbacks.onPipeline64EnabledChange,
                    onFollowTrackSampleRateChange = callbacks.onFollowTrackSampleRateChange,
                    onDsdRemasteringEnabledChange = callbacks.onDsdRemasteringEnabledChange,
                    onDsdRateChange = callbacks.onDsdRateChange,
                    onDsdRemaster48kFamilyEnabledChange = callbacks.onDsdRemaster48kFamilyEnabledChange,
                    onDsdRemasterGainDbChange = callbacks.onDsdRemasterGainDbChange,
                    onPerfectBitPerfectEnabledChange = { enabled ->
                        callbacks.onPerfectBitPerfectEnabledChange(enabled)
                        // The one mode is Hybrid (PAWS + HiBy). Perfect Bit
                        // Perfect is the only bypass switch: it maps to the
                        // existing PURE_BIT_PERFECT engine state.
                        AppSettings.setAudioEngineMode(
                            if (enabled) {
                                AudioEngineMode.PURE_BIT_PERFECT
                            } else {
                                AudioEngineMode.UNIFIED_MASTER
                            },
                        )
                    },
                )
            }
        }
        item { AudiophileRestoreButton(callbacks.onRestoreDefaults) }
    }
}

@Composable
private fun EngineSection() {
    AudiophileSection(title = "Engine") {
        AudiophileValueRow(
            label = "Audio Engine",
            value = "Hybrid (PAWS + HiBy)",
            subtitle = "One unified engine. Perfect Bit Perfect is the only bypass.",
        )
    }
}

@Composable
private fun BitPerfectStatusSection(
    settings: BitPerfectSettingsState,
    info: AudioInfoState,
    showMore: Boolean,
    onShowMoreChange: (Boolean) -> Unit,
) {
    val badges = bitPerfectBadges(settings, info)
    AudiophileSection(title = "Current signal") {
        AudiophileBadges(badges)
        if (info.trackTitle != "No active track") {
            AudiophileValueRow(label = "Track", value = info.trackTitle)
        }
        TextButton(
            onClick = { onShowMoreChange(!showMore) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (showMore) "Show less" else "Show more")
            Icon(
                imageVector = if (showMore) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
            )
        }
        if (showMore) {
            BitPerfectTechnicalDetails(settings, info)
        }
    }
}

@Composable
private fun BitPerfectTechnicalDetails(settings: BitPerfectSettingsState, info: AudioInfoState) {
    AudiophileValueRow(
        label = "Processing pipeline",
        value = if (settings.pipeline64Enabled) "64-bit floating point" else "Standard floating point",
    )
    AudiophileValueRow(
        label = "Output sample rate",
        value = if (settings.followTrackSampleRate) "Follows each track" else "Output profile selection",
    )
    AudiophileValueRow(
        label = "DSD remastering",
        value = if (settings.dsdRemasteringEnabled) {
            "${settings.dsdRate.label} · ${if (settings.dsdRemaster48kFamilyEnabled) "48k family" else "44.1k family"} · ${formatDb(settings.dsdRemasterGainDb)}"
        } else {
            "Disabled"
        },
    )
    AudiophileValueRow(
        label = "DSP, gains, and crossfade",
        value = if (settings.perfectBitPerfectEnabled) "Temporarily bypassed" else "Available",
    )
    info.output.forEach { entry -> AudiophileValueRow(label = entry.label, value = entry.value) }
}

@Composable
internal fun BitPerfectControls(
    settings: BitPerfectSettingsState,
    onPipeline64EnabledChange: (Boolean) -> Unit,
    onFollowTrackSampleRateChange: (Boolean) -> Unit,
    onDsdRemasteringEnabledChange: (Boolean) -> Unit,
    onDsdRateChange: (DsdRate) -> Unit,
    onDsdRemaster48kFamilyEnabledChange: (Boolean) -> Unit,
    onDsdRemasterGainDbChange: (Float) -> Unit,
    onPerfectBitPerfectEnabledChange: (Boolean) -> Unit,
    showPipeline64: Boolean = true,
    showFollowTrack: Boolean = true,
    showDsd: Boolean = true,
    showPerfect: Boolean = true,
) {
    if (showPipeline64) AudiophileBooleanChoiceRow(
        label = "64-bit Pipeline",
        subtitle = "Process EQ, MSEB, reverb, and limiter in 64-bit float " +
            "(libaurisdsp.so), outputting Float32 on speaker/BT or 24/32-bit integer on USB DAC.",
        checked = settings.pipeline64Enabled,
        onCheckedChange = onPipeline64EnabledChange,
    )
    if (showFollowTrack) AudiophileSwitchRow(
        label = "Follow Track Sample Rate",
        subtitle = "Select a supported output rate for every track instead of forcing one rate.",
        checked = settings.followTrackSampleRate,
        onCheckedChange = onFollowTrackSampleRateChange,
    )
    if (showDsd) AudiophileBooleanChoiceRow(
        label = "DSD Remastering",
        subtitle = "Convert PCM-domain audio to a DSD stream for a compatible output.",
        checked = settings.dsdRemasteringEnabled,
        onCheckedChange = onDsdRemasteringEnabledChange,
    )
    if (showDsd) AudiophileChoiceChips(
        label = "DSD rate",
        options = DsdRate.entries.filter { it != DsdRate.DSD1024 },
        selected = settings.dsdRate,
        onSelect = onDsdRateChange,
        optionLabel = DsdRate::label,
        enabled = settings.dsdRemasteringEnabled,
    )
    if (showDsd) AudiophileSwitchRow(
        label = "48k-family DSD Remastering",
        subtitle = "Use 48 kHz-based DSD rates instead of the default 44.1 kHz family.",
        checked = settings.dsdRemaster48kFamilyEnabled,
        onCheckedChange = onDsdRemaster48kFamilyEnabledChange,
        enabled = settings.dsdRemasteringEnabled,
    )
    if (showDsd) AudioRotaryKnobRow(
        title = "DSD Remaster Gain",
        value = settings.dsdRemasterGainDb,
        valueRange = -6f..0f,
        valueLabel = formatDb(settings.dsdRemasterGainDb),
        enabled = settings.dsdRemasteringEnabled,
        subtitle = "Factory default: -2.0 dB. Double-tap or long-press to reset.",
        onValueChange = onDsdRemasterGainDbChange,
        onReset = { onDsdRemasterGainDbChange(-2f) },
    )
    if (showPerfect) AudiophileBooleanChoiceRow(
        label = "Perfect Bit Perfect",
        subtitle = "Temporarily bypass DSP, gains, and crossfade. Saved settings are not changed and can be combined with DSD Remastering.",
        checked = settings.perfectBitPerfectEnabled,
        onCheckedChange = onPerfectBitPerfectEnabledChange,
    )
    if (showPerfect && settings.perfectBitPerfectEnabled) {
        AudioLeftBarCallout(
            title = "Volume Warning!",
            paragraphs = listOf(
                "Perfect Bit Perfect sends the stream untouched. The app cannot change loudness " +
                    "on the samples, so use the DAC's own volume control.",
            ),
            isWarning = true,
        )
    }
}

internal fun bitPerfectBadges(
    settings: BitPerfectSettingsState,
    info: AudioInfoState = AudioInfoState(),
): List<AudioStatusBadge> = buildList {
    if (settings.pipeline64Enabled) {
        add(AudioStatusBadge("64-bit Pipeline", AudioStatusBadgeTone.ACTIVE))
    }
    if (settings.followTrackSampleRate) {
        add(AudioStatusBadge("Follow Track", AudioStatusBadgeTone.ACTIVE))
    }
    if (settings.dsdRemasteringEnabled) {
        add(AudioStatusBadge("${settings.dsdRate.label} Remastering", AudioStatusBadgeTone.ACTIVE))
        if (settings.dsdRemaster48kFamilyEnabled) {
            add(AudioStatusBadge("48k DSD family", AudioStatusBadgeTone.ACTIVE))
        }
    }
    if (settings.perfectBitPerfectEnabled) {
        add(AudioStatusBadge("Perfect Bit Perfect", AudioStatusBadgeTone.SUCCESS))
    }
    addAll(info.badges)
    if (isEmpty()) add(AudioStatusBadge("Standard PCM pipeline"))
}.distinctBy(AudioStatusBadge::label)
