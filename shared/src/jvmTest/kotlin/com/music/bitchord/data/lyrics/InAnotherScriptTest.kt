package com.music.bitchord.data.lyrics

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InAnotherScriptTest {
    private fun lines(vararg text: String) = text.map { LyricLine(0L, it) }

    @Test
    fun onlyOtherScriptsCanBeRomanised() {
        assertFalse(lines("One line", "", "Müde, déjà vu 24/7").inAnotherScript())
        assertTrue(lines("One line", "\u0924\u0941\u092e").inAnotherScript())
        assertTrue(lines("\u06a9\u06cc\u0627").inAnotherScript())
        assertFalse(emptyList<LyricLine>().inAnotherScript())
    }
}
