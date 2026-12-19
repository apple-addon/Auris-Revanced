package com.decent.usbaudio

import org.junit.Assert.assertEquals
import org.junit.Test

class RateChangePlanTest {

    @Test
    fun `default order is SET_CUR then settle, verify, restore alt`() {
        val steps = RateChangePlan.steps(altBeforeSetCur = false, targetAlt = 2, settleDelayMs = 35)
        assertEquals(
            listOf(
                RateChangeStep.SET_CUR,
                RateChangeStep.SETTLE,
                RateChangeStep.VERIFY_LOCK,
                RateChangeStep.RESTORE_ALT,
            ),
            steps,
        )
    }

    @Test
    fun `quirk order drops the alt before SET_CUR`() {
        val steps = RateChangePlan.steps(altBeforeSetCur = true, targetAlt = 2, settleDelayMs = 35)
        assertEquals(
            listOf(
                RateChangeStep.DROP_ALT,
                RateChangeStep.SET_CUR,
                RateChangeStep.SETTLE,
                RateChangeStep.VERIFY_LOCK,
                RateChangeStep.RESTORE_ALT,
            ),
            steps,
        )
        // The alt must come off before the clock write, not after.
        assert(RateChangeStep.DROP_ALT.ordinal < steps.indexOf(RateChangeStep.SET_CUR))
    }

    @Test
    fun `no target alt means no restore step`() {
        val steps = RateChangePlan.steps(altBeforeSetCur = false, targetAlt = 0)
        assertEquals(
            listOf(RateChangeStep.SET_CUR, RateChangeStep.SETTLE, RateChangeStep.VERIFY_LOCK),
            steps,
        )
    }

    @Test
    fun `zero settle delay drops the settle step`() {
        val steps = RateChangePlan.steps(altBeforeSetCur = false, targetAlt = 1, settleDelayMs = 0)
        assert(RateChangeStep.SETTLE !in steps)
    }

    @Test
    fun `default settle delay is 35 ms`() {
        assertEquals(35, DacQuirkProfile.DEFAULT_SETTLE_DELAY_MS)
        assertEquals(35, DacQuirkProfile().settleDelayMs)
        assertEquals(false, DacQuirkProfile().altBeforeSetCur)
    }
}
