package com.music.bitchord.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeaderPreviewTest {
    private val base = "https://is1-ssl.mzstatic.com/image/thumb/Music/v4/ab/cd/file.jpg"

    @Test
    fun aLargePictureGetsASmallCopyOfTheSameShapeAndCrop() {
        assertEquals("$base/320x320bb.jpg", headerPreview("$base/1200x1200bb.jpg"))
        assertEquals("$base/320x426sr.webp", headerPreview("$base/1080x1440sr.webp"))
    }

    @Test
    fun smallOrForeignPicturesAreLoadedAsTheyAre() {
        assertNull(headerPreview("$base/600x600bb.jpg"))
        assertNull(headerPreview("https://lh3.example.com/x/1200x1200bb.jpg"))
        assertNull(headerPreview(null))
    }
}
