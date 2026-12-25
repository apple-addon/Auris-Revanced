package com.music.bitchord.ui.reference

import com.music.bitchord.ui.audio.audioText
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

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
                onLongClickLabel = audioText("Equalizer"),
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
                Text(audioText("Equalizer"), style = MaterialTheme.typography.titleMedium)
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
                contentDescription = audioText("Equalizer"),
            )
        }
    }
}
