package com.music.bitchord.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class AppShortcutsTest {
    /** The ids are what the home screen keeps for a shortcut somebody pinned: renaming one breaks theirs. */
    @Test
    fun `the pinned names stay`() {
        assertEquals(listOf("SEARCH", "LIBRARY", "RADIO", "RESUME"), AppShortcuts.Place.entries.map { it.name })
        assertEquals(4, AppShortcuts.Place.entries.map { it.icon }.toSet().size)
    }
}
