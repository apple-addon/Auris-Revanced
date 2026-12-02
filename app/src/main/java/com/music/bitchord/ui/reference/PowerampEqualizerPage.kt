package com.music.bitchord.ui.reference

import com.music.bitchord.playback.reference.paws.PawsTrace
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun PowerampEqualizerPage(
    state: PowerampEqState,
    selectedBand: Int,
    presets: List<AudioPreset>,
    selectedPresetId: String?,
    onStateChange: (PowerampEqState) -> Unit,
    onSelectedBandChange: (Int) -> Unit,
    onOpenPresets: () -> Unit,
    onOpenBandEditor: (Int) -> Unit,
    onPresetAction: (ReferencePresetAction, AudioPreset?) -> Unit,
    processing: PowerampProcessingState = PowerampProcessingState.LIVE,
) {
    val bands = state.bands
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ReferenceSection(title = "Status") {
            PowerampLiveStatusRow(state, processing)
            PowerampProcessingSwitches(state, onStateChange)
            PowerampPresetPill(
                presets = presets,
                selectedPresetId = selectedPresetId,
                onOpenPresets = onOpenPresets,
                onPresetAction = onPresetAction,
            )
            PowerampCompactStrip(state)
            ReferenceSliderRow(
                label = "Preamp",
                value = state.preampDb,
                valueRange = PowerampEqDefaults.MIN_PREAMP_DB..PowerampEqDefaults.MAX_PREAMP_DB,
                onValueChange = { onStateChange(PowerampEqReducer.setPreamp(state, it)) },
                valueText = formatDb(state.preampDb),
                enabled = state.equEnabled,
                steps = 95,
                nudge = 0.5f,
            )
        }

        ReferenceSection(title = "${bands.size}-band equalizer · dB") {
            ReferenceChoiceChips(
                options = listOf("Graphic", "Parametric"),
                selectedIndex = if (state.parametricMode) 1 else 0,
                onSelected = { onStateChange(state.copy(parametricMode = it == 1)) },
                enabled = state.equEnabled,
            )
            ReferenceSliderRow(
                label = "Bands",
                value = bands.size.toFloat(),
                valueRange = PowerampEqDefaults.MIN_BAND_COUNT.toFloat()..PowerampEqDefaults.MAX_BAND_COUNT.toFloat(),
                onValueChange = { onStateChange(PowerampEqReducer.setBandCount(state, it.roundToInt())) },
                valueText = "${bands.size} (5–64)",
                enabled = state.equEnabled,
                steps = PowerampEqDefaults.MAX_BAND_COUNT - PowerampEqDefaults.MIN_BAND_COUNT - 1,
                nudge = 1f,
            )
            if (!state.parametricMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    bands.forEachIndexed { index, band ->
                        ReferenceVerticalFader(
                            label = formatFrequency(band.frequencyHz),
                            value = band.gainDb,
                            valueRange = if (state.extendedRange) -50f..50f else
                                PowerampEqDefaults.MIN_DB..PowerampEqDefaults.MAX_DB,
                            onValueChange = { gain ->
                                onStateChange(
                                    PowerampEqReducer.updateBand(state, index) { it.copy(gainDb = gain) },
                                )
                            },
                            enabled = state.equEnabled && band.enabled,
                        )
                    }
                }
            } else {
                PowerampParametricBandCards(
                    state = state,
                    selectedBand = selectedBand,
                    onSelectedBandChange = onSelectedBandChange,
                    onOpenBandEditor = onOpenBandEditor,
                    onStateChange = onStateChange,
                )
            }
        }

        if (state.extendedRange) {
            Text(
                text = "Extended range is ON (±50 dB, up to 100 dB stacked). " +
                    "Auto-headroom reserves up to -54 dB; watch the limiter and volume.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        ReferenceSection(title = "Tone") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReferenceDial(
                    label = "Bass",
                    value = state.bassGain,
                    valueRange = 0f..1f,
                    onValueChange = { onStateChange(PowerampEqReducer.setBass(state, it)) },
                    valueText = formatPercent(state.bassGain),
                    enabled = state.equEnabled && state.toneEnabled,
                )
                ReferenceDial(
                    label = "Treble",
                    value = state.trebleGain,
                    valueRange = 0f..1f,
                    onValueChange = { onStateChange(PowerampEqReducer.setTreble(state, it)) },
                    valueText = formatPercent(state.trebleGain),
                    enabled = state.equEnabled && state.toneEnabled,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PowerampProcessingSwitches(
    state: PowerampEqState,
    onStateChange: (PowerampEqState) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FilterChip(
            selected = state.equEnabled,
            onClick = {
                PawsTrace.event("UI.TAP", "Equ chip -> ${!state.equEnabled}")
                onStateChange(state.copy(equEnabled = !state.equEnabled))
            },
            label = { Text("Equ") },
        )
        FilterChip(
            selected = state.toneEnabled,
            onClick = {
                PawsTrace.event("UI.TAP", "Tone chip -> ${!state.toneEnabled}")
                onStateChange(state.copy(toneEnabled = !state.toneEnabled))
            },
            label = { Text("Tone") },
        )
        FilterChip(
            selected = state.limiterEnabled,
            onClick = {
                PawsTrace.event("UI.TAP", "Limit chip -> ${!state.limiterEnabled}")
                onStateChange(state.copy(limiterEnabled = !state.limiterEnabled))
            },
            label = { Text("Limit") },
        )
    }
}

@Composable
private fun PowerampPresetPill(
    presets: List<AudioPreset>,
    selectedPresetId: String?,
    onOpenPresets: () -> Unit,
    onPresetAction: (ReferencePresetAction, AudioPreset?) -> Unit,
) {
    var overflowExpanded by remember { mutableStateOf(false) }
    val selectedName = presets.firstOrNull { it.id == selectedPresetId }?.name ?: "Custom"
    Row(verticalAlignment = Alignment.CenterVertically) {
        AssistChip(
            onClick = onOpenPresets,
            label = { Text(selectedName, maxLines = 1) },
            modifier = Modifier.weight(1f, fill = false),
        )
        Box {
            IconButton(onClick = { overflowExpanded = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Preset actions")
            }
            DropdownMenu(expanded = overflowExpanded, onDismissRequest = { overflowExpanded = false }) {
                PowerampPresetMenuItem("Browse presets") {
                    overflowExpanded = false
                    onOpenPresets()
                }
                PowerampPresetMenuItem("Save preset") {
                    overflowExpanded = false
                    onPresetAction(ReferencePresetAction.SAVE, null)
                }
                PowerampPresetMenuItem("Import preset") {
                    overflowExpanded = false
                    onPresetAction(ReferencePresetAction.IMPORT, null)
                }
                PowerampPresetMenuItem("Share preset") {
                    overflowExpanded = false
                    onPresetAction(ReferencePresetAction.SHARE, null)
                }
                PowerampPresetMenuItem("Reset equalizer") {
                    overflowExpanded = false
                    onPresetAction(ReferencePresetAction.RESET, null)
                }
            }
        }
    }
}

@Composable
private fun PowerampPresetMenuItem(label: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, onClick = onClick)
}

/**
 * One-line readout of the hub: real processing state (never saved masquerading as live),
 * mode, band count, channel and preamp.
 */
@Composable
private fun PowerampLiveStatusRow(
    state: PowerampEqState,
    processing: PowerampProcessingState,
) {
    val dotColor = when {
        !processing.live -> MaterialTheme.colorScheme.onSurfaceVariant
        state.equEnabled -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.tertiary
    }
    val boostSum = (state.bands + (state.leftBands ?: emptyList()) + (state.rightBands ?: emptyList()))
        .filter { it.enabled }
        .maxOfOrNull { it.gainDb.coerceAtLeast(0f) } ?: 0f
    val preAtten = if (boostSum <= 0.001f) 0f else if (state.extendedRange) {
        (-(boostSum * 0.88f + 1.5f)).coerceAtLeast(-54f)
    } else {
        -(boostSum + 1.5f)
    }
    val remaining = if (preAtten < 0f) -preAtten else 0f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(modifier = Modifier.size(10.dp)) {
            drawCircle(color = dotColor)
        }
        Text(
            text = buildString {
                when {
                    !processing.live -> append(processing.label)
                    state.equEnabled -> append("Live")
                    else -> append("Live · EQ bypassed")
                }
                append(" · ")
                append(if (state.parametricMode) "Parametric" else "Graphic")
                append(" · ")
                append(state.bands.size)
                append(" bands · ")
                append(state.channelMode.label)
                append(" · preamp ")
                append(formatDb(state.preampDb))
                append(" · limit ")
                append(if (state.limiterEnabled) "on" else "off")
                append(" · headroom ")
                append(formatDb(preAtten))
                append(" (boost ")
                append(formatDb(boostSum))
                append(", +")
                append(String.format(Locale.US, "%.1f", remaining))
                append(" dB)")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Parametric mode: L+R/L/R channel chips plus a horizontally scrollable row of colored
 * band cards. Tapping a card opens the full-window band editor; the trailing card adds a
 * band (up to 64) and each card can delete itself (down to 5).
 */
@Composable
private fun PowerampParametricBandCards(
    state: PowerampEqState,
    selectedBand: Int,
    onSelectedBandChange: (Int) -> Unit,
    onOpenBandEditor: (Int) -> Unit,
    onStateChange: (PowerampEqState) -> Unit,
) {
    val channel = state.channelMode
    val bands = state.effectiveBands(channel)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ReferenceChoiceChips(
            options = PowerampChannelMode.entries.map { it.label },
            selectedIndex = PowerampChannelMode.entries.indexOf(channel),
            onSelected = { index ->
                onStateChange(PowerampEqReducer.setChannelMode(state, PowerampChannelMode.entries[index]))
            },
            enabled = state.equEnabled,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            bands.forEachIndexed { index, band ->
                PowerampBandCard(
                    index = index,
                    band = band,
                    selected = index == selectedBand,
                    canDelete = bands.size > PowerampEqDefaults.MIN_BAND_COUNT,
                    enabled = state.equEnabled,
                    onClick = {
                        onSelectedBandChange(index)
                        onOpenBandEditor(index)
                    },
                    onDelete = { onStateChange(PowerampEqReducer.removeBand(state, index)) },
                )
            }
            if (bands.size < PowerampEqDefaults.MAX_BAND_COUNT) {
                PowerampAddBandCard(
                    enabled = state.equEnabled,
                    onClick = { onStateChange(PowerampEqReducer.addBand(state)) },
                )
            }
        }
    }
}

/** One color-coded band summary card; hue is derived from the band index. */
@Composable
private fun PowerampBandCard(
    index: Int,
    band: PowerampEqBand,
    selected: Boolean,
    canDelete: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val hue = (index * 47f) % 360f
    val cardColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.28f)))
    val onCardColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.45f, 0.95f)))
    Surface(
        modifier = Modifier
            .width(104.dp)
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = cardColor,
        contentColor = onCardColor,
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "B${index + 1}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (canDelete) {
                    IconButton(
                        onClick = onDelete,
                        enabled = enabled,
                        modifier = Modifier.size(20.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Delete band ${index + 1}",
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
            Text(
                text = formatFrequency(band.frequencyHz),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatDb(band.gainDb),
                style = MaterialTheme.typography.bodySmall,
                color = if (band.enabled) onCardColor else onCardColor.copy(alpha = 0.45f),
            )
            Text(
                text = "Q ${String.format(Locale.US, "%.2f", band.q)} · ${band.shape.label}" +
                    if (band.enabled) "" else " · off",
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PowerampAddBandCard(enabled: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .width(104.dp)
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add band")
            Text("Add band", style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * Full-window parametric band editor (never an inline expansion): enable, filter shape,
 * log frequency 20 Hz..20 kHz, gain -12..+12 dB, Q 0.10..12, plus delete/reset for the band
 * in the currently selected channel (L+R edits the linked list, L/R their own).
 */
@Composable
internal fun PowerampBandEditorDialog(
    state: PowerampEqState,
    bandIndex: Int,
    onStateChange: (PowerampEqState) -> Unit,
    onDismiss: () -> Unit,
) {
    val channel = state.channelMode
    val bands = state.effectiveBands(channel)
    val index = bandIndex.coerceIn(bands.indices)
    val band = bands[index]
    val controlEnabled = state.equEnabled && band.enabled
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
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Close band editor",
                        )
                    }
                    Text(
                        text = "Band ${index + 1} · ${channel.label}",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ReferenceSection(title = "Band ${index + 1} · ${channel.label}") {
                    ReferenceToggleRow(
                        label = "Band enabled",
                        checked = band.enabled,
                        onCheckedChange = { enabled ->
                            onStateChange(
                                PowerampEqReducer.updateChannelBand(state, channel, index) {
                                    it.copy(enabled = enabled)
                                },
                            )
                        },
                        enabled = state.equEnabled,
                    )
                    Text("Filter shape", style = MaterialTheme.typography.bodyMedium)
                    ReferenceChoiceChips(
                        options = PowerampFilterShape.entries.map { it.label },
                        selectedIndex = PowerampFilterShape.entries.indexOf(band.shape),
                        onSelected = { shapeIndex ->
                            onStateChange(
                                PowerampEqReducer.updateChannelBand(state, channel, index) {
                                    it.copy(shape = PowerampFilterShape.entries[shapeIndex])
                                },
                            )
                        },
                        enabled = controlEnabled,
                    )
                    ReferenceSliderRow(
                        label = "Frequency",
                        value = powerampFrequencyToFraction(band.frequencyHz),
                        valueRange = 0f..1f,
                        onValueChange = { fraction ->
                            onStateChange(
                                PowerampEqReducer.updateChannelBand(state, channel, index) {
                                    it.copy(frequencyHz = powerampFractionToFrequency(fraction))
                                },
                            )
                        },
                        valueText = formatFrequency(band.frequencyHz),
                        enabled = controlEnabled,
                    )
                    ReferenceSliderRow(
                        label = "Gain",
                        value = band.gainDb,
                        valueRange = if (state.extendedRange) -50f..50f else
                            PowerampEqDefaults.MIN_DB..PowerampEqDefaults.MAX_DB,
                        onValueChange = { gain ->
                            onStateChange(
                                PowerampEqReducer.updateChannelBand(state, channel, index) {
                                    it.copy(gainDb = gain)
                                },
                            )
                        },
                        valueText = formatDb(band.gainDb),
                        enabled = controlEnabled,
                        steps = 47,
                        nudge = 0.5f,
                    )
                    ReferenceSliderRow(
                        label = "Q",
                        value = band.q,
                        valueRange = PowerampEqDefaults.MIN_Q..PowerampEqDefaults.MAX_Q,
                        onValueChange = { q ->
                            onStateChange(
                                PowerampEqReducer.updateChannelBand(state, channel, index) {
                                    it.copy(q = q)
                                },
                            )
                        },
                        valueText = String.format(Locale.US, "%.2f", band.q),
                        enabled = controlEnabled,
                        nudge = 0.05f,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            onStateChange(PowerampEqReducer.removeBand(state, index))
                            onDismiss()
                        },
                        enabled = state.equEnabled && bands.size > PowerampEqDefaults.MIN_BAND_COUNT,
                    ) {
                        Text("Delete band")
                    }
                    TextButton(
                        onClick = {
                            onStateChange(
                                PowerampEqReducer.updateChannelBand(state, channel, index) {
                                    PowerampEqBand(frequencyHz = it.frequencyHz)
                                },
                            )
                        },
                        enabled = state.equEnabled,
                    ) {
                        Text("Reset band")
                    }
                }
            }
        }
    }
}
