package com.music.bitchord.playback.reference.paws

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The PAWS module switches stay independent: EQ, tone, limiter, mono and reverb are
 * separate flags in [PawsControlState] and must never be collapsed into one master
 * switch when the controls are applied.
 */
class PawsModuleSwitchesTest {
    private val bands = listOf(PawsEqBand(31, 1f), PawsEqBand(16_000, -1f))

    @Test
    fun `each module switch is preserved independently`() {
        val controls = PawsControlState(
            bands = bands,
            equEnabled = false,
            toneEnabled = true,
            limiterEnabled = true,
            monoEnabled = true,
            reverbEnabled = true,
            reverbValues = FloatArray(7) { 0.1f * it },
        )
        assertFalse(controls.equEnabled)
        assertTrue(controls.toneEnabled)
        assertTrue(controls.limiterEnabled)
        assertTrue(controls.monoEnabled)
        assertTrue(controls.reverbEnabled)
        // Turning one module off never touches the others.
        val onlyEq = controls.copy(reverbEnabled = false, limiterEnabled = false)
        assertFalse(onlyEq.reverbEnabled)
        assertFalse(onlyEq.limiterEnabled)
        assertTrue(onlyEq.toneEnabled)
        assertTrue(onlyEq.monoEnabled)
        assertFalse(onlyEq.equEnabled)
    }

    @Test
    fun `module switches are distinct fields not derived from one flag`() {
        val allOn = PawsControlState(bands = bands, equEnabled = true, toneEnabled = true,
            limiterEnabled = true, monoEnabled = true, reverbEnabled = true)
        val eqOff = allOn.copy(equEnabled = false)
        assertFalse(eqOff.equEnabled)
        assertTrue(eqOff.toneEnabled && eqOff.limiterEnabled && eqOff.monoEnabled && eqOff.reverbEnabled)
        val monoOff = allOn.copy(monoEnabled = false)
        assertFalse(monoOff.monoEnabled)
        assertTrue(monoOff.equEnabled && monoOff.toneEnabled && monoOff.limiterEnabled && monoOff.reverbEnabled)
    }

    @Test
    fun `reverb enable and its seven values are separate from the EQ module`() {
        val controls = PawsControlState(
            bands = bands,
            equEnabled = false,
            reverbEnabled = true,
            reverbValues = floatArrayOf(0.9f, 0.8f, 0.7f, 0.6f, 0.5f, 0.4f, 0.3f),
        )
        assertFalse(controls.equEnabled)
        assertTrue(controls.reverbEnabled)
        assertEquals(7, controls.reverbValues.size)
        assertEquals(0.9f, controls.reverbValues[0], 0f)
    }
}
