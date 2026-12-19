package com.decent.usbaudio

/**
 * One ordered step of a UAC2 sample-rate / alt-setting change.
 */
enum class RateChangeStep {
    /** setInterface(alt=0): zero-bandwidth before touching the clock. */
    DROP_ALT,

    /** UAC2 SET_CUR SAM_FREQ_CONTROL on the chosen Clock Source. */
    SET_CUR,

    /** Wait out the DAC PLL/reconfiguration settle delay (default 35 ms). */
    SETTLE,

    /** GET_CUR readback + CLOCK_VALID: the lock must actually hold. */
    VERIFY_LOCK,

    /** setInterface(targetAlt): re-arm the streaming format. */
    RESTORE_ALT,
}

/**
 * Sample-rate change ordering, including the "alt before SET_CUR" quirk.
 *
 * Standard UAC2 order is SET_CUR then alt. Some DACs refuse (or silently
 * mis-apply) SET_CUR while a streaming alt is active, so the quirk profile
 * [DacQuirkProfile.altBeforeSetCur] flips the order to drop the alt to 0
 * first. Pure function — unit-tested without a device.
 */
object RateChangePlan {
    fun steps(altBeforeSetCur: Boolean, targetAlt: Int, settleDelayMs: Int = DacQuirkProfile.DEFAULT_SETTLE_DELAY_MS): List<RateChangeStep> = buildList {
        if (altBeforeSetCur) add(RateChangeStep.DROP_ALT)
        add(RateChangeStep.SET_CUR)
        if (settleDelayMs > 0) add(RateChangeStep.SETTLE)
        add(RateChangeStep.VERIFY_LOCK)
        if (targetAlt > 0) add(RateChangeStep.RESTORE_ALT)
    }
}
