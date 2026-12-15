package com.music.bitchord.data.apple

import com.music.bitchord.data.apple.AppleManifestLocator.Access
import com.music.bitchord.data.apple.AppleManifestLocator.Verdict
import org.junit.Assert.assertEquals
import org.junit.Test

class AppleAddonAccessTest {
    private val a = "https://music.csproject.org/a/one"
    private val b = "https://music.csproject.org/a/two"
    private fun print(url: String) = AppleManifestLocator.fingerprint(url)

    @Test fun `a remembered yes is ready before the server answers`() {
        assertEquals(Access.READY, AppleManifestLocator.accessFor(listOf(a), setOf(print("$a/")), emptySet()))
    }

    @Test fun `no addon or a refused one is locked, an unasked one is not`() {
        assertEquals(Access.NONE, AppleManifestLocator.accessFor(emptyList(), setOf(print(a)), emptySet()))
        assertEquals(Access.NONE, AppleManifestLocator.accessFor(listOf(a), emptySet(), setOf(print(a))))
        assertEquals(Access.CHECKING, AppleManifestLocator.accessFor(listOf(a, b), emptySet(), setOf(print(a))))
    }

    @Test fun `only the server can refuse`() {
        assertEquals(Verdict.CONFIRMED, AppleManifestLocator.verdictFor(200, true))
        assertEquals(Verdict.REFUSED, AppleManifestLocator.verdictFor(200, false))
        listOf(401, 402).forEach { assertEquals(Verdict.REFUSED, AppleManifestLocator.verdictFor(it, false)) }
        listOf(429, 500, 502, 503).forEach { assertEquals(Verdict.UNREACHABLE, AppleManifestLocator.verdictFor(it, false)) }
    }

    @Test fun `a switched-off addon keeps the member features, not the catalogue`() {
        val off = listOf(
            com.music.bitchord.data.sources.SourceConfig(
                kind = com.music.bitchord.data.sources.SourceKind.ADDON, baseUrl = a, enabled = false,
            ),
        )
        val yes = setOf(print(a))
        assertEquals(Access.NONE, AppleManifestLocator.accessFor(AppleManifestLocator.ownAddons(off), yes, emptySet()))
        assertEquals(Access.READY, AppleManifestLocator.accessFor(AppleManifestLocator.ownAddons(off, evenOff = true), yes, emptySet()))
    }

    @Test fun `a locked hub shapes nothing and leaves the saved state alone`() {
        val saved = com.music.bitchord.ui.reference.PowerampEqState(limiterEnabled = true, balance = 0.5f, monoEnabled = true, volume = 0.4f)
        val off = com.music.bitchord.playback.audio.HubLock.eq(saved, locked = true)
        assertEquals(
            com.music.bitchord.ui.reference.PowerampEqState(equEnabled = false, toneEnabled = false, volume = 0.4f),
            off,
        )
        org.junit.Assert.assertSame(off, com.music.bitchord.playback.audio.HubLock.eq(saved, locked = true))
        org.junit.Assert.assertSame(saved, com.music.bitchord.playback.audio.HubLock.eq(saved, locked = false))
    }
}
