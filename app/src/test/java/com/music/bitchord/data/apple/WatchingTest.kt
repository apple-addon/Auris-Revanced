package com.music.bitchord.data.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Continue Watching: what stands in it, and what goes out of it. */
class WatchingTest {
    private val minute = 60_000L

    private fun film(id: String, at: Long, long: Long = 120 * minute) =
        WatchedTitle(kind = "movie", id = id, title = id, positionMs = at, durationMs = long)

    private fun episode(id: String, show: String, at: Long, long: Long = 40 * minute) =
        WatchedTitle(kind = "episode", id = id, title = id, showId = show, showTitle = show, positionMs = at, durationMs = long)

    @Test
    fun aFilmBegunStandsInFrontWithItsPlace() {
        val list = listOf(film("old", 10 * minute)).watched(film("new", 3 * minute), next = null)
        assertEquals(listOf("new", "old"), list.map { it.id })
        assertEquals(3 * minute, list.first().positionMs)
        assertEquals(117, list.first().minutesLeft)
    }

    @Test
    fun aFilmSeenToItsCreditsGoes() {
        val seen = film("a", 119 * minute)
        assertTrue(seen.isSeen())
        assertEquals(emptyList<WatchedTitle>(), listOf(film("a", 60 * minute)).watched(seen, next = null))
    }

    @Test
    fun afterAnEpisodeTheNextOneWaitsAtItsBeginning() {
        val list = listOf(episode("e1", "s", 20 * minute)).watched(episode("e1", "s", 39 * minute), episode("e2", "s", 5 * minute))
        assertEquals(listOf("e2"), list.map { it.id })
        assertEquals(0L, list.single().positionMs)
    }

    @Test
    fun aSeriesHasOnePlace() {
        val list = listOf(episode("e1", "s", 20 * minute), film("f", 5 * minute)).watched(episode("e4", "s", 2 * minute), next = null)
        assertEquals(listOf("e4", "f"), list.map { it.id })
    }

    @Test
    fun trailersAndALookOfAFewSecondsAreNotKept() {
        assertEquals(emptyList<WatchedTitle>(), emptyList<WatchedTitle>().watched(film("clip", minute, long = 2 * minute), next = null))
        assertEquals(emptyList<WatchedTitle>(), emptyList<WatchedTitle>().watched(film("look", 5_000L), next = null))
    }

    @Test
    fun oneBegunBeforeAndWoundBackKeepsItsPlace() {
        val list = listOf(film("a", 50 * minute)).watched(film("a", 5_000L), next = null)
        assertEquals(5_000L, list.single().positionMs)
    }
}
