package com.music.bitchord.data.canvas

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit

/**
 * Disk cache for canvas clips — the looping video some releases publish
 * alongside a track, played over the cover art by
 * [CanvasArtworkPlayer][com.music.bitchord.ui.player.CanvasArtworkPlayer].
 *
 * Without this, that player fetched a clip straight off the network through
 * a bare OkHttp data source, repeating for as long as the track playing over
 * it does ([androidx.media3.common.Player.REPEAT_MODE_ONE]). ExoPlayer frees
 * a sample's buffer as soon as the renderer has consumed it — there is no
 * back buffer configured, nor should there be one sized for an entire clip —
 * so once a loop finishes, nothing of it is left in memory to loop back to,
 * and reaching position zero again means the data source is asked for those
 * bytes again. A five-second clip behind a four-minute track loops around
 * fifty times, which without this cache was fifty downloads of the same few
 * seconds of video rather than one: the "40MB for one song" and multi-
 * gigabyte-day reports trace to exactly this repeat, not to audio bitrate.
 *
 * Wrapping the upstream in [CacheDataSource] means only the first loop of a
 * clip ever reaches the network; every loop after it, and every replay of
 * the same track later in the session, is served from disk instead.
 */
@UnstableApi
object CanvasCache {

    /**
     * Small on purpose — a clip is a few seconds of video, not a song, and
     * this only needs to outlive one player screen's worth of looping, not
     * a library. [SimpleCache]'s own evictor reclaims the rest.
     */
    private const val CACHE_LIMIT_BYTES = 150L * 1024 * 1024

    private lateinit var cache: SimpleCache

    /** Opened once per process, alongside [com.music.bitchord.playback.AudioCache.init]. */
    fun init(context: Context) {
        cache = SimpleCache(
            File(context.cacheDir, "canvas"),
            LeastRecentlyUsedCacheEvictor(CACHE_LIMIT_BYTES),
            StandaloneDatabaseProvider(context),
        )
    }

    /**
     * [upstream] wrapped so a clip already on disk never touches the
     * network again — see the class doc for why that is the whole point.
     * A cache write that fails (full disk, evicted mid-write) drops back to
     * plain streaming rather than surfacing as a playback error, the same
     * choice [com.music.bitchord.playback.AudioCache] makes for audio.
     */
    // ── Opening prefetch for motion artwork in lists ──────────────────────
    //
    // A list clip's first frame used to wait on four CDN round trips (master
    // playlist, rendition playlist, init, first segment), so covers sat still
    // for a second or more after they were allowed to move. A card asks for
    // its clip's opening as soon as it is laid out; when it then starts, the
    // player reads all four from here. The rendition is picked by the same
    // rule the list player uses (see [listClipRendition]), so the bytes are
    // the ones it will ask for.

    /** Highest bitrate a list clip may pick; the player applies the same cap. */
    const val LIST_CLIP_MAX_BITRATE = 4_500_000

    /**
     * Passed as `maxVideoPx` for the full player's clip, which takes the
     * highest H.264 rendition with no size or bitrate cap
     * (see AndroidCanvasArtworkPlayer), so its opening can be fetched ahead
     * of a skip the same way a list card's is.
     */
    const val PLAYER_CLIP_PX = 0

    private val prefetchScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
    )
    private val prefetchGate = kotlinx.coroutines.sync.Semaphore(2)
    private val prefetched = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * Caches the opening of [url] (an HLS master) at the rendition a [maxVideoPx] list clip plays. [listsOnly]: its two lists
     * and the header, some 20 KB, which are three trips to Apple one after the other, 1.5 s behind another phone's hotspot
     * (S24, 2026-12-29); for a card that is only looked at. [beginning]: its first second too, about 1 MB, for such a card
     * where the line costs nothing.
     */
    fun prefetchOpening(url: String, maxVideoPx: Int, listsOnly: Boolean = false, beginning: Boolean = false) {
        if (!this::cache.isInitialized || url.isBlank()) return
        if (!url.substringBefore('?').endsWith(".m3u8")) return
        val name = (if (listsOnly) "lists|" else if (beginning) "beginning|" else "") + "$maxVideoPx|$url"
        if (!prefetched.add(name)) return
        if (prefetched.size > 512) prefetched.clear()
        val queuedAt = android.os.SystemClock.elapsedRealtime()
        prefetchScope.launch {
            prefetchGate.withPermit {
                val startedAt = android.os.SystemClock.elapsedRealtime()
                runCatching { cacheOpening(url, maxVideoPx, listsOnly, beginning) }
                    .onSuccess {
                        android.util.Log.d(
                            "CanvasCache",
                            "prefetched ${url.takeLast(24)} @${maxVideoPx}px: queued " +
                                "${startedAt - queuedAt}ms, fetched ${android.os.SystemClock.elapsedRealtime() - startedAt}ms",
                        )
                    }
                    .onFailure {
                        prefetched.remove(name)
                        android.util.Log.d("CanvasCache", "prefetch failed ${url.takeLast(24)}: ${it.message}")
                    }
            }
        }
    }

    private fun source(): DataSource =
        dataSourceFactory(
            androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(com.music.bitchord.data.Http.client),
        ).createDataSource()

    private fun readText(url: String): String {
        val ds = source()
        return try {
            ds.open(androidx.media3.datasource.DataSpec(android.net.Uri.parse(url)))
            androidx.media3.datasource.DataSourceUtil.readToEnd(ds).toString(Charsets.UTF_8)
        } finally {
            ds.close()
        }
    }

    private fun cacheRange(url: String, position: Long, length: Long, clip: String? = null) {
        val spec = androidx.media3.datasource.DataSpec.Builder()
            .setUri(url)
            .setPosition(position)
            .setLength(length)
            .build()
        val upstream = source() as? CacheDataSource ?: return
        val writer = androidx.media3.datasource.cache.CacheWriter(upstream, spec, null, null)
        if (clip == null) return writer.cache()
        writers[clip] = writer
        try {
            writer.cache()
        } finally {
            writers.remove(clip, writer)
        }
    }

    /** The first pieces on their way, by clip. */
    private val writers = java.util.concurrent.ConcurrentHashMap<String, androidx.media3.datasource.cache.CacheWriter>()

    /** The player takes over from here: what has come stays, and it reads on itself. Side by side they fetched it twice. */
    fun handOver(url: String) {
        writers[url]?.cancel()
    }

    /** The size the last page's square header asked its clip for, so that a card's lists are the ones its page needs. */
    @Volatile
    var headerPx: Int? = null

    private fun cacheOpening(url: String, maxVideoPx: Int, listsOnly: Boolean, beginning: Boolean) {
        val master = readText(url)
        val variant = listClipRendition(master, maxVideoPx, ClipWeight.now()) ?: return
        val variantUrl = java.net.URI(url).resolve(variant).toString()
        val playlist = readText(variantUrl).lines()
        // The lighter one's list too, for a line that turns out to be too slow.
        if (listsOnly && maxVideoPx == PLAYER_CLIP_PX && ClipWeight.now() == 0) {
            listClipRendition(master, maxVideoPx, 1)?.takeIf { it != variant }?.let { runCatching { readText(java.net.URI(url).resolve(it).toString()) } }
        }
        // EXT-X-MAP: the init, then the first segment; both byte ranges.
        val map = playlist.firstOrNull { it.startsWith("#EXT-X-MAP:") }
        if (map != null) {
            val uri = Regex("URI=\"([^\"]+)\"").find(map)?.groupValues?.get(1)
            val range = Regex("BYTERANGE=\"(\\d+)@(\\d+)\"").find(map)
            if (uri != null && range != null) {
                cacheRange(
                    java.net.URI(variantUrl).resolve(uri).toString(),
                    range.groupValues[2].toLong(),
                    range.groupValues[1].toLong(),
                )
            }
        }
        val first = playlist.indexOfFirst { it.startsWith("#EXTINF") }
        if (first < 0 || listsOnly) return
        var range: MatchResult? = null
        var uri: String? = null
        for (line in playlist.drop(first + 1)) {
            if (line.startsWith("#EXT-X-BYTERANGE:")) {
                range = Regex("#EXT-X-BYTERANGE:(\\d+)@(\\d+)").find(line)
            } else if (line.isNotBlank() && !line.startsWith("#")) {
                uri = line.trim()
                break
            }
        }
        val segment = uri ?: return
        val segmentUrl = java.net.URI(variantUrl).resolve(segment).toString()
        val most = if (beginning) firstSecond(master, variant) else Long.MAX_VALUE
        if (range != null) {
            cacheRange(segmentUrl, range.groupValues[2].toLong(), minOf(range.groupValues[1].toLong(), most), url)
        } else {
            cacheRange(segmentUrl, 0, if (beginning) most else androidx.media3.common.C.LENGTH_UNSET.toLong(), url)
        }
    }

    /** The bytes of about one second of [variant], as [master] tells its weight. */
    internal fun firstSecond(master: String, variant: String): Long {
        val lines = master.lines()
        val told = lines.getOrNull(lines.indexOfFirst { it.trim() == variant } - 1).orEmpty()
        val bits = Regex("(?<![-A-Z])BANDWIDTH=(\\d+)").find(told)?.groupValues?.get(1)?.toLongOrNull() ?: 8_000_000L
        return bits / 8L
    }

    /**
     * The rendition a list clip plays: the highest-bitrate H.264 within
     * [maxVideoPx] on both edges and [LIST_CLIP_MAX_BITRATE]. The list player
     * selects the same way (forced highest, under the same size and bitrate
     * caps, H.264 preferred), so this is the playlist it will open.
     */
    fun listClipRendition(master: String, maxVideoPx: Int, weight: Int = 0): String? {
        val lines = master.lines()
        var best: Pair<Long, String>? = null
        for ((i, line) in lines.withIndex()) {
            if (!line.startsWith("#EXT-X-STREAM-INF:")) continue
            val next = lines.getOrNull(i + 1)?.trim().orEmpty()
            if (next.isEmpty() || next.startsWith("#")) continue
            val codecs = Regex("CODECS=\"([^\"]*)\"").find(line)?.groupValues?.get(1).orEmpty()
            if (!codecs.contains("avc1")) continue
            val bandwidth = Regex("(?<![-A-Z])BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull()
                ?: continue
            val res = Regex("RESOLUTION=(\\d+)x(\\d+)").find(line)
            val w = res?.groupValues?.get(1)?.toIntOrNull() ?: continue
            val h = res.groupValues[2].toIntOrNull() ?: continue
            // [PLAYER_CLIP_PX]: the full player's rule, the best H.264 there is.
            if (maxVideoPx != PLAYER_CLIP_PX &&
                (w > maxVideoPx || h > maxVideoPx || bandwidth > LIST_CLIP_MAX_BITRATE)
            ) continue
            if (maxVideoPx == PLAYER_CLIP_PX && bandwidth > ClipWeight.most(weight)) continue
            if (best == null || bandwidth > best.first) best = bandwidth to next
        }
        return best?.second
    }

    /** Every piece of the best rendition of [url], one after the other. False: not all of it came. */
    suspend fun fetchWhole(url: String): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val variant = java.net.URI(url).resolve(listClipRendition(readText(url), PLAYER_CLIP_PX) ?: return@withContext false).toString()
            var range: MatchResult? = null
            for (line in readText(variant).lines()) {
                if (line.startsWith("#EXT-X-BYTERANGE:")) {
                    range = Regex("#EXT-X-BYTERANGE:(\\d+)@(\\d+)").find(line)
                } else if (line.isNotBlank() && !line.startsWith("#")) {
                    val at = range?.groupValues
                    val spec = androidx.media3.datasource.DataSpec.Builder().setUri(java.net.URI(variant).resolve(line.trim()).toString())
                        .setPosition(at?.get(2)?.toLong() ?: 0L)
                        .setLength(at?.get(1)?.toLong() ?: androidx.media3.common.C.LENGTH_UNSET.toLong())
                        .build()
                    val writer = androidx.media3.datasource.cache.CacheWriter(source() as? CacheDataSource ?: return@withContext false, spec, null, null)
                    kotlinx.coroutines.coroutineScope {
                        // The cover has gone: a write that blocks hears of it only this way.
                        val gone = launch { try { kotlinx.coroutines.awaitCancellation() } finally { writer.cancel() } }
                        writer.cache()
                        gone.cancel()
                    }
                    range = null
                }
            }
            true
        }.getOrDefault(false)
    }

    fun dataSourceFactory(upstream: DataSource.Factory): DataSource.Factory =
        // Init runs on the startup thread; a deep link that opens the player
        // before it lands just streams without keeping the clip.
        if (!this::cache.isInitialized) {
            upstream
        } else {
            CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(upstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        }
}
