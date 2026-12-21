package com.music.bitchord.data.apple

import androidx.media3.common.MediaItem
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.sources.SourceTrackKeys
import com.music.bitchord.playback.AppleAudioAnalysis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Apple's audio analysis of the songs about to crossfade, as the crossfade
 * asks for them.
 *
 * Apple Music's app fetches this from Apple with each song and keeps it in a
 * local database; here it comes through our server (`analysis/songs`), which
 * holds Apple's token and keeps one copy of each song's analysis for every
 * member. Only Apple catalogue songs have one. Answers, including "Apple has
 * none", are kept for the session; a failed fetch is asked again the next
 * time the pair changes.
 */
object AppleAudioAnalysisStore {
    private const val TAG = "AppleAnalysis"
    private const val MAX_ENTRIES = 256

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val known = object : LinkedHashMap<String, AppleAudioAnalysis?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AppleAudioAnalysis?>?): Boolean =
            size > MAX_ENTRIES
    }
    private val inFlight = mutableSetOf<String>()

    /** The Apple catalogue id of a queue item, or null when it is not an Apple song. */
    fun appleSongIdOf(item: MediaItem): String? =
        SourceTrackKeys.parse(item.mediaId)
            ?.takeIf { (config, track) ->
                track.isNotEmpty() && track.all(Char::isDigit) &&
                    AppleManifestLocator.isAppleConfigCached(config) == true
            }
            ?.second

    /** What has arrived for [item]; null when it is not an Apple song, Apple has none, or it is still on its way. */
    fun analysisFor(item: MediaItem): AppleAudioAnalysis? {
        val id = appleSongIdOf(item) ?: return null
        return synchronized(known) { known[id] }
    }

    /** Fetches whatever is missing for [items] in one request. */
    fun request(items: List<MediaItem>) {
        val ids = synchronized(known) {
            items.mapNotNull(::appleSongIdOf)
                .distinct()
                .filter { it !in known && it !in inFlight }
                .also { inFlight.addAll(it) }
        }
        if (ids.isEmpty()) return
        scope.launch {
            try {
                val handle = AppleSources.handle() ?: return@launch
                AppleCatalogue.audioAnalysis(handle.baseUrl, ids)
                    .onSuccess { response ->
                        synchronized(known) {
                            for (id in ids) {
                                if (response.analysis.containsKey(id)) known[id] = response.analysis[id]
                            }
                        }
                        TrackLog.d(TAG, "analysis for ${ids.size} song(s): ${response.analysis.count { it.value != null }} found")
                    }
                    .onFailure { error -> TrackLog.d(TAG, "analysis fetch failed: ${error.message}") }
            } finally {
                synchronized(known) { inFlight.removeAll(ids.toSet()) }
            }
        }
    }
}
