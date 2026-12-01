package com.music.bitchord.ui.audio

import android.media.AudioFormat
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.output.NativeOutputTelemetry
import com.music.bitchord.playback.reference.NativeSettingState

/** State of one locked HiBy plugin symlink, read from the filesystem. */
enum class PluginLinkState { SYMLINK_OK, WRONG_TARGET, REGULAR_FILE, MISSING, ERROR }

/**
 * One reference engine probe. [probeResult], [actualSha256] and [vaStatus] are
 * null when the backend did not report them — the UI must say so, not guess.
 */
data class NativeProbeUi(
    val engine: String,
    val probeResult: String?,
    val expectedSha256: String?,
    val actualSha256: String?,
    val vaStatus: String?,
) {
    /** True only when both hashes were measured. Null otherwise. */
    val shaVerified: Boolean?
        get() = if (expectedSha256 != null && actualSha256 != null) {
            expectedSha256.equals(actualSha256, ignoreCase = true)
        } else {
            null
        }

    val probeSucceeded: Boolean?
        get() = probeResult?.let { it == "OK" || it.startsWith("OK|") }
}

/** One of the four locked FilesDir/Plugins symlinks and its actual target. */
data class PluginLinkUi(
    val linkName: String,
    val targetName: String,
    val actualTarget: String?,
    val state: PluginLinkState,
)

/** H-OUT-B arbiter facts; null until playback publishes them. */
data class UsbArbiterUi(
    val owner: String?,
    val claims: Int?,
    val releases: Int?,
    val failedClaims: Int?,
    val lastError: String?,
    val backoffRemainingMs: Long?,
    val fingerprint: String?,
)

/**
 * Active DAC session facts. Every field is measured or null; [clockId],
 * [setCurVerified] and [getCurVerified] need a backend handoff today.
 */
data class DacStreamUi(
    val vendorId: Int?,
    val productId: Int?,
    val productName: String?,
    val clockId: String?,
    val setCurVerified: Boolean?,
    val getCurVerified: Boolean?,
    val rateHz: Int?,
    val alternateSettings: Int?,
    val bits: Int?,
    val xruns: Long?,
    val bufferMs: Int?,
) {
    val vidPid: String?
        get() = if (vendorId != null && productId != null) {
            "%04x:%04x".format(java.util.Locale.ROOT, vendorId, productId)
        } else {
            null
        }

    /** The requested 10–80 ms window; null when no buffer was measured. */
    val bufferInTargetRange: Boolean?
        get() = bufferMs?.let { it in 10..80 }
}

/**
 * Everything the Diagnostics dialog shows. Empty lists and null fields mean
 * "the backend did not report this", never a zero or an assumed value.
 */
data class AudioDiagnosticsUiState(
    val probes: List<NativeProbeUi> = emptyList(),
    val pluginLinks: List<PluginLinkUi> = emptyList(),
    val arbiter: UsbArbiterUi? = null,
    val dac: DacStreamUi? = null,
    val nativeStates: Map<String, NativeSettingState<*>> = emptyMap(),
    val nativeLogLines: List<String> = emptyList(),
    val collectedAtMs: Long? = null,
) {
    val hasAnyReport: Boolean
        get() = probes.isNotEmpty() ||
            pluginLinks.isNotEmpty() ||
            arbiter != null ||
            dac != null ||
            nativeStates.isNotEmpty() ||
            nativeLogLines.isNotEmpty()
}

/** Buffer in milliseconds from measured frames and rate; null when either is unknown. */
fun bufferMsFor(bufferSizeFrames: Int?, rateHz: Int?): Int? {
    if (bufferSizeFrames == null || bufferSizeFrames <= 0) return null
    if (rateHz == null || rateHz <= 0) return null
    return ((bufferSizeFrames.toLong() * 1_000L) / rateHz).toInt()
}

private fun bitsForEncoding(encoding: Int?): Int? = when (encoding) {
    AudioFormat.ENCODING_PCM_8BIT -> 8
    AudioFormat.ENCODING_PCM_16BIT -> 16
    AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
    AudioFormat.ENCODING_PCM_32BIT -> 32
    AudioFormat.ENCODING_PCM_FLOAT -> 32
    else -> null
}

/**
 * Measured DAC facts from the live snapshot + endpoint telemetry. Clock ID and
 * SET_CUR/GET_CUR verification are not exposed by the backend yet, so they stay
 * null instead of being inferred from a successful open.
 */
fun dacStreamDiagnostics(
    snapshot: AudioOutputStatus.Snapshot,
    telemetry: NativeOutputTelemetry?,
): DacStreamUi? {
    val probe = snapshot.directUsbProbe
    val rate = telemetry?.sampleRateHz ?: snapshot.actualSampleRateHz
    val bits = telemetry?.bitsPerSample ?: bitsForEncoding(snapshot.actualEncoding)
    val vendorId = probe?.vendorId?.takeIf { it > 0 }
    val productId = probe?.productId?.takeIf { it > 0 }
    val bufferMs = bufferMsFor(telemetry?.bufferSizeFrames, rate)
    if (
        vendorId == null && productId == null && rate == null && bits == null &&
        telemetry?.xruns == null && bufferMs == null
    ) {
        return null
    }
    return DacStreamUi(
        vendorId = vendorId,
        productId = productId,
        productName = probe?.productName ?: snapshot.deviceName.ifBlank { null },
        clockId = null,
        setCurVerified = null,
        getCurVerified = null,
        rateHz = rate,
        alternateSettings = probe?.altSettingCount?.takeIf { it > 0 },
        bits = bits,
        xruns = telemetry?.xruns,
        bufferMs = bufferMs,
    )
}
