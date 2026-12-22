package com.music.bitchord.data.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppleArtistArtTest {
    @Test
    fun anAppleIdIsKeptByIdAndNeverSearchedByName() {
        assertEquals("id:159260351", AppleArtistArtRepository.keyFor("Taylor Swift", "apple:artist:159260351"))
        assertEquals("taylorswift", AppleArtistArtRepository.keyFor("Taylor Swift", "UCqECaJ8Gagnn7YCbPEzWH6g"))
        assertNull(AppleArtistArtRepository.appleId("apple:artist:../x"))
        assertNull(AppleArtistArtRepository.appleId(null))
    }

    @Test
    fun anArtistComesBackFromTheDeviceAsItWasKept() {
        val full = AppleArtistArt("h", "l", 3.8f, "v", 0xFF010101.toInt(), 0xFFDFB098.toInt(), 0xFFAFB8BE.toInt())
        assertEquals(5L to full, AppleArtistArtRepository.decodeArt(AppleArtistArtRepository.encode(full, 5)))
        val bare = AppleArtistArt("h", null, 1f, null, 1, 2, null)
        assertEquals(6L to bare, AppleArtistArtRepository.decodeArt(AppleArtistArtRepository.encode(bare, 6)))
        assertEquals(7L to null, AppleArtistArtRepository.decodeArt(AppleArtistArtRepository.encode(null, 7)))
        assertNull(AppleArtistArtRepository.decodeArt("{}"))
    }

    @Test
    fun thePagesOwnHeaderGivesTheSamePictureAsApplesWebPage() {
        val art = AppleArtistArtRepository.fromPage(
            com.music.bitchord.data.apple.AppleArtistHeader(
                url = "https://x/a.png/{w}x{h}bb.{f}", width = 2160, height = 2160,
                logo = "https://x/l/{w}x{h}bb.{f}", logoWidth = 4826, logoHeight = 1264,
                background = "010101", accent = "dfb098",
            ),
        )!!
        assertEquals("https://x/a.png/1200x1200bb.jpg", art.heroUrl)
        assertEquals("https://x/l/1000x261bb.png", art.logoUrl)
        assertEquals(0xFF010101.toInt(), art.background)
        assertNull(AppleArtistArtRepository.fromPage(com.music.bitchord.data.apple.AppleArtistHeader()))
    }

    @Test
    fun aViewThatHasDrawnNothingIsNotAFrame() {
        val black = 0xFF000000.toInt()
        assertEquals(true, com.music.bitchord.ui.player.isBlankFrame(intArrayOf(0, black)))
        assertEquals(false, com.music.bitchord.ui.player.isBlankFrame(intArrayOf(black, 0xFF000001.toInt())))
    }
}
