package com.music.bitchord.ui.screens

import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.artworkCutTo
import com.music.bitchord.data.model.artworkThreeByTwo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What New's big cards say under their titles, checked against the same cards in Apple's app (2026-12-26). */
class HeroLineTest {
    private fun card(type: String, subtitle: String = "", description: String = "", show: String = "", footer: String = "", cover: String? = null) =
        ShelfItem(title = "T", subtitle = subtitle, thumbnailUrl = null, videoId = null, browseId = "b").copy(
            editorialType = type, description = description, showName = show, footerTitle = footer, footerArtworkUrl = cover,
        )

    @Test
    fun albumsAndPlaylistsNameWhoseTheyAre() {
        assertEquals("RAYE", card("albums", "RAYE", "New Live Album").heroSecondLine())
        assertEquals("Apple Music Hits", card("playlists", "Apple Music Hits", "The biggest songs").heroSecondLine())
        assertEquals("only what there is", card("albums", "", "only what there is").heroSecondLine())
    }

    @Test
    fun aRadioShowIsNamedAndNotDescribedTwice() {
        val about = "Discover how she created Lost Weekend from lost demos."
        assertEquals("Radio Takeover", card("stations", about, about, "Radio Takeover", about).heroSecondLine())
        assertEquals("a tagline of its own", card("stations", "", "a tagline of its own", "Radio Takeover", about).heroSecondLine())
        assertEquals("", card("stations", about, about, "", about).heroSecondLine())
    }

    @Test
    fun theSmallCoverIsOfAReleaseOnly() {
        assertEquals("c", card("albums", cover = "c").heroCover())
        assertNull(card("playlists", cover = "c").heroCover())
        assertNull(card("stations", cover = "c").heroCover())
    }

    @Test
    fun widePicturesAreAskedForInTheShapeTheyAreDrawnIn() {
        val apple = "https://is1-ssl.mzstatic.com/image/thumb/a/b.jpg"
        assertEquals("$apple/1200x800sr.jpg", "$apple/1600x1100sr.jpg".artworkThreeByTwo())
        assertEquals("$apple/600x600bb.jpg", "$apple/600x600bb.jpg".artworkThreeByTwo())
        assertEquals("$apple/600x800bb.jpg", "$apple/600x800bb.jpg".artworkThreeByTwo())
        assertEquals("$apple/1200x800sr.jpg", "$apple/900x900sr.jpg".artworkCutTo(1200, 800))
        assertEquals("https://example.org/1600x1100.jpg", "https://example.org/1600x1100.jpg".artworkThreeByTwo())
    }
}
