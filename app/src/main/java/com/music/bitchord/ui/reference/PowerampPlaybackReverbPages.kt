package com.music.bitchord.ui.reference

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun PowerampPlaybackPage(
    state: PowerampEqState,
    onStateChange: (PowerampEqState) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ReferenceSection(title = "Stereo") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                ReferenceDial(
                    label = "Balance",
                    value = state.balance,
                    valueRange = -1f..1f,
                    onValueChange = { onStateChange(PowerampEqReducer.setBalance(state, it)) },
                    modifier = Modifier.weight(1f),
                    valueText = balanceLabel(state.balance),
                )
                ReferenceDial(
                    label = "Stereo expand",
                    value = state.stereoWidth,
                    valueRange = 0f..1f,
                    onValueChange = { onStateChange(PowerampEqReducer.setStereoWidth(state, it)) },
                    modifier = Modifier.weight(1f),
                    valueText = formatPercent(state.stereoWidth),
                )
            }
            ReferenceToggleRow(
                label = "Mono",
                subtitle = "Combine left and right channels.",
                checked = state.monoEnabled,
                onCheckedChange = { onStateChange(state.copy(monoEnabled = it)) },
            )
        }
        ReferenceSection(title = "Compressor") {
            ReferenceToggleRow(
                label = "Compressor enabled",
                subtitle = "Stereo-linked RMS/peak compressor before the limiter.",
                checked = state.compressor.enabled,
                onCheckedChange = { enabled ->
                    onStateChange(
                        PowerampEqReducer.updateCompressor(state) { it.copy(enabled = enabled) },
                    )
                },
            )
            ReferenceSliderRow(
                label = "Threshold",
                value = state.compressor.thresholdDb,
                valueRange = -60f..0f,
                onValueChange = { value ->
                    onStateChange(PowerampEqReducer.updateCompressor(state) {
                        it.copy(thresholdDb = value)
                    })
                },
                valueText = String.format(Locale.US, "%.1f dB", state.compressor.thresholdDb),
                enabled = state.compressor.enabled,
            )
            ReferenceSliderRow(
                label = "Ratio",
                value = state.compressor.ratio,
                valueRange = 1f..20f,
                onValueChange = { value ->
                    onStateChange(PowerampEqReducer.updateCompressor(state) {
                        it.copy(ratio = value)
                    })
                },
                valueText = String.format(Locale.US, "%.1f:1", state.compressor.ratio),
                enabled = state.compressor.enabled,
            )
            ReferenceSliderRow(
                label = "Attack",
                value = state.compressor.attackMs,
                valueRange = 0.1f..200f,
                onValueChange = { value ->
                    onStateChange(PowerampEqReducer.updateCompressor(state) {
                        it.copy(attackMs = value)
                    })
                },
                valueText = String.format(Locale.US, "%.1f ms", state.compressor.attackMs),
                enabled = state.compressor.enabled,
            )
            ReferenceSliderRow(
                label = "Release",
                value = state.compressor.releaseMs,
                valueRange = 10f..1000f,
                onValueChange = { value ->
                    onStateChange(PowerampEqReducer.updateCompressor(state) {
                        it.copy(releaseMs = value)
                    })
                },
                valueText = String.format(Locale.US, "%.0f ms", state.compressor.releaseMs),
                enabled = state.compressor.enabled,
            )
            ReferenceSliderRow(
                label = "Knee",
                value = state.compressor.kneeDb,
                valueRange = 0f..24f,
                onValueChange = { value ->
                    onStateChange(PowerampEqReducer.updateCompressor(state) {
                        it.copy(kneeDb = value)
                    })
                },
                valueText = String.format(Locale.US, "%.1f dB", state.compressor.kneeDb),
                enabled = state.compressor.enabled,
            )
            ReferenceSliderRow(
                label = "Makeup gain",
                value = state.compressor.makeupDb,
                valueRange = 0f..24f,
                onValueChange = { value ->
                    onStateChange(PowerampEqReducer.updateCompressor(state) {
                        it.copy(makeupDb = value)
                    })
                },
                valueText = String.format(Locale.US, "%.1f dB", state.compressor.makeupDb),
                enabled = state.compressor.enabled,
            )
            ReferenceToggleRow(
                label = "True-peak limiter",
                subtitle = "4x inter-sample detector, -0.3 dBTP ceiling.",
                checked = state.truePeakLimiterEnabled,
                onCheckedChange = { enabled ->
                    onStateChange(state.copy(truePeakLimiterEnabled = enabled))
                },
                enabled = state.limiterEnabled,
            )
        }
        ReferenceSection(title = "Playback & output") {
            ReferenceSliderRow(
                label = "Tempo",
                value = state.tempo,
                valueRange = 0.5f..3f,
                onValueChange = { onStateChange(PowerampEqReducer.setTempo(state, it)) },
                valueText = String.format(Locale.US, "%.2f×", state.tempo),
                steps = 49,
                nudge = 0.05f,
            )
            TextButton(onClick = { onStateChange(PowerampEqReducer.setTempo(state, 1f)) }) {
                Text("Reset tempo to 1.00×")
            }
            ReferenceDial(
                label = "Volume",
                value = state.volume,
                valueRange = 0f..1f,
                onValueChange = { onStateChange(PowerampEqReducer.setVolume(state, it)) },
                modifier = Modifier.fillMaxWidth(),
                valueText = formatPercent(state.volume),
                diameter = 168.dp,
            )
        }
    }
}

@Composable
internal fun PowerampReverbPage(
    state: PowerampEqState,
    onStateChange: (PowerampEqState) -> Unit,
) {
    val reverb = state.reverb
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ReferenceSection(title = "Reverb") {
            ReferenceToggleRow(
                label = "Reverb enabled",
                checked = reverb.enabled,
                onCheckedChange = { enabled ->
                    onStateChange(
                        PowerampEqReducer.updateReverb(state) { it.copy(enabled = enabled) },
                    )
                },
            )
            PowerampReverbDials(state, onStateChange)
        }
        ReferenceSection(title = "Built-ins") {
            PowerampReverbActions(state, onStateChange)
        }
    }
}

/**
 * The seven reverb knobs in the original visual order — parameter ids exactly
 * [7, 2, 3, 4, 6, 1, 5] (Damp, Filter, Fade, PreDelay, PreDelayMix, Size, Mix).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PowerampReverbDials(
    state: PowerampEqState,
    onStateChange: (PowerampEqState) -> Unit,
) {
    val reverb = state.reverb
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        maxItemsInEachRow = 3,
    ) {
        PowerampReverbKnob.VISUAL_ORDER.forEach { knob ->
            PowerampReverbDial(
                knob = knob,
                value = reverb.knobValue(knob),
                enabled = reverb.enabled,
                onValueChange = { value ->
                    onStateChange(PowerampEqReducer.setReverbKnob(state, knob, value))
                },
            )
        }
    }
}

@Composable
private fun PowerampReverbDial(
    knob: PowerampReverbKnob,
    value: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
) {
    ReferenceDial(
        label = knob.label,
        value = value,
        valueRange = 0f..1f,
        onValueChange = onValueChange,
        valueText = formatReverbValue(value),
        enabled = enabled,
        modifier = Modifier.width(92.dp),
    )
}

/** The exact eight PAWS built-ins plus reset. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PowerampReverbActions(
    state: PowerampEqState,
    onStateChange: (PowerampEqState) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PowerampReverbBuiltIns.ALL.forEach { builtIn ->
            AssistChip(
                onClick = { onStateChange(PowerampEqReducer.applyReverbBuiltIn(state, builtIn)) },
                label = { Text(builtIn.name) },
            )
        }
        TextButton(onClick = { onStateChange(PowerampEqReducer.resetReverb(state)) }) {
            Text("Reset")
        }
    }
}

private fun formatReverbValue(value: Float): String = String.format(Locale.US, "%.2f", value)

private fun balanceLabel(value: Float): String = when {
    abs(value) < 0.025f -> "Center"
    value < 0f -> "L ${(abs(value) * 100f).roundToInt()}%"
    else -> "R ${(value * 100f).roundToInt()}%"
}
