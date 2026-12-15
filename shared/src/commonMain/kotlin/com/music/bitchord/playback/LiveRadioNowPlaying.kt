package com.music.bitchord.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The song a live Apple station is playing right now, as the stream itself
 * names it.
 *
 * Apple's live radio carries the playing song in every segment as timed ID3
 * (title, artist, album, a cover link and the song's catalogue id). The
 * player reads it as it is heard and publishes it here; the player screen
 * shows it the way Apple's own does, with the station's name and art as the
 * fallback while a stream names nothing (a jingle, a talk break).
 */
object LiveRadioNowPlaying {

    data class Track(
        /** The queue row (the station) this was heard on. */
        val stationMediaId: String,
        val title: String,
        val artist: String,
        val album: String? = null,
        val artworkUrl: String? = null,
        /** Apple's catalogue id for the song, when the stream names one. */
        val adamId: String? = null,
    )

    private val _track = MutableStateFlow<Track?>(null)
    val track: StateFlow<Track?> = _track.asStateFlow()

    fun publish(track: Track?) {
        if (_track.value != track) _track.value = track
    }

    /** Forgets the song when the station stops being the one playing. */
    fun clearUnless(stationMediaId: String?) {
        val current = _track.value ?: return
        if (current.stationMediaId != stationMediaId) _track.value = null
    }
}

/**
 * This row as the screen shows it: a live station shows the song it is
 * playing (title, artist, cover), as Apple's live radio does, and its own
 * name and art while the stream names nothing. The row's identity (its id,
 * the station's name in [Song.radioName]) is unchanged, so the star, the
 * queue and the history still mean the station.
 */
fun com.music.bitchord.data.model.Song.withLiveNowPlaying(track: LiveRadioNowPlaying.Track?): com.music.bitchord.data.model.Song =
    if (radioKind != com.music.bitchord.data.model.RADIO_KIND_LIVE || track == null || track.stationMediaId != videoId) {
        this
    } else {
        copy(
            title = track.title,
            artist = track.artist.ifBlank { artist },
            thumbnailUrl = track.artworkUrl ?: thumbnailUrl,
            albumName = track.album,
        )
    }
