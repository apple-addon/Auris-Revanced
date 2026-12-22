package com.music.bitchord.playback

import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

import com.music.bitchord.data.apple.AppleCatalogue
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.SourceResolver
import com.music.bitchord.data.sources.TrackMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Tells the Apple addon which songs come next, so it readies them before
 * they are reached.
 *
 * The addon used to ready only the song right after the current one, so a
 * skip of three or five landed on a song it had never seen: 2.5-4 s of Apple
 * calls (playlist, key, index) before the first byte. Readied, the same song
 * starts in milliseconds. The addon stops readying the moment a song is
 * really picked, so this never competes with what is playing.
 *
 * A queue recommended by Spotify or YouTube holds no Apple ids, so nothing of
 * it was ever readied and every skip waited for the search and a cold start:
 * 1.5 to 6 s each (2026-12-15, user). Those songs are looked up here first,
 * with the searches playback will make, whose answers it then reuses.
 */
internal object AppleQueueWarm {
    /** As many as a quick run of skips reaches. */
    const val DEPTH = 8

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** A queue song: its id in the queue, and what it is searched by. */
    class Row(val mediaId: String, val target: TrackMatcher.Target)

    @Volatile
    private var lastSent: List<String> = emptyList()

    private var job: Job? = null

    /** Apple's id for queue songs already looked up; "" for one Apple does not hold. */
    private val known = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, String>) = size > 400
    }

    /** Called from the player's thread on every song change; the newest queue wins. */
    @Synchronized
    fun send(rows: List<Row>) {
        job?.cancel()
        if (rows.isEmpty()) return
        job = scope.launch {
            val handle = AppleSources.handle() ?: return@launch
            val next = rows.take(DEPTH)
            val ids = arrayOfNulls<String>(next.size)
            next.forEachIndexed { index, row -> ids[index] = appleId(row, handle.configId) }
            if (ids.none { it == null }) {
                tell(handle.baseUrl, ids)
                return@launch
            }
            // The song just picked is being looked up and opened right now.
            delay(LOOKUP_AFTER_MS)
            val source = SourceRegistry.activeForPlayback().firstOrNull { it.configId == handle.configId }
                ?: return@launch
            next.forEachIndexed { index, row ->
                if (ids[index] != null) return@forEachIndexed
                val found = SourceResolver.trackIdOn(source, row.target) ?: return@forEachIndexed
                if (!isActive) return@launch
                synchronized(known) { known[row.mediaId] = found }
                ids[index] = found
                // The next song at once: it is the likeliest skip, and the
                // rest of the list takes a few seconds to look up.
                if (index == 0) tell(handle.baseUrl, ids)
            }
            tell(handle.baseUrl, ids)
        }
    }

    private fun appleId(row: Row, appleConfigId: String): String? {
        val key = SourceRegistry.parseTrackKey(row.mediaId)
        // Another source's own song: never Apple's to ready.
        if (key != null) return if (key.first == appleConfigId) key.second else ""
        if (row.target.isVideo) return ""
        return synchronized(known) { known[row.mediaId] }
    }

    private suspend fun tell(baseUrl: String, found: Array<String?>) {
        val ids = found.mapNotNull { it?.ifBlank { null } }.distinct()
        if (ids.isEmpty() || ids == lastSent) return
        lastSent = ids
        AppleCatalogue.warmQueue(baseUrl, ids, SourceResolver.requestForNow().wantsAtmos)
    }

    /**
     * Tells the addon, from the start and on every change, whether this
     * listener plays Dolby Atmos. It used to learn that only from the first
     * Dolby song asked for, so an album opened before then was readied in
     * lossless and its first Dolby song took 2.1 s instead of 0.6 s
     * (2026-12-21). An empty list readies nothing; the queue is told again in
     * the new format at the next song change.
     */
    fun watchFormat() {
        scope.launch {
            combine(
                AppSettings.audioQualityWifi,
                AppSettings.audioQualityCellular,
                AppSettings.meteredConnection,
            ) { _, _, metered ->
                // Offline: nothing to tell. A new network is a new address to
                // the addon, so it is told again then too.
                metered?.let { it to SourceResolver.requestForNow().wantsAtmos }
            }
                .filterNotNull()
                .distinctUntilChanged()
                .collect { (_, atmos) ->
                    lastSent = emptyList()
                    val handle = AppleSources.handle() ?: return@collect
                    AppleCatalogue.warmQueue(handle.baseUrl, emptyList(), atmos)
                }
        }
    }

    private const val LOOKUP_AFTER_MS = 400L
}
