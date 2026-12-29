package com.music.bitchord.ui

import android.content.Context
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.apple.ReleaseLooks
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.artworkAt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Fetches the covers just past the edge of a page that has arrived.
 *
 * Apple's servers take 0.6 to 2 s over a cover nobody near them has asked for
 * lately, and it was only asked for once it scrolled into view, so every swipe
 * met grey squares (2026-12-15, user's recording). Onto the phone's storage
 * only: the page decodes them at its own size as it always did.
 */
internal object CoversAhead {
    private const val ROWS = 10
    private const val PER_ROW = 5
    private const val GRID = 36

    /** What the first screen asks for itself, at the same moment. */
    private const val ROWS_ON_SCREEN = 2
    private const val CARDS_ON_SCREEN = 3
    private const val GRID_ON_SCREEN = 8

    /** Lets the covers in view go out first. */
    private const val AFTER_MS = 350L
    private const val AT_ONCE = 8

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var tallJob: Job? = null

    /** Small tall pictures per page, and how long the covers themselves go first. */
    private const val TALL = 24
    private const val TALL_PER_ROW = 4
    private const val TALL_AFTER_MS = 1_000L
    private const val TALL_AT_ONCE = 4

    /** A page of sideways rows. */
    fun rows(context: Context, rows: List<List<ShelfItem>>) {
        val inView = rows.take(ROWS_ON_SCREEN).flatMap { it.drop(CARDS_ON_SCREEN).take(PER_ROW) }
        val below = rows.drop(ROWS_ON_SCREEN).take(ROWS - ROWS_ON_SCREEN).flatMap { it.take(PER_ROW) }
        fetch(context, below + inView)
        tall(context, rows.take(ROWS).flatMap { it.take(TALL_PER_ROW) }.map { it.browseId })
    }

    /** One list drawn as a grid, down the page. */
    fun grid(context: Context, items: List<ShelfItem>) {
        fetch(context, items.drop(GRID_ON_SCREEN).take(GRID))
        tall(context, items.map { it.browseId })
    }

    /**
     * The small copy of the tall picture each of these releases opens with, so
     * a page with a moving cover has it at once. It used to be asked for at
     * the tap: 320 KB, about 1.5 s of bare colour (2026-12-16, S24 FE).
     */
    @Synchronized
    fun tall(context: Context, browseIds: List<String?>, afterMs: Long = TALL_AFTER_MS) {
        tallJob?.cancel()
        val app = context.applicationContext
        tallJob = scope.launch {
            delay(afterMs)
            val urls = browseIds.asSequence()
                .mapNotNull(::tallUrl)
                .distinct().take(TALL).toList()
            store(app, urls, TALL_AT_ONCE)
        }
    }

    private val tallTurns = Semaphore(TALL_AT_ONCE)

    /** A tall picture in memory while its card is on screen: enough for the first moments, and a third of a megabyte. */
    private const val TALL_KEPT_WIDTH = 240
    private const val TALL_KEPT_HEIGHT = 320
    private const val TALL_NEEDS_MEMORY = 24L * 1024 * 1024

    /** What [tallOf] keeps the small picture at [url] under. */
    fun tallKey(url: String): String = "tall:$url"

    /**
     * The tall picture of one card on screen, in memory: the page has it in its first frame. From the phone's storage it came
     * some 100 ms into the movement, over the card's own, as large as the page by then. And [tall] takes only the first of
     * each row: the fifth opened on bare colour (2026-12-29).
     */
    suspend fun tallOf(context: Context, browseId: String) {
        val url = tallUrl(browseId) ?: return
        val app = context.applicationContext
        val loader = SingletonImageLoader.get(app)
        val memory = loader.memoryCache
        // A phone with little memory keeps it on its storage, and its covers in memory.
        if (memory == null || memory.maxSize < TALL_NEEDS_MEMORY) return tallTurns.withPermit { store(app, listOf(url), 1) }
        if (memory[MemoryCache.Key(tallKey(url))] != null) return
        tallTurns.withPermit {
            loader.execute(
                ImageRequest.Builder(app)
                    .data(url)
                    .size(TALL_KEPT_WIDTH, TALL_KEPT_HEIGHT)
                    .memoryCacheKey(tallKey(url))
                    .build(),
            )
        }
    }

    private fun tallUrl(id: String?): String? =
        ReleaseLooks.of(id)?.takeIf { look ->
            val album = id?.startsWith(AppleSources.ALBUM_PREFIX) == true
            look.heroIsEditorial && ReleaseLooks.tallHeader(album, look.heroUrl, true, look.motionTallUrl)
        }?.let { ReleaseLooks.smallTall(it.heroUrl) }

    @Synchronized
    private fun fetch(context: Context, items: List<ShelfItem>) {
        job?.cancel()
        // Song rows draw a small cover of their own size.
        val urls = items.filter { it.videoId == null }
            .mapNotNull { it.thumbnailUrl?.takeIf { url -> url.startsWith("http") }?.artworkAt(CARD_ART_PX) }
            .distinct()
        if (urls.isEmpty()) return
        val app = context.applicationContext
        job = scope.launch {
            delay(AFTER_MS)
            store(app, urls, AT_ONCE)
        }
    }

    /** The covers queue rows draw, as they ask for them; returns when they are on disk. */
    suspend fun queueRows(context: Context, songs: List<com.music.bitchord.data.model.Song>) {
        val urls = songs.mapNotNull { it.thumbnailUrl?.takeIf { url -> url.startsWith("http") } }.distinct()
        store(context.applicationContext, urls, AT_ONCE)
    }

    private suspend fun store(app: Context, urls: List<String>, atOnce: Int) = coroutineScope {
        val loader = SingletonImageLoader.get(app)
        val turns = Semaphore(atOnce)
        urls.forEach { url ->
            launch {
                turns.withPermit {
                    loader.execute(
                        ImageRequest.Builder(app)
                            .data(url)
                            .size(1)
                            .memoryCachePolicy(CachePolicy.DISABLED)
                            .build(),
                    )
                }
            }
        }
    }
}
