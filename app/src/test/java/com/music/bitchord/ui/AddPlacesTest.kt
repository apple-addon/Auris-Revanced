package com.music.bitchord.ui

import com.music.bitchord.data.apple.AppleSources
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddPlacesTest {
    /** Their menu offered Shuffle, Play next and Download all, which could only fail (seen 2026-12-30). */
    @Test
    fun `a music video and an interview on film are played, not listed`() {
        assertTrue(isSingleVideo(AppleSources.MUSIC_VIDEO_PREFIX + "1"))
        assertTrue(isSingleVideo(AppleSources.VIDEO_EXTRA_PREFIX + "1"))
        listOf(null, AppleSources.ALBUM_PREFIX + "1", AppleSources.TV_MOVIE_PREFIX + "1", AppleSources.TV_SHOW_PREFIX + "1", AppleSources.PAGE_PREFIX + "pl.1")
            .forEach { assertFalse("$it", isSingleVideo(it)) }
    }
}
