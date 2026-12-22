package com.music.bitchord.playback.preset

import com.music.bitchord.ui.player.AUTO_EQ_PRESET_ID_PREFIX
import com.music.bitchord.ui.player.autoEqEntryToAudioPreset
import com.music.bitchord.ui.player.autoEqPresetRowId
import com.music.bitchord.ui.player.toPowerampHubState
import com.music.bitchord.ui.reference.AudioPresetTag
import com.music.bitchord.ui.reference.PowerampEqState
import com.music.bitchord.ui.reference.PowerampPresetFilter
import com.music.bitchord.ui.reference.filterAudioPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Production preset-browser wiring: packaged auto_eq.db rows become browser presets
 * with name OR meta search, graphic and parametric tags, and a decodable apply path.
 */
class AutoEqProductionWiringTest {
    private val graphicEntry = AutoEqEntry(
        id = 1,
        name = "7Hz Salnotes Zero",
        source = "Auriculares Argentina in-ear",
        parametric = false,
    )
    private val parametricEntry = AutoEqEntry(
        id = 2,
        name = "DUNU Titan S",
        source = "Auriculares Argentina in-ear",
        parametric = true,
    )

    @Test
    fun `auto eq entries map to browser presets with meta as subtitle and type tags`() {
        val graphic = autoEqEntryToAudioPreset(graphicEntry)
        assertEquals("${AUTO_EQ_PRESET_ID_PREFIX}1", graphic.id)
        assertEquals("7Hz Salnotes Zero", graphic.name)
        assertEquals("Auriculares Argentina in-ear", graphic.subtitle)
        assertTrue(AudioPresetTag.AUTO_EQ in graphic.tags)
        assertTrue(AudioPresetTag.GRAPHIC in graphic.tags)
        assertFalse(AudioPresetTag.PARAMETRIC in graphic.tags)

        val parametric = autoEqEntryToAudioPreset(parametricEntry)
        assertEquals("${AUTO_EQ_PRESET_ID_PREFIX}2", parametric.id)
        assertTrue(AudioPresetTag.PARAMETRIC in parametric.tags)
        assertFalse(AudioPresetTag.GRAPHIC in parametric.tags)
    }

    @Test
    fun `row id parsing only accepts the autoeq prefix`() {
        assertEquals(42L, autoEqPresetRowId("autoeq:42"))
        assertEquals(1L, autoEqPresetRowId("autoeq:1"))
        assertNull(autoEqPresetRowId("user"))
        assertNull(autoEqPresetRowId("flat"))
        assertNull(autoEqPresetRowId("autoeq:abc"))
        assertNull(autoEqPresetRowId("autoeq:"))
    }

    @Test
    fun `browser query matches name OR meta and both types stay reachable`() {
        val presets = listOf(graphicEntry, parametricEntry).map { autoEqEntryToAudioPreset(it) }
        // Meta (subtitle) search.
        val byMeta = filterAudioPresets(presets, "Argentina", PowerampPresetFilter.AUTO_EQ)
        assertEquals(2, byMeta.size)
        // Name search.
        val byName = filterAudioPresets(presets, "DUNU", PowerampPresetFilter.AUTO_EQ)
        assertEquals(listOf("autoeq:2"), byName.map { it.id })
        // Type chips reach each kind; RESET with empty query reaches all rows.
        assertEquals(1, filterAudioPresets(presets, "", PowerampPresetFilter.GRAPHIC).size)
        assertEquals(1, filterAudioPresets(presets, "", PowerampPresetFilter.PARAMETRIC).size)
        assertEquals(2, filterAudioPresets(presets, "", PowerampPresetFilter.RESET).size)
        assertEquals(2, filterAudioPresets(presets, "", PowerampPresetFilter.AUTO_EQ).size)
    }

    @Test
    fun `decoded parametric auto eq row maps exactly onto the hub state`() {
        val tone = listOf(
            PawsBand(PawsBandType.BASS, 0, 90, 0f, true),
            PawsBand(PawsBandType.TREBLE, 0, 10_000, 0f, true),
        )
        val regular = List(10) { index ->
            PawsBand(
                type = PawsBandType.PEAKING,
                channels = 0,
                frequencyHz = 100 + index * 500,
                gain = 1f + index * 0.5f,
                enabled = index != 3,
                q = 0.7f + index * 0.1f,
                color = 0xFF113399.toInt(),
            )
        }
        val preset = AutoEqPreset(
            id = 2,
            name = "DUNU Titan S",
            source = "Auriculares Argentina in-ear",
            parameters = PawsEqParameters(parametric = true, preamp = 2.5f, bands = tone + regular),
        )
        val state = preset.toPowerampHubState(PowerampEqState())
        assertTrue(state.parametricMode)
        assertEquals(2.5f, state.preampDb, 0f)
        assertEquals(10, state.bands.size)
        assertEquals(100f, state.bands[0].frequencyHz, 0f)
        assertEquals(1f, state.bands[0].gainDb, 0f)
        assertEquals(0.7f, state.bands[0].q, 0f)
        assertTrue(state.bands[0].enabled)
        assertFalse(state.bands[3].enabled)
        assertEquals(4_600f, state.bands[9].frequencyHz, 0f)
    }

    @Test
    fun `graphic auto eq row keeps its leading bands in the 10-band hub`() {
        val tone = listOf(
            PawsBand(PawsBandType.BASS, 0, 90, 0f, true),
            PawsBand(PawsBandType.TREBLE, 0, 10_000, 0f, true),
        )
        val regular = List(32) { index ->
            PawsBand(PawsBandType.GRAPHIC, 0, 20 + index * 600, 4f - index * 0.1f, true)
        }
        val preset = AutoEqPreset(
            id = 1,
            name = "7Hz Salnotes Zero",
            source = "Auriculares Argentina in-ear",
            parameters = PawsEqParameters(parametric = false, preamp = 0f, bands = tone + regular),
        )
        val state = preset.toPowerampHubState(PowerampEqState())
        assertFalse(state.parametricMode)
        // The hub contract is 5..32 bands (default 10), so the full 32-band graphic
        // row survives normalization and its leading bands land first, in row order.
        assertEquals(32, state.bands.size)
        assertEquals(20f, state.bands[0].frequencyHz, 0f)
        assertEquals(4f, state.bands[0].gainDb, 0f)
        assertEquals(1f, state.bands[0].q, 0f) // graphic bands have no Q: defaults to 1
        // The leading ten bands are exactly the row's first ten regular bands, in order.
        for (index in 0 until 10) {
            assertEquals((20 + index * 600).toFloat(), state.bands[index].frequencyHz, 0f)
            assertEquals(4f - index * 0.1f, state.bands[index].gainDb, 0f)
            assertTrue(state.bands[index].enabled)
        }
        // The tail band survives too, clamped inside the hub's 20 Hz..20 kHz range.
        assertEquals(18_620f, state.bands[31].frequencyHz, 0f)
        assertEquals(4f - 31 * 0.1f, state.bands[31].gainDb, 0f)
    }
}
