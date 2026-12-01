package com.music.bitchord.ui.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HiByPresetMenuTest {
    @Test
    fun duplicateNeutralShowsOnceAndPrefersTheBuiltInRow() {
        val user = AudioPreset("user", "Neutral", setOf(AudioPresetTag.USER))
        val builtIn = AudioPreset("neutral", "Neutral", setOf(AudioPresetTag.BUILT_IN))
        val menu = dedupePresetsForMenu(listOf(user, builtIn))
        assertEquals(1, menu.size)
        assertEquals("neutral", menu.single().id)
        assertTrue(AudioPresetTag.BUILT_IN in menu.single().tags)
    }

    @Test
    fun distinctPresetNamesKeepTheirOrder() {
        val mine = AudioPreset("user", "Mine", setOf(AudioPresetTag.USER))
        val builtIn = AudioPreset("neutral", "Neutral", setOf(AudioPresetTag.BUILT_IN))
        assertEquals(
            listOf("Mine", "Neutral"),
            dedupePresetsForMenu(listOf(mine, builtIn)).map { it.name },
        )
    }

    @Test
    fun duplicateUserRowsWithSameNameCollapseKeepingTheFirst() {
        val first = AudioPreset("a", "Custom", setOf(AudioPresetTag.USER))
        val second = AudioPreset("b", "Custom", setOf(AudioPresetTag.USER))
        assertEquals(listOf("a"), dedupePresetsForMenu(listOf(first, second)).map { it.id })
    }

    @Test
    fun nameComparisonIgnoresCaseAndSurroundingSpace() {
        val first = AudioPreset("a", "Neutral", setOf(AudioPresetTag.USER))
        val builtIn = AudioPreset("neutral", "  neutral ", setOf(AudioPresetTag.BUILT_IN))
        assertEquals(listOf("neutral"), dedupePresetsForMenu(listOf(first, builtIn)).map { it.id })
    }
}
