package com.music.bitchord.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeModeTest {
    @Test
    fun `follows the phone until something is chosen`() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.of(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.of("GONE"))
    }

    @Test
    fun `a choice is kept`() {
        ThemeMode.entries.forEach { assertEquals(it, ThemeMode.of(it.name)) }
    }
}
