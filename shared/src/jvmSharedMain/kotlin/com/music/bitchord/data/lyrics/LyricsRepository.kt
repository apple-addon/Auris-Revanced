package com.music.bitchord.data.lyrics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import java.util.Locale

/**
 * Where the player gets its lyrics.
 *
 * An Apple Music song gets Apple's own lyrics by its id, or none: nobody else
 * is asked for it. Any other song is asked for at every enabled source at once,
 * and the first in the listener's order to have it wins.
 *
 * A finished answer is kept for a day, by recording when the file names one and
 * by track id otherwise. Only timed lyrics are: plain text is worth retrying.
 */
object LyricsRepository {

    /** Lyrics, and which source they turned out to come from. */
    data class Result(val source: LyricsSource, val lines: List<LyricLine>)

    /**
     * [sources] is the user's pick from Settings; anything not in it is not
     * contacted at all. An empty set means no lyrics, which is the same answer
     * as switching the feature off. [order] is tried first-to-last; a source
     * missing from it (an upgrade that added one after the order was last
     * saved) falls in after everything named, in [LyricsSource]'s own order.
     *
     * [prioritizeSyllableSync] decides what happens once *something* has come
     * back: off, the highest-priority source's own answer is taken as-is,
     * word-synced or not — priority is priority, and second-guessing it with
     * more network calls after it has already answered is not what "first"
     * was supposed to mean. On, a merely line-synced answer is kept only as a
     * fallback, and the search keeps going through the rest of [order] for a
     * word-synced one, taking the top-priority source that has one.
     */
    suspend fun lyrics(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        sources: Set<LyricsSource> = LyricsSource.entries.toSet(),
        order: List<LyricsSource> = LyricsSource.entries,
        prioritizeSyllableSync: Boolean = false,
        isrc: String? = null,
        /** Called from the provider job itself, including for lazily-started providers. */
        onSourceStarted: ((LyricsSource) -> Unit)? = null,
        /**
         * Reports a completed provider attempt. A null result is a genuine miss;
         * a cancelled race loser is deliberately not reported as one.
         */
        onSourceResult: ((LyricsSource, Result?) -> Unit)? = null,
        /** Lets callers turn a cancelled race loser back into "not fetched". */
        onSourceCancelled: ((LyricsSource) -> Unit)? = null,
        /** Null came back because nobody answered, not because there are no lyrics: worth asking again. */
        onUnanswered: (() -> Unit)? = null,
    ): Result? = coroutineScope {
        // An Apple Music song has Apple's lyrics or none: nobody else is asked.
        if (isAppleSong?.invoke(videoId) == true) {
            return@coroutineScope if (LyricsSource.APPLE_MUSIC in sources) {
                appleOnly(videoId, title, artist, onSourceStarted, onSourceResult, onSourceCancelled, onUnanswered)
            } else {
                null
            }
        }
        val sequence = (order + LyricsSource.offered)
            .distinct()
            .filter { it in sources }

        // Every source but Apple is asked for a name, and
        // YouTube's is not the name anyone catalogued. Cleaned once, here,
        // rather than by whichever source thought to do it for itself.
        val searchTitle = title.forLyricsSearch()
        val searchArtist = artist.artistForLyricsSearch()

        val key = isrcKey(isrc) ?: trackKey(videoId)
        cachedLyrics(key, sources, prioritizeSyllableSync)?.let { return@coroutineScope it }

        val racing: List<Pair<LyricsSource, Deferred<Result?>>> = sequence.map { source ->
            source to async(Dispatchers.IO) {
                try {
                    onSourceStarted?.invoke(source)
                    val found = withinDeadline(SOURCE_TIMEOUT_MS) {
                        fetch(source, videoId, searchTitle, searchArtist, durationMs, album, isrc?.takeIf { it.isNotBlank() })
                    }?.takeIf { it.isNotEmpty() }?.let { result(source, it) }
                    onSourceResult?.invoke(source, found)
                    found
                } catch (cancelled: CancellationException) {
                    onSourceCancelled?.invoke(source)
                    throw cancelled
                } catch (_: Exception) {
                    onSourceResult?.invoke(source, null)
                    null
                }
            }
        }

        // Apple's lyrics are for this very recording, by its id. The sources
        // set before it still win when they are quick; once Apple's are here
        // they get [EXACT_GRACE_MS] more, not their whole deadline each. An
        // answer that took 0.3 s used to be shown after 2.7.
        val apple = racing.firstOrNull { it.first == LyricsSource.APPLE_MUSIC }?.second
        val exact = apple?.let { job ->
            readyAfterGrace(job, EXACT_GRACE_MS) { it.lines.any { line -> line.isWordSynced || line.timeMs > 0 } }
        }
        try {
            var lineSynced: Result? = null
            for ((source, job) in racing) {
                if (exact != null && source != LyricsSource.APPLE_MUSIC && !apple.isTaken(racing, source)) {
                    val first = firstOf(job, exact)
                    if (first == null) {
                        val lyrics = apple.await() ?: continue
                        rememberLyrics(key, lyrics)
                        return@coroutineScope lyrics
                    }
                }
                val found = runCatching { job.await() }.getOrNull() ?: continue
                if (found.lines.any { it.isWordSynced }) {
                    rememberLyrics(key, found)
                    return@coroutineScope found
                }
                if (!prioritizeSyllableSync && found.lines.any { it.timeMs > 0 }) {
                    rememberLyrics(key, found)
                    return@coroutineScope found
                }
                if (lineSynced == null) lineSynced = found
            }
            lineSynced?.also { rememberLyrics(key, it) }
        } finally {
            // Whoever lost the race is no longer worth waiting on, and
            // coroutineScope will not return while they are still running.
            racing.forEach { it.second.cancel() }
            exact?.cancel()
        }
    }

    private suspend fun fetch(
        source: LyricsSource,
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
        isrc: String?,
    ): List<LyricLine>? = when (source) {
        LyricsSource.APPLE_MUSIC -> appleProvider?.invoke(videoId, title, artist)
        LyricsSource.LRC_RED -> LrcRed.lyrics(title, artist, durationMs, isrc)
        LyricsSource.PAXSENIX -> PaxSenix.lyrics(title, artist, durationMs, album)
        LyricsSource.LRCLIB -> LrcLib.lyrics(title, artist, durationMs)
    }

    /**
     * Apple's lyrics for a song: by its own Apple id, or by the Apple copy
     * that played a song from another catalogue (videoId, title, artist).
     */
    var appleProvider: (suspend (String, String, String) -> List<LyricLine>?)? = null

    /** Whether a track is Apple Music's own, by its id. Apple's lyrics are then the only ones it can have. */
    var isAppleSong: (suspend (String) -> Boolean)? = null

    private suspend fun appleOnly(
        videoId: String,
        title: String,
        artist: String,
        onStarted: ((LyricsSource) -> Unit)?,
        onResult: ((LyricsSource, Result?) -> Unit)?,
        onCancelled: ((LyricsSource) -> Unit)?,
        onUnanswered: (() -> Unit)?,
    ): Result? = try {
        onStarted?.invoke(LyricsSource.APPLE_MUSIC)
        val key = trackKey(videoId)
        val kept = cachedLyrics(key, setOf(LyricsSource.APPLE_MUSIC), false)
        var answered = kept != null
        val found = kept ?: withTimeoutOrNull(APPLE_ONLY_TIMEOUT_MS) {
            appleProvider?.invoke(videoId, title, artist).also { answered = true }
        }
            ?.takeIf { it.isNotEmpty() }
            ?.let { result(LyricsSource.APPLE_MUSIC, it) }
            ?.also { rememberLyrics(key, it) }
        if (answered) onResult?.invoke(LyricsSource.APPLE_MUSIC, found) else unanswered(onCancelled, onUnanswered)
        found
    } catch (cancelled: CancellationException) {
        onCancelled?.invoke(LyricsSource.APPLE_MUSIC)
        throw cancelled
    } catch (_: Exception) {
        unanswered(onCancelled, onUnanswered)
        null
    }

    /** Not "none": the source stands as not asked yet, so that it can be asked again. */
    private fun unanswered(onCancelled: ((LyricsSource) -> Unit)?, onUnanswered: (() -> Unit)?) {
        onCancelled?.invoke(LyricsSource.APPLE_MUSIC)
        onUnanswered?.invoke()
    }

    /** Longer than [SOURCE_TIMEOUT_MS]: with nobody else to ask, a slow connection is waited for. */
    private const val APPLE_ONLY_TIMEOUT_MS = 10_000L

    /**
     * Whichever source won, its lines get the same last pass: the answering
     * vocal split off the lead so it can be drawn under it. Done here rather
     * than in each parser because most of them write it as a bracket and only
     * [TtmlLyrics] knows it structurally — [withBackgroundVocals] leaves that
     * one's own split alone.
     */
    private fun result(source: LyricsSource, lines: List<LyricLine>) =
        Result(source, lines.withBackgroundVocals())

    /** Whether [source] comes after this job in the order, so its turn is already past. */
    private fun Deferred<Result?>.isTaken(racing: List<Pair<LyricsSource, Deferred<Result?>>>, source: LyricsSource) =
        racing.indexOfFirst { it.second === this } < racing.indexOfFirst { it.first == source }

    /** How long the sources set before Apple still have once Apple's own lyrics are in. */
    private const val EXACT_GRACE_MS = 300L

    /**
     * Longest one provider has to answer.
     *
     * A lyrics panel that is still empty after the second chorus is of no use
     * to anyone, and the sources behind this one are the better answer.
     */
    private const val SOURCE_TIMEOUT_MS = 1_500L

    /** A finished answer, and when it arrived; see [finished]. */
    private class CachedLyrics(val result: Result, val atNanos: Long)

    /** How many recordings' worth of finished lyrics to keep in hand. */
    private const val CACHED_RECORDINGS = 200

    /** How long a finished answer stays good. */
    private const val LYRICS_CACHE_TTL_NANOS = 24L * 60L * 60L * 1_000_000_000L

    /**
     * Finished lyrics, kept for a day. In memory only, and bounded: an answer
     * here is a convenience, not a store.
     */
    private val finished: MutableMap<String, CachedLyrics> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedLyrics>(CACHED_RECORDINGS, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, CachedLyrics>) = size > CACHED_RECORDINGS
        },
    )

    private fun cachedLyrics(
        key: String,
        sources: Set<LyricsSource>,
        prioritizeSyllableSync: Boolean,
    ): Result? {
        val cached = finished[key] ?: return null
        if (System.nanoTime() - cached.atNanos >= LYRICS_CACHE_TTL_NANOS) return null
        // A source switched off since the answer was stored is still a source
        // this app must not answer from: the cache is a shortcut past the
        // network, not past the listener's choices.
        if (cached.result.source !in sources) return null
        // A merely line-synced answer is not what prioritising syllable sync
        // asked for; let the race try for a word-synced one.
        if (prioritizeSyllableSync && cached.result.lines.none { it.isWordSynced }) return null
        // Only an answer the race itself would have taken at once is worth
        // returning here. Plain text with no timings is the last resort, and
        // serving it from cache would keep the next lookup from trying the
        // timed sources that are behind it.
        if (cached.result.lines.none { it.isWordSynced || it.timeMs > 0 }) return null
        return cached.result
    }

    private fun rememberLyrics(key: String, result: Result) {
        // Same rule as [cachedLyrics]: a plain fallback is not worth pinning
        // for a day, because a later lookup should still try for timings.
        if (result.lines.none { it.isWordSynced || it.timeMs > 0 }) return
        finished[key] = CachedLyrics(result, System.nanoTime())
    }

    /** ISRCs are compared and cached without their spacing or case. */
    private fun isrcKey(isrc: String?): String? =
        isrc?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT)

    /** A track id as it is: its case is part of it. */
    private fun trackKey(videoId: String): String = "track $videoId"
}

/** Completes [graceMs] after [job] has a [good] answer, and never when it has none. */
internal fun <T : Any> kotlinx.coroutines.CoroutineScope.readyAfterGrace(
    job: Deferred<T?>,
    graceMs: Long,
    good: (T) -> Boolean,
): Deferred<Unit> = async {
    val answer = runCatching { job.await() }.getOrNull()
    if (answer == null || !good(answer)) kotlinx.coroutines.awaitCancellation()
    kotlinx.coroutines.delay(graceMs)
}

/** [job] once it is done, or null when [ready] came first. */
internal suspend fun <T> firstOf(job: Deferred<T>, ready: Deferred<Unit>): Deferred<T>? {
    // One that starts lazily would otherwise never finish.
    job.start()
    return kotlinx.coroutines.selects.select {
        job.onJoin { job }
        ready.onAwait { null }
    }
}

/** Where a source's own request runs; see [withinDeadline]. */
private val requests = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

/**
 * [work], or null after [ms], and gone the moment the caller is cancelled.
 *
 * The sources read from the network in a call that cannot be cut short, and a
 * scope waits for its children. Run as one, a source that had already lost
 * held the finished answer back until its host hung up: Apple's lyrics, in
 * after 0.3 s, were shown after 6.2. Here the slow call is left to end alone.
 */
internal suspend fun <T> withinDeadline(ms: Long, work: suspend () -> T?): T? {
    val job = requests.async { work() }
    return try {
        withTimeoutOrNull(ms) { job.await() }
    } finally {
        job.cancel()
    }
}
