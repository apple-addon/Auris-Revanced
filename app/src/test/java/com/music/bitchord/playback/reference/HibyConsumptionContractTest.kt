package com.music.bitchord.playback.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HibyConsumptionContractTest {
    @Test
    fun `zero and errors never substitute written frames`() {
        assertEquals(0L, HibyConsumptionContract.monotonicFrames(0, 0, 48_000))
        assertNull(HibyConsumptionContract.monotonicFrames(-1008, 0, 48_000))
    }

    @Test
    fun `consumption is monotonic and bounded by complete writes`() {
        assertEquals(
            120L,
            HibyConsumptionContract.monotonicFrames(
                nativeResult = 120,
                previousConsumed = 100,
                framesWritten = 200,
            ),
        )
        assertNull(
            HibyConsumptionContract.monotonicFrames(
                nativeResult = 80,
                previousConsumed = 100,
                framesWritten = 200,
            ),
        )
        assertEquals(
            100L,
            HibyConsumptionContract.monotonicFrames(
                nativeResult = 100,
                previousConsumed = 100,
                framesWritten = 200,
            ),
        )
        assertNull(
            HibyConsumptionContract.monotonicFrames(
                nativeResult = 240,
                previousConsumed = 100,
                framesWritten = 200,
            ),
        )
    }

    @Test
    fun `unknown consumption cannot block end of stream`() {
        assertFalse(HibyConsumptionContract.hasPendingData(null, 48_000))
        assertTrue(HibyConsumptionContract.hasPendingData(100, 200))
        assertFalse(HibyConsumptionContract.hasPendingData(200, 200))
    }

    @Test
    fun `previous consumption beyond written is clamped before comparison`() {
        // After a same-format flush resets the write domain, a stale higher
        // previous value must not fabricate or reject valid evidence.
        assertEquals(
            50L,
            HibyConsumptionContract.monotonicFrames(
                nativeResult = 50,
                previousConsumed = 999,
                framesWritten = 50,
            ),
        )
        // A zero reading after real consumption is a regression, not "idle".
        assertNull(
            HibyConsumptionContract.monotonicFrames(
                nativeResult = 0,
                previousConsumed = 10,
                framesWritten = 50,
            ),
        )
    }

    @Test
    fun `a positive monotonic nowConsumed is the only ACTIVE evidence`() {
        // createTrack==0 alone never promotes: zero consumed stays zero.
        assertEquals(0L, HibyConsumptionContract.monotonicFrames(0, 0, 0))
        assertEquals(1L, HibyConsumptionContract.monotonicFrames(1, 0, 48_000))
    }
}
