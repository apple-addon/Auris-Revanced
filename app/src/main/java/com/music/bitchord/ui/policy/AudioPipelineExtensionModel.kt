package com.music.bitchord.ui.policy

import com.music.bitchord.data.settings.ReferenceEngineMode
import com.music.bitchord.playback.audio.AudioFidelity
import com.music.bitchord.playback.audio.drivers.OutputDriverTelemetry
import com.music.bitchord.playback.output.NativeOutputSharing
import com.music.bitchord.playback.output.NativeOutputTelemetry
import com.music.bitchord.playback.reference.NativeLoadState
import com.music.bitchord.playback.reference.NativeEngineStatus
import com.music.bitchord.playback.reference.NativeStreamState
import com.music.bitchord.playback.reference.NativeStreamStatus
import com.music.bitchord.playback.reference.ReferenceEngineSnapshot
import com.music.bitchord.playback.reference.isNativeLoadFailure
import com.music.bitchord.playback.reference.referenceTelemetrySummary
import java.util.Locale

/** Status of a claim, not of the preference which requested it. */
enum class AudioPipelineStatus {
    ACTIVE,
    READY,
    BYPASSED,
    FAILED,
    REPORTED,
    RELEASED,
    UNKNOWN,
}

enum class NativeEngineBadgeOwner { PAWS, HIBY }

data class NativeEngineBadge(
    val owner: NativeEngineBadgeOwner,
    val label: String,
    val status: AudioPipelineStatus,
    /** The loader's own detail, preserved verbatim. */
    val detail: String,
    val capabilities: List<String> = emptyList(),
)

/** A fidelity score deduction, or a native limitation with [points] = null. */
data class AudioPipelineDeduction(
    val label: String,
    val points: Int? = null,
    val detail: String? = null,
)

enum class AudioPipelineTimelineStage { DSP, OUTPUT }

data class AudioPipelineStageModel(
    val stage: AudioPipelineTimelineStage,
    val title: String,
    val status: AudioPipelineStatus,
    val detail: String,
)

enum class AudioPipelineOutputHealth { REPORTED, FAILED, RELEASED }

/**
 * Measured output facts. Null always means "not reported", never zero or an
 * assumed hardware value.
 */
data class AudioPipelineOutputModel(
    val driver: String,
    val sharing: String?,
    val sampleRateHz: Int?,
    val bitsPerSample: Int?,
    val xruns: Long?,
    val bufferMs: Int? = null,
    val bufferSizeFrames: Int? = null,
    val detail: String? = null,
    val failure: String? = null,
    val released: Boolean = false,
) {
    val health: AudioPipelineOutputHealth
        get() = when {
            failure != null -> AudioPipelineOutputHealth.FAILED
            released -> AudioPipelineOutputHealth.RELEASED
            else -> AudioPipelineOutputHealth.REPORTED
        }

    val driverText: String get() = driver.ifBlank { "Not reported" }
    val sharingText: String get() = sharing?.ifBlank { null } ?: "Not reported"
    val sampleRateText: String get() = sampleRateHz?.let(::pipelineRateText) ?: "Not reported"
    val bitsText: String get() = bitsPerSample?.let { "$it-bit" } ?: "Not reported"
    val xrunsText: String get() = xruns?.toString() ?: "Not reported"
}

data class AudioPipelineExtensionModel(
    /** Exact output of referenceTelemetrySummary, including INIT FAILED text. */
    val summary: String,
    val summaryStatus: AudioPipelineStatus,
    val badges: List<NativeEngineBadge>,
    val deductions: List<AudioPipelineDeduction>,
    val timeline: List<AudioPipelineStageModel>,
    val output: AudioPipelineOutputModel?,
)

/**
 * Builds the optional native extension for the existing AudioPipelineDialog.
 * It does not replace the source/decoder/resampler rows already in that modal.
 */
@Suppress("UNUSED_PARAMETER")
fun buildAudioPipelineExtension(
    qualityOptions: Boolean,
    mode: ReferenceEngineMode,
    engines: ReferenceEngineSnapshot,
    fidelityDeductions: List<AudioFidelity.Deduction> = emptyList(),
    nativeOutput: NativeOutputTelemetry? = null,
): AudioPipelineExtensionModel {
    val summary = referenceTelemetrySummary(qualityOptions, mode, engines)
    val summaryStatus = pipelineSummaryStatus(summary)
    val output = nativeOutput?.toAudioPipelineOutput()
        ?: engines.driverTelemetry?.toAudioPipelineOutput()
    val referenceOutputFailure = listOfNotNull(engines.pawsOutput.detail, engines.hibyOutput.detail)
        .firstOrNull { it.isNativeFailure() }
    val nativeDeduction = summary.takeIf { it.isNativeFailure() }?.let {
        AudioPipelineDeduction(label = it, detail = "Native reference path is not processing ExoPlayer PCM")
    }
    val outputDeduction = (output?.failure ?: referenceOutputFailure)?.let {
        AudioPipelineDeduction(label = it, detail = "Native output reported a failure")
    }
    val deductions = buildList {
        fidelityDeductions.forEach { deduction ->
            add(AudioPipelineDeduction(label = deduction.label, points = deduction.points))
        }
        nativeDeduction?.let(::add)
        outputDeduction?.let(::add)
    }.distinct()

    // One badge per engine that is actually part of this mode. PURE mode is a
    // single bypass promise, not two identical "DSP bypassed" badges, and any
    // identical repeated badge (same label/status/detail) is collapsed.
    val badges = if (mode == ReferenceEngineMode.BIT_PERFECT) {
        listOf(
            NativeEngineBadge(
                owner = NativeEngineBadgeOwner.PAWS,
                label = "PURE BIT-PERFECT · DSP BYPASSED",
                status = AudioPipelineStatus.BYPASSED,
                detail = "Every DSP stage bypassed",
            ),
        )
    } else {
        listOf(
            nativeEngineBadge(
                owner = NativeEngineBadgeOwner.PAWS,
                mode = mode,
                status = engines.paws,
                stream = engines.pawsOutput,
            ),
            nativeEngineBadge(
                owner = NativeEngineBadgeOwner.HIBY,
                mode = mode,
                status = engines.hiby,
                stream = engines.hibyOutput,
            ),
        )
    }.distinctBy { badge -> Triple(badge.label, badge.status, badge.detail) }

    return AudioPipelineExtensionModel(
        summary = summary,
        summaryStatus = summaryStatus,
        badges = badges,
        deductions = deductions,
        timeline = listOf(
            AudioPipelineStageModel(
                stage = AudioPipelineTimelineStage.DSP,
                title = "Reference DSP",
                status = summaryStatus,
                detail = summary,
            ),
            AudioPipelineStageModel(
                stage = AudioPipelineTimelineStage.OUTPUT,
                title = "Native output",
                status = when {
                    output?.health == AudioPipelineOutputHealth.FAILED || referenceOutputFailure != null ->
                        AudioPipelineStatus.FAILED
                    output?.health == AudioPipelineOutputHealth.RELEASED -> AudioPipelineStatus.RELEASED
                    output?.health == AudioPipelineOutputHealth.REPORTED -> AudioPipelineStatus.REPORTED
                    else -> AudioPipelineStatus.UNKNOWN
                },
                detail = output?.let(::outputTimelineDetail)
                    ?: referenceOutputFailure
                    ?: "No native output telemetry reported",
            ),
        ),
        output = output,
    )
}

fun OutputDriverTelemetry.toAudioPipelineOutput(): AudioPipelineOutputModel =
    AudioPipelineOutputModel(
        driver = driver,
        sharing = sharing.ifBlank { null },
        sampleRateHz = sampleRateHz.takeIf { it > 0 },
        bitsPerSample = bitDepth.takeIf { it > 0 },
        xruns = xruns?.takeIf { it >= 0 },
        bufferMs = bufferMs.takeIf { it > 0 },
        detail = detail,
        failure = detail?.takeIf { it.isNativeFailure() },
    )

fun NativeOutputTelemetry.toAudioPipelineOutput(): AudioPipelineOutputModel =
    AudioPipelineOutputModel(
        driver = driverName,
        sharing = when (sharing) {
            NativeOutputSharing.UNKNOWN -> null
            NativeOutputSharing.SHARED -> "Shared"
            NativeOutputSharing.EXCLUSIVE -> "Exclusive"
        },
        sampleRateHz = sampleRateHz?.takeIf { it > 0 },
        bitsPerSample = bitsPerSample?.takeIf { it > 0 },
        xruns = xruns?.takeIf { it >= 0 },
        bufferSizeFrames = bufferSizeFrames?.takeIf { it > 0 },
        detail = detailOrNull(),
        failure = failure,
        released = released,
    )

private fun NativeOutputTelemetry.detailOrNull(): String? = buildList {
    bufferCapacityFrames?.takeIf { it > 0 }?.let { add("Capacity $it frames") }
    channelCount?.takeIf { it > 0 }?.let { add("$it channels") }
}.joinToString(" · ").ifBlank { null }

private fun nativeEngineBadge(
    owner: NativeEngineBadgeOwner,
    mode: ReferenceEngineMode,
    status: NativeEngineStatus,
    stream: NativeStreamStatus,
): NativeEngineBadge {
    val selected = when (owner) {
        NativeEngineBadgeOwner.PAWS -> mode == ReferenceEngineMode.POWERAMP || mode == ReferenceEngineMode.HYBRID
        NativeEngineBadgeOwner.HIBY -> mode == ReferenceEngineMode.HIBY || mode == ReferenceEngineMode.HYBRID
    }
    val name = if (owner == NativeEngineBadgeOwner.PAWS) "PAWS" else "HIBY"
    if (mode == ReferenceEngineMode.BIT_PERFECT) {
        return NativeEngineBadge(owner, "PURE BIT-PERFECT · DSP BYPASSED", AudioPipelineStatus.BYPASSED, status.detail)
    }
    if (!selected) {
        return NativeEngineBadge(
            owner = owner,
            label = "$name NOT SELECTED",
            status = AudioPipelineStatus.BYPASSED,
            detail = "Not selected by ${mode.label}",
        )
    }
    if (stream.state == NativeStreamState.FAILED && !status.state.isNativeLoadFailure()) {
        val failure = stream.detail?.takeIf { it.isNativeFailure() } ?: "PCM FAILED: native stream failed"
        return NativeEngineBadge(
            owner = owner,
            label = failure,
            status = AudioPipelineStatus.FAILED,
            detail = stream.detail ?: failure,
            capabilities = status.capabilities.toList(),
        )
    }
    return when (status.state) {
        NativeLoadState.FAILED, NativeLoadState.LOADED_DEGRADED -> NativeEngineBadge(
            owner = owner,
            label = "INIT FAILED: ${status.detail}",
            status = AudioPipelineStatus.FAILED,
            detail = status.detail,
            capabilities = status.capabilities.toList(),
        )
        NativeLoadState.BYPASSED -> NativeEngineBadge(
            owner = owner,
            label = "$name BYPASSED: ${status.detail}",
            status = AudioPipelineStatus.BYPASSED,
            detail = status.detail,
            capabilities = status.capabilities.toList(),
        )
        NativeLoadState.LOADED_ACTIVE -> when (owner) {
            NativeEngineBadgeOwner.PAWS -> {
                val active = stream.state == NativeStreamState.ACTIVE && stream.producedFrames > 0
                NativeEngineBadge(
                    owner = owner,
                    label = when {
                        active -> "PAWS NATIVE ACTIVE"
                        stream.state == NativeStreamState.OPEN -> "PAWS GRAPH READY"
                        else -> "PAWS NATIVE READY"
                    },
                    status = if (active) AudioPipelineStatus.ACTIVE else AudioPipelineStatus.READY,
                    detail = stream.detail ?: status.detail,
                    capabilities = status.capabilities.toList(),
                )
            }
            NativeEngineBadgeOwner.HIBY -> {
                val active = stream.state == NativeStreamState.ACTIVE && stream.producedFrames > 0
                NativeEngineBadge(
                    owner = owner,
                    label = if (active) "HIBY NATIVE ACTIVE" else "HIBY NATIVE READY",
                    status = if (active) AudioPipelineStatus.ACTIVE else AudioPipelineStatus.READY,
                    detail = stream.detail ?: status.detail,
                    capabilities = status.capabilities.toList(),
                )
            }
        }
    }
}

private fun pipelineSummaryStatus(summary: String): AudioPipelineStatus = when {
    summary.isNativeFailure() -> AudioPipelineStatus.FAILED
    summary == "PAWS NATIVE ACTIVE" ||
        summary == "HIBY NATIVE ACTIVE" ||
        summary == "HYBRID NATIVE ACTIVE" -> AudioPipelineStatus.ACTIVE
    summary == "PAWS NATIVE READY" ||
        summary == "PAWS GRAPH READY / WAITING FOR PCM" ||
        summary == "HIBY NATIVE READY" ||
        summary == "HIBY OUTPUT READY / WAITING FOR PCM" ||
        summary == "HYBRID NATIVE READY" -> AudioPipelineStatus.READY
    summary == "PURE BIT-PERFECT · DSP BYPASSED" ||
        summary == "UNIFIED MASTER · native graph off" ||
        summary.contains(" BYPASSED: ") -> AudioPipelineStatus.BYPASSED
    else -> AudioPipelineStatus.UNKNOWN
}

private fun String.isNativeFailure(): Boolean =
    startsWith("INIT FAILED: ") || startsWith("PCM FAILED: ")

private fun outputTimelineDetail(output: AudioPipelineOutputModel): String {
    output.failure?.let { return it }
    output.detail?.let { return it }
    if (output.released) return "Released"
    return listOf(output.driverText, output.sharingText, output.sampleRateText, output.bitsText)
        .joinToString(" · ")
}

fun pipelineRateText(rateHz: Int): String {
    require(rateHz > 0) { "Sample rate must be positive" }
    val khz = rateHz / 1_000.0
    val text = if (rateHz % 1_000 == 0) {
        (rateHz / 1_000).toString()
    } else {
        String.format(Locale.ROOT, "%.3f", khz).trimEnd('0').trimEnd('.')
    }
    return "$text kHz"
}
