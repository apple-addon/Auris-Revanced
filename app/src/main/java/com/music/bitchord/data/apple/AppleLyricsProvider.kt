package com.music.bitchord.data.apple

import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.TtmlLyrics
import com.music.bitchord.data.sources.SourceRegistry

/**
 * Full Apple lyrics for an Apple-backed track, through the installed addon.
 *
 * The addon is the only component holding the account's Music-User-Token,
 * which Apple requires for the lyrics document.  The track id in the player's
 * media id is already the Apple catalogue id, so this asks for the exact
 * recording rather than searching by title and hoping it picks the right one.
 */
object AppleLyricsProvider {
    private val SONG_ID = Regex("""\d{5,}""")

    suspend fun lyrics(videoId: String): List<LyricLine>? {
        val handle = AppleSources.handle() ?: return null
        val (configId, songId) = SourceRegistry.parseTrackKey(videoId) ?: return null
        if (configId != handle.configId || !SONG_ID.matches(songId)) return null
        val response = AppleCatalogue.lyrics(handle.baseUrl, songId).getOrNull() ?: return null
        if (response.ttml.isBlank()) return null
        return TtmlLyrics.parse(response.ttml).takeIf { it.isNotEmpty() }
    }
}
