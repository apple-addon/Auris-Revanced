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
        item {
            AudioLeftBarCallout(
                paragraphs = listOf(
                    "Each setting on this page can also be overridden individually for the specific output or profile",
                    "These settings are only supported by compatible drivers. To make an option take " +
                        "effect, switch to a driver that supports it",
                ),
            )
        }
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
            value = "Hybrid",
            subtitle = "One engine for everything. Perfect Bit Perfect is the only bypass.",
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
            "${settings.dsdRate.label} · ${if (settings.dsdRemaster48kFamilyEnabled) "48k allowed" else "44.1k family"} · ${formatDb(settings.dsdRemasterGainDb)}"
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
        subtitle = "Process EQ, sound character, reverb, and limiter in 64-bit float " +
            "(libaurisdsp.so), outputting Float32 on speaker/BT or 24/32-bit integer on USB DAC.",
        checked = settings.pipeline64Enabled,
        onCheckedChange = onPipeline64EnabledChange,
    )
    if (showPipeline64) AudioLeftBarCallout(
        paragraphs = listOf(
            "Float 64-bit is fully transparent for any sample formats, no bits lost",
            "Increases power consumption. Equalizer and DSP are switched to the 64-bit mode",
        ),
    )
    if (showFollowTrack) AudiophileSwitchRow(
        label = "Follow Track Sample Rate",
        subtitle = "Select a supported output rate for every track instead of forcing one rate.",
        checked = settings.followTrackSampleRate,
        onCheckedChange = onFollowTrackSampleRateChange,
    )
    if (showFollowTrack) AudioLeftBarCallout(
        paragraphs = listOf(
            "In Follow Track mode, the player will try to match the track sample rate to a supported " +
                "by the device rate from the allowed list, or it will upsample to the next higher " +
                "allowed and supported rate",
        ),
    )
    if (showDsd) AudiophileBooleanChoiceRow(
        label = "DSD Remastering",
        subtitle = "Remasters PCM to DSD (5th-order sigma-delta, DoP or native, USB Exclusive). " +
            if (settings.perfectBitPerfectEnabled) "Bypassed: Perfect Bit Perfect bypasses everything." else "Applied after the DSP; Perfect Bit Perfect bypasses it.",
        checked = settings.dsdRemasteringEnabled,
        onCheckedChange = onDsdRemasteringEnabledChange,
        enabled = !settings.perfectBitPerfectEnabled,
    )
    if (showDsd) AudioLeftBarCallout(
        paragraphs = listOf(
            "Keeps the full DSP chain in the PCM domain for PCM tracks and remasters the result " +
                "to DSD for output. It does not add detail; leave it off for the purest PCM path. " +
                "DSD tracks are always sent natively",
        ),
    )
    if (showDsd && settings.dsdRemasteringEnabled && !settings.perfectBitPerfectEnabled) AudioLeftBarCallout(
        title = "DSD Remastering",
        paragraphs = listOf(
            "This option overrides Sample Rate and Allowed Sample Rates selection.",
            "If the DAC does not take the selected DSD rate, the next lower rate is used.",
        ),
    )
    if (showDsd && settings.dsdRemasteringEnabled && !settings.perfectBitPerfectEnabled) AudiophileChoiceChips(
        label = "Target DSD sample rate",
        options = DsdRate.entries.filter { it != DsdRate.DSD1024 },
        selected = settings.dsdRate.takeIf { it != DsdRate.DSD1024 } ?: DsdRate.DSD512,
        onSelect = onDsdRateChange,
        optionLabel = DsdRate::label,
    )
    if (showDsd && settings.dsdRemasteringEnabled && !settings.perfectBitPerfectEnabled) AudiophileSwitchRow(
        label = "Allow 48 kHz-based DSD",
        subtitle = "48 kHz-family tracks use 48 kHz-based DSD rates (e.g. 3.072 MHz) instead of 44.1 kHz-based ones.",
        checked = settings.dsdRemaster48kFamilyEnabled,
        onCheckedChange = onDsdRemaster48kFamilyEnabledChange,
    )
    if (showDsd && settings.dsdRemasteringEnabled && !settings.perfectBitPerfectEnabled) AudioRotaryKnobRow(
        title = "DSD Remaster Gain",
        value = settings.dsdRemasterGainDb,
        valueRange = -6f..0f,
        valueLabel = formatDb(settings.dsdRemasterGainDb),
        subtitle = "Attenuates the signal before PCM to DSD conversion, adds headroom for loud tracks. " +
            "Lower it in case of clipping or overloading. Default -2.0 dB.",
        onValueChange = onDsdRemasterGainDbChange,
        onReset = { onDsdRemasterGainDbChange(-2f) },
    )
    if (showPerfect) AudiophileBooleanChoiceRow(
        label = "Perfect Bit Perfect",
        subtitle = "Direct decoder-to-output path. Enables DSD output for DSD tracks. No Equalizer, no DSP, no software volume control",
        checked = settings.perfectBitPerfectEnabled,
        onCheckedChange = onPerfectBitPerfectEnabledChange,
    )
    if (showPerfect) AudioLeftBarCallout(
        paragraphs = listOf(
            "Intended for DAP and USB DACs with hardware volume control",
            "Direct decoder-to-output path: no Equalizer, no DSP, no resampling, no fades or " +
                "crossfades, no software volume",
            "DSD bitstream is directly sent to the output if supported/allowed",
        ),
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
