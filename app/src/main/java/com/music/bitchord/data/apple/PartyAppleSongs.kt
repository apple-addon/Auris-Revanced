package com.music.bitchord.data.apple

import com.music.bitchord.data.sources.SourceRegistry

/**
 * Songs a party brought from another Appix phone, by the id they have there, and the Apple song
 * each of them is. That id names a source of the other phone's and says nothing here.
 */
object PartyAppleSongs {
    private const val MAX = 400
    private val NUMBER = Regex("""\d{5,20}""")
    private val songs = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > MAX
    }

    fun remember(videoId: String, appleId: String?) {
        if (appleId == null || !NUMBER.matches(appleId)) return
        synchronized(songs) { songs[videoId] = appleId }
    }

    fun appleId(videoId: String): String? = synchronized(songs) { songs[videoId] }

    /** What to tell the party about a song here: its own number, or the one it came with. */
    fun numberFor(videoId: String): String? {
        val (configId, id) = SourceRegistry.parseTrackKey(videoId) ?: return null
        return id.takeIf { NUMBER.matches(it) && AppleManifestLocator.isAppleConfigCached(configId) == true } ?: appleId(videoId)
    }
}
