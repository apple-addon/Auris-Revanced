package com.music.bitchord.playback

import com.music.bitchord.data.apple.AppleCatalogue
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.sources.SourceRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
 */
internal object AppleQueueWarm {
    /** As many as a quick run of skips reaches. */
    const val DEPTH = 8

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastSent: List<String> = emptyList()

    fun send(mediaIds: List<String>) {
        if (mediaIds.isEmpty()) return
        scope.launch {
            val handle = AppleSources.handle() ?: return@launch
            val ids = mediaIds.asSequence()
                .mapNotNull { SourceRegistry.parseTrackKey(it) }
                .filter { (configId, _) -> configId == handle.configId }
                .map { (_, trackId) -> trackId }
                .take(DEPTH)
                .toList()
            if (ids.isEmpty() || ids == lastSent) return@launch
            lastSent = ids
            AppleCatalogue.warmQueue(handle.baseUrl, ids)
        }
    }
}
