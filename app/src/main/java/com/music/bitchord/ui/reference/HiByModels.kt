package com.music.bitchord.ui.reference

import kotlin.math.exp
import kotlin.math.ln

/** HiBy MSEB values deliberately retain the native -100…+100 range on every axis. */
data class MsebState(
    val enabled: Boolean = true,
    val presetName: String = "Custom",
    val preampDb: Float = 0f,
    /** HiBy's wire-level range-model value. Kept even though it is not a sound-slider value. */
    val range: Int = 0,
    val values: List<Float> = List(MsebControl.entries.size) { 0f },
)

/**
 * Native order. [nativeKey] is the **unprefixed** DspUtil key the runtime passes to
 * `SetDspInfoInt`/`GetDspInfoInt` for the `MSEB` module (docs/hiby_mseb_map.md):
 * the `mseb_`-prefixed spellings belong to the separate SmartAv attribute surface
 * and must never reach DspUtil.
 */
enum class MsebControl(
    val label: String,
    val negativeEndpoint: String,
    val positiveEndpoint: String,
    val nativeKey: String,
) {
    OVERALL_TEMPERATURE("Overall temperature", "Cool/Bright", "Warm/Dark", "master_temp"),
    BASS_EXTENSION("Bass extension", "Light", "Deep", "bass0"),
    BASS_TEXTURE("Bass texture", "Fast", "Thumpy", "bass1"),
    NOTE_THICKNESS("Note thickness", "Crisp", "Thick", "thickness"),
    VOICE("Voice", "Recessed/Crisp", "Forward/Radio Edit", "vocal"),
    FEMALE_OVERTONES("Female overtones", "Detoxed", "Intoxicating", "female"),
    SIBILANCE_LF("Sibilance LF", "Soft", "Crisp", "male_vocal"),
    SIBILANCE_HF("Sibilance HF", "Soft", "Crisp", "female_vocal"),
    IMPULSE_RESPONSE("Impulse response", "Slow/Musical", "Fast/Hard", "instruments"),
    AIR("Air", "Soft", "Crisp", "air"),
}

/**
 * Frozen native keys for the HiBy editors (docs/native_audit/discovered_contracts.json,
 * `hiby.mseb` / `hiby.peq`). The runtime resolves the `MSEB` module index via
 * `DspUtil.OnDspAdd("MSEB")` at run time; these are only the key strings.
 */
object HiByNativeKeys {
    /** DspUtil module name; `OnDspAdd` returns the module index or -1. */
    const val MSEB_MODULE = "MSEB"

    /** Unprefixed DspUtil float key for MSEB preamp (-45.0..+45.0 dB). */
    const val MSEB_PREAMP_KEY = "preamp"

    /** SmartAv band-array key for PEQ bands. */
    const val PEQ_BAND_ARRAY_KEY = "peq_param"

    /**
     * PEQ preamp/master global key with layout `[enable, preampDb, en_preamp]`.
     * NEVER `peq_global_param`: its ARM64 handler reads only element 0 (enable),
     * so a preamp written there is silently dropped.
     */
    const val PEQ_GLOBAL_KEY = "peq_global_param_peq"

    /** Native response key: two contiguous planes of PEQ_ViewWidth floats. */
    const val PEQ_RESPONSE_KEY = "peq_response"
}

enum class HiByPresetAction {
    SAVE,
    IMPORT,
    SHARE,
}

data class PeqState(
    val enabled: Boolean = true,
    val presetName: String = "Custom",
    val preampDb: Float = 0f,
    val bands: List<PeqBand> = PeqDefaults.bands,
)

data class PeqBand(
    val frequencyHz: Float,
    val gainDb: Float = 0f,
    val q: Float = 0.2f,
    val type: PeqFilterType = PeqFilterType.PEAK,
    val enabled: Boolean = true,
)

/**
 * [nativeValue] is the `peq_param` filter element. Only 0/1/2 are proven in
 * `libhibyservice.so` (`hiby.peq.filterEnums`); 3..6 are unverified, must never
 * be offered by the editor or sent to native, and are kept only so preset
 * import can map legacy wire values (they fall back to Peaking when applied).
 */
enum class PeqFilterType(
    val label: String,
    val nativeValue: Int,
    val nativeVerified: Boolean,
) {
    LOW_SHELF("Low Shelf", 0, true),
    PEAK("Peaking", 1, true),
    HIGH_SHELF("High Shelf", 2, true),
    LOW_PASS("Low Pass", 3, false),
    HIGH_PASS("High Pass", 4, false),
    NOTCH("Notch", 5, false),
    BAND_PASS("Band Pass", 6, false),
    ;

    companion object {
        /** The only filter types the editor may offer: native 0, 1 and 2. */
        val nativeVerifiedTypes: List<PeqFilterType> = entries.filter { it.nativeVerified }
    }
}

object PeqDefaults {
    const val BAND_COUNT = 10

    // Native ranges from hiby.peq.nativeRanges — do not widen to Poweramp values.
    const val MIN_FREQUENCY_HZ = 30f
    const val MAX_FREQUENCY_HZ = 20_000f
    const val MIN_GAIN_DB = -9f
    const val MAX_GAIN_DB = 9f
    const val MIN_Q = 0.2f
    const val MAX_Q = 20f

    /** PEQ preamp/master range; written through [HiByNativeKeys.PEQ_GLOBAL_KEY] only. */
    const val MIN_PREAMP_DB = -9f
    const val MAX_PREAMP_DB = 2f

    val frequenciesHz: List<Float> = listOf(
        31f, 62f, 125f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 16_000f,
    )

    val bands: List<PeqBand> = frequenciesHz.map { PeqBand(it) }
}

object MsebReducer {
    const val MIN_VALUE = -100f
    const val MAX_VALUE = 100f
    const val MIN_PREAMP_DB = -45f
    const val MAX_PREAMP_DB = 45f

    /**
     * Slide-rod UI clamp for a wire range value: 0 or 3 → ±100, 1 → ±20, 2 → ±40
     * (hiby.mseb.slideRodRange.preferenceMap). Unknown values fall back to ±100;
     * the range is UI/preset state, never an eleventh DSP dimension.
     */
    fun rangeLimit(range: Int): Float = when (range) {
        1 -> 20f
        2 -> 40f
        else -> MAX_VALUE // 0, 3 and anything unknown stay at the native ±100
    }

    fun setValue(state: MsebState, index: Int, value: Float): MsebState {
        if (index !in MsebControl.entries.indices) return state.normalized()
        val current = state.normalized()
        val limit = rangeLimit(current.range)
        return current.copy(
            values = current.values.mapIndexed { bandIndex, oldValue ->
                if (bandIndex == index) value.finiteOr(0f).coerceIn(-limit, limit) else oldValue
            },
        )
    }

    fun nudge(state: MsebState, index: Int, delta: Float): MsebState {
        val current = state.normalized()
        return setValue(current, index, current.values.getOrElse(index) { 0f } + delta)
    }

    /** Changing the range clamps existing values; it never rescales them. */
    fun setRange(state: MsebState, range: Int): MsebState {
        val limit = rangeLimit(range)
        return state.normalized().copy(
            range = range,
            values = state.values.map { it.finiteOr(0f).coerceIn(-limit, limit) },
        )
    }

    fun setPreamp(state: MsebState, value: Float): MsebState = state.normalized().copy(
        preampDb = value.finiteOr(0f).coerceIn(MIN_PREAMP_DB, MAX_PREAMP_DB),
    )

    fun reset(state: MsebState): MsebState = state.normalized().copy(
        preampDb = 0f,
        values = List(MsebControl.entries.size) { 0f },
    )
}

object PeqReducer {
    fun updateBand(state: PeqState, index: Int, update: (PeqBand) -> PeqBand): PeqState {
        if (index !in 0 until PeqDefaults.BAND_COUNT) return state.normalized()
        val current = state.normalized()
        return current.copy(
            bands = current.bands.mapIndexed { bandIndex, band ->
                if (bandIndex == index) update(band).normalized() else band
            },
        )
    }

    /** Preamp/master goes through peq_global_param_peq, clamped to the native -9…+2 dB. */
    fun setPreamp(state: PeqState, value: Float): PeqState = state.normalized().copy(
        preampDb = value.finiteOr(0f).coerceIn(PeqDefaults.MIN_PREAMP_DB, PeqDefaults.MAX_PREAMP_DB),
    )

    /** Maps a graph drag to a logarithmic frequency and a linear -9…+9 dB gain. */
    fun graphDrag(state: PeqState, index: Int, xFraction: Float, yFraction: Float): PeqState =
        updateBand(state, index) { band ->
            band.copy(
                frequencyHz = peqFractionToFrequency(xFraction),
                gainDb = peqFractionToGain(yFraction),
            )
        }

    fun reset(state: PeqState): PeqState = state.normalized().copy(
        preampDb = 0f,
        bands = PeqDefaults.bands,
    )
}

fun MsebState.normalized(): MsebState {
    val limit = MsebReducer.rangeLimit(range)
    return copy(
        preampDb = preampDb.finiteOr(0f).coerceIn(MsebReducer.MIN_PREAMP_DB, MsebReducer.MAX_PREAMP_DB),
        values = List(MsebControl.entries.size) { index ->
            values.getOrElse(index) { 0f }.finiteOr(0f).coerceIn(-limit, limit)
        },
    )
}

fun PeqState.normalized(): PeqState = copy(
    preampDb = preampDb.finiteOr(0f).coerceIn(PeqDefaults.MIN_PREAMP_DB, PeqDefaults.MAX_PREAMP_DB),
    bands = List(PeqDefaults.BAND_COUNT) { index ->
        (bands.getOrNull(index) ?: PeqDefaults.bands[index]).normalized()
    },
)

fun PeqBand.normalized(): PeqBand = copy(
    frequencyHz = frequencyHz.finiteOr(1_000f).coerceIn(
        PeqDefaults.MIN_FREQUENCY_HZ,
        PeqDefaults.MAX_FREQUENCY_HZ,
    ),
    gainDb = gainDb.finiteOr(0f).coerceIn(PeqDefaults.MIN_GAIN_DB, PeqDefaults.MAX_GAIN_DB),
    q = q.finiteOr(0.2f).coerceIn(PeqDefaults.MIN_Q, PeqDefaults.MAX_Q),
)

fun peqFrequencyToFraction(frequencyHz: Float): Float {
    val frequency = frequencyHz.finiteOr(PeqDefaults.MIN_FREQUENCY_HZ).coerceIn(
        PeqDefaults.MIN_FREQUENCY_HZ,
        PeqDefaults.MAX_FREQUENCY_HZ,
    )
    return ((ln(frequency) - ln(PeqDefaults.MIN_FREQUENCY_HZ)) /
        (ln(PeqDefaults.MAX_FREQUENCY_HZ) - ln(PeqDefaults.MIN_FREQUENCY_HZ))).coerceIn(0f, 1f)
}

fun peqFractionToFrequency(fraction: Float): Float {
    val fraction = fraction.finiteOr(0f).coerceIn(0f, 1f)
    if (fraction == 0f) return PeqDefaults.MIN_FREQUENCY_HZ
    if (fraction == 1f) return PeqDefaults.MAX_FREQUENCY_HZ
    return exp(
        ln(PeqDefaults.MIN_FREQUENCY_HZ) + fraction *
            (ln(PeqDefaults.MAX_FREQUENCY_HZ) - ln(PeqDefaults.MIN_FREQUENCY_HZ)),
    ).coerceIn(PeqDefaults.MIN_FREQUENCY_HZ, PeqDefaults.MAX_FREQUENCY_HZ)
}

fun peqGainToFraction(gainDb: Float): Float = 1f - (
    (gainDb.finiteOr(0f).coerceIn(PeqDefaults.MIN_GAIN_DB, PeqDefaults.MAX_GAIN_DB) - PeqDefaults.MIN_GAIN_DB) /
        (PeqDefaults.MAX_GAIN_DB - PeqDefaults.MIN_GAIN_DB)
    )

fun peqFractionToGain(fraction: Float): Float {
    val y = fraction.finiteOr(0.5f).coerceIn(0f, 1f)
    return PeqDefaults.MAX_GAIN_DB - y * (PeqDefaults.MAX_GAIN_DB - PeqDefaults.MIN_GAIN_DB)
}

/**
 * Parsed `peq_response` (`HiByNativeKeys.PEQ_RESPONSE_KEY`): two contiguous
 * planes of PEQ_ViewWidth floats — first the native X/grid values, then the
 * composite response/gain values. The response plane is the composite curve
 * only; a per-selected-band curve is not proven by the contract, so the graph
 * never draws one.
 */
data class PeqResponsePlanes(
    val grid: List<Float>,
    val gains: List<Float>,
) {
    init {
        require(grid.size == gains.size) { "peq_response planes must have equal width" }
    }

    val planeWidth: Int get() = grid.size
}
