package com.music.bitchord

import com.music.bitchord.diagnostics.LogPrivacy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a report may not carry out of the phone. */
class LogPrivacyTest {
    @Test
    fun `nothing that opens an account is left`() {
        // All made up; the fifth in two parts, or the check before a commit takes it for a real one.
        val secrets = listOf("Ab12-example_part", "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.c2lnbmF0dXJl", "someone@example.org", "0123456789abcdef0123456789abcdef", "sh_" + "1234567890abcdef", "hunter2hunter2")
        val text = """
            open https://music.example.org/a/${secrets[0]}/stream/123?q=atmos
            GET /legacy/a/${secrets[0]}/lyrics/9
            Authorization: Bearer ${secrets[1]}
            signed in as ${secrets[2]}
            {"token":"${secrets[3]}","ok":true}
            cookie=${secrets[4]}; path=/
            password=${secrets[5]}
        """.trimIndent()
        val hidden = LogPrivacy.hide(text)
        secrets.forEach { assertFalse(it, hidden.contains(it)) }
        assertTrue("the song and the question stay", hidden.contains("/stream/123?q=atmos") && hidden.contains("/lyrics/9"))
    }

    @Test
    fun `ordinary lines are left as they are`() {
        val line = "12:04:11 BitChord: seek 41200 -> 63000 ms, buffered 91000, src:apple:1207120448, 48000 Hz 24 bit, session ended after 12 s"
        assertEquals(line, LogPrivacy.hide(line))
    }
}
