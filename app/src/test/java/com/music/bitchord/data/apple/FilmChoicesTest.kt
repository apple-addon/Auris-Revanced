package com.music.bitchord.data.apple

import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FilmChoicesTest {
    @Test
    fun `a language is one language, whatever its sound comes in`() {
        listOf("English (Dolby Atmos)", "English (Dolby 5.1)", "English (Stereo)", "English", "English - Stereo", "English 5.1")
            .forEach { assertEquals(it, "English", languageName(it)) }
        assertEquals("English (Audio Description)", languageName("English (Audio Description)"))
        assertEquals("English (Audio Description)", languageName("English (Audio Description, Dolby Atmos)"))
        assertEquals("Español (Latinoamérica)", languageName("Español (Latinoamérica) (Dolby 5.1)"))
        assertEquals("हिन्दी", languageName("हिन्दी (Stereo)"))
        assertEquals("nothing but the format: better than an empty row", "Stereo", languageName("Stereo"))
    }

    @Test
    fun `what the sound comes in`() {
        assertEquals(SoundFormat.ATMOS, SoundFormat.of(MimeTypes.AUDIO_E_AC3_JOC, 16))
        assertEquals(SoundFormat.DOLBY_51, SoundFormat.of(MimeTypes.AUDIO_E_AC3, 6))
        assertEquals(SoundFormat.DOLBY_51, SoundFormat.of(MimeTypes.AUDIO_AC3, -1))
        assertEquals("not Dolby, so not called so", SoundFormat.FIVE_ONE, SoundFormat.of(MimeTypes.AUDIO_AAC, 6))
        assertEquals(SoundFormat.STEREO, SoundFormat.of(MimeTypes.AUDIO_E_AC3, 2))
        assertEquals(SoundFormat.STEREO, SoundFormat.of(null, -1))
    }

    @Test
    fun `a film without the chosen format gets the nearest one`() {
        val all = SoundFormat.entries
        assertEquals(SoundFormat.ATMOS, SoundFormat.nearest(all, SoundFormat.ATMOS))
        assertEquals(SoundFormat.DOLBY_51, SoundFormat.nearest(listOf(SoundFormat.DOLBY_51, SoundFormat.STEREO), SoundFormat.ATMOS))
        assertEquals(SoundFormat.DOLBY_51, SoundFormat.nearest(listOf(SoundFormat.ATMOS, SoundFormat.DOLBY_51), SoundFormat.STEREO))
        assertNull(SoundFormat.nearest(emptyList(), SoundFormat.STEREO))
        assertEquals(MimeTypes.AUDIO_AAC, SoundFormat.STEREO.order.first())
        assertEquals(listOf(MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_AC3, MimeTypes.AUDIO_AAC, MimeTypes.AUDIO_E_AC3_JOC), SoundFormat.DOLBY_51.order)
    }

    @Test
    fun `your languages stand first, the others by name`() {
        val all = listOf("de" to "Deutsch", "en" to "English", "es-419" to "Español", "hi" to "हिन्दी", "cs" to "Čeština", "en-GB" to "English (UK)")
        val (yours, others) = yoursFirst(all, listOf("hi-IN", "en_US", "", "und"), { it.first }, { it.second })
        assertEquals(listOf("hi", "en", "en-GB"), yours.map { it.first })
        assertEquals(listOf("de", "es-419", "cs"), others.map { it.first })
    }

    @Test
    fun `sizes by the names people know`() {
        assertEquals("4K", PictureSizes.of(3840, 1606))
        assertEquals("1080p", PictureSizes.of(1920, 800))
        assertEquals("540p", PictureSizes.of(960, 402))
        assertEquals("360p", PictureSizes.of(556, 232))
        assertEquals("", PictureSizes.of(0, 0))
        assertEquals("360p", PictureSizes.known("313p"))
        assertEquals("", PictureSizes.known("Video"))
    }

    @Test
    fun `a film's smaller sizes can be chosen though its list does not have them`() {
        assertEquals(listOf("4K", "1080p", "720p", "540p"), PictureSizes.offered(listOf("4K", "4K", "4K"), emptyList(), film = true))
        assertEquals(listOf("1080p", "720p", "540p"), PictureSizes.offered(listOf("720p", "1080p"), emptyList(), film = true))
        assertEquals("the way back up stays", listOf("4K", "1080p", "540p", "480p"),
            PictureSizes.offered(listOf("540p", "480p"), listOf("4K", "1080p", "540p"), film = true))
        assertEquals("a music video has them all in one list", listOf("1080p", "360p"),
            PictureSizes.offered(listOf("360p", "1080p"), emptyList(), film = false))
        assertEquals(emptyList<String>(), PictureSizes.offered(emptyList(), emptyList(), film = true))
    }

    @Test
    fun `every size offered is in the list then asked for`() {
        assertEquals(listOf(0, 0, 1080, 1080, 540, 540), listOf("", "4K", "1080p", "720p", "540p", "480p").map(PictureSizes::most))
        assertEquals("1080p", PictureSizes.nearest(listOf("1080p", "540p"), "1440p"))
        assertEquals("540p", PictureSizes.nearest(listOf("1080p", "540p"), "720p"))
        assertEquals("the smallest there is", "4K", PictureSizes.nearest(listOf("4K"), "1080p"))
        assertNull(PictureSizes.nearest(emptyList(), "1080p"))
    }
}
