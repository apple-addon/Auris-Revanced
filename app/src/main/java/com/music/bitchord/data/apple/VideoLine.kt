package com.music.bitchord.data.apple

import com.music.bitchord.data.Http
import com.music.bitchord.data.OwnNames
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * The connections videos come over: their own, so that a film's pieces never stand in front of a page,
 * and one set for all videos. Each video used to begin with new ones, to our server and to Apple's, and
 * only after our server had said where the video is: several ways there and back before the first list
 * (2026-12-26). [ready] opens them while that answer is still under way.
 */
internal class VideoLine(
    base: OkHttpClient,
    /** Where the last videos lay, kept over a restart of the app; null while there is nowhere to keep it. */
    private val kept: () -> android.content.SharedPreferences? = { null },
    private val isOurs: (HttpUrl) -> Boolean,
) {
    val client: OkHttpClient = base.newBuilder()
        .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
        .addInterceptor { chain ->
            val asked = chain.request()
            val host = OwnNames.today(asked.url.host)
            val request = if (host == asked.url.host) asked else asked.newBuilder().url(asked.url.newBuilder().host(host).build()).build()
            chain.proceed(request).also { if (it.isSuccessful && !isOurs(it.request.url)) remember(it.request.url) }
        }
        .build()

    private val quick = client.newBuilder().callTimeout(4, TimeUnit.SECONDS).build()

    /** Where the last videos' pieces lay, the newest first: Apple has a few names for them and keeps to them. */
    @Volatile
    private var seen: List<HttpUrl>? = null

    private var pieces: List<HttpUrl>
        get() = seen ?: kept()?.getString(PIECES, null).orEmpty().split(' ').mapNotNull { it.toHttpUrlOrNull() }
            .take(MOST).also { seen = it }
        set(names) {
            seen = names
            kept()?.edit()?.putString(PIECES, names.joinToString(" "))?.apply()
        }

    private val under = ConcurrentHashMap.newKeySet<String>()

    private fun remember(url: HttpUrl) {
        val root = url.resolve("/") ?: return
        if (pieces.firstOrNull() == root) return
        pieces = (listOf(root) + pieces.filter { it != root }).take(MOST)
    }

    /** A video of the addon at [link] is about to be asked for, or a [film]. Nobody waits, and a failure is nothing. */
    fun ready(link: String, film: Boolean = false) {
        val ours = link.toHttpUrlOrNull()?.resolve("/healthz")
        (listOfNotNull(ours) + pieces + if (film) FILM_PIECES else MUSIC_VIDEO_PIECES).distinct().forEach { url ->
            val name = "${url.host}:${url.port}"
            if (!under.add(name)) return@forEach
            quick.newCall(Request.Builder().url(url).head().build()).enqueue(object : Callback {
                override fun onFailure(call: Call, e: java.io.IOException) {
                    under.remove(name)
                }

                override fun onResponse(call: Call, response: Response) {
                    under.remove(name)
                    response.close()
                }
            })
        }
    }

    companion object {
        private const val MOST = 2
        private const val PIECES = "pieces"

        /**
         * Every music video's pieces come from here (2026-12-28, three titles). Remembered names live only as long
         * as the app: the first video after a start opened this line for its first piece, 0.88 s of its 2.64 s on
         * the POCO.
         */
        private val MUSIC_VIDEO_PIECES = listOfNotNull("https://mvod.itunes.apple.com/".toHttpUrlOrNull())

        /** Where a film's pieces come from (2026-12-29); the first film on a phone found that way closed. */
        private val FILM_PIECES = listOfNotNull("https://vod-fa-aoc.tv.apple.com/".toHttpUrlOrNull())

        /** Set as the app starts; asked for only when a video is. */
        @Volatile
        var place: android.content.Context? = null

        val shared: VideoLine by lazy {
            VideoLine(
                Http.client,
                kept = { place?.getSharedPreferences("video_line", android.content.Context.MODE_PRIVATE) },
            ) { OwnNames.has(it.host) }
        }

        /** A page with a film or a series on it is opened: the ways there are open by the time Play is pressed. */
        fun pageOpened(link: String) = shared.ready(link, film = true)

        private const val SPEED_STANDS_MS = 10 * 60_000L

        @Volatile
        private var speed: Pair<Long, Long>? = null

        /** What the line carried for the last video, in bits a second. */
        fun measured(bitsPerSecond: Long, now: Long = android.os.SystemClock.elapsedRealtime()) {
            if (bitsPerSecond > 0) speed = bitsPerSecond to now
        }

        /** A picture of [bitsPerSecond] was the lightest there was, and the line did not carry it. */
        fun tooHeavy(bitsPerSecond: Long, now: Long = android.os.SystemClock.elapsedRealtime()) =
            measured(minOf(bitsPerSecond / 2, startsAt(Long.MAX_VALUE, now)), now)

        /**
         * Whether a film's largest pictures are too much for the line, as far as the last video told. The answer for them
         * holds nothing lighter to step down to (14 Mbit/s and more): on a slow line the film stood there black.
         */
        fun tooSlowForLargest(now: Long = android.os.SystemClock.elapsedRealtime()): Boolean =
            startsAt(Long.MAX_VALUE, now) < 14_000_000L

        /** On another line it says nothing. */
        fun forgetSpeed() {
            speed = null
        }

        /**
         * What the next video begins with: [best], unless the last one was just carried slower than that. On a slow
         * line every film began with its heaviest picture, waited for it, and stepped down only then.
         */
        fun startsAt(best: Long, now: Long = android.os.SystemClock.elapsedRealtime()): Long =
            speed?.takeIf { now - it.second < SPEED_STANDS_MS }?.first?.coerceIn(SLOWEST, best) ?: best

        private const val SLOWEST = 1_500_000L
    }
}
