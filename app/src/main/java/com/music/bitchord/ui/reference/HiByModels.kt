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

/** One slide-range choice, in the order the editor shows them: ±20, ±40, ±100. */
data class MsebSlideRange(val label: String, val preference: Int, val limit: Float)

object MsebReducer {
    const val MIN_VALUE = -100f
    const val MAX_VALUE = 100f
    const val MIN_PREAMP_DB = -45f
    const val MAX_PREAMP_DB = 45f

    /**
     * Editor order is deliberately narrow→wide: ±20 (pref 1), ±40 (pref 2),
     * then ±100 (pref 0; legacy 3 is the same ±100 state).
     */
    val SLIDE_RANGES: List<MsebSlideRange> = listOf(
        MsebSlideRange("±20", preference = 1, limit = 20f),
        MsebSlideRange("±40", preference = 2, limit = 40f),
        MsebSlideRange("±100", preference = 0, limit = MAX_VALUE),
    )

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

    /** The preference value to persist when the editor picks [option]. */
    fun preferenceFor(option: MsebSlideRange): Int = when (option.label) {
        "±100" -> 0
        else -> option.preference
    }

    /**
     * Clamps only the axis being dragged to the active slide range. Every other
     * stored axis — and any value already outside the active range — is left
     * untouched, so switching ±100 → ±20 → ±100 is non-destructive.
     */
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
        val limit = rangeLimit(current.range)
        val stored = current.values.getOrElse(index) { 0f }
        // A stored value outside the active drag range must not be pulled down
        // to the clamp by a nudge; the editor disables that button at the edge.
        if (stored < -limit || stored > limit) return current
        return setValue(current, index, stored + delta)
    }

    /**
     * Only the UI range changes. Stored values keep their native ±100 values;
     * the editor clamps the active drag thumb, not the saved preset.
     */
    fun setRange(state: MsebState, range: Int): MsebState = state.normalized().copy(range = range)

    fun setPreamp(state: MsebState, value: Float): MsebState = state.normalized().copy(
        preampDb = value.finiteOr(0f).coerceIn(MIN_PREAMP_DB, MAX_PREAMP_DB),
    )

    fun reset(state: MsebState): MsebState = state.normalized().copy(
        preampDb = 0f,
        values = List(MsebControl.entries.size) { 0f },
    )
}

/** Stored value shown by the slider thumb, clamped to the active slide range. */
fun MsebState.valueInRange(index: Int): Float {
    val limit = MsebReducer.rangeLimit(range)
    return values.getOrElse(index) { 0f }.coerceIn(-limit, limit)
}

/** True when the stored native value sits outside the active slide-range UI clamp. */
fun MsebState.isValueOutsideRange(index: Int): Boolean {
    val limit = MsebReducer.rangeLimit(range)
    val stored = values.getOrElse(index) { 0f }
    return stored < -limit || stored > limit
}

/**
 * Honest clipping warning: any positive preamp adds gain ahead of the DSP
 * processor and can clip; MSEB has no automatic headroom recovery. Null at or
 * below 0 dB.
 */
fun preampHeadroomWarning(preampDb: Float): String? {
    if (!(preampDb > 0f)) return null
    return "Preamp ${formatDb(preampDb)} adds gain ahead of the DSP and can clip. " +
        "Sound character and EQ do not add automatic headroom."
}

fun MsebState.normalized(): MsebState = copy(
    preampDb = preampDb.finiteOr(0f).coerceIn(MsebReducer.MIN_PREAMP_DB, MsebReducer.MAX_PREAMP_DB),
    values = List(MsebControl.entries.size) { index ->
        // Always the native ±100 wire range. The slide range only limits the
        // active drag thumb; it must never narrow a saved preset.
        values.getOrElse(index) { 0f }.finiteOr(0f).coerceIn(MsebReducer.MIN_VALUE, MsebReducer.MAX_VALUE)
    },
)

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

