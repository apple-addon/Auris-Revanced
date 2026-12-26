package com.music.bitchord.auth

import org.junit.Assert.assertEquals
import org.junit.Test

/** What another phone or the website changed on the account, seen from this one. */
class ChangedElsewhereTest {
    private val base = "https://music.alac.in/a/one"

    @Test
    fun `another link or another state of the plan is a change, the same is none`() {
        assertEquals(false, changedElsewhere(true, base, true, "$base/manifest.json"))
        assertEquals(true, changedElsewhere(true, base, true, "https://music.alac.in/a/two/manifest.json"))
        assertEquals(true, changedElsewhere(false, null, true, "$base/manifest.json"))
        assertEquals(true, changedElsewhere(true, base, false, ""))
        assertEquals(true, changedElsewhere(true, null, true, "$base/manifest.json"))
    }

    @Test
    fun `the longer form of the same link is no change`() {
        assertEquals(false, changedElsewhere(true, "https://music.alac.in/legacy/a/one", true, "$base/manifest.json"))
        assertEquals(false, changedElsewhere(true, base, true, "https://music.csproject.org/legacy/a/one/manifest.json"))
        assertEquals(true, changedElsewhere(true, "https://music.alac.in/legacy/a/one", true, "https://music.alac.in/a/two/manifest.json"))
    }

    @Test
    fun `an answer without a link takes none away`() {
        assertEquals(false, changedElsewhere(true, base, true, ""))
        assertEquals(false, changedElsewhere(false, null, false, ""))
    }
}
