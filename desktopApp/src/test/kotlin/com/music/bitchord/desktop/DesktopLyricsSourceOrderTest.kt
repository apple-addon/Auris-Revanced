package com.music.bitchord.desktop

import com.music.bitchord.data.lyrics.LyricsSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The source list, as the settings dialog stores it and the lookup reads it back. */
class DesktopLyricsSourceOrderTest {

    @Test
    fun theChainIsTheStoredOrderNarrowedToWhatIsTicked() {
        val order = listOf("lrc.red", "LRCLIB", "PaxSenix")
        assertEquals(
            listOf("lrc.red", "PaxSenix"),
            DesktopLyricsClient.enabledSources(order, setOf("PaxSenix", "lrc.red")),
        )
    }

    @Test
    fun untickingEverythingLeavesNothingToAsk() {
        assertEquals(emptyList(), DesktopLyricsClient.enabledSources(listOf("LRCLIB"), emptySet()))
    }

    @Test
    fun theDesktopOffersThePhonesProvidersInThePhonesOrder() {
        // One provider list for both apps: the lookup is the phone's LyricsRepository.
        val names = DesktopLyricsClient.sources.map { it.name }
        assertEquals(LyricsSource.offered.map { it.label }, names)
        assertTrue(names.all { lyricsSourceNamed(it) != null })
        // Whole lines only, so it comes after the word-synced ones.
        assertEquals("LRCLIB", names.last())
    }

    @Test
    fun everySourceOfferedIsOneTheLookupCanActuallyAsk() {
        // The dialog is built from [sources]; a name in it with no provider behind it is a row that
        // silently does nothing when ticked.
        val order = DesktopLyricsClient.sources.map { it.name }
        assertEquals(order, DesktopLyricsClient.enabledSources(order, order.toSet()))
    }
}
