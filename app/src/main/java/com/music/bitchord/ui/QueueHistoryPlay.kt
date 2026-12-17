package com.music.bitchord.ui

import androidx.media3.session.MediaController
import com.music.bitchord.data.model.RADIO_KIND_LIVE
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.playback.LiveRadioNowPlaying
import com.music.bitchord.playback.toMediaItem

/**
 * Plays a row of the queue's History again and leaves what was to come after
 * it. Still in the queue behind the playing song, it is gone back to; from an
 * earlier queue, it is put next and skipped to.
 */
internal fun playFromHistory(controller: MediaController, song: Song) {
    val behind = (controller.currentMediaItemIndex - 1 downTo 0)
        .firstOrNull { controller.getMediaItemAt(it).mediaId == song.videoId }
    if (behind != null) {
        controller.seekTo(behind, 0L)
    } else {
        val at = if (controller.mediaItemCount == 0) 0 else controller.currentMediaItemIndex + 1
        controller.addMediaItem(at, song.toMediaItem())
        controller.seekTo(at, 0L)
    }
    controller.prepare()
    controller.play()
}

/**
 * The song a live station is on, as a catalogue song: what the star, the menu
 * and Add to Playlist mean while one plays. Null while the station names none.
 */
internal fun liveSong(row: Song, track: LiveRadioNowPlaying.Track?): Song? {
    if (row.radioKind != RADIO_KIND_LIVE || track == null || track.stationMediaId != row.videoId) return null
    val id = track.adamId ?: return null
    val config = SourceRegistry.parseTrackKey(row.videoId)?.first ?: return null
    return Song(
        videoId = SourceRegistry.trackKey(config, id),
        title = track.title,
        artist = track.artist,
        thumbnailUrl = track.artworkUrl,
        albumName = track.album,
    )
}
