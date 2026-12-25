package com.music.bitchord.data.spotify

import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.songOrNull
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.TrackMatcher

/** Finds the playable recording of a song Spotify names. */
object SpotifyImporter {

    private const val TAG = "SpotifyImporter"

    /**
     * The YouTube Music song that is [track], or null if there is none: the
     * best candidate by title, artist, length and album, and failing that the
     * search's first hit.
     */
    suspend fun matchTrack(track: SpotifyTrack): Song? {
        val target = TrackMatcher.Target(
            title = track.title,
            artist = track.artist,
            durationSec = track.durationMs.takeIf { it > 0 }?.div(1000),
            album = track.album,
        )
        // The queries, in the order the matcher wants them: the title with the
        // artist, then the title alone.
        //
        // The second one is not a nicety. A Spotify title carries the
        // packaging — the bracketed feature, the question mark — and handing
        // that to a catalogue verbatim asks it to match on words it has never
        // stored. "I KNOW ? Travis Scott" finds nothing; "I KNOW ?" finds the
        // recording. A row that found no counterpart was greyed out and
        // unplayable, and the reason was a query one word too long.
        val queries = TrackMatcher.queries(target).ifEmpty {
            listOf(listOf(track.title, track.artist).filter { it.isNotBlank() }.joinToString(" "))
        }
        // YouTube first, and only when it is switched on. Its search is the
        // widest catalogue and the best matcher input, but a listener who
        // turned YouTube off did so because they do not want its streams —
        // and asking it anyway is how a Spotify search came back with ten
        // tracks and "0 playable".
        if (SourceRegistry.youtubeEnabled()) {
            for (query in queries) {
                val result = YtMusicRepository.search(query, SearchFilter.SONGS)
                result.onFailure { error ->
                    Log.w(TAG, "YouTube could not be asked for '${track.title}': ${error.message}")
                }
                val candidates = result.getOrNull()
                    ?.mapNotNull { row -> row.songOrNull() }
                    .orEmpty()
                // Only a candidate the matcher accepts. This used to fall back to
                // the search engine's first row, which is how an album page came
                // back with the right titles under entirely different artists: a
                // track none of the sources held was silently replaced by whatever
                // YouTube returned first. A miss is a `spotify:` row now — the
                // page keeps Spotify's own credit, and the player resolves the
                // recording by name when it is actually played.
                TrackMatcher.best(candidates, target)?.let { return it }
            }
        }
        // Then the sources themselves. Their rows already carry their own ids
        // (see [MusicSource.search]), so a hit here is directly playable and
        // needs no substitution at play time: the queue entry points at the
        // source that answered.
        for (source in SourceRegistry.active()) {
            if (source.kind == SourceKind.YOUTUBE) continue
            for (ask in queries) {
                val rows = runCatching { source.search(ask, limit = SOURCE_MATCH_ROWS) }
                    .onFailure { error ->
                        Log.w(TAG, "'${source.displayName}' could not be asked for '${track.title}': ${error.message}")
                    }
                    .getOrNull()
                    .orEmpty()
                val best = TrackMatcher.best(rows, target) ?: continue
                Log.d(TAG, "'${track.title}' matched on ${source.displayName}")
                return best
            }
        }
        return null
    }

    /** Rows one source is asked for when matching a Spotify track. */
    private const val SOURCE_MATCH_ROWS = 5
}
