package com.music.bitchord.data.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LatelyTest {
    @Test
    fun `an answer is there again until its time is up`() {
        val answers = Lately<String>(most = 2, forMs = 100)
        answers.keep("ari", "Arijit", now = 0)
        assertEquals("Arijit", answers.of("ari", now = 99))
        assertNull(answers.of("ari", now = 100))
        assertNull(answers.of("ar", now = 0))
    }

    @Test
    fun `the one not asked for the longest makes room`() {
        val answers = Lately<String>(most = 2, forMs = 100)
        answers.keep("a", "1", now = 0)
        answers.keep("b", "2", now = 0)
        answers.of("a", now = 1)
        answers.keep("c", "3", now = 1)
        assertEquals("1", answers.of("a", now = 2))
        assertNull(answers.of("b", now = 2))
    }
}
