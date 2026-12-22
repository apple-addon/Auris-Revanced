package com.music.bitchord.playback

import android.os.SystemClock
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.data.listentogether.ListenTogether
import com.music.bitchord.data.model.RADIO_KIND_LIVE
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.MusicProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * What each provider suggested after a song, kept for half an hour.
 *
 * Changing who suggests AutoPlay's songs took 1 to 5 s every time, also going
 * back to a provider already asked (2026-12-20, user's recording). Answers are
 * kept here, two callers share one request, and [warm] asks the providers not
 * chosen while the queue is open, so the swap has its songs waiting.
 */
internal object AutoplayShelf {
    private const val KEEP_MS = 30L * 60_000L
    private const val MAX_KEPT = 30

    private class Kept(val rows: List<Song>, val at: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val kept = LinkedHashMap<String, Kept>()
    private val running = HashMap<String, Deferred<List<Song>>>()

    private fun key(provider: MusicProvider, seedId: String) = "${provider.name}|$seedId"

    /** [provider]'s kept rows after [seedId], else [load]'s; empty answers and failures are not kept. */
    suspend fun rows(
        provider: MusicProvider,
        seedId: String,
        load: suspend () -> List<Song>,
    ): List<Song> {
        val key = key(provider, seedId)
        val work = synchronized(this) {
            kept[key]?.let { if (SystemClock.elapsedRealtime() - it.at < KEEP_MS) return it.rows }
            running[key] ?: scope.async {
                try {
                    load().also { if (it.isNotEmpty()) keep(key, it) }
                } finally {
                    synchronized(this@AutoplayShelf) { running.remove(key) }
                }
            }.also { if (it.isActive) running[key] = it }
        }
        return work.await()
    }

    private fun keep(key: String, rows: List<Song>) = synchronized(this) {
        kept.remove(key)
        kept[key] = Kept(rows, SystemClock.elapsedRealtime())
        while (kept.size > MAX_KEPT) kept.remove(kept.keys.first())
    }

    /** Drops rows that held nothing new for the queue, so a retry asks again. */
    fun forget(provider: MusicProvider, seedId: String): Unit = synchronized(this) {
        kept.remove(key(provider, seedId))
    }

    /** Gets every provider's songs after [seed] ready for the queue's menu. */
    fun warm(context: android.content.Context, seed: Song) {
        if (seed.radioKind == RADIO_KIND_LIVE || AppSettings.effectiveOffline.value) return
        if (ListenTogether.state.value.inParty) return
        MusicProvider.entries.forEach { provider ->
            if (provider == MusicProvider.APPLE &&
                (!AppSettings.providerCombination.usesApple || AppleManifestLocator.installed.value == false)
            ) {
                return@forEach
            }
            scope.launch {
                try {
                    val rows = suggestionsFrom(provider, seed)
                    // Their covers too: names came at once over 1 to 2 s of grey squares.
                    com.music.bitchord.ui.CoversAhead.queueRows(context, rows.take(MAX_QUEUED_AUTOPLAY + 4))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    TrackLog.d("BitChord", "AutoPlay ahead, ${provider.name}: ${e.message}", about = seed.videoId)
                }
            }
        }
    }
}
