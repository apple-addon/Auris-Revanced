package com.music.bitchord.ui.reference

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.music.bitchord.ui.components.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.music.bitchord.playback.reference.NativeSettingState
import com.music.bitchord.playback.reference.describe

/**
 * One row per preset name. The caller lists the current user state and the
 * built-in "Neutral" separately; after picking Neutral both were called
 * "Neutral" and the menu showed the duplicate twice. When two entries share a
 * name the built-in one wins (it is the row that actually applies a preset),
 * and first-seen order is preserved.
 */
internal fun dedupePresetsForMenu(presets: List<AudioPreset>): List<AudioPreset> {
    val byName = LinkedHashMap<String, AudioPreset>()
    presets.forEach { preset ->
        val key = preset.name.trim().lowercase()
        val existing = byName[key]
        val preferNew = existing == null ||
            (AudioPresetTag.BUILT_IN in preset.tags && AudioPresetTag.BUILT_IN !in existing.tags)
        if (preferNew) byName[key] = preset
    }
    return byName.values.toList()
}

@Composable
internal fun HiByProcessorHeader(
    title: String,
    enabled: Boolean,
    presetName: String,
    presets: List<AudioPreset>,
    onEnabledChange: (Boolean) -> Unit,
    onPresetSelected: (AudioPreset) -> Unit,
    onAction: (HiByPresetAction) -> Unit,
    onReset: () -> Unit,
) {
    var presetMenuExpanded by remember { mutableStateOf(false) }
    val menuPresets = remember(presets) { dedupePresetsForMenu(presets) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    if (enabled) "Processing enabled" else "Processing bypassed",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = enabled, onCheckedChange = onEnabledChange)
        }
        Box {
            AssistChip(
                onClick = { presetMenuExpanded = true },
                label = { Text(presetName, maxLines = 1) },
                trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Preset actions") },
            )
            DropdownMenu(
                expanded = presetMenuExpanded,
                onDismissRequest = { presetMenuExpanded = false },
                // Opaque, not the dialog's translucent surface: menu rows must
                // never ghost the editor sliders underneath them.
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                menuPresets.forEach { preset ->
                    DropdownMenuItem(
                        text = { Text(preset.name) },
                        onClick = {
                            presetMenuExpanded = false
                            onPresetSelected(preset)
                        },
                    )
                }
                if (menuPresets.isNotEmpty()) HorizontalDivider()
                HiByActionMenuItem("Save preset") {
                    presetMenuExpanded = false
                    onAction(HiByPresetAction.SAVE)
                }
                HiByActionMenuItem("Import preset") {
                    presetMenuExpanded = false
                    onAction(HiByPresetAction.IMPORT)
                }
                HiByActionMenuItem("Share preset") {
                    presetMenuExpanded = false
                    onAction(HiByPresetAction.SHARE)
                }
                HorizontalDivider()
                HiByActionMenuItem("Reset") {
                    presetMenuExpanded = false
                    onReset()
                }
            }
        }
    }
}

@Composable
private fun HiByActionMenuItem(label: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, onClick = onClick)
}

/**
 * Clipping/headroom warning shown whenever preamp is above 0 dB. The native
 * MSEB/PEQ engines apply the preamp as-is and recover no headroom, so positive
 * gain can clip the DAC. Nothing renders at or below 0 dB.
 */
@Composable
internal fun HiByHeadroomWarning(preampDb: Float, modifier: Modifier = Modifier) {
    val text = preampHeadroomWarning(preampDb) ?: return
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
        )
    }
}

/**
 * Banner for native write outcomes that did not verify. A [NativeSettingState.ReadbackMismatch]
 * means the write returned but native read back a different value; an
 * [NativeSettingState.Error] means the write or readback failed. Verified
 * states render nothing. Never thrown, never fatal — surfaced here instead.
 */
@Composable
internal fun HiByNativeMismatchBanner(
    states: List<NativeSettingState<*>>,
    modifier: Modifier = Modifier,
) {
    val problems = states.filter { it !is NativeSettingState.Verified<*> }
    if (problems.isEmpty()) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "Native setting mismatch — value may not be applied",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
            problems.forEach { state ->
                Text(
                    text = state.describe(),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
