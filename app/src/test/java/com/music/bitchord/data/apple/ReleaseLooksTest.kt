package com.music.bitchord.data.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseLooksTest {
    private fun look(
        hero: String? = null,
        editorial: Boolean = false,
        colour: String? = null,
        tall: String? = null,
        tallPreview: String? = null,
    ) = ReleaseLooks.look(hero, editorial, colour, null, tall, null, tallPreview)

    @Test
    fun `a card with only its moving cover gives the page's tall picture`() {
        val found = look(tall = "https://x/t.m3u8", tallPreview = "https://x/a.png/1000x1000bb.jpg")
        assertEquals("https://x/a.png/1200x1600bb.jpg", found.heroUrl)
        assertTrue(found.heroIsEditorial)
        assertFalse(found.colourless)
    }

    @Test
    fun `a card's own colour reaches the page unless its cover moves`() {
        fun colourOf(tall: String?) =
            ReleaseLooks.look(null, false, "#112233", null, tall, null, null, artworkColour = "#8FC4D6").artworkColour
        assertEquals("#8FC4D6", colourOf(tall = null))
        assertEquals(null, colourOf(tall = "https://x/t.m3u8"))
    }

    @Test
    fun `a plain cover without Apple's colour is read off the cover`() {
        val id = AppleSources.CPAGE_PREFIX + "pl.test1"
        assertTrue(ReleaseLooks.headerUnknown(id))
        ReleaseLooks.remember(id, look(hero = "https://x/image/1200x1600bb.jpg"))
        assertTrue(ReleaseLooks.readsOwnColour(id))
        assertFalse(ReleaseLooks.headerUnknown(id))
        ReleaseLooks.remember(id, look(hero = "https://x/image/1200x1600bb.jpg", colour = "#112233"))
        assertFalse(ReleaseLooks.readsOwnColour(id))
    }

    @Test
    fun `a library row that tells only a colour leaves the header open until the page answers`() {
        val id = AppleSources.CPAGE_PREFIX + "pl.test3"
        ReleaseLooks.remember(id, look(colour = "#112233"))
        assertTrue(ReleaseLooks.headerUnknown(id))
        ReleaseLooks.remember(id, look(colour = "#112233").copy(answered = true))
        assertFalse(ReleaseLooks.headerUnknown(id))
        // A row seen later does not take the answer back.
        ReleaseLooks.remember(id, look(colour = "#445566"))
        assertFalse(ReleaseLooks.headerUnknown(id))
    }

    @Test
    fun `a thinner card does not erase a fuller one`() {
        val id = AppleSources.CPAGE_PREFIX + "pl.test2"
        ReleaseLooks.remember(id, look(hero = "https://x/tall.jpg", editorial = true, colour = "#112233", tall = "https://x/t.m3u8"))
        ReleaseLooks.remember(id, look(hero = "https://x/square.jpg"))
        val kept = ReleaseLooks.of(id)!!
        assertEquals("https://x/tall.jpg", kept.heroUrl)
        assertTrue(kept.heroIsEditorial)
        assertEquals("#112233", kept.pageColour)
        assertEquals("https://x/t.m3u8", kept.motionTallUrl)
        assertFalse(kept.colourless)
    }

    @Test
    fun `a card's other clip is not the page's`() {
        val page = "https://x/page/1200x1600bb.jpg"
        val other = look(hero = page, editorial = true, tall = "https://x/card.m3u8", tallPreview = "https://x/card/1000x1000bb.jpg")
        assertEquals(page, other.heroUrl)
        assertEquals(null, other.motionTallUrl)
        // A card that moves, and a page that has only its square cover.
        val square = look(hero = page, tall = "https://x/card.m3u8", tallPreview = "https://x/card/1000x1000bb.jpg")
        assertEquals(page, square.heroUrl)
        assertFalse(square.heroIsEditorial)
        assertEquals(null, square.motionTallUrl)
        val same = look(hero = page, editorial = true, tall = "https://x/page.m3u8", tallPreview = "https://x/page/1000x1000bb.jpg")
        assertEquals("https://x/page.m3u8", same.motionTallUrl)
    }

    @Test
    fun `a shared playlist never waits for a tall header`() {
        assertFalse(ReleaseLooks.headerUnknown(AppleSources.CPAGE_PREFIX + "pl.u-abc"))
    }

    @Test
    fun `only Apple's tall header has a small copy`() {
        val at = "https://is1-ssl.mzstatic.com/image/thumb/a/b"
        assertEquals("$at/450x600bb.jpg", ReleaseLooks.smallTall("$at/1200x1600bb.jpg"))
        assertEquals(null, ReleaseLooks.smallTall("$at/600x600bb.jpg"))
        assertEquals(null, ReleaseLooks.smallTall("https://x/1200x1600bb.jpg"))
        assertEquals(null, ReleaseLooks.smallTall(null))
    }

    @Test
    fun anAlbumIsTallOnlyWithAClipOrAPictureMadeForItsPage() {
        val machineCrop = "https://is1-ssl.mzstatic.com/image/thumb/a.jpg/1200x1600SHT.AMTPPS01.jpg?l=en-GB"
        val made = "https://is1-ssl.mzstatic.com/image/thumb/a.png/1200x1600bb.jpg"
        assertEquals(false, ReleaseLooks.tallHeader(true, machineCrop, true, null))
        assertEquals(true, ReleaseLooks.tallHeader(true, machineCrop, true, "https://example.invalid/tall.m3u8"))
        assertEquals(true, ReleaseLooks.tallHeader(true, made, true, null))
        assertEquals(false, ReleaseLooks.tallHeader(true, made, false, null))
        assertEquals(true, ReleaseLooks.tallHeader(false, machineCrop, true, null))
    }
}
