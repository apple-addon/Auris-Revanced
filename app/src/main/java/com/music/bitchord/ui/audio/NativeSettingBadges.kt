package com.music.bitchord.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.music.bitchord.playback.reference.NativeSettingState
import com.music.bitchord.playback.reference.describe

/** How one native readback is presented: never a bare boolean. */
enum class NativeBadgeTone { VERIFIED, MISMATCH, ERROR }

fun NativeSettingState<*>.badgeTone(): NativeBadgeTone = when (this) {
    is NativeSettingState.Verified -> NativeBadgeTone.VERIFIED
    is NativeSettingState.ReadbackMismatch -> NativeBadgeTone.MISMATCH
    is NativeSettingState.Error -> NativeBadgeTone.ERROR
}

@Composable
private fun NativeBadgeTone.containerColor(): Color = when (this) {
    NativeBadgeTone.VERIFIED -> MaterialTheme.colorScheme.primaryContainer
    NativeBadgeTone.MISMATCH -> MaterialTheme.colorScheme.tertiaryContainer
    NativeBadgeTone.ERROR -> MaterialTheme.colorScheme.errorContainer
}

@Composable
private fun NativeBadgeTone.onContainerColor(): Color = when (this) {
    NativeBadgeTone.VERIFIED -> MaterialTheme.colorScheme.onPrimaryContainer
    NativeBadgeTone.MISMATCH -> MaterialTheme.colorScheme.onTertiaryContainer
    NativeBadgeTone.ERROR -> MaterialTheme.colorScheme.onErrorContainer
}

/**
 * One row per native control write: the key as a badge, the exact
 * [NativeSettingState.describe] readback beside it. A mismatch or an error is
 * shown as what it is, never flattened into "off".
 */
@Composable
fun NativeSettingBadges(
    states: Map<String, NativeSettingState<*>>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Native controls",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        if (states.isEmpty()) {
            Text(
                text = "No native control written this session.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            states.toSortedMap().forEach { (key, setting) ->
                val tone = setting.badgeTone()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = tone.containerColor(),
                        contentColor = tone.onContainerColor(),
                    ) {
                        Text(
                            text = key,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = setting.describe(),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (tone == NativeBadgeTone.ERROR) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}
