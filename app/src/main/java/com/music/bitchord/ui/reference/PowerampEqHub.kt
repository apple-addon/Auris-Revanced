package com.music.bitchord.ui.reference

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val PowerampEditorColors = darkColorScheme(
    primary = Color(0xFF9DFF6A),
    onPrimary = Color(0xFF10220A),
    primaryContainer = Color(0xFF27461B),
    onPrimaryContainer = Color(0xFFD9FFC8),
    secondary = Color(0xFF9DFF6A),
    onSecondary = Color(0xFF10220A),
    secondaryContainer = Color(0xFF27461B),
    onSecondaryContainer = Color(0xFFD9FFC8),
    tertiary = Color(0xFF9DFF6A),
    onTertiary = Color(0xFF10220A),
    tertiaryContainer = Color(0xFF27461B),
    onTertiaryContainer = Color(0xFFD9FFC8),
    background = Color(0xFF030504),
    onBackground = Color(0xFFF0F5ED),
    surface = Color(0xFF030504),
    onSurface = Color(0xFFF0F5ED),
    surfaceVariant = Color(0xFF1B211B),
    onSurfaceVariant = Color(0xFFB5C0B1),
    outline = Color(0xFF667261),
).copy(
    surfaceContainer = Color(0xFF0B100C),
    surfaceContainerLow = Color(0xFF101610),
    surfaceContainerHigh = Color(0xFF182018),
)

@Composable
internal fun PowerampFullScreenTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PowerampEditorColors,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        content = content,
    )
}

/**
 * Poweramp-style three-page content. Deliberately has no title or vertical scroller: the caller's
 * full-window editor owns both, while [state] and transient UI state remain hoisted in that caller.
 */
@Composable
fun PowerampEqHub(
    state: PowerampEqState,
    uiState: PowerampEqUiState,
    presets: List<AudioPreset>,
    selectedPresetId: String?,
    onStateChange: (PowerampEqState) -> Unit,
    onUiStateChange: (PowerampEqUiState) -> Unit,
    onPresetSelected: (AudioPreset) -> Unit,
    onPresetAction: (ReferencePresetAction, AudioPreset?) -> Unit,
    modifier: Modifier = Modifier,
    processing: PowerampProcessingState = PowerampProcessingState.LIVE,
    processingDetail: String? = null,
    responsePreviewFor: (suspend (AudioPreset) -> List<PowerampEqBand>?)? = null,
) {
    val model = state.normalized()
    val ui = uiState.normalized()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PowerampProcessingBanner(processing = processing, detail = processingDetail)
        ReferenceChoiceChips(
            options = PowerampEqPage.entries.map { it.label },
            selectedIndex = PowerampEqPage.entries.indexOf(ui.page),
            onSelected = { index -> onUiStateChange(ui.copy(page = PowerampEqPage.entries[index])) },
        )
        when (ui.page) {
            PowerampEqPage.EQUALIZER -> PowerampEqualizerPage(
                state = model,
                selectedBand = ui.selectedBand,
                presets = presets,
                selectedPresetId = selectedPresetId,
                processing = processing,
                onStateChange = onStateChange,
                onSelectedBandChange = { onUiStateChange(ui.copy(selectedBand = it)) },
                onOpenPresets = { onUiStateChange(ui.copy(presetsVisible = true)) },
                onOpenBandEditor = { onUiStateChange(ui.copy(bandEditorIndex = it)) },
                onPresetAction = onPresetAction,
            )
            PowerampEqPage.MSEB -> Unit
            PowerampEqPage.PLAYBACK -> PowerampPlaybackPage(model, onStateChange)
            PowerampEqPage.REVERB -> PowerampReverbPage(model, onStateChange)
        }
    }

    if (ui.presetsVisible) {
        PowerampPresetBrowser(
            uiState = ui,
            presets = presets,
            selectedPresetId = selectedPresetId,
            onUiStateChange = onUiStateChange,
            onPresetSelected = onPresetSelected,
            onPresetAction = onPresetAction,
            responsePreviewFor = responsePreviewFor,
            onDismiss = { onUiStateChange(ui.copy(presetsVisible = false, contextPresetId = null)) },
        )
    }

    // Parametric band detail is a full-window dialog, never an inline expansion of the page.
    val editorIndex = ui.bandEditorIndex
    if (editorIndex != null) {
        PowerampBandEditorDialog(
            state = model,
            bandIndex = editorIndex,
            onStateChange = onStateChange,
            onDismiss = { onUiStateChange(ui.copy(bandEditorIndex = null)) },
        )
    }
}

/**
 * Live composite magnitude response over 20 Hz..20 kHz, evaluated from the real RBJ
 * biquad cascade (gains, Q and filter shape all change the curve). Not a gain polyline.
 */
@Composable
fun PowerampCompactStrip(
    state: PowerampEqState,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val model = state.normalized()
    val responseDb = remember(model) { PowerampEqResponse.stateResponseDb(model) }
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
    val clickModifier = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .then(clickModifier),
    ) {
        val midY = size.height / 2f
        val usableHeight = size.height * 0.42f
        drawRoundRect(
            color = grid,
            topLeft = Offset(0f, midY),
            size = Size(size.width, 1.dp.toPx()),
            cornerRadius = CornerRadius(1.dp.toPx()),
        )
        // Faint +/-6 dB, +/-12 dB and +/-18 dB response grid lines.
        listOf(6f, 12f, 18f).forEach { db ->
            listOf(1f, -1f).forEach { sign ->
                drawLine(
                    color = grid.copy(alpha = if (db >= 12f) 0.35f else 0.18f),
                    start = Offset(0f, midY - sign * db / PowerampEqResponse.DISPLAY_RANGE_DB * usableHeight),
                    end = Offset(size.width, midY - sign * db / PowerampEqResponse.DISPLAY_RANGE_DB * usableHeight),
                    strokeWidth = 1.dp.toPx(),
                )
            }
        }
        val path = Path()
        responseDb.forEachIndexed { index, db ->
            val x = if (responseDb.size <= 1) 0f
            else index.toFloat() / (responseDb.size - 1) * size.width
            val y = midY - (db / PowerampEqResponse.DISPLAY_RANGE_DB).coerceIn(-1f, 1f) * usableHeight
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = line, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Honest processing state: never claims "Live" when UNIFIED_MASTER is not processing. */
@Composable
private fun PowerampProcessingBanner(
    processing: PowerampProcessingState,
    detail: String?,
) {
    val container = when (processing) {
        PowerampProcessingState.LIVE -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val content = when (processing) {
        PowerampProcessingState.LIVE -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = container,
        contentColor = content,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = when (processing) {
                    PowerampProcessingState.LIVE -> "Live processing · UNIFIED_MASTER"
                    PowerampProcessingState.ARMED -> "Armed · UNIFIED_MASTER"
                    PowerampProcessingState.SAVED_ONLY -> "Saved only · PURE_BIT_PERFECT"
                    PowerampProcessingState.UNAVAILABLE -> "Saved only · PAWS not in graph"
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = detail ?: when (processing) {
                    PowerampProcessingState.LIVE ->
                        "Applied by the running audio engine; changes take effect immediately."
                    PowerampProcessingState.ARMED ->
                        "PAWS is loaded but not streaming yet; changes apply when playback starts."
                    PowerampProcessingState.SAVED_ONLY ->
                        "Bit-perfect bypasses DSP in this mode; values are stored but not processed."
                    PowerampProcessingState.UNAVAILABLE ->
                        "The HiBy-only topology does not run PAWS EQ; values are stored but not processed."
                },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * One unchanged-size tile: tap opens the hub, hold opens presets. combinedClickable consumes the
 * completed hold, so release never falls through as a hub tap. No press scaling or content swap is
 * applied, and the tile therefore keeps identical constraints and layout during either gesture.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PowerampEqLauncherTile(
    state: PowerampEqState,
    selectedPresetName: String,
    onOpenHub: () -> Unit,
    onOpenPresets: () -> Unit,
    modifier: Modifier = Modifier,
    processing: PowerampProcessingState = PowerampProcessingState.LIVE,
) {
    val model = state.normalized()
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .combinedClickable(
                onClick = onOpenHub,
                onLongClick = onOpenPresets,
                onLongClickLabel = "Open equalizer presets",
            ),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("Poweramp EQ Hub", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = buildString {
                        append(selectedPresetName)
                        append(" · Equ ")
                        append(if (model.equEnabled) "on" else "off")
                        append(" · Tone ")
                        append(if (model.toneEnabled) "on" else "off")
                        append(" · Limit ")
                        append(if (model.limiterEnabled) "on" else "off")
                        append(" · ")
                        append(model.bands.size)
                        append(" bands · ")
                        append(model.channelMode.label)
                        append(" · ")
                        append(processing.label)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open equalizer",
            )
        }
    }
}
