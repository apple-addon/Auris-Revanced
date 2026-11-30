package com.music.bitchord.playback.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ToggleTransitionControllerTest {

    private var now = 1_000L
    private val controller = ToggleTransitionController(clock = { now })

    @Test
    fun `transition window is 30ms`() {
        assertEquals(30L, ToggleTransitionController.TRANSITION_MS)
        assertEquals(30L, controller.durationMs)
    }

    @Test
    fun `same-topology toggle is a no-op`() {
        assertNull(controller.begin("A", "A"))
        assertEquals(ToggleTransitionController.Phase.COMPLETE, controller.phase)
        assertNull(controller.gainsAt())
    }

    @Test
    fun `gains are equal-power across the whole 30ms ramp`() {
        val transition = controller.begin("DECENT", "HIBY")
        assertEquals("DECENT", transition?.from)
        assertEquals("HIBY", transition?.to)
        assertEquals(ToggleTransitionController.Phase.RUNNING, controller.phase)

        now += 0
        var gains = controller.gainsAt(now)!!
        assertEquals(1f, gains.outgoing, 1e-6f)
        assertEquals(0f, gains.incoming, 1e-6f)

        now += 15 // halfway
        gains = controller.gainsAt(now)!!
        assertEquals(kotlin.math.sqrt(0.5f), gains.outgoing, 1e-6f)
        assertEquals(kotlin.math.sqrt(0.5f), gains.incoming, 1e-6f)
        assertEquals(1f, gains.power, 1e-6f) // equal power: gOut^2 + gIn^2 == 1
        assertTrue(controller.isRunning(now))

        for (elapsed in 1L until 30L) {
            val g = controller.gainsAt(1_000L + elapsed)!!
            assertTrue("power must stay 1 at ${elapsed}ms", abs(g.power - 1f) < 1e-5f)
            assertTrue(g.outgoing >= 0f && g.incoming >= 0f)
        }

        now += 15 // 30ms total: complete
        gains = controller.gainsAt(now)!!
        assertEquals(0f, gains.outgoing, 1e-6f)
        assertEquals(1f, gains.incoming, 1e-6f)
        assertEquals(ToggleTransitionController.Phase.COMPLETE, controller.phase)
        assertFalse(controller.isRunning(now))
    }

    @Test
    fun `finish ends the transition immediately`() {
        controller.begin("A", "B")
        assertTrue(controller.isRunning(now))
        controller.finish()
        assertEquals(ToggleTransitionController.Phase.COMPLETE, controller.phase)
        assertNull(controller.gainsAt(now))
    }
}
