package com.music.bitchord.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.audio.TransportType

/**
 * Maps the live output snapshot onto the frozen four-stage contract
 * (Source -> Decoder -> Native engine -> Final sink). Statuses are measured
 * facts, never guesses: a stage stays UNKNOWN until something observed it.
 */
fun AudioOutputStatus.Snapshot.toSignalPathStages(): AudioOutputStatus.Stages {
    val source = AudioOutputStatus.Stage(
        label = "Source",
        status = if (decoderName != null) {
            AudioOutputStatus.StageStatus.READY
        } else {
            AudioOutputStatus.StageStatus.UNKNOWN
        },
        detail = decoderName ?: "No track decoded yet",
    )
    val decoder = AudioOutputStatus.Stage(
        label = "Decoder",
        status = when {
            decoderOutputEncoding != null -> AudioOutputStatus.StageStatus.ACTIVE
            decoderName != null -> AudioOutputStatus.StageStatus.READY
            else -> AudioOutputStatus.StageStatus.UNKNOWN
        },
        format = decoderOutputEncoding,
        detail = decoderName,
    )
    val engine = AudioOutputStatus.Stage(
        label = "Sound processing",
        status = when {
            !dspAvailable -> AudioOutputStatus.StageStatus.UNKNOWN
            dspBypassed -> AudioOutputStatus.StageStatus.BYPASSED
            else -> AudioOutputStatus.StageStatus.READY
        },
        format = dspFormat,
        detail = if (dspBypassed) "Every DSP stage bypassed" else "DSP chain in the path",
    )
    val sinkRate = actualSampleRateHz
        ?: negotiationResult?.output?.sampleRateHz
        ?: systemMixerRateHz
    val sink = AudioOutputStatus.Stage(
        label = "Final sink",
        status = when {
            transportType == TransportType.DIRECT_USB || directPlaybackActual ->
                AudioOutputStatus.StageStatus.ACTIVE
            actualEncoding != null -> AudioOutputStatus.StageStatus.ACTIVE
            negotiationResult != null -> AudioOutputStatus.StageStatus.READY
            else -> AudioOutputStatus.StageStatus.UNKNOWN
        },
        format = buildString {
            append(AudioOutputStatus.encodingLabel(this@toSignalPathStages))
            if (sinkRate != null) append(" · ${sinkRate / 1000.0} kHz")
        },
        detail = listOfNotNull(
            sink.takeIf { it != "AudioTrack" },
            deviceName,
            fallbackDetail,
        ).joinToString(" · ").ifBlank { null },
    )
    return AudioOutputStatus.Stages(source = source, decoder = decoder, engine = engine, sink = sink)
}

fun AudioOutputStatus.StageStatus.label(): String = when (this) {
    AudioOutputStatus.StageStatus.UNKNOWN -> "Unknown"
    AudioOutputStatus.StageStatus.BYPASSED -> "Bypassed"
    AudioOutputStatus.StageStatus.READY -> "Ready"
    AudioOutputStatus.StageStatus.ACTIVE -> "Active"
    AudioOutputStatus.StageStatus.FAILED -> "Failed"
}

@Composable
fun AudioOutputStatus.StageStatus.color(): Color = when (this) {
    AudioOutputStatus.StageStatus.ACTIVE -> MaterialTheme.colorScheme.primary
    AudioOutputStatus.StageStatus.READY -> MaterialTheme.colorScheme.tertiary
    AudioOutputStatus.StageStatus.BYPASSED -> MaterialTheme.colorScheme.onSurfaceVariant
    AudioOutputStatus.StageStatus.FAILED -> MaterialTheme.colorScheme.error
    AudioOutputStatus.StageStatus.UNKNOWN -> MaterialTheme.colorScheme.outline
}

/** The frozen four stages in one horizontal strip: dot, label, status, format. */
@Composable
fun SignalPathSection(
    stages: AudioOutputStatus.Stages,
    modifier: Modifier = Modifier,
) {
    val all = listOf(stages.source, stages.decoder, stages.engine, stages.sink)
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Signal path",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.Top,
        ) {
            all.forEachIndexed { index, stage ->
                if (index > 0) {
                    Box(
                        Modifier
                            .padding(top = 4.dp)
                            .size(width = 14.dp, height = 1.dp)
                            .background(MaterialTheme.colorScheme.outline),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .background(stage.status.color(), CircleShape),
                    )
                    Text(
                        text = stage.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Text(
                        text = stage.status.label(),
                        style = MaterialTheme.typography.labelSmall,
                        color = stage.status.color(),
                    )
                    stage.format?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
