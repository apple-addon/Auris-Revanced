package com.music.bitchord.ui.reference

import kotlin.math.log10
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/** Immutable UI/persistence snapshot for the Poweramp-style equaliser hub. */
data class PowerampEqState(
    val equEnabled: Boolean = true,
    val toneEnabled: Boolean = true,
    val limiterEnabled: Boolean = false,
    val truePeakLimiterEnabled: Boolean = true,
    val extendedRange: Boolean = false,
    val parametricMode: Boolean = false,
    val preampDb: Float = 0f,
    val bands: List<PowerampEqBand> = PowerampEqDefaults.bands,
    /** Native PAWS tone gains: 0 = neutral, 1 = +100%, matching dsp_bass/treble_gain. */
    val bassGain: Float = 0f,
    val trebleGain: Float = 0f,
    val balance: Float = 0f,
    val stereoWidth: Float = 0f,
    val tempo: Float = 1f,
    val monoEnabled: Boolean = false,
    val volume: Float = 1f,
    val reverb: PowerampReverbState = PowerampReverbState(),
    val compressor: PowerampCompressorState = PowerampCompressorState(),
    /**
     * Parametric channel selector. [PowerampChannelMode.L_PLUS_R] edits [bands] (linked);
     * [PowerampChannelMode.LEFT]/[RIGHT] edit the per-channel overrides, which fall back
     * to [bands] while they are null.
     */
    val channelMode: PowerampChannelMode = PowerampChannelMode.L_PLUS_R,
    val leftBands: List<PowerampEqBand>? = null,
    val rightBands: List<PowerampEqBand>? = null,
)

/** L+R edits the linked band list; L and R edit their own channel band list. */
enum class PowerampChannelMode(val label: String) {
    L_PLUS_R("L+R"),
    LEFT("L"),
    RIGHT("R"),
}

/** Parametric filter shape per band, matching the wire type order 0..6. */
enum class PowerampFilterShape(val label: String) {
    PEAK("Peak"),
    LOW_SHELF("Low shelf"),
    HIGH_SHELF("High shelf"),
    LOW_PASS("Low pass"),
    HIGH_PASS("High pass"),
    NOTCH("Notch"),
    BAND_PASS("Band pass"),
}

data class PowerampEqBand(
    val frequencyHz: Float,
    val gainDb: Float = 0f,
    val q: Float = 1f,
    val enabled: Boolean = true,
    val shape: PowerampFilterShape = PowerampFilterShape.PEAK,
    /** The card's own colour as 0xFFRRGGBB; 0 takes the next one of the built-in row. */
    val colour: Int = 0,
    /** A locked band keeps its values until it is unlocked. */
    val locked: Boolean = false,
)

data class PowerampCompressorState(
    val enabled: Boolean = false,
    val thresholdDb: Float = -18f,
    val ratio: Float = 4f,
    val attackMs: Float = 10f,
    val releaseMs: Float = 120f,
    val kneeDb: Float = 6f,
    val makeupDb: Float = 0f,
)

data class PowerampReverbState(
    val enabled: Boolean = false,
    val damp: Float = 0f,
    val filter: Float = 0f,
    val fade: Float = 0f,
    val preDelay: Float = 0f,
    val preDelayMix: Float = 0f,
    val size: Float = 0f,
    val mix: Float = 0f,
)

/**
 * One reverb knob. [parameterId] is the original XML parameter id
 * (Size=1, Filter=2, Fade=3, PreDelay=4, Mix=5, PreDelayMix=6, Damp=7); the enum declaration
 * order is the visual knob order with ids exactly `[7, 2, 3, 4, 6, 1, 5]`.
 */
enum class PowerampReverbKnob(val parameterId: Int, val label: String) {
    DAMP(7, "Damp"),
    FILTER(2, "Filter"),
    FADE(3, "Fade"),
    PRE_DELAY(4, "Pre-Delay"),
    PRE_DELAY_MIX(6, "Pre-Delay Mix"),
    SIZE(1, "Size"),
    MIX(5, "Mix"),
    ;

    companion object {
        /** Visual order of the seven knobs, ids [7, 2, 3, 4, 6, 1, 5]. */
        val VISUAL_ORDER: List<PowerampReverbKnob> = entries

        val VISUAL_ORDER_IDS: List<Int> = entries.map { it.parameterId }
    }
}

fun PowerampReverbState.knobValue(knob: PowerampReverbKnob): Float = when (knob) {
    PowerampReverbKnob.DAMP -> damp
    PowerampReverbKnob.FILTER -> filter
    PowerampReverbKnob.FADE -> fade
    PowerampReverbKnob.PRE_DELAY -> preDelay
    PowerampReverbKnob.PRE_DELAY_MIX -> preDelayMix
    PowerampReverbKnob.SIZE -> size
    PowerampReverbKnob.MIX -> mix
}

fun PowerampReverbState.withKnob(knob: PowerampReverbKnob, value: Float): PowerampReverbState {
    val v = value.unitOr(0f)
    return when (knob) {
        PowerampReverbKnob.DAMP -> copy(damp = v)
        PowerampReverbKnob.FILTER -> copy(filter = v)
        PowerampReverbKnob.FADE -> copy(fade = v)
        PowerampReverbKnob.PRE_DELAY -> copy(preDelay = v)
        PowerampReverbKnob.PRE_DELAY_MIX -> copy(preDelayMix = v)
        PowerampReverbKnob.SIZE -> copy(size = v)
        PowerampReverbKnob.MIX -> copy(mix = v)
    }
}

/**
 * One exact reverb built-in from `docs/native_audit/discovered_contracts.json`
 * (`paws.reverb.builtIns`). [valuesByParameterId] is indexed by parameter id - 1,
 * i.e. index 0 = id 1 (Size) ... index 6 = id 7 (Damp).
 */
data class PowerampReverbBuiltIn(
    val id: Int,
    val name: String,
    val valuesByParameterId: FloatArray,
) {
    init {
        require(valuesByParameterId.size == 7) { "PAWS reverb built-in needs seven values" }
    }

    fun toState(): PowerampReverbState = PowerampReverbState(
        enabled = true,
        size = valuesByParameterId[0],
        filter = valuesByParameterId[1],
        fade = valuesByParameterId[2],
        preDelay = valuesByParameterId[3],
        mix = valuesByParameterId[4],
        preDelayMix = valuesByParameterId[5],
        damp = valuesByParameterId[6],
    )

    override fun equals(other: Any?): Boolean =
        other is PowerampReverbBuiltIn && other.id == id && other.name == name &&
            other.valuesByParameterId.contentEquals(valuesByParameterId)

    override fun hashCode(): Int = id * 31 + name.hashCode()
}

/** The exact eight reverb built-ins recovered from the packaged PAWS host. */
object PowerampReverbBuiltIns {
    val ALL: List<PowerampReverbBuiltIn> = listOf(
        PowerampReverbBuiltIn(1000, "Auditorium", floatArrayOf(
            0.99273175f, 0.6207867f, 0.8282098f, 0.44543958f, 0.3755351f, 0.7394479f, 0.8401153f,
        )),
        PowerampReverbBuiltIn(999, "Great Hall", floatArrayOf(
            0.02965866f, 0.109779954f, 1.0f, 0.03626263f, 0.47f, 0.43655583f, 0.98939615f,
        )),
        PowerampReverbBuiltIn(998, "Small Room", floatArrayOf(
            0.0f, 0.6970213f, 0.81444156f, 0.0f, 0.5f, 0.0f, 0.89834315f,
        )),
        PowerampReverbBuiltIn(997, "Echo", floatArrayOf(
            0.51898223f, 0.7093144f, 0.0f, 0.94572f, 0.44f, 0.5255431f, 0.2586396f,
        )),
        PowerampReverbBuiltIn(996, "Light Reverb", floatArrayOf(
            0.0f, 1.0f, 1.0f, 0.0f, 0.32f, 0.62293524f, 0.5294075f,
        )),
        PowerampReverbBuiltIn(995, "Scene", floatArrayOf(
            0.7267943f, 0.905343f, 0.27195704f, 0.54128265f, 0.37f, 0.5830082f, 0.36289334f,
        )),
        PowerampReverbBuiltIn(994, "Stadium", floatArrayOf(
            0.6020329f, 0.801616f, 0.3168983f, 0.25056827f, 0.3750593f, 0.34842435f, 0.44140986f,
        )),
        PowerampReverbBuiltIn(993, "Studio", floatArrayOf(
            0.24476308f, 0.7045222f, 0.5030038f, 0.12124112f, 0.45f, 0.42505726f, 0.41231552f,
        )),
    )

    fun byId(id: Int): PowerampReverbBuiltIn? = ALL.firstOrNull { it.id == id }

    fun byName(name: String): PowerampReverbBuiltIn? = ALL.firstOrNull { it.name.equals(name, ignoreCase = true) }
}

enum class PowerampEqPage(val label: String) {
    EQUALIZER("Equalizer"),
    MSEB("Sound character"),
    PLAYBACK("Balance & Tempo"),
    REVERB("Reverb"),
}

enum class PowerampPresetFilter(val label: String) {
    USER("User"),
    BUILT_IN("Built-in"),
    AUTO_EQ("AutoEq"),
    GRAPHIC("Graphic"),
    PARAMETRIC("Parametric"),
    ASSIGNED("Assigned"),
    DEVICE("Device"),
    RESET("Reset"),
}

/** All transient hub state is hoisted too, so recreation never resets a page or search. */
data class PowerampEqUiState(
    val page: PowerampEqPage = PowerampEqPage.EQUALIZER,
    val selectedBand: Int = 0,
    val presetsVisible: Boolean = false,
    val presetQuery: String = "",
    val presetFilter: PowerampPresetFilter = PowerampPresetFilter.USER,
    val contextPresetId: String? = null,
    /** Band opened in the full-window parametric band editor dialog, null when closed. */
    val bandEditorIndex: Int? = null,
)

object PowerampEqDefaults {
    /** Default band count. Kept for the settings snapshot codec, which takes this many bands. */
    const val BAND_COUNT = 10
    /** Graphic/parametric band count is selectable in [MIN_BAND_COUNT]..[MAX_BAND_COUNT]. */
    const val MIN_BAND_COUNT = 5
    /** A parametric EQ is as long as the listener makes it. */
    const val MIN_PARAMETRIC_BANDS = 1
    const val MAX_BAND_COUNT = 64
    /** Poweramp's graphic range: its preset values are fractions of 15 dB. */
    const val MIN_DB = -15f
    const val MAX_DB = 15f
    const val MIN_PREAMP_DB = -24f
    const val MAX_PREAMP_DB = 24f
    const val MIN_FREQUENCY_HZ = 20f
    const val MAX_FREQUENCY_HZ = 20_000f
    const val MIN_Q = 0.10f
    const val MAX_Q = 12f

    val frequenciesHz: List<Float> = listOf(
        31f, 62f, 125f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 16_000f,
    )

    val bands: List<PowerampEqBand> = frequenciesHz.map { PowerampEqBand(it) }

    /** Log-spaced center frequency for band [index] of [count] bands across 20 Hz..20 kHz. */
    fun bandFrequency(index: Int, count: Int): Float {
        val n = count.coerceIn(MIN_BAND_COUNT, MAX_BAND_COUNT)
        if (n <= 1) return MIN_FREQUENCY_HZ
        val fraction = index.coerceIn(0, n - 1).toFloat() / (n - 1)
        return (MIN_FREQUENCY_HZ * (MAX_FREQUENCY_HZ / MIN_FREQUENCY_HZ).pow(fraction))
            .coerceIn(MIN_FREQUENCY_HZ, MAX_FREQUENCY_HZ)
    }

    /** Fresh neutral band list of [count] bands (5..32), log-spaced across the full range. */
    fun bandsOf(count: Int): List<PowerampEqBand> {
        val n = count.coerceIn(MIN_BAND_COUNT, MAX_BAND_COUNT)
        return List(n) { PowerampEqBand(bandFrequency(it, n)) }
    }

    /**
     * Frequencies for a preset's stored gain points: the classic 10-band table for ten
     * points, otherwise the same logarithmic ISO grid used by the band editor.
     */
    fun previewFrequencies(count: Int): List<Float> = when {
        count == frequenciesHz.size -> frequenciesHz
        count in MIN_BAND_COUNT..MAX_BAND_COUNT -> List(count) { bandFrequency(it, count) }
        else -> emptyList()
    }

    /**
     * Peak Q matching the log spacing of [count] bands, so a gain-point thumbnail is a
     * real composite peaking response rather than a straight polyline.
     */
    fun previewQ(count: Int): Float {
        if (count <= 1) return 1f
        val octavesPerBand = (ln(MAX_FREQUENCY_HZ / MIN_FREQUENCY_HZ) / ln(2f)) / (count - 1)
        val bandwidth = 2f.pow(octavesPerBand)
        val q = sqrt(bandwidth) / (bandwidth - 1f)
        return q.finiteOr(1f).coerceIn(MIN_Q, MAX_Q)
    }

    /** Builds the peaking preview bands behind a preset's stored gain points. */
    fun previewBands(gainsDb: List<Float>): List<PowerampEqBand> {
        val frequencies = previewFrequencies(gainsDb.size)
        if (frequencies.size != gainsDb.size) return emptyList()
        val q = previewQ(gainsDb.size)
        return gainsDb.mapIndexed { index, gain ->
            PowerampEqBand(frequencyHz = frequencies[index], gainDb = gain, q = q)
        }
    }
}

/** Preset identity after Reset: metadata says Flat and no user preset remains selected. */
object PowerampPresetIdentity {
    const val FLAT_ID = "flat"
    const val FLAT_NAME = "Flat"
}

/**
 * How the engine mode treats the hub's controls. The UI must never claim "Live" when the
 * values are only persisted; UNIFIED_MASTER topologies with PAWS in the graph are live.
 */
enum class PowerampProcessingState(val label: String, val live: Boolean) {
    LIVE("Live", true),
    ARMED("Armed", false),
    SAVED_ONLY("Saved only", false),
    UNAVAILABLE("Saved only", false),
}

fun PowerampEqState.normalized(): PowerampEqState = copy(
    bands = bands.keptOrResized(parametricMode).map {
        it.normalized(if (extendedRange) 50f else PowerampEqDefaults.MAX_DB)
    },
    preampDb = preampDb.finiteOr(0f).coerceIn(PowerampEqDefaults.MIN_PREAMP_DB, PowerampEqDefaults.MAX_PREAMP_DB),
    bassGain = bassGain.finiteOr(0f).coerceIn(0f, 1f),
    trebleGain = trebleGain.finiteOr(0f).coerceIn(0f, 1f),
    balance = balance.finiteOr(0f).coerceIn(-1f, 1f),
    stereoWidth = stereoWidth.finiteOr(0f).coerceIn(0f, 1f),
    tempo = tempo.finiteOr(1f).coerceIn(0.5f, 3f),
    volume = volume.finiteOr(1f).coerceIn(0f, 1f),
    reverb = reverb.normalized(),
    compressor = compressor.normalized(),
    leftBands = leftBands?.let { list ->
        list.keptOrResized(parametricMode).map {
            it.normalized(if (extendedRange) 50f else PowerampEqDefaults.MAX_DB)
        }
    },
    rightBands = rightBands?.let { list ->
        list.keptOrResized(parametricMode).map {
            it.normalized(if (extendedRange) 50f else PowerampEqDefaults.MAX_DB)
        }
    },
)

/**
 * Resizes the band list into the 5..64 contract.
 *
 * A same-size call only normalizes values, preserving user-edited parametric centers.
 * A real resize regenerates [count] logarithmically spaced ISO centers across
 * 20 Hz..20 kHz and interpolates the existing gain curve onto them; Q/shape/enable come
 * from the nearer old band. It never pads a short list with repeated 20 kHz bands.
 */
fun List<PowerampEqBand>.resizedTo(count: Int): List<PowerampEqBand> {
    val target = count.coerceIn(PowerampEqDefaults.MIN_BAND_COUNT, PowerampEqDefaults.MAX_BAND_COUNT)
    if (size == target) return map { it.normalized() }
    val source = map { it.normalized() }.sortedBy { it.frequencyHz }
    if (source.isEmpty()) return PowerampEqDefaults.bandsOf(target)
    return List(target) { index ->
        interpolateBandAt(source, PowerampEqDefaults.bandFrequency(index, target))
    }
}

/**
 * A list that only needs its values checked. Two or three parametric bands are
 * a whole EQ: spreading them over five regenerated centres made another one.
 */
private fun List<PowerampEqBand>.keptOrResized(parametric: Boolean): List<PowerampEqBand> =
    if (parametric && size in PowerampEqDefaults.MIN_PARAMETRIC_BANDS until PowerampEqDefaults.MIN_BAND_COUNT) {
        map { it.normalized() }
    } else {
        resizedTo(size)
    }

/** Interpolates the gain curve of [source] (sorted by frequency) at [frequencyHz]. */
private fun interpolateBandAt(
    source: List<PowerampEqBand>,
    frequencyHz: Float,
): PowerampEqBand {
    val exact = source.firstOrNull { abs(it.frequencyHz - frequencyHz) < 0.5f }
    if (exact != null) return exact.copy(frequencyHz = frequencyHz).normalized()
    val lower = source.lastOrNull { it.frequencyHz < frequencyHz }
    val upper = source.firstOrNull { it.frequencyHz > frequencyHz }
    if (lower == null) return upper!!.copy(frequencyHz = frequencyHz).normalized()
    if (upper == null) return lower.copy(frequencyHz = frequencyHz).normalized()
    val span = ln(upper.frequencyHz / lower.frequencyHz)
    val fraction = if (span <= 0f) 0f else
        (ln(frequencyHz / lower.frequencyHz) / span).coerceIn(0f, 1f)
    val nearest = if (fraction <= 0.5f) lower else upper
    return nearest.copy(
        frequencyHz = frequencyHz,
        gainDb = lower.gainDb + (upper.gainDb - lower.gainDb) * fraction,
    ).normalized()
}

/** The band list a channel editor shows: linked [PowerampEqState.bands] or the channel override. */
fun PowerampEqState.effectiveBands(channel: PowerampChannelMode = channelMode): List<PowerampEqBand> =
    when (channel) {
        PowerampChannelMode.L_PLUS_R -> bands
        PowerampChannelMode.LEFT -> leftBands ?: bands
        PowerampChannelMode.RIGHT -> rightBands ?: bands
    }

fun PowerampEqBand.normalized(maxGainDb: Float = PowerampEqDefaults.MAX_DB): PowerampEqBand = copy(
    frequencyHz = frequencyHz.finiteOr(1_000f).coerceIn(
        PowerampEqDefaults.MIN_FREQUENCY_HZ,
        PowerampEqDefaults.MAX_FREQUENCY_HZ,
    ),
    gainDb = gainDb.finiteOr(0f).coerceIn(-maxGainDb, maxGainDb),
    q = q.finiteOr(1f).coerceIn(PowerampEqDefaults.MIN_Q, PowerampEqDefaults.MAX_Q),
)

fun PowerampCompressorState.normalized(): PowerampCompressorState = copy(
    thresholdDb = thresholdDb.finiteOr(-18f).coerceIn(-60f, 0f),
    ratio = ratio.finiteOr(4f).coerceIn(1f, 20f),
    attackMs = attackMs.finiteOr(10f).coerceIn(0.1f, 200f),
    releaseMs = releaseMs.finiteOr(120f).coerceIn(10f, 1000f),
    kneeDb = kneeDb.finiteOr(6f).coerceIn(0f, 24f),
    makeupDb = makeupDb.finiteOr(0f).coerceIn(0f, 24f),
)

fun PowerampReverbState.normalized(): PowerampReverbState = copy(
    damp = damp.unitOr(0f),
    filter = filter.unitOr(0f),
    fade = fade.unitOr(0f),
    preDelay = preDelay.unitOr(0f),
    preDelayMix = preDelayMix.unitOr(0f),
    size = size.unitOr(0f),
    mix = mix.unitOr(0f),
)

fun PowerampEqUiState.normalized(): PowerampEqUiState = copy(
    selectedBand = selectedBand.coerceIn(0, PowerampEqDefaults.MAX_BAND_COUNT - 1),
    bandEditorIndex = bandEditorIndex?.coerceIn(0, PowerampEqDefaults.MAX_BAND_COUNT - 1),
)

fun PowerampEqUiState.resetPresetFilters(): PowerampEqUiState = copy(
    presetQuery = "",
    presetFilter = PowerampPresetFilter.USER,
    contextPresetId = null,
)

/** Log-scale fraction of [frequencyHz] within 20 Hz..20 kHz, for the parametric frequency slider. */
fun powerampFrequencyToFraction(frequencyHz: Float): Float {
    val frequency = frequencyHz.finiteOr(PowerampEqDefaults.MIN_FREQUENCY_HZ).coerceIn(
        PowerampEqDefaults.MIN_FREQUENCY_HZ,
        PowerampEqDefaults.MAX_FREQUENCY_HZ,
    )
    return ((ln(frequency) - ln(PowerampEqDefaults.MIN_FREQUENCY_HZ)) /
        (ln(PowerampEqDefaults.MAX_FREQUENCY_HZ) - ln(PowerampEqDefaults.MIN_FREQUENCY_HZ))).coerceIn(0f, 1f)
}

/** Inverse of [powerampFrequencyToFraction]. */
fun powerampFractionToFrequency(fraction: Float): Float {
    val f = fraction.finiteOr(0f).coerceIn(0f, 1f)
    if (f == 0f) return PowerampEqDefaults.MIN_FREQUENCY_HZ
    if (f == 1f) return PowerampEqDefaults.MAX_FREQUENCY_HZ
    return (PowerampEqDefaults.MIN_FREQUENCY_HZ *
        (PowerampEqDefaults.MAX_FREQUENCY_HZ / PowerampEqDefaults.MIN_FREQUENCY_HZ).pow(f))
        .coerceIn(PowerampEqDefaults.MIN_FREQUENCY_HZ, PowerampEqDefaults.MAX_FREQUENCY_HZ)
}

internal fun Float.finiteOr(fallback: Float): Float = if (isFinite()) this else fallback

internal fun Float.unitOr(fallback: Float): Float = finiteOr(fallback).coerceIn(0f, 1f)


/**
 * Poweramp's graphic-equalizer band layout, from its code (class iq):
 *
 * - range by band count: < 10 bands 60 Hz..14 kHz; 10-11: 31 Hz..16 kHz;
 *   12-14: 29.5 Hz..16 kHz; 15-23: 25 Hz..16 kHz; 24-30: 25 Hz..20 kHz;
 *   31-32: 15.874 Hz..20 kHz; Custom Bands use First/Last Frequency instead
 *   (first clamped 5..400 Hz, last 10..24 kHz);
 * - centre i = round(10^(log f1 + (log f2 - log f1) * i / (n - 1)));
 * - Q of every band = 1.084095 + (3.33 - 1.084095) * (n - 5) / 27, so
 *   10 bands are Q 1.5 and 32 bands Q 3.33 (narrower as they get denser).
 */
object PawsGraphicBands {
    const val MIN_COUNT = 5
    const val MAX_COUNT = 32

    fun q(count: Int): Float {
        val n = count.coerceIn(MIN_COUNT, MAX_COUNT)
        return 1.084095f + (3.33f - 1.084095f) * ((n - 5).toFloat() / 27f)
    }

    fun range(count: Int, customFirstHz: Int = 0, customLastHz: Int = 0): Pair<Float, Float> {
        val n = count.coerceIn(MIN_COUNT, MAX_COUNT)
        if (customFirstHz > 0 && customLastHz > 0) {
            return customFirstHz.coerceIn(5, 400).toFloat() to customLastHz.coerceIn(10_000, 24_000).toFloat()
        }
        return when {
            n < 10 -> 60f to 14_000f
            n < 12 -> 31f to 16_000f
            n < 15 -> 29.5f to 16_000f
            n < 24 -> 25f to 16_000f
            n < 31 -> 25f to 20_000f
            else -> 15.87401f to 20_000f
        }
    }

    fun frequencies(count: Int, customFirstHz: Int = 0, customLastHz: Int = 0): List<Float> {
        val n = count.coerceIn(MIN_COUNT, MAX_COUNT)
        val (f1, f2) = range(n, customFirstHz, customLastHz)
        val l1 = log10(f1)
        val l2 = log10(f2)
        return List(n) { i -> Math.round(10.0.pow((l1 + (l2 - l1) * i / (n - 1)).toDouble())).toFloat() }
    }

    /**
     * [bands] on Poweramp's layout for [count] bands: the same centres, all
     * peaking at the layout's Q. Gains carry over (interpolated on a log
     * frequency axis when the layout changes); enabled flags are kept.
     */
    fun conform(
        bands: List<PowerampEqBand>,
        count: Int,
        customFirstHz: Int = 0,
        customLastHz: Int = 0,
    ): List<PowerampEqBand> {
        val freqs = frequencies(count, customFirstHz, customLastHz)
        val q = q(count)
        val source = bands.map { it.normalized() }.sortedBy { it.frequencyHz }
        val sameLayout = source.size == freqs.size
        return freqs.mapIndexed { i, f ->
            val gain = when {
                source.isEmpty() -> 0f
                sameLayout -> source[i].gainDb
                else -> gainAt(source, f)
            }
            val enabled = if (sameLayout) source[i].enabled else true
            PowerampEqBand(f, gain, q, enabled, PowerampFilterShape.PEAK).normalized()
        }
    }

    private fun gainAt(source: List<PowerampEqBand>, f: Float): Float {
        val lower = source.lastOrNull { it.frequencyHz <= f }
        val upper = source.firstOrNull { it.frequencyHz >= f }
        if (lower == null) return upper!!.gainDb
        if (upper == null) return lower.gainDb
        if (upper.frequencyHz <= lower.frequencyHz) return lower.gainDb
        val t = (ln(f / lower.frequencyHz) / ln(upper.frequencyHz / lower.frequencyHz)).coerceIn(0f, 1f)
        return lower.gainDb + (upper.gainDb - lower.gainDb) * t
    }
}
