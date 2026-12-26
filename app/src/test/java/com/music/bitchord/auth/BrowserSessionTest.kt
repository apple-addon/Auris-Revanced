package com.music.bitchord.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Clearing Google's cookies, so that "Add account" asks who it is. */
class BrowserSessionTest {
    @Test
    fun `every cookie is cleared the way the browser accepts, those that name the account too`() {
        listOf("SID", "__Secure-1PSID", "__Secure-3PSIDTS", "__Host-GAPS").forEach { name ->
            BrowserSession.expiring(name, "accounts.google.com").forEach {
                assertTrue(it, it.startsWith("$name=;") && "Max-Age=0" in it && "Path=/" in it && "; Secure" in it)
            }
        }
    }

    @Test
    fun `on its host and on the domain above it, but a host cookie on neither`() {
        val all = BrowserSession.expiring("__Secure-1PSID", "music.youtube.com")
        assertTrue(all.any { it.endsWith("Domain=.youtube.com") } && all.any { it.endsWith("Domain=.music.youtube.com") })
        assertEquals(1, BrowserSession.expiring("__Host-GAPS", "accounts.google.com").size)
        assertFalse("Domain" in BrowserSession.expiring("__Host-GAPS", "accounts.google.com").single())
    }
}
