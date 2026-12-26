package com.music.bitchord

import com.music.bitchord.ui.replay.sharePreviewWidth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SharePreviewWidthTest {
    @Test
    fun `upright the preview keeps its share of the width`() {
        assertEquals(367f * 0.42f, sharePreviewWidth(367f, 0.42f, 9f / 16f, 904), 0.01f)
    }

    @Test
    fun `on its side the preview stays under half of the height`() {
        assertTrue(sharePreviewWidth(740f, 0.42f, 9f / 16f, 360) * 16f / 9f <= 180f)
        assertTrue(sharePreviewWidth(780f, 0.92f, 2f, 360) / 2f <= 180f)
    }
}
