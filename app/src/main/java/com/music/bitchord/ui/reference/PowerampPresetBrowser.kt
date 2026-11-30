package com.music.bitchord.ui.reference

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun PowerampPresetBrowser(
    uiState: PowerampEqUiState,
    presets: List<AudioPreset>,
    selectedPresetId: String?,
    onUiStateChange: (PowerampEqUiState) -> Unit,
    onPresetSelected: (AudioPreset) -> Unit,
    onPresetAction: (ReferencePresetAction, AudioPreset?) -> Unit,
    onDismiss: () -> Unit,
) {
    val ui = uiState.normalized()
    val visiblePresets = filterAudioPresets(presets, ui.presetQuery, ui.presetFilter)
    val previewGroups = groupAudioPresets(visiblePresets)
    // Full-window preset sheet: the packaged 17,703-row AutoEq DB plus user/built-in rows
    // all live behind this one window; nothing expands inline.
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Equalizer presets",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close presets")
                    }
                }
                OutlinedTextField(
                    value = ui.presetQuery,
                    onValueChange = { onUiStateChange(ui.copy(presetQuery = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Search presets") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (ui.presetQuery.isNotEmpty()) {
                            IconButton(onClick = { onUiStateChange(ui.copy(presetQuery = "")) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PowerampPresetFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = filter != PowerampPresetFilter.RESET && ui.presetFilter == filter,
                            onClick = {
                                onUiStateChange(
                                    if (filter == PowerampPresetFilter.RESET) {
                                        ui.resetPresetFilters()
                                    } else {
                                        ui.copy(presetFilter = filter)
                                    },
                                )
                            },
                            label = { Text(filter.label) },
                        )
                    }
                }
                Text(
                    // AutoEq rows carry their meta in the subtitle, so this query
                    // matches name OR meta for every source, packaged DB included.
                    text = "Tap to apply · hold for actions · search matches name OR device metadata · " +
                        "${visiblePresets.size} of ${presets.size} presets",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    previewGroups.forEach { group ->
                        item(key = "header_${group.title}") {
                            Text(
                                text = group.title,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        items(group.presets, key = { "${group.title}:${it.id}" }) { preset ->
                            PowerampPresetRow(
                                preset = preset,
                                selected = preset.id == selectedPresetId,
                                onApply = {
                                    onPresetSelected(preset)
                                    onUiStateChange(ui.copy(presetsVisible = false, contextPresetId = null))
                                },
                                onLongPress = { onUiStateChange(ui.copy(contextPresetId = preset.id)) },
                            )
                        }
                    }
                    if (visiblePresets.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                text = "No presets match this search.",
                                modifier = Modifier.padding(24.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                PresetBrowserFooter(onPresetAction)
            }
        }
    }

    val contextPreset = presets.firstOrNull { it.id == ui.contextPresetId }
    if (contextPreset != null) {
        PresetContextDialog(
            preset = contextPreset,
            onDismiss = { onUiStateChange(ui.copy(contextPresetId = null)) },
            onApply = {
                onPresetSelected(contextPreset)
                onUiStateChange(ui.copy(presetsVisible = false, contextPresetId = null))
            },
            onAction = { action ->
                onPresetAction(action, contextPreset)
                onUiStateChange(ui.copy(contextPresetId = null))
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PowerampPresetRow(
    preset: AudioPreset,
    selected: Boolean,
    onApply: () -> Unit,
    onLongPress: () -> Unit,
) {
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onApply,
                onLongClick = onLongPress,
                onLongClickLabel = "Actions for ${preset.name}",
            ),
        headlineContent = { Text(preset.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text(
                    text = preset.subtitle ?: preset.deviceName ?: presetTagsLabel(preset),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (preset.previewGainsDb.isNotEmpty()) {
                    PowerampPresetPreview(preset.previewGainsDb)
                }
            }
        },
        trailingContent = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = "Selected") }
        } else {
            null
        },
    )
}

/** Full-window context sheet for one preset row; no inline expansion anywhere. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetContextDialog(
    preset: AudioPreset,
    onDismiss: () -> Unit,
    onApply: () -> Unit,
    onAction: (ReferencePresetAction) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = preset.name,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
                Text(
                    text = preset.subtitle ?: preset.deviceName ?: presetTagsLabel(preset),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (preset.previewGainsDb.isNotEmpty()) {
                    PowerampPresetPreview(preset.previewGainsDb, modifier = Modifier.fillMaxWidth())
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    TextButton(onClick = onApply) { Text("Apply") }
                    TextButton(onClick = { onAction(ReferencePresetAction.DUPLICATE) }) { Text("Duplicate") }
                    TextButton(onClick = { onAction(ReferencePresetAction.SHARE) }) { Text("Share") }
                    if (AudioPresetTag.USER in preset.tags) {
                        TextButton(onClick = { onAction(ReferencePresetAction.RENAME) }) { Text("Rename") }
                        TextButton(onClick = { onAction(ReferencePresetAction.DELETE) }) { Text("Delete") }
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetBrowserFooter(onPresetAction: (ReferencePresetAction, AudioPreset?) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { onPresetAction(ReferencePresetAction.SAVE, null) }) { Text("Save") }
        TextButton(onClick = { onPresetAction(ReferencePresetAction.IMPORT, null) }) { Text("Import") }
        TextButton(onClick = { onPresetAction(ReferencePresetAction.SHARE, null) }) { Text("Share") }
    }
}

/**
 * Mini frequency-response preview: straight gain-point polylines over a 0/±6/±12 dB grid,
 * matching the original `miniFrPreview` contract (polylines, not a decoded FR response).
 */
@Composable
private fun PowerampPresetPreview(gainsDb: List<Float>, modifier: Modifier = Modifier) {
    val curve = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    Canvas(
        modifier = modifier
            .padding(top = 4.dp)
            .width(160.dp)
            .height(28.dp),
    ) {
        val midY = size.height / 2f
        drawLine(grid, start = Offset(0f, midY), end = Offset(size.width, midY))
        listOf(6f, 12f).forEach { db ->
            listOf(1f, -1f).forEach { sign ->
                val y = midY - sign * db / 15f * size.height * 0.45f
                drawLine(
                    grid.copy(alpha = if (db == 12f) 0.35f else 0.18f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }
        }
        val points = gainsDb.mapIndexed { index, gain ->
            val x = if (gainsDb.size == 1) size.width / 2f else index * size.width / (gainsDb.size - 1)
            val y = midY - gain.coerceIn(-15f, 15f) / 15f * size.height * 0.45f
            Offset(x, y)
        }
        for (index in 1 until points.size) {
            drawLine(curve, points[index - 1], points[index], strokeWidth = 2.dp.toPx())
        }
        if (points.size == 1) drawCircle(curve, radius = 2.dp.toPx(), center = points.first())
        else points.forEach { drawCircle(curve, radius = 1.5.dp.toPx(), center = it) }
    }
}

private fun presetTagsLabel(preset: AudioPreset): String {
    val labels = buildList {
        if (AudioPresetTag.USER in preset.tags) add("User")
        if (AudioPresetTag.BUILT_IN in preset.tags) add("Built-in")
        if (AudioPresetTag.AUTO_EQ in preset.tags) add("AutoEq")
        if (AudioPresetTag.GRAPHIC in preset.tags) add("Graphic")
        if (AudioPresetTag.PARAMETRIC in preset.tags) add("Parametric")
        if (AudioPresetTag.ASSIGNED in preset.tags) add("Assigned")
        if (AudioPresetTag.DEVICE in preset.tags) add("Device")
    }
    return if (labels.isEmpty()) "Preset" else labels.joinToString(" · ")
}
