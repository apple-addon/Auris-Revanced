package com.music.bitchord.data.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UntimedLyricsTest {
    private val none = """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="None" xml:lang="en"><head/><body><div><p>one</p><p>two</p></div><div><p> </p><p>three</p></div></body></tt>"""

    @Test
    fun wordsWithoutTimesAreLyricsForAppleSongs() {
        val lines = TtmlLyrics.parse(none, untimedToo = true)
        assertEquals(listOf("one", "two", "", "three"), lines.map { it.text })
        assertTrue(lines.all { it.timeMs == 0L })
    }

    @Test
    fun anotherSourceNeverOffersThem() {
        assertTrue(TtmlLyrics.parse(none).isEmpty())
    }

    @Test
    fun timedLyricsStayAsTheyWere() {
        val timed = none.replace("<p>one</p><p>two</p>", """<p begin="1.0" end="2.0">one</p><p begin="2.0" end="3.0">two</p>""")
        assertEquals(listOf("one", "two"), TtmlLyrics.parse(timed, untimedToo = true).filterNot { it.isGap }.map { it.text })
    }
}
