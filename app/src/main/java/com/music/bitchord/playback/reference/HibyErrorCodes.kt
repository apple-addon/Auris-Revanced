package com.music.bitchord.playback.reference

/**
 * OtHiByTrackUtils result-code interpretation.
 *
 * Only values the static audit actually verified are named here
 * (docs/native_audit/discovered_contracts.json, `hiby.createTrackFormats`).
 * Every other negative result keeps its raw code and is described as an
 * unmapped native error — no vendor code is invented.
 */
object HibyErrorCodes {
    /** Writer-side sentinel (not a native code): no track is configured for this owner. */
    const val NO_TRACK_FOR_OWNER = Int.MIN_VALUE

    /**
     * createTrack()==0 is NOT success (`returnZeroMeansSuccess: false`); success
     * evidence must come from backend creation, positive whole-frame write
     * progress and a monotonic nowConsumed.
     */
    const val ZERO_IS_NOT_SUCCESS = 0

    fun isFailure(result: Int): Boolean = result < 0

    /** Human-readable mapping used in stream status details and failure messages. */
    fun describe(result: Int): String = when {
        result == NO_TRACK_FOR_OWNER ->
            "no HiBy track configured for this owner"
        result == ZERO_IS_NOT_SUCCESS ->
            "zero is not success (returnZeroMeansSuccess=false): no verifiable backend creation yet"
        result < 0 ->
            "OtHiByTrackUtils native error $result (unmapped code, see docs/native_audit/discovered_contracts.json)"
        else ->
            "$result bytes remain unconsumed"
    }
}
