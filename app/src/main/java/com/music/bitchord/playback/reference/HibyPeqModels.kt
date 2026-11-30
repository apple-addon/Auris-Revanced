package com.music.bitchord.playback.reference

import com.music.bitchord.ui.reference.PeqFilterType
import kotlin.math.abs

/**
 * HiBy PEQ wire contract, transcribed from `docs/native_audit/discovered_contracts.json`
 * (`hiby.peq`) only. No native constant here is guessed.
 */
object HibyPeqContract {
    /** SmartAv band-array key; the alternate `peq_param_peq` also exists natively but is not used here. */
    const val BAND_ARRAY_KEY = "peq_param"

    /**
     * Global parameter key. Layout `[enable, preampDb, en_preamp]`; the ARM64
     * handler reads offsets 0, 4 and 8. The three-element `peq_global_param` is
     * NOT used: its ARM64 handler consumes only element 0 (enable), so a
     * preamp written there is silently dropped.
     */
    const val GLOBAL_KEY = "peq_global_param_peq"

    /** Native response key: two contiguous planes of PEQ_ViewWidth floats. */
    const val RESPONSE_KEY = "peq_response"

    /** `peq_param` element order: index, on, frequencyHz, Q, gainDb, filterType — Q before gain. */
    val BAND_ARRAY_ORDER = listOf("index", "on", "frequencyHz", "Q", "gainDb", "filterType")
    const val BAND_FLOAT_COUNT = 6

    /** Indexed readback key format, e.g. `peq_param7`. */
    fun bandReadbackKey(index: Int): String = "peq_param$index"

    /** Global array layout. */
    val GLOBAL_LAYOUT = listOf("enable", "preampDb", "en_preamp")

    // Native ranges (hiby.peq.nativeRanges). Steps are UI hint granularity only.
    const val FREQ_MIN_HZ = 30f
    const val FREQ_MAX_HZ = 20_000f
    const val FREQ_STEP_HZ = 0.1f
    const val Q_MIN = 0.2f
    const val Q_MAX = 20f
    const val Q_STEP = 0.01f
    const val GAIN_MIN_DB = -9f
    const val GAIN_MAX_DB = 9f
    const val GAIN_STEP_DB = 0.1f
    const val PREAMP_MIN_DB = -9f
    const val PREAMP_MAX_DB = 2f
    const val PREAMP_STEP_DB = 0.1f
    const val INDEX_MIN = 0
    const val INDEX_MAX = 31

    /** The official HiBy UI edits 10 bands. This is not derivable from any native query. */
    const val OFFICIAL_UI_BAND_COUNT = 10

    /** Typed `native_setPeqValue` overload selection (integer vs float keys). */
    val GRANULAR_INT_KEYS = setOf("enable", "en_preamp", "index", "on", "mode")
    val GRANULAR_FLOAT_KEYS = setOf("preamp", "freq", "Q", "boost")

    /**
     * Official band apply order for live updates via the typed
     * `native_setPeqValue(String, int)` / `native_setPeqValue(String, float)`
     * overloads. The `peq_param_set_*` names are native command/authorization
     * handlers, NOT granular DSP setters, and are never called from here.
     */
    val BAND_APPLY_ORDER = listOf("index", "on", "freq", "Q", "boost", "mode")

    fun clampFrequency(hz: Float): Float = hz.coerceIn(FREQ_MIN_HZ, FREQ_MAX_HZ)
    fun clampQ(q: Float): Float = q.coerceIn(Q_MIN, Q_MAX)
    fun clampGainDb(db: Float): Float = db.coerceIn(GAIN_MIN_DB, GAIN_MAX_DB)
    fun clampPreampDb(db: Float): Float = db.coerceIn(PREAMP_MIN_DB, PREAMP_MAX_DB)
}

/**
 * The only filter types proven in `libhibyservice.so`: 0 Low Shelf (LSC),
 * 1 Peaking (PK), 2 High Shelf (HSC). Types 3..6 (Low Pass, High Pass, Notch,
 * Band Pass) are unverified and must never be sent to native.
 */
enum class HibyPeqFilterType(val nativeValue: Int, val label: String) {
    LOW_SHELF(0, "Low Shelf (LSC)"),
    PEAK(1, "Peaking (PK)"),
    HIGH_SHELF(2, "High Shelf (HSC)");

    companion object {
        /** Null for the unverified values 3..6 — callers must not invent them. */
        fun fromNativeValue(value: Int): HibyPeqFilterType? = entries.firstOrNull { it.nativeValue == value }
    }
}

/**
 * Maps the UI filter enum onto the native value. LOW_SHELF=0, PEAK=1,
 * HIGH_SHELF=2. The UI entries LOW_PASS/HIGH_PASS/NOTCH/BAND_PASS map to
 * native 3..6, which the audit marks unverified, so they are never emitted;
 * they fall back to Peaking (1) and the band still applies.
 */
fun PeqFilterType.toHibyNativeFilterValue(): Int = when (this) {
    PeqFilterType.LOW_SHELF -> HibyPeqFilterType.LOW_SHELF.nativeValue
    PeqFilterType.PEAK -> HibyPeqFilterType.PEAK.nativeValue
    PeqFilterType.HIGH_SHELF -> HibyPeqFilterType.HIGH_SHELF.nativeValue
    else -> HibyPeqFilterType.PEAK.nativeValue
}

/**
 * One PEQ band in native terms. [toNativeFloatArray] emits the six-float
 * `peq_param` layout `[index, on, frequencyHz, Q, gainDb, filterType]` with Q
 * before gain, every scalar clamped to its native range.
 */
data class HibyPeqBand(
    val index: Int,
    val on: Float,
    val frequencyHz: Float,
    val q: Float,
    val gainDb: Float,
    val filterType: Int,
) {
    fun toNativeFloatArray(): FloatArray = floatArrayOf(
        index.toFloat(),
        on,
        HibyPeqContract.clampFrequency(frequencyHz),
        HibyPeqContract.clampQ(q),
        HibyPeqContract.clampGainDb(gainDb),
        filterType.toFloat(),
    )
}

/**
 * Parsed `peq_response`: two contiguous planes of PEQ_ViewWidth floats —
 * first the N X/grid values, then the N composite response/gain values.
 * [planeWidth] is whatever PEQ_ViewWidth the native side returned for this
 * buffer; it is NOT the band count (no dedicated band-count query exists;
 * the official UI uses 10, metadata indices run 0..31), so any even width is
 * accepted and never interpreted as a band count.
 *
 * The response plane is the composite curve only; a per-selected-band curve
 * is not proven by the contract, so [selectedBandCurveSupported] stays false.
 */
data class HibyPeqResponse(
    val planeWidth: Int,
    val grid: FloatArray,
    val response: FloatArray,
    val selectedBandCurveSupported: Boolean = false,
) {
    override fun equals(other: Any?): Boolean =
        other is HibyPeqResponse && other.planeWidth == planeWidth &&
            other.grid.contentEquals(grid) && other.response.contentEquals(response) &&
            other.selectedBandCurveSupported == selectedBandCurveSupported

    override fun hashCode(): Int =
        31 * (31 * (31 * planeWidth + grid.contentHashCode()) + response.contentHashCode()) +
            selectedBandCurveSupported.hashCode()
}

/**
 * Splits a raw `peq_response` float array into its two contiguous planes.
 * Odd or empty payloads are an [NativeSettingState.Error], never a crash.
 */
fun parsePeqResponse(raw: FloatArray?): NativeSettingState<HibyPeqResponse> {
    val key = HibyPeqContract.RESPONSE_KEY
    if (raw == null) return NativeSettingState.Error(key, "peq_response readback returned null or a non-float object")
    if (raw.size < 2 || raw.size % 2 != 0) {
        return NativeSettingState.Error(
            key,
            "peq_response has ${raw.size} floats; expected two contiguous planes of PEQ_ViewWidth",
        )
    }
    val width = raw.size / 2
    val parsed = HibyPeqResponse(
        planeWidth = width,
        grid = raw.copyOfRange(0, width),
        response = raw.copyOfRange(width, raw.size),
        selectedBandCurveSupported = false,
    )
    return NativeSettingState.Verified(key, parsed, parsed)
}

/** Result of one `setPeq` pass: the global write plus one state per band. */
data class PeqApplyResult(
    val global: NativeSettingState<FloatArray>,
    val bands: List<NativeSettingState<FloatArray>>,
) {
    val states: List<NativeSettingState<*>> get() = listOf(global) + bands
    val failures: List<NativeSettingState<*>> get() = states.filter { it !is NativeSettingState.Verified }
    fun failureText(): String? = failures.takeIf { it.isNotEmpty() }?.joinToString("; ") { it.describe() }
}

internal fun FloatArray?.matchesPeqArray(expected: FloatArray, tolerance: Float = 0.01f): Boolean {
    if (this == null || size < expected.size) return false
    return expected.indices.all { abs(this[it] - expected[it]) <= tolerance }
}
