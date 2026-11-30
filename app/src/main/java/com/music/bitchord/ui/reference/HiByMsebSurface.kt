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
                title = "HiBy MSEB",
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
        }
        ReferenceSection(title = "Slide range") {
            // Wire preference map: 0 or 3 → ±100, 1 → ±20, 2 → ±40. Changing the
            // range clamps existing values; it never rescales them.
            val rangeOptions = listOf("±100" to 0, "±20" to 1, "±40" to 2)
            val selectedRangeIndex = rangeOptions.indexOfFirst { it.second == model.range }.let {
                if (it >= 0) it else 0
            }
            ReferenceChoiceChips(
                options = rangeOptions.map { it.first },
                selectedIndex = selectedRangeIndex,
                onSelected = { index -> onStateChange(MsebReducer.setRange(model, rangeOptions[index].second)) },
                enabled = model.enabled,
            )
            Text(
                text = "UI clamp ±${rangeLimit.toInt()}; values are stored clamped, not rescaled",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ReferenceSection(title = "MSEB sound character") {
            MsebControl.entries.forEachIndexed { index, control ->
                ReferenceSliderRow(
                    label = control.label,
                    value = model.values[index],
                    valueRange = -rangeLimit..rangeLimit,
                    onValueChange = { onStateChange(MsebReducer.setValue(model, index, it)) },
                    valueText = formatMseb(model.values[index]),
                    enabled = model.enabled,
                    steps = (2 * rangeLimit).toInt() - 1,
                    nudge = 1f,
                    supportingText = "−${rangeLimit.toInt()} ${control.negativeEndpoint} · +${rangeLimit.toInt()} ${control.positiveEndpoint}",
                )
            }
        }
    }
}
