package com.music.bitchord.data.stats

import com.music.bitchord.data.model.RADIO_KIND_EPISODE
import com.music.bitchord.data.model.RADIO_KIND_LIVE
import com.music.bitchord.data.sources.SourceRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.YearMonth

/** Stations are listening, but not songs: Replay ranks none of them, History lists them and can tune them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ListeningRadioTest {
    private val station = TrackEntry(
        id = SourceRegistry.trackKey("c", "ra.978194965"), title = "Apple Music 1", artist = "Live Station", ms = 90_000, plays = 2, last = 30,
    )
    private val sameFromALink = station.copy(id = SourceRegistry.trackKey("d", "ra.978194965"), last = 10)
    private val song = TrackEntry(id = SourceRegistry.trackKey("c", "42"), title = "Sajna", artist = "Darshan Raval", ms = 60_000, plays = 1, last = 20)

    @Test
    fun aStationIsKnownByItsId() {
        assertEquals("ra.978194965", station.stationId)
        assertEquals(RADIO_KIND_LIVE, station.song().radioKind)
        assertEquals(RADIO_KIND_EPISODE, station.copy(artist = "Rap Life Radio").radioKind)
        assertNull(song.stationId)
        assertNull(song.song().radioKind)
    }

    @Test
    fun replayRanksSongsAndHistoryListsEverythingOnce() = runBlocking {
        ListeningStats.init(RuntimeEnvironment.getApplication())
        ListeningStats.importAll(
            listOf(
                StoredBucket(
                    month = YearMonth.now().toString(),
                    tracks = listOf(station, sameFromALink, song),
                    artists = listOf(NameEntry("Live Station", ms = 90_000), NameEntry("Darshan Raval", ms = 60_000)),
                ),
            ),
        )
        val replay = ListeningStats.summary(ReplayPeriod.ALL_TIME)
        assertEquals(listOf("Sajna"), replay.songs.map { it.song.title })
        assertEquals(listOf("Darshan Raval"), replay.artists.map { it.title })
        assertEquals(listOf("Apple Music 1" to 30L, "Sajna" to 20L), ListeningStats.recent().map { it.first.title to it.second })
    }
}
