package com.music.bitchord

import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.data.sources.module.AurisModuleIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The old name was not ours and ends on 2027-01-19. */
class NewNameTest {
    @Test
    fun `a stored link moves to the name of today and is otherwise the same`() {
        assertEquals("https://music.alac.in/legacy/a/abc", AppleManifestLocator.underNewName("https://music.csproject.org/legacy/a/abc"))
        assertEquals("https://music.alac.in/legacy/a/abc/", AppleManifestLocator.underNewName("https://apple-addon.duckdns.org/legacy/a/abc/"))
        assertNull(AppleManifestLocator.underNewName("https://music.alac.in/legacy/a/abc"))
        assertNull(AppleManifestLocator.underNewName("https://us.alac.in/legacy/a/abc"))
        assertNull("somebody else's addon", AppleManifestLocator.underNewName("https://example.org/legacy/a/abc"))
        assertNull(AppleManifestLocator.underNewName(""))
    }

    @Test
    fun `only our own site is told that the app is ours`() {
        assertTrue(AurisModuleIdentity.isHome("https://alac.in/modules.json"))
        assertFalse(AurisModuleIdentity.isHome("https://alac.in.example.org/modules.json"))
    }
}
