package com.music.bitchord.ui.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PawsVolumeTaperTest {
    private val phone = PawsVolumeTaper { -45f * (1f - it) }

    @Test fun `turn and level undo each other and reach both ends`() {
        listOf(phone, PawsVolumeTaper.Even, PawsVolumeTaper { -20f }).forEach { taper ->
            for (i in 0..20) assertEquals(i / 20f, taper.levelFor(taper.turnFor(i / 20f)), 0.002f)
            assertEquals(0f, taper.turnFor(0f), 0f)
            assertEquals(1f, taper.turnFor(1f), 1e-6f)
            assertEquals(0f, taper.levelFor(0f), 0f)
            assertEquals(1f, taper.levelFor(1f), 1e-6f)
        }
    }

    @Test fun `the last loud step takes more of the turn than a quiet one`() {
        val top = phone.turnFor(1f) - phone.turnFor(14f / 15f)
        val low = phone.turnFor(5f / 15f) - phone.turnFor(4f / 15f)
        assertTrue("$top $low", top > 0.11f && top > 3 * low)
    }

    @Test fun `even stays even`() {
        assertEquals(0.5f, PawsVolumeTaper.Even.turnFor(0.5f), 0.01f)
    }
}
