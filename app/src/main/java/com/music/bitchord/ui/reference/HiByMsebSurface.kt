package com.music.bitchord.ui.reference

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.music.bitchord.playback.reference.NativeSettingState

/**
 * Codec-neutral HiBy MSEB full-window editor, mounted inside
 * [ReferenceFullScreenDialog] (which owns the window and the scroll parent).
 */
@Composable
fun HiByMsebSurface(
    state: MsebState,
    presets: List<AudioPreset>,
    onStateChange: (MsebState) -> Unit,
    onPresetSelected: (AudioPreset) -> Unit,
    onAction: (HiByPresetAction) -> Unit,
    nativeStates: List<NativeSettingState<*>> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val model = state.normalized()
    val rangeLimit = MsebReducer.rangeLimit(model.range)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HiByNativeMismatchBanner(nativeStates)
        ReferenceSection {
            HiByProcessorHeader(
                title = "Sound Character",
                enabled = model.enabled,
                presetName = model.presetName,
                presets = presets,
                onEnabledChange = { onStateChange(model.copy(enabled = it)) },
                onPresetSelected = onPresetSelected,
                onAction = onAction,
                onReset = { onStateChange(MsebReducer.reset(model)) },
            )
            ReferenceSliderRow(
                label = "Preamp",
                value = model.preampDb,
                valueRange = MsebReducer.MIN_PREAMP_DB..MsebReducer.MAX_PREAMP_DB,
                onValueChange = { onStateChange(MsebReducer.setPreamp(model, it)) },
                valueText = formatDb(model.preampDb),
                enabled = model.enabled,
                steps = 179,
                nudge = 0.5f,
            )
            HiByHeadroomWarning(model.preampDb)
        }
        ReferenceSection(title = "Slide range") {
            // Narrow → wide: ±20, ±40, ±100. Range is UI state only: stored
            // values stay at their native ±100 values and are never clamped.
            val rangeOptions = MsebReducer.SLIDE_RANGES
            val selectedRangeIndex = rangeOptions.indexOfFirst {
                it.limit == rangeLimit || (it.limit == MsebReducer.MAX_VALUE && model.range !in 1..2)
            }.coerceAtLeast(0)
            ReferenceChoiceChips(
                options = rangeOptions.map { it.label },
                selectedIndex = selectedRangeIndex,
                onSelected = { index ->
                    onStateChange(MsebReducer.setRange(model, rangeOptions[index].preference))
                },
                enabled = model.enabled,
            )
            Text(
                text = "Drag clamp ±${rangeLimit.toInt()}. Stored values keep their native ±100 values; " +
                    "switching range never rewrites a preset.",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ReferenceSection(title = "Sound character") {
            MsebControl.entries.forEachIndexed { index, control ->
                val stored = model.values[index]
                val outside = model.isValueOutsideRange(index)
                ReferenceSliderRow(
                    label = control.label,
                    value = model.valueInRange(index),
                    valueRange = -rangeLimit..rangeLimit,
                    onValueChange = { onStateChange(MsebReducer.setValue(model, index, it)) },
                    valueText = formatMseb(stored),
                    enabled = model.enabled,
                    steps = (2 * rangeLimit).toInt() - 1,
                    // A stored value outside the active drag range has no
                    // meaningful ± neighbour; hide the buttons rather than
                    // let a press silently clamp the saved preset.
                    nudge = if (outside) null else 1f,
                    supportingText = buildString {
                        append("−${rangeLimit.toInt()} ${control.negativeEndpoint} · ")
                        append("+${rangeLimit.toInt()} ${control.positiveEndpoint}")
                        if (outside) append(" · stored ${formatMseb(stored)} outside this drag range")
                    },
                )
            }
        }
    }
}
