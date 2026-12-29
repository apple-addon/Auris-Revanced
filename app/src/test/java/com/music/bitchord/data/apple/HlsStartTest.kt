package com.music.bitchord.data.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HlsStartTest {
    private fun picture(kbit: Int, size: String, codecs: String = "avc1.640028,mp4a.40.2", sound: String = "audio") =
        "#EXT-X-STREAM-INF:BANDWIDTH=${kbit}000,AVERAGE-BANDWIDTH=${kbit}00,CODECS=\"$codecs\",RESOLUTION=$size,AUDIO=\"$sound\"\nhttps://v.example/$kbit.m3u8"

    /** As Apple's music videos are: the smallest first, one sound, a frame line at the end. */
    private val video = listOf(
        "#EXTM3U",
        "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"audio\",NAME=\"Other\",URI=\"https://v.example/other.m3u8\"",
        "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"audio\",NAME=\"Audio, plain\",DEFAULT=YES,URI=\"https://v.example/sound.m3u8\"",
        picture(362, "556x232"),
        picture(2622, "1186x494"),
        picture(4668, "1920x800"),
        picture(12679, "1920x800"),
        "",
    ).joinToString("\n")

    private fun pick(carries: Long, screen: Pair<Int, Int>? = 1080 to 2340, index: String = video) = HlsStart(carries, screen).pick(index)!!

    @Test
    fun `the best the line carries is the one, and its sound`() {
        assertEquals("https://v.example/12679.m3u8", pick(30_000_000).variant.uri)
        assertEquals("https://v.example/4668.m3u8", pick(10_000_000).variant.uri)
        assertEquals("https://v.example/362.m3u8", pick(100_000).variant.uri)
        assertEquals("https://v.example/sound.m3u8", pick(30_000_000).audio)
    }

    @Test
    fun `no more picture than the screen shows`() {
        val index = listOf(picture(3000, "1280x720"), picture(6000, "1920x1080"), picture(18000, "3840x2160")).joinToString("\n")
        assertEquals(3000_000, pick(30_000_000, 720 to 1280, index).variant.bandwidth)
        assertEquals(6000_000, pick(30_000_000, 1080 to 1920, index).variant.bandwidth)
        assertEquals(18000_000, pick(30_000_000, 1220 to 2712, index).variant.bandwidth)
    }

    @Test
    fun `too heavy pictures all the same, the lightest of them`() {
        val film = listOf(picture(30_000, "3840x1606", "hvc1.2.4.L150"), picture(24_000, "3840x1606", "hvc1.2.4.L150")).joinToString("\n")
        val start = HlsStart(30_000_000, 1080 to 2340)
        val found = start.pick(film)!!
        assertEquals(24_000_000, found.variant.bandwidth)
        assertEquals(listOf(24_000_000L, 30_000_000L), HlsStart.variants(start.first(film, found).split('\n')).map { it.bandwidth })
    }

    @Test
    fun `it comes first and everything else stays as it was`() {
        val start = HlsStart(30_000_000, 1080 to 2340)
        val put = start.first(video, start.pick(video)!!)
        assertEquals(listOf(12679_000L, 362_000L, 2622_000L, 4668_000L), HlsStart.variants(put.split('\n')).map { it.bandwidth })
        assertEquals(video.split('\n').sorted(), put.split('\n').sorted())
        assertEquals("the same again", put, start.first(put, start.pick(put)!!))
    }

    @Test
    fun `the viewer's own choice wins, and a list that is no index has none`() {
        val start = HlsStart(30_000_000, null) { all -> all.first { it.height == 494 } }
        assertEquals("https://v.example/2622.m3u8", start.pick(video)!!.variant.uri)
        assertNull(start.pick("#EXTM3U\n#EXTINF:6,\nhttps://v.example/1.m4s\n"))
    }

    @Test
    fun `the sound the viewer hears films in is fetched ahead, not the film's own`() {
        fun sound(group: String, tag: String, channels: String, more: String = "") =
            "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"$group\",NAME=\"$tag\",LANGUAGE=\"$tag\",CHANNELS=\"$channels\"$more,URI=\"https://v.example/$group-$tag.m3u8\""
        val film = listOf(
            sound("atmos", "en", "16/JOC", ",DEFAULT=YES"), sound("atmos", "hi", "16/JOC"),
            sound("plain", "en", "2", ",DEFAULT=YES"), sound("plain", "hi", "2"), sound("plain", "ta", "2"),
            picture(14_000, "3840x1606", "hvc1.2.4.L150", "atmos"),
        ).joinToString("\n")
        fun ahead(heard: HlsStart.Heard?) = HlsStart(30_000_000, 1080 to 2340, heard = heard).pick(film)!!.audio
        assertEquals("https://v.example/atmos-en.m3u8", ahead(null))
        assertEquals("https://v.example/plain-en.m3u8", ahead(HlsStart.Heard("", SoundFormat.STEREO)))
        assertEquals("https://v.example/atmos-hi.m3u8", ahead(HlsStart.Heard("hi-IN", null)))
        assertEquals("https://v.example/plain-ta.m3u8", ahead(HlsStart.Heard("ta", SoundFormat.ATMOS)))
        assertEquals("not in this film", "https://v.example/atmos-en.m3u8", ahead(HlsStart.Heard("fr", null)))
    }
}
