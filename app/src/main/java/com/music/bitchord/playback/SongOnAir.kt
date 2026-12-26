package com.music.bitchord.playback

import com.music.bitchord.playback.LiveRadioNowPlaying.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest

/** A stream that names nothing for this long is past the song: a jingle, or somebody talking. */
internal const val SONG_ON_AIR_BREAK_MS = 4_000L

private fun Track.sameSongAs(other: Track): Boolean =
    if (adamId != null && other.adamId != null) adamId == other.adamId
    else title.equals(other.title, ignoreCase = true) && artist.equals(other.artist, ignoreCase = true)

/**
 * Waits until the song a live station is playing is over; in a break, until the next one is.
 *
 * A station is one endless item to the player: no song in it ever ends as a queue's does, and a
 * sleep timer set to "After this song" played on all night. Another station chosen meanwhile
 * starts over with its own song.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun awaitSongOnAirOver(onAir: Flow<Track?>) {
    var song = onAir.filterNotNull().first()
    while (true) {
        val next = onAir.mapLatest { now ->
            when {
                now == null -> { delay(SONG_ON_AIR_BREAK_MS); End(null) }
                now.stationMediaId != song.stationMediaId || !now.sameSongAs(song) -> End(now)
                else -> null
            }
        }.filterNotNull().first().next
        if (next == null || next.stationMediaId == song.stationMediaId) return
        song = next
    }
}

private class End(val next: Track?)
