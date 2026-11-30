package com.music.bitchord.playback.reference

import com.music.bitchord.playback.reference.paws.PawsPcmConvert
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow

/**
 * Phase 4.5 S32_LE cascade headroom math.
 *
 * The cascade transport is S32_LE between the PAWS tap and
 * `OtHiByTrackUtils.write` (sampleBits=32, formatType=1). Float32 stays
 * fail-closed for HiBy, so the PAWS side may quantize Float32 to S32 only
 * after a one-way `<= 0 dB` headroom AND a limiter proof `peak <= 1.0f`
 * (docs/native_audit/discovered_contracts.json bindingUpdates.cascadeTransport).
 *
 * "One-way" means the headroom is only ever attenuation: a positive preamp
 * request is clamped to 0 dB, never boosted, so the quantize can never clip.
 */
object CascadeHeadroomCalculator {
    /** One-way ceiling: headroom may only attenuate. */
    const val MAX_HEADROOM_DB = 0f

    /** Limiter proof ceiling for the Float32 -> S32 quantize. */
    const val LIMITER_PROOF_PEAK_MAX = 1.0f

    /**
     * The headroom actually applied for [requestedPreampDb]: one-way, so any
     * positive (boosting) request collapses to 0 dB. NaN is treated as 0 dB.
     */
    fun oneWayHeadroomDb(requestedPreampDb: Float): Float =
        if (requestedPreampDb.isNaN()) MAX_HEADROOM_DB
        else requestedPreampDb.coerceAtMost(MAX_HEADROOM_DB)

    /** Linear gain of [headroomDb]; always `<= 1f` because the headroom is one-way. */
    fun headroomLinear(headroomDb: Float): Float =
        10f.pow(oneWayHeadroomDb(headroomDb) / 20f).coerceAtMost(1f)

    /** Limiter proof: the largest absolute sample magnitude in the window. */
    fun limiterProofPeak(samples: FloatArray, offset: Int = 0, count: Int = samples.size - offset): Float {
        var peak = 0f
        val end = (offset + count).coerceIn(0, samples.size)
        val start = offset.coerceIn(0, end)
        for (i in start until end) {
            val magnitude = abs(samples[i])
            if (magnitude > peak) peak = magnitude
        }
        return peak
    }

    /** Verdict for quantizing one Float32 window to S32_LE on the cascade. */
    data class QuantizeDecision(
        val allowed: Boolean,
        val headroomDb: Float,
        val peak: Float,
        val reason: String?,
    ) {
        val headroomLinear: Float get() = headroomLinear(headroomDb)
    }

    /**
     * Decides whether [samples] may be quantized Float32 -> S32_LE right now.
     *
     * The proof peak is measured AFTER the one-way headroom gain, which is
     * the level the samples would actually be written at: allowed only when
     * `headroomDb <= 0` (always true by construction) and `peak <= 1.0f`.
     */
    fun decideFloat32ToS32(
        requestedPreampDb: Float,
        samples: FloatArray,
        offset: Int = 0,
        count: Int = samples.size - offset,
    ): QuantizeDecision {
        val headroomDb = oneWayHeadroomDb(requestedPreampDb)
        val peak = limiterProofPeak(samples, offset, count) * headroomLinear(headroomDb)
        return if (peak <= LIMITER_PROOF_PEAK_MAX) {
            QuantizeDecision(allowed = true, headroomDb = headroomDb, peak = peak, reason = null)
        } else {
            QuantizeDecision(
                allowed = false,
                headroomDb = headroomDb,
                peak = peak,
                reason = "limiter proof peak=$peak exceeds $LIMITER_PROOF_PEAK_MAX " +
                    "after one-way headroom ${headroomDb}dB; Float32 stays fail-closed for HiBy",
            )
        }
    }

    /**
     * Quantizes [count] Float32 samples to little-endian S32_LE in [dst].
     *
     * Only call when [decideFloat32ToS32] returned [QuantizeDecision.allowed]:
     * saturation-preserving via [PawsPcmConvert.floatToS32], never a float
     * wire format — HiBy's official float formatType is
     * UNRESOLVED_NO_OFFICIAL_FLOAT_CALL_SITE.
     */
    fun quantizeFloat32ToS32(src: FloatArray, offset: Int, count: Int, dst: ByteBuffer) {
        val end = (offset + count).coerceIn(0, src.size)
        val start = offset.coerceIn(0, end)
        dst.order(ByteOrder.LITTLE_ENDIAN)
        for (i in start until end) {
            dst.putInt(PawsPcmConvert.floatToS32(src[i]))
        }
    }
}
