package com.music.bitchord.playback.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class CascadeHeadroomCalculatorTest {

    @Test
    fun `headroom is one-way and never boosts`() {
        assertEquals(0f, CascadeHeadroomCalculator.oneWayHeadroomDb(6f))
        assertEquals(0f, CascadeHeadroomCalculator.oneWayHeadroomDb(0f))
        assertEquals(-3f, CascadeHeadroomCalculator.oneWayHeadroomDb(-3f))
        assertEquals(0f, CascadeHeadroomCalculator.oneWayHeadroomDb(Float.NaN))
        assertTrue(CascadeHeadroomCalculator.headroomLinear(12f) <= 1f)
        assertTrue(CascadeHeadroomCalculator.headroomLinear(-6f) < 1f)
    }

    @Test
    fun `limiter proof peak is the largest absolute sample after headroom`() {
        val samples = floatArrayOf(0.1f, -0.5f, 0.25f, 2.0f)
        assertEquals(2.0f, CascadeHeadroomCalculator.limiterProofPeak(samples), 1e-6f)
        val decision = CascadeHeadroomCalculator.decideFloat32ToS32(0f, samples)
        assertFalse(decision.allowed)
        assertEquals(2.0f, decision.peak, 1e-6f)
        assertTrue(decision.reason.orEmpty().contains("1.0"))
    }

    @Test
    fun `quantize is allowed only with one-way headroom and peak at or below 1_0`() {
        val ok = floatArrayOf(0.5f, -0.5f, 1.0f)
        val allowed = CascadeHeadroomCalculator.decideFloat32ToS32(6f, ok) // +6dB clamps to 0dB
        assertTrue(allowed.allowed)
        assertEquals(0f, allowed.headroomDb)
        assertEquals(1.0f, allowed.peak, 1e-6f)
        assertNull(allowed.reason)

        // A positive preamp can never push the proof over 1.0: one-way clamp.
        val boosted = CascadeHeadroomCalculator.decideFloat32ToS32(12f, floatArrayOf(0.9f))
        assertTrue(boosted.allowed)
        assertTrue(boosted.peak <= 1.0f)

        // Attenuating headroom brings an over-1.0 peak back under the proof.
        val attenuated = CascadeHeadroomCalculator.decideFloat32ToS32(-12f, floatArrayOf(2.0f))
        assertTrue(attenuated.allowed)
        assertTrue(attenuated.peak <= 1.0f + 1e-6f)

        // No headroom budget and a clipping block: fail closed.
        val clipping = CascadeHeadroomCalculator.decideFloat32ToS32(0f, floatArrayOf(1.5f))
        assertFalse(clipping.allowed)
    }

    @Test
    fun `quantize writes little-endian S32 with saturation`() {
        val src = floatArrayOf(1.0f, -1.0f, 0.5f, 0f)
        val dst = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN) // wrong order on purpose
        CascadeHeadroomCalculator.quantizeFloat32ToS32(src, 0, src.size, dst)
        dst.flip()
        assertEquals(ByteOrder.LITTLE_ENDIAN, dst.order())
        assertEquals(Int.MAX_VALUE, dst.int)
        assertEquals(Int.MIN_VALUE, dst.int)
        val half = dst.int
        assertTrue(abs(half - (0.5f * 2_147_483_648f).toInt()) <= 1)
        assertEquals(0, dst.int)
    }
}
