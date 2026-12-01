package com.music.bitchord.ui.reference

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.music.bitchord.playback.reference.NativeSettingState
import java.util.Locale

/**
 * HiBy PEQ full-window editor, mounted inside [ReferenceFullScreenDialog] (which
 * owns the window and the scroll parent): a logarithmic 30 Hz…20 kHz graph
 * (native `peq_response` composite plus an offline selected-band preview) and
 * ten complete band editors. All ranges are the native ones (freq 30…20000,
 * Q 0.2…20, gain ±9, preamp −9…+2); +12 dB gain is a Poweramp value and is
 * deliberately not offered because the native HiBy PEQ does not apply it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HiByPeqSurface(
    state: PeqState,
    presets: List<AudioPreset>,
    selectedBand: Int,
    onSelectedBandChange: (Int) -> Unit,
    onStateChange: (PeqState) -> Unit,
    onPresetSelected: (AudioPreset) -> Unit,
    onAction: (HiByPresetAction) -> Unit,
    nativeStates: List<NativeSettingState<*>> = emptyList(),
    response: PeqResponsePlanes? = null,
    modifier: Modifier = Modifier,
) {
    val model = state.normalized()
    val bandIndex = selectedBand.coerceIn(0, PeqDefaults.BAND_COUNT - 1)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HiByNativeMismatchBanner(nativeStates)
        ReferenceSection {
            HiByProcessorHeader(
                title = "HiBy PEQ",
                enabled = model.enabled,
                presetName = model.presetName,
                presets = presets,
                onEnabledChange = { onStateChange(model.copy(enabled = it)) },
                onPresetSelected = onPresetSelected,
                onAction = onAction,
                onReset = { onStateChange(PeqReducer.reset(model)) },
            )
            // Preamp/master: native -9…+2 dB, applied only through peq_global_param_peq.
            ReferenceSliderRow(
                label = "Preamp",
                value = model.preampDb,
                valueRange = PeqDefaults.MIN_PREAMP_DB..PeqDefaults.MAX_PREAMP_DB,
                onValueChange = { onStateChange(PeqReducer.setPreamp(model, it)) },
                valueText = formatDb(model.preampDb),
                enabled = model.enabled,
                steps = 21,
                nudge = 0.5f,
            )
            HiByHeadroomWarning(model.preampDb)
        }
        ReferenceSection(title = "Response · native −9…+9 dB") {
            PeqResponseGraph(
                state = model,
                selectedBand = bandIndex,
                onBandSelected = onSelectedBandChange,
                onStateChange = onStateChange,
                response = response,
            )
        }
        ReferenceSection(title = "Bands · listed by frequency") {
            // Display order is sorted by frequency; band indices stay native and
            // are never renumbered or reordered in the stored state.
            val displayOrder = peqBandsByFrequency(model.bands)
            val selectedTabPosition = displayOrder.indexOf(bandIndex).coerceAtLeast(0)
            ScrollableTabRow(
                selectedTabIndex = selectedTabPosition,
                modifier = Modifier.fillMaxWidth(),
                edgePadding = 0.dp,
            ) {
                displayOrder.forEach { actualIndex ->
                    val band = model.bands[actualIndex]
                    Tab(
                        selected = actualIndex == bandIndex,
                        onClick = { onSelectedBandChange(actualIndex) },
                        text = { Text("${actualIndex + 1} · ${formatFrequency(band.frequencyHz)}", maxLines = 1) },
                    )
                }
            }
            PeqBandEditor(
                state = model,
                bandIndex = bandIndex,
                onStateChange = onStateChange,
            )
        }
    }
}

@Composable
private fun PeqBandEditor(
    state: PeqState,
    bandIndex: Int,
    onStateChange: (PeqState) -> Unit,
) {
    val band = state.bands[bandIndex]
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ReferenceToggleRow(
            label = "Band ${bandIndex + 1} enabled",
            checked = band.enabled,
            onCheckedChange = { enabled ->
                onStateChange(PeqReducer.updateBand(state, bandIndex) { it.copy(enabled = enabled) })
            },
            enabled = state.enabled,
        )
        PeqFilterTypePicker(
            selected = band.type,
            enabled = state.enabled && band.enabled,
            onSelected = { type ->
                onStateChange(PeqReducer.updateBand(state, bandIndex) { it.copy(type = type) })
            },
        )
        ReferenceSliderRow(
            label = "Frequency",
            value = peqFrequencyToFraction(band.frequencyHz),
            valueRange = 0f..1f,
            onValueChange = { fraction ->
                onStateChange(
                    PeqReducer.updateBand(state, bandIndex) {
                        it.copy(frequencyHz = peqFractionToFrequency(fraction))
                    },
                )
            },
            valueText = formatFrequency(band.frequencyHz),
            enabled = state.enabled && band.enabled,
        )
        ReferenceSliderRow(
            label = "Q",
            value = band.q,
            valueRange = PeqDefaults.MIN_Q..PeqDefaults.MAX_Q,
            onValueChange = { q ->
                onStateChange(PeqReducer.updateBand(state, bandIndex) { it.copy(q = q) })
            },
            valueText = String.format(Locale.US, "%.2f", band.q),
            enabled = state.enabled && band.enabled,
        )
        ReferenceSliderRow(
            label = "Gain",
            value = band.gainDb,
            valueRange = PeqDefaults.MIN_GAIN_DB..PeqDefaults.MAX_GAIN_DB,
            onValueChange = { gain ->
                onStateChange(PeqReducer.updateBand(state, bandIndex) { it.copy(gainDb = gain) })
            },
            valueText = formatDb(band.gainDb),
            enabled = state.enabled && band.enabled,
            steps = 35,
            nudge = 0.5f,
            supportingText = peqGainRangeRationale(),
        )
        TextButton(
            onClick = {
                onStateChange(
                    PeqReducer.updateBand(state, bandIndex) {
                        PeqBand(frequencyHz = PeqDefaults.frequenciesHz[bandIndex])
                    },
                )
            },
            enabled = state.enabled,
        ) {
            Text("Reset band ${bandIndex + 1}")
        }
    }
}

@Composable
private fun PeqFilterTypePicker(
    selected: PeqFilterType,
    enabled: Boolean,
    onSelected: (PeqFilterType) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled) {
            Text("Type: ${selected.label}")
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Choose filter type")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            // Opaque so the band sliders never ghost through the menu.
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            // Only the proven native filter types 0/1/2 are offered; 3..6 are unverified.
            PeqFilterType.nativeVerifiedTypes.forEach { type ->
                DropdownMenuItem(
                    text = { Text(type.label) },
                    onClick = {
                        expanded = false
                        onSelected(type)
                    },
                )
            }
        }
    }
}
