package com.music.bitchord.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TriesAgainTest {
    @Test
    fun `asks soon first, then less and less often, and not for ever`() {
        val waits = generateSequence(0) { it + 1 }.map { TriesAgain.waitBefore(it, 0) }.takeWhile { it != null }.map { it!! }.toList()
        assertEquals(2_000L, waits.first())
        assertEquals(waits.sorted(), waits)
        assertTrue(waits.size in 5..10 && waits.last() <= 60_000L)
    }

    @Test
    fun `never sooner than the server asked for, however long that is within reason`() {
        assertEquals(5_000L, TriesAgain.waitBefore(0, 5_000))
        assertEquals(8_000L, TriesAgain.waitBefore(2, 5_000))
        assertEquals(120_000L, TriesAgain.waitBefore(0, 3_600_000))
    }

    @Test
    fun `two pages with the same words count for themselves, and a later failure starts afresh`() {
        TriesAgain.passes("busy")
        assertEquals(2_000L, TriesAgain.next("busy", 1, 0))
        assertEquals(4_000L, TriesAgain.next("busy", 1, 5_000))
        assertEquals(2_000L, TriesAgain.next("busy", 2, 5_000))
        assertEquals(2_000L, TriesAgain.next("busy", 1, 500_000))
    }

    @Test
    fun `only words that were named, and after the last try no more`() {
        assertFalse(TriesAgain.isPassing("no such page"))
        TriesAgain.passes("gone for a while")
        assertTrue(TriesAgain.isPassing("gone for a while"))
        var at = 0L
        val times = generateSequence { TriesAgain.next("gone for a while", 7, at)?.also { at += it } }.count()
        assertEquals(8, times)
        assertNull(TriesAgain.next("gone for a while", 7, at))
    }
}
