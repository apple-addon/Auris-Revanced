package com.music.bitchord

import com.music.bitchord.data.apple.AppleArtistRef
import com.music.bitchord.data.apple.AppleItem
import com.music.bitchord.data.apple.ApplePageNames
import com.music.bitchord.data.apple.albumPage
import com.music.bitchord.data.apple.artistPage
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApplePageNamesTest {
    private fun row(id: String, title: String, subtitle: String = "") = BrowseItem(browseId = id, title = title, subtitle = subtitle, thumbnailUrl = null, type = BrowseType.ARTIST)

    @Test
    fun `a name is the same whatever its case, accents and signs`() {
        assertTrue(ApplePageNames.same("Beyoncé", "BEYONCE"))
        assertTrue(ApplePageNames.same("M. L. R. Karthikeyan", "M.L.R. Karthikeyan"))
        assertTrue(ApplePageNames.same("!!!", "!!!"))
        assertFalse(ApplePageNames.same("!!!", "???"))
        assertFalse("vowel signs are letters of the name", ApplePageNames.same("गीता", "गीत"))
    }

    @Test
    fun `nobody's page is opened for somebody else`() {
        val rows = listOf(row("a", "Pritam Chakraborty"), row("b", "Pritam"), row("c", "Pritam"))
        assertEquals("b", ApplePageNames.pick(rows, "pritam", null)?.browseId)
        assertNull(ApplePageNames.pick(rows, "Pritam Singh", null))
    }

    @Test
    fun `an album has to be by the same people`() {
        val rows = listOf(row("x", "Greatest Hits", "Queen"), row("y", "Greatest Hits", "Album · ABBA · 1975"))
        assertEquals("y", ApplePageNames.pick(rows, "Greatest Hits", "ABBA")?.browseId)
        assertNull(ApplePageNames.pick(rows, "Greatest Hits", "Bob Dylan"))
    }

    @Test
    fun `a song's entry names its pages when the server knows them`() {
        val json = Json { ignoreUnknownKeys = true }
        val item = json.decodeFromString(AppleItem.serializer(), """{"id":"1","title":"T","albumID":"99","artists":[{"id":"7","name":"Pritam"},{"id":"8","name":"Mika Singh"}]}""")
        assertEquals("apple:album:99", item.albumPage)
        assertEquals("apple:artist:7", item.artistPage)
        assertEquals(AppleArtistRef("8", "Mika Singh"), item.artists[1])
        val old = json.decodeFromString(AppleItem.serializer(), """{"id":"1","title":"T"}""")
        assertNull(old.albumPage)
        assertNull(old.artistPage)
    }
}
