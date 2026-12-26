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

    /** Whether this track is one of Apple Music's own, by its id. */
    suspend fun owns(videoId: String): Boolean {
        if (PartyAppleSongs.appleId(videoId) != null) return AppleSources.handle() != null
        val (configId, songId) = SourceRegistry.parseTrackKey(videoId) ?: return false
        return SONG_ID.matches(songId) && (AppleManifestLocator.isAppleConfig(configId) || looksOwn(videoId))
    }

    /**
     * [owns] from what is known already, for the player's thread. Right after
     * launch, or with no network, that may be nothing: an Apple-shaped id then
     * counts as Apple's, so that nobody else is asked for one of its songs.
     */
    fun looksOwn(videoId: String): Boolean {
        if (PartyAppleSongs.appleId(videoId) != null) return AppleManifestLocator.isInstalledKnown() != false
        val (configId, songId) = SourceRegistry.parseTrackKey(videoId) ?: return false
        if (!SONG_ID.matches(songId)) return false
        return AppleManifestLocator.isAppleConfigCached(configId)
            ?: (AppleManifestLocator.isInstalledKnown() != false)
    }

    suspend fun lyrics(videoId: String, title: String = "", artist: String = ""): List<LyricLine>? {
        val handle = AppleSources.handle() ?: throw java.io.IOException("the Apple addon is not there yet")
        // A song from another catalogue that played from the Apple addon
        // shows the lyrics of the Apple copy that played (2026-12-15, user).
        val key = SourceRegistry.parseTrackKey(videoId)
            ?.takeIf { (configId, _) -> configId == handle.configId }
            ?.let { videoId }
            ?: PartyAppleSongs.appleId(videoId)?.let { SourceRegistry.trackKey(handle.configId, it) }
            ?: ServedAppleCopies.find(title, artist)
            ?: return null
        val (configId, songId) = SourceRegistry.parseTrackKey(key) ?: return null
        if (configId != handle.configId || !SONG_ID.matches(songId)) return null
        // Asked twice when the connection dropped it: no other source stands
        // in for Apple's. "Apple has none" is an answer and is not asked again.
        val first = AppleCatalogue.lyrics(handle.baseUrl, songId)
        val response = if (first.exceptionOrNull() is java.io.IOException) {
            kotlinx.coroutines.delay(700)
            AppleCatalogue.lyrics(handle.baseUrl, songId)
        } else {
            first
        }.getOrElse { failure ->
            // Apple has no such page: an answer. Anything else is a question still open, and
            // calling it "no lyrics" kept a song without them for as long as it played.
            if (failure is AppleMissingException || failure is AppleTooLargeException) return null
            throw failure
        }
        if (response.ttml.isBlank()) return null
        com.music.bitchord.playback.smart.VersionShift.note(videoId, songId, response.ttml)
        return TtmlLyrics.parse(response.ttml, untimedToo = true).takeIf { it.isNotEmpty() }
    }
}

/**
 * Which Apple track played a song from another catalogue, by title and
 * artist, so its lyrics can be Apple's. Filled by the source resolver when
 * the Apple addon serves a match; the last few hundred are kept.
 */
object ServedAppleCopies {
    private const val MAX = 300
    private val byName = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > MAX
    }

    private fun key(title: String, artist: String): String? {
        val t = title.trim().lowercase()
        if (t.isEmpty()) return null
        return t + "\u0000" + artist.trim().lowercase()
    }

    fun remember(title: String, artist: String, appleTrackKey: String) {
        val k = key(title, artist) ?: return
        synchronized(byName) { byName[k] = appleTrackKey }
    }

    fun find(title: String, artist: String): String? {
        val k = key(title, artist) ?: return null
        return synchronized(byName) { byName[k] }
    }
}
