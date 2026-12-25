package com.music.bitchord

import com.music.bitchord.data.sources.SourceConfig
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

class OwnAddonIdTest {
    private fun addon(id: String, url: String) = SourceConfig(id = id, kind = SourceKind.ADDON, label = "", baseUrl = url, enabled = true)
    private val ours = "https://music.alac.in/legacy/a/abc"

    @Test
    fun `our addon comes back under the number it had`() {
        assertEquals("first", SourceRegistry.withKeptId(addon("new", ours), emptyList(), kept = "first").id)
        // Another account's link on the same phone is still the same catalogue.
        assertEquals("first", SourceRegistry.withKeptId(addon("new", "https://us.alac.in/legacy/a/xyz"), emptyList(), kept = "first").id)
        // Never two under one number, and never somebody else's addon.
        assertEquals("new", SourceRegistry.withKeptId(addon("new", ours), listOf(addon("first", ours)), kept = "first").id)
        assertEquals("new", SourceRegistry.withKeptId(addon("new", "https://example.org/a"), emptyList(), kept = "first").id)
        assertEquals("new", SourceRegistry.withKeptId(addon("new", ours), emptyList(), kept = null).id)
    }
}
