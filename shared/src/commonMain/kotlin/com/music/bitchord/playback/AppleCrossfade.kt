package com.music.bitchord.playback

import kotlinx.serialization.Serializable
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt
import kotlin.math.truncate

/**
 * Apple Music's crossfade, as Apple Music for Android 7.1 plays it.
 *
 * Read from its `PlayerAudioFadeControl`, which lives inside Apple's own
 * build of ExoPlayer 2.11.2:
 *
 * - The outgoing song fades out on an **exponential** curve (coefficient 10)
 *   and the incoming one fades in on a **logarithmic** curve (coefficient 2).
 *   Neither is equal-power: the old song drops away quickly and the new one
 *   rises quickly, so the middle of a crossfade is quieter than either song.
 * - Both fades are timed on the **outgoing song's clock**. In Manual mode
 *   both last the set length and end exactly when the outgoing song ends,
 *   and the incoming song starts from its beginning that long before.
 * - The player moves on to the incoming song (title, notification) where
 *   the fade-in passes the fade-out, about a third of the way in; in
 *   Automatic mode at the planned crossing point instead.
 * - The crossfade is over once the old song is below [DONE_OUT_LEVEL] and
 *   the new one above [DONE_IN_LEVEL], or the old song has ended.
 * - No crossfade in repeat-one, for videos, into the same item, or into the
 *   next track of the same album disc (albums stay gapless), and none for a
 *   song shorter than twice the length unless Automatic has a plan for it.
 */
object AppleCrossfade {
    /** Apple's slider: 1 to 12 seconds, 6 by default. */
    const val MIN_SECONDS = 1
    const val MAX_SECONDS = 12
    const val DEFAULT_SECONDS = 6

    /** Apple's `LOGARITHMIC` fade-in coefficient. */
    private const val FADE_IN_COEFFICIENT = 2.0

    /** Apple's `EXPONENTIAL` fade-out coefficient. */
    private const val FADE_OUT_COEFFICIENT = 10.0

    /** Below this the outgoing song counts as gone. */
    const val DONE_OUT_LEVEL = 0.05f

    /** Above this the incoming song counts as in. */
    const val DONE_IN_LEVEL = 0.95f

    /**
     * The incoming song's level, [progress] 0 to 1 through its fade-in:
     * `log(c + (1 - c)·x) / log(c)` with `x = 1 - progress` and `c = 2`, which
     * is `log2(1 + progress)`.
     */
    fun fadeInLevel(progress: Float): Float {
        val x = 1.0 - progress.coerceIn(0f, 1f)
        val c = FADE_IN_COEFFICIENT
        return (ln(c + (1.0 - c) * x) / ln(c)).toFloat().coerceIn(0f, 1f)
    }

    /**
     * The outgoing song's level, [progress] 0 to 1 through its fade-out:
     * `(c^x - 1) / (c - 1)` with `x = 1 - progress` and `c = 10`.
     */
    fun fadeOutLevel(progress: Float): Float {
        val x = 1.0 - progress.coerceIn(0f, 1f)
        val c = FADE_OUT_COEFFICIENT
        return ((c.pow(x) - 1.0) / (c - 1.0)).toFloat().coerceIn(0f, 1f)
    }

    /** One fade, on the outgoing song's clock. */
    data class Fade(val startMs: Long, val durationMs: Long) {
        val endMs: Long get() = startMs + durationMs

        /** How far through the fade [positionMs] is, 0 to 1. */
        fun progressAt(positionMs: Double): Float = when {
            positionMs < startMs -> 0f
            durationMs <= 0L -> 1f
            else -> ((positionMs - startMs) / durationMs).toFloat().coerceIn(0f, 1f)
        }
    }

    /**
     * One crossfade, everything on the outgoing song's clock (ms).
     *
     * @property incomingStartMs where the incoming song starts playing, from
     *   its own beginning: Apple's `secondTrackOffset`.
     * @property crossingMs where the player moves on to the incoming song;
     *   null in Manual mode, where that is where the fade-in passes the fade-out.
     */
    data class Plan(
        val incomingStartMs: Long,
        val fadeOut: Fade,
        val fadeIn: Fade,
        val crossingMs: Long?,
        val automatic: Boolean,
    ) {
        fun outLevel(positionMs: Double): Float = fadeOutLevel(fadeOut.progressAt(positionMs))

        fun inLevel(positionMs: Double): Float =
            if (positionMs < fadeIn.startMs) 0f else fadeInLevel(fadeIn.progressAt(positionMs))

        /** Whether the player should be on the incoming song by now. */
        fun crossed(positionMs: Double): Boolean =
            crossingMs?.let { positionMs >= it } ?: (inLevel(positionMs) >= outLevel(positionMs))

        /** Apple's end of a crossfade. */
        fun done(positionMs: Double): Boolean =
            outLevel(positionMs) < DONE_OUT_LEVEL && inLevel(positionMs) > DONE_IN_LEVEL
    }

    /** Where a song sits on its album, from Apple's catalogue. */
    data class AlbumPosition(val albumId: String, val disc: Int, val track: Int)

    /** Apple's `canFadeBetweenPeriods`. */
    fun canCrossfade(
        outgoingIsVideo: Boolean,
        incomingIsVideo: Boolean,
        repeatOne: Boolean,
        sameItem: Boolean,
        outgoingAlbum: AlbumPosition?,
        incomingAlbum: AlbumPosition?,
    ): Boolean = !repeatOne &&
        !outgoingIsVideo &&
        !incomingIsVideo &&
        !sameItem &&
        !isNextOnAlbum(outgoingAlbum, incomingAlbum)

    /** The next track of the same album disc: Apple keeps those gapless. */
    fun isNextOnAlbum(outgoing: AlbumPosition?, incoming: AlbumPosition?): Boolean =
        outgoing != null && incoming != null &&
            outgoing.albumId == incoming.albumId &&
            outgoing.disc == incoming.disc &&
            incoming.track == outgoing.track + 1

    /**
     * Apple's `isMediaPeriodReady`: a song shorter than twice the length is
     * not crossfaded, unless Automatic planned this pair from Apple's analysis.
     */
    fun longEnough(durationMs: Long, fadeMs: Long, composed: Boolean): Boolean =
        composed || durationMs >= 2 * fadeMs

    /** Manual mode: both fades last [fadeMs] and end with the outgoing song. */
    fun manualPlan(outgoingDurationMs: Long, fadeMs: Long): Plan {
        val start = (outgoingDurationMs - fadeMs).coerceAtLeast(0L)
        val fade = Fade(start, outgoingDurationMs - start)
        return Plan(start, fade, fade, crossingMs = null, automatic = false)
    }

    // ---- Automatic: Apple's LevelComposer ------------------------------------
    //
    // Ported from `seamlesscomposer::LevelComposer` in Apple Music for
    // Android's libandroidappmusic.so (Ghidra: musicify_v3/native/composer.c,
    // `_composeInternal` FUN_0069767c, `_alignMarkers` FUN_0069a14c). The
    // constants are Apple's LevelComposerParams defaults from the library.

    /** Apple's loudness curve holds one value per half second, the first at 0.5 s. */
    private const val FRAME_SECONDS = 0.5
    private const val FLT_MIN = 1.17549435e-38
    private const val FLT_MAX = 3.4028234663852886e38

    /** Below this loudness ratio a side still needs its own fade (params +0x08). */
    private const val AREA_RATIO_THRESHOLD = 8.0

    /** The fade a side gets when it does not need one (params +0x0c). */
    private const val EDGE_FADE_SECONDS = 0.1

    /** Marker weights: beats, bars, phrases (params +0x14, +0x18, +0x1c). */
    private const val BEAT_WEIGHT = 0.8
    private const val BAR_WEIGHT = 0.9

    /** How far below the loudest acceptable overlap alignment may go (params +0x20). */
    private const val MIN_OVERLAP_MARGIN_SECONDS = 1.0

    /** Width of the "marker near the crossing" bell (params +0x24). */
    private const val CROSSING_SIGMA_SECONDS = 2.0

    /** How much quieter (summed peak) or gappier an aligned overlap may be (params +0x28, +0x2c). */
    private const val MAX_SUM_TOLERANCE = 0.1
    private const val GAP_TOLERANCE = 0.1

    /** Exponents of the crossing, summed-peak and gap scores (params +0x30, +0x34, +0x38). */
    private const val CROSSING_EXPONENT = 0.2
    private const val MAX_SUM_EXPONENT = 0.2
    private const val GAP_EXPONENT = 0.2

    /** The overlap backs off to the first one reaching this share of the loud peak. */
    private const val PEAK_BACKOFF = 0.95

    /** `(ulong)` wrap of Apple's max-delta when the minimum overlap passes the overlap. */
    private const val WRAPPED_MAX_DELTA = 9.223372036854775807e18

    /**
     * Automatic mode's plan for one pair of songs: Apple's native
     * `LevelComposer`, step for step.
     *
     * 1. Each song's loudness curve is cut to its analysed fade: the end of the
     *    outgoing song (its fade-out, at least as long as the incoming fade-in)
     *    and the start of the incoming one, as power, made monotonic (falling
     *    out, rising in).
     * 2. Every overlap of those two windows is measured: how deep the dip in
     *    the louder-of-both line is, where the new song gets louder, the
     *    loudness ratio either side of that point, and the loudest summed peak.
     * 3. The overlap grows until the summed peak passes the louder song's
     *    level, then backs off to the first overlap reaching 95 % of that.
     * 4. The incoming song may then start up to the overlap's slack later, so
     *    that one of its beats or bars lands on a beat or bar of the outgoing
     *    song near the crossing, scored by distance to the crossing, summed
     *    peak, dip and marker weight.
     * 5. The player moves on at the crossing. A song whose side is still loud
     *    there (ratio under 8) fades over it; otherwise it gets a 0.1 s edge.
     *
     * Without analysis for both songs (fade-out and loudness of the outgoing,
     * fade-in and loudness of the incoming) it is Apple's fallback: the set
     * length ([fallbackMs]) ending with the outgoing song.
     *
     * One difference from Apple's app: its Java layer hands the native code
     * beat times in milliseconds while everything else is in seconds, which
     * makes step 4 line up arbitrary pairs. Beats are given in seconds here,
     * as the composer's own units and logs expect.
     */
    fun automaticPlan(
        lead: AppleAudioAnalysis?,
        follow: AppleAudioAnalysis?,
        leadDurationMs: Long,
        fallbackMs: Long,
        followDurationMs: Long = 0L,
    ): Plan {
        val fallback = fallbackPlan(leadDurationMs, fallbackMs)
        if (lead == null || follow == null) return fallback
        val followSeconds = (followDurationMs.takeIf { it > 0L } ?: follow.durationMs()) / 1_000.0
        return compose(lead, follow, leadDurationMs / 1_000.0, followSeconds) ?: fallback
    }

    /** Apple's `_composeInternal`; null where Apple falls back or throws. */
    private fun compose(
        lead: AppleAudioAnalysis,
        follow: AppleAudioAnalysis,
        leadSeconds: Double,
        followSeconds: Double,
    ): Plan? {
        if (leadSeconds <= 0.0) return null
        val fadeOut = lead.fades?.fadeOut ?: return null
        val fadeIn = follow.fades?.fadeIn ?: return null
        val leadCurve = lead.loudnessCurve?.value.orEmpty().takeIf { it.isNotEmpty() } ?: return null
        val followCurve = follow.loudnessCurve?.value.orEmpty().takeIf { it.isNotEmpty() } ?: return null
        val outBegin = fadeOut.startInMilliseconds / 1_000.0
        val outEnd = fadeOut.endInMilliseconds / 1_000.0
        val inBegin = fadeIn.startInMilliseconds / 1_000.0
        val inEnd = fadeIn.endInMilliseconds / 1_000.0
        if (inEnd > outEnd) return null

        val window = truncate(max(outEnd - outBegin, inEnd - inBegin))
        val (leadDb, leadTimes) = frames(leadCurve, max(0.0, truncate(outEnd - window)), outEnd)
        val (followDb, followTimes) = frames(followCurve, inBegin, min(followSeconds, inBegin + window))
        if (leadDb.isEmpty() || followDb.isEmpty()) return null
        val out = envelope(DoubleArray(leadDb.size) { 10.0.pow(leadDb[it] / 10.0) }, rising = false)
        val into = envelope(DoubleArray(followDb.size) { 10.0.pow(followDb[it] / 10.0) }, rising = true)
        val overlaps = overlaps(out, into) ?: return null
        val n = overlaps.size

        val level = ((out.first() + into.last()) * 0.5).coerceIn(0.0, 1.0)
        val firstLoud = (0 until n).firstOrNull { overlaps.maxSum[it] > level }
        val loudest = when (firstLoud) {
            null -> n
            0 -> n - 1 // Apple's unsigned index wraps, then is capped
            else -> firstLoud - 1
        }.coerceAtMost(n - 1)
        val backedOff = overlaps.maxSum[loudest] * PEAK_BACKOFF
        val overlap = (0 until n).firstOrNull { overlaps.maxSum[it] > backedOff } ?: 0
        var offset = leadTimes.last() - followTimes.first() - FRAME_SECONDS * overlap

        val (delta, score) = alignMarkers(overlaps, overlap, offset, leadTimes.first(), lead, follow)
        if (!(score in 0.0..1.0)) return null
        // As Apple's library has it: twice the frames the delay covers.
        val shortenedBy = 2 * roundHalfAway(delta + delta)
        val aligned = if (shortenedBy <= overlap) overlap - shortenedBy else 0
        offset += delta
        var crossing = leadTimes.first() + overlaps.crossing[aligned] * FRAME_SECONDS

        var outFade = (leadSeconds - EDGE_FADE_SECONDS) to leadSeconds
        var inFade = offset to offset + EDGE_FADE_SECONDS
        if (overlaps.ratioBefore[aligned] < AREA_RATIO_THRESHOLD && offset + followTimes.first() < crossing) {
            inFade = offset + followTimes.first() to crossing
        }
        if (overlaps.ratioAfter[aligned] < AREA_RATIO_THRESHOLD && crossing < leadTimes.last()) {
            outFade = crossing to leadTimes.last()
        }
        // Apple's player (setAutomations) moves an out-of-range crossing; its
        // seconds-for-microseconds slip puts it at the later bound either way.
        if (crossing < inFade.first || crossing > outFade.second) crossing = max(inFade.first, outFade.second)

        fun ms(seconds: Double) = (seconds * 1_000.0).roundToLong()
        val startMs = ms(offset)
        if (startMs <= 0L) return null
        return Plan(
            incomingStartMs = startMs,
            fadeOut = Fade(ms(outFade.first), (ms(outFade.second) - ms(outFade.first)).coerceAtLeast(1L)),
            fadeIn = Fade(ms(inFade.first), (ms(inFade.second) - ms(inFade.first)).coerceAtLeast(1L)),
            crossingMs = ms(crossing),
            automatic = true,
        )
    }

    /** Loudness frames whose time (0.5 s steps from 0.5 s) lies in [from]..[to]. */
    private fun frames(curve: List<Double>, from: Double, to: Double): Pair<DoubleArray, DoubleArray> {
        val keep = curve.indices.filter { (FRAME_SECONDS + FRAME_SECONDS * it).let { t -> t >= from && t <= to } }
        return DoubleArray(keep.size) { curve[keep[it]] } to
            DoubleArray(keep.size) { FRAME_SECONDS + FRAME_SECONDS * keep[it] }
    }

    /** Running peak from the start ([rising]) or from the end, floored at FLT_MIN. */
    internal fun envelope(values: DoubleArray, rising: Boolean): DoubleArray {
        val result = DoubleArray(values.size)
        var peak = FLT_MIN
        val order = if (rising) values.indices else values.indices.reversed()
        for (i in order) {
            peak = max(peak, values[i])
            result[i] = peak
        }
        return result
    }

    /** Apple's per-overlap measurements; index k = k frames of overlap. */
    internal class Overlaps(
        val dip: DoubleArray,
        val crossing: IntArray,
        val ratioBefore: DoubleArray,
        val ratioAfter: DoubleArray,
        val maxSum: DoubleArray,
    ) {
        val size: Int get() = dip.size
    }

    /** FUN_006a3934: every overlap of the falling [out] and rising [into] powers. */
    internal fun overlaps(out: DoubleArray, into: DoubleArray): Overlaps? {
        if (out.any { !(it > 0.0) } || into.any { !(it > 0.0) }) return null
        val n = min(out.size, into.size)
        val dip = DoubleArray(n)
        val crossing = IntArray(n)
        val ratioBefore = DoubleArray(n)
        val ratioAfter = DoubleArray(n)
        val maxSum = DoubleArray(n)
        for (k in 0 until n) {
            val length = out.size + into.size - k
            val x = DoubleArray(length) { if (it < out.size) out[it] else 0.0 }
            val y = DoubleArray(length) { (it - (out.size - k)).let { j -> if (j >= 0) into[j] else 0.0 } }
            val louder = DoubleArray(length) { max(x[it], y[it]) }
            val filled = envelope(louder, rising = louder.first() < louder.last())
            val filledSum = filled.sum()
            dip[k] = (filledSum - louder.sum()) / filledSum
            val c = (0 until length).firstOrNull { x[it] < y[it] } ?: 0
            crossing[k] = c
            val outBefore = (0 until c).sumOf { x[it] }
            val inBefore = (0 until c).sumOf { y[it] }
            ratioBefore[k] = if (inBefore == 0.0) FLT_MAX else outBefore / inBefore
            val outAfter = (c until length).sumOf { x[it] }
            val inAfter = (c until length).sumOf { y[it] }
            ratioAfter[k] = if (outAfter == 0.0) FLT_MAX else inAfter / outAfter
            maxSum[k] = if (k == 0) 0.0 else (out.size - k until out.size).maxOf { sqrt(x[it] * x[it] + y[it] * y[it]) }
        }
        return Overlaps(dip, crossing, ratioBefore, ratioAfter, maxSum)
    }

    /**
     * Apple's `_alignMarkers`: how much later (seconds) the incoming song may
     * start so a marker pair lines up, and that pair's score; (0, 0) for none.
     */
    private fun alignMarkers(
        overlaps: Overlaps,
        overlap: Int,
        offset: Double,
        leadStart: Double,
        lead: AppleAudioAnalysis,
        follow: AppleAudioAnalysis,
    ): Pair<Double, Double> {
        val sumAt = overlaps.maxSum[overlap]
        val dipAt = overlaps.dip[overlap]
        val loudEnough = sumAt * (1.0 - MAX_SUM_TOLERANCE)
        val gapEnough = dipAt * (1.0 + GAP_TOLERANCE)
        val firstOk = (0 until overlaps.size)
            .firstOrNull { loudEnough < overlaps.maxSum[it] || overlaps.dip[it] < gapEnough }
            ?: overlaps.size
        val minOverlap = max(0, firstOk - (MIN_OVERLAP_MARGIN_SECONDS + MIN_OVERLAP_MARGIN_SECONDS).toInt())
        val maxDelta = if (overlap >= minOverlap) (overlap - minOverlap) / 2.0 else WRAPPED_MAX_DELTA

        val leadMarkers = markers(lead).filter { it.first > leadStart }
        val followMarkers = markers(follow)
        var bestDelta = 0.0
        var bestScore = 0.0
        var found = false
        for ((leadAt, leadWeight) in leadMarkers) {
            for ((followAt, followWeight) in followMarkers) {
                val delta = leadAt - (offset + followAt)
                if (!(delta > 0.0 && delta < maxDelta)) continue
                val k = overlap - roundHalfAway(delta + delta)
                if (k < 0) continue // only past Apple's wrapped max-delta, where it reads out of range
                val distance = leadAt - (leadStart + overlaps.crossing[k] * FRAME_SECONDS)
                val near = exp(-(distance * distance) / (CROSSING_SIGMA_SECONDS * CROSSING_SIGMA_SECONDS))
                    .coerceIn(0.0, 1.0)
                val sumDrop = if (overlaps.maxSum[k] != 0.0) sumAt / overlaps.maxSum[k] - 1.0 else 1.0
                val sumScore = (1.0 - sumDrop / MAX_SUM_TOLERANCE).coerceIn(0.0, 1.0)
                val gapRise = if (dipAt != 0.0) overlaps.dip[k] / dipAt - 1.0 else 1.0
                val gapScore = (1.0 - gapRise / GAP_TOLERANCE).coerceIn(0.0, 1.0)
                val score = near.pow(CROSSING_EXPONENT) * (leadWeight * followWeight) *
                    sumScore.pow(MAX_SUM_EXPONENT) * gapScore.pow(GAP_EXPONENT)
                if (!found || score > bestScore) {
                    found = true
                    bestDelta = delta
                    bestScore = score
                }
            }
        }
        return bestDelta to bestScore
    }

    /** Beats then bars, in seconds, with Apple's weights (its app sends no phrases). */
    private fun markers(analysis: AppleAudioAnalysis): List<Pair<Double, Double>> {
        val beats = analysis.beats ?: return emptyList()
        return beats.beatsInMilliseconds.map { it / 1_000.0 to BEAT_WEIGHT } +
            beats.barsInMilliseconds.map { it / 1_000.0 to BAR_WEIGHT }
    }

    /** ARM `fcvtau`: nearest, halves away from zero, never below 0. */
    private fun roundHalfAway(value: Double): Int = if (value > 0.0) floor(value + 0.5).toInt() else 0

    /** Apple's `_fallbackTransition`: the set length, ending with the outgoing song. */
    private fun fallbackPlan(leadDurationMs: Long, fadeMs: Long): Plan =
        manualPlan(leadDurationMs, fadeMs).copy(automatic = true)
}

/**
 * Apple's audio analysis of one catalogue song, as our server passes it on
 * (`analysis/songs?ids=`), plus where the song sits on its album.
 */
@Serializable
data class AppleAudioAnalysis(
    val beats: Beats? = null,
    val fades: Fades? = null,
    val loudnessCurve: Curve? = null,
    val bpm: Bpm? = null,
    val album: Album? = null,
) {
    @Serializable
    data class Beats(
        val beatsInMilliseconds: List<Double> = emptyList(),
        val barsInMilliseconds: List<Double> = emptyList(),
    )

    @Serializable
    data class Span(val startInMilliseconds: Double = 0.0, val endInMilliseconds: Double = 0.0)

    @Serializable
    data class Fades(val fadeIn: Span? = null, val fadeOut: Span? = null)

    /** Loudness in dB, evenly spread over the song (about two values a second). */
    @Serializable
    data class Curve(val value: List<Double> = emptyList())

    @Serializable
    data class Bpm(val main: Double? = null)

    @Serializable
    data class Album(val id: String = "", val disc: Int = 1, val track: Int = 0)

    /** Whether Apple sent anything a transition can be planned from. */
    val hasFeatures: Boolean
        get() = beats?.barsInMilliseconds?.isNotEmpty() == true ||
            loudnessCurve?.value?.isNotEmpty() == true ||
            fades?.fadeOut != null

    val albumPosition: AppleCrossfade.AlbumPosition?
        get() = album?.takeIf { it.id.isNotEmpty() && it.track > 0 }
            ?.let { AppleCrossfade.AlbumPosition(it.id, it.disc, it.track) }

    /** The song's length as far as the analysis knows it, ms; 0 when unknown. */
    internal fun durationMs(): Long =
        listOfNotNull(
            fades?.fadeOut?.endInMilliseconds,
            beats?.beatsInMilliseconds?.lastOrNull(),
            loudnessCurve?.value?.size?.times(500.0),
        ).maxOrNull()?.toLong() ?: 0L
}

/** The server's answer: song id to analysis, null where Apple has none. */
@Serializable
data class AppleAudioAnalysisResponse(val analysis: Map<String, AppleAudioAnalysis?> = emptyMap())
