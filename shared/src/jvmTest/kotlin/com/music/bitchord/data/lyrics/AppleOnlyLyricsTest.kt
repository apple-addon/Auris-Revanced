package com.music.bitchord.data.lyrics

import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppleOnlyLyricsTest {
    private val asked = mutableListOf<LyricsSource>()

    @AfterTest
    fun reset() {
        LyricsRepository.isAppleSong = null
        LyricsRepository.appleProvider = null
    }

    private fun lookUp(id: String, apple: List<LyricLine>?, sources: Set<LyricsSource> = LyricsSource.offered.toSet()) = runBlocking {
        LyricsRepository.isAppleSong = { it.startsWith("apple:") }
        LyricsRepository.appleProvider = { _, _, _ -> apple }
        LyricsRepository.lyrics(id, "Song", "Artist", 0L, sources = sources, onSourceStarted = { asked += it })
    }

    @Test
    fun anAppleSongGetsApplesLyricsAndAsksNobodyElse() {
        val found = lookUp("apple:1", listOf(LyricLine(1_000, "a line")))
        assertEquals(LyricsSource.APPLE_MUSIC, found?.source)
        assertEquals(listOf(LyricsSource.APPLE_MUSIC), asked)
    }

    @Test
    fun withoutApplesAnAppleSongHasNoLyrics() {
        assertNull(lookUp("apple:2", null))
        assertEquals(listOf(LyricsSource.APPLE_MUSIC), asked)
    }

    @Test
    fun askingAnotherSourceByHandFindsNothingForAnAppleSong() {
        assertNull(lookUp("apple:3", listOf(LyricLine(1_000, "a line")), setOf(LyricsSource.LRCLIB)))
        assertEquals(emptyList(), asked)
    }

    @Test
    fun theSecondAskerGetsTheKeptAnswer() {
        lookUp("apple:4", listOf(LyricLine(1_000, "a line")))
        assertEquals("a line", lookUp("apple:4", null)?.lines?.first { it.text.isNotBlank() }?.text)
    }
}
