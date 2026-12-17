package com.music.bitchord.playback

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.music.bitchord.data.model.MINI_ART_PX
import com.music.bitchord.data.model.artworkAt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Puts a live station's playing song on screen, its cover only once that cover
 * is on the phone. Until then the station's own picture stands: a cover that
 * had not arrived, or whose download failed, used to leave the player and the
 * mini bar empty for the whole song (user's recording, 2026-12-16).
 */
internal class LiveCovers(private val context: Context, private val scope: CoroutineScope) {
    private var heard: LiveRadioNowPlaying.Track? = null
    private var job: Job? = null

    fun onTrack(track: LiveRadioNowPlaying.Track) {
        if (track == heard) return
        heard = track
        job?.cancel()
        val cover = track.artworkUrl
        if (cover == null) {
            LiveRadioNowPlaying.publish(track)
            return
        }
        job = scope.launch {
            val first = async { fetch(cover) }
            // Title and cover together when the cover is quick, as it mostly is.
            if (withTimeoutOrNull(COVER_HEAD_START_MS) { first.await() } == true) {
                LiveRadioNowPlaying.publish(track)
                return@launch
            }
            LiveRadioNowPlaying.publish(track.copy(artworkUrl = null))
            var loaded = first.await()
            while (!loaded) {
                delay(RETRY_MS)
                loaded = fetch(cover)
            }
            LiveRadioNowPlaying.publish(track)
        }
    }

    /** Another row plays now; the song a station was on no longer counts. */
    fun onRowChanged(mediaId: String?) {
        if (heard?.stationMediaId != mediaId) {
            job?.cancel()
            heard = null
        }
        LiveRadioNowPlaying.clearUnless(mediaId)
    }

    private suspend fun fetch(cover: String): Boolean {
        val request = ImageRequest.Builder(context).data(cover.artworkAt(MINI_ART_PX)).size(MINI_ART_PX).build()
        return SingletonImageLoader.get(context).execute(request) is SuccessResult
    }

    private companion object {
        const val COVER_HEAD_START_MS = 1_200L
        const val RETRY_MS = 4_000L
    }
}
