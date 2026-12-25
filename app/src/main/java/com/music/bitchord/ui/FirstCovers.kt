package com.music.bitchord.ui

import android.content.Context
import android.os.SystemClock
import coil3.ImageLoader
import coil3.intercept.Interceptor
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.size.Dimension
import coil3.size.Scale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * The covers of the first screen, ready with the first frame.
 *
 * On a slow phone the page stood there with grey squares for more than a second
 * although every cover was on the phone (2026-12-25, S22 with a Snapdragon 680).
 * They were asked for once the page was drawn; the first of them then read the
 * cover store's whole list, 245 ms with seven others waiting, and each was
 * decoded after that, 150 to 290 ms apiece. Both can happen while the app is
 * still starting: the store is opened with the process, and the covers the last
 * start asked for first are decoded into memory at the size they had. When the
 * page asks for them they are there; a page that has changed since asks for its
 * own as it always did.
 */
internal object FirstCovers {
    private const val FILE = "first-covers"
    private const val MOST = 8
    private const val AT_ONCE = 3

    /** What is asked for this soon after the start is the first screen. */
    private const val FIRST_MS = 4_000L

    /** Larger than this is a page's background, not a cover. */
    private const val LARGEST_PX = 1_400

    private data class Cover(val url: String, val width: Int, val height: Int, val fill: Boolean)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(AT_ONCE))
    private val seen = LinkedHashSet<Cover>()
    private var startedAt = 0L

    private fun file(context: Context) = File(context.cacheDir, FILE)

    /** Called with the process, off the main thread. */
    fun prepare(context: Context, loader: ImageLoader) {
        // Started for a widget, a reminder or a media button: nobody looks.
        val state = android.app.ActivityManager.RunningAppProcessInfo()
        android.app.ActivityManager.getMyMemoryState(state)
        if (state.importance != android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) return
        startedAt = SystemClock.elapsedRealtime()
        // Reads the store's list now rather than under the first cover.
        scope.launch { runCatching { loader.diskCache?.size } }
        val last = runCatching { file(context).readLines().mapNotNull(::read) }.getOrDefault(emptyList())
        last.forEach { cover ->
            scope.launch {
                loader.execute(
                    ImageRequest.Builder(context)
                        .data(cover.url)
                        .size(cover.width, cover.height)
                        .scale(if (cover.fill) Scale.FILL else Scale.FIT)
                        // Only what is on the phone: the page fetches what is not.
                        .networkCachePolicy(CachePolicy.DISABLED)
                        .build(),
                )
            }
        }
        scope.launch {
            delay(FIRST_MS + 1_000)
            val now = synchronized(seen) { seen.toList() }
            if (now.isNotEmpty() && now != last) runCatching { file(context).writeText(now.joinToString("\n", transform = ::write)) }
        }
    }

    private fun write(cover: Cover) = "${cover.width} ${cover.height} ${if (cover.fill) 1 else 0} ${cover.url}"

    private fun read(line: String): Cover? {
        val parts = line.split(' ', limit = 4)
        if (parts.size < 4) return null
        return Cover(
            url = parts[3],
            width = parts[0].toIntOrNull() ?: return null,
            height = parts[1].toIntOrNull() ?: return null,
            fill = parts[2] == "1",
        )
    }

    /** Notes the covers the first screen asks for; everything passes through untouched. */
    class Notes : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
            val result = chain.proceed()
            if (result !is SuccessResult || SystemClock.elapsedRealtime() - startedAt > FIRST_MS) return result
            // Not the ones prepared above: they count once the page itself asks.
            if (chain.request.networkCachePolicy == CachePolicy.DISABLED) return result
            val url = (chain.request.data as? String)?.takeIf { it.startsWith("http") } ?: return result
            val width = (chain.size.width as? Dimension.Pixels)?.px ?: return result
            val height = (chain.size.height as? Dimension.Pixels)?.px ?: return result
            if (maxOf(width, height) <= LARGEST_PX) {
                synchronized(seen) {
                    if (seen.size < MOST) seen += Cover(url, width, height, chain.request.scale == Scale.FILL)
                }
            }
            return result
        }
    }
}
