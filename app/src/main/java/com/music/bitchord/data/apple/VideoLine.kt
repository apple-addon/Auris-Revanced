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
internal class VideoLine(base: OkHttpClient, private val isOurs: (HttpUrl) -> Boolean) {
    val client: OkHttpClient = base.newBuilder()
        .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
        .addInterceptor { chain ->
            chain.proceed(chain.request()).also { if (it.isSuccessful && !isOurs(it.request.url)) remember(it.request.url) }
        }
        .build()

    private val quick = client.newBuilder().callTimeout(4, TimeUnit.SECONDS).build()

    /** Where the last videos' pieces lay, the newest first: Apple has a few names for them and keeps to them. */
    @Volatile
    private var pieces: List<HttpUrl> = emptyList()
    private val under = ConcurrentHashMap.newKeySet<String>()

    private fun remember(url: HttpUrl) {
        val root = url.resolve("/") ?: return
        if (pieces.firstOrNull() == root) return
        pieces = (listOf(root) + pieces.filter { it != root }).take(MOST)
    }

    /** A video of the addon at [link] is about to be asked for. Nobody waits, and a failure is nothing. */
    fun ready(link: String) {
        val ours = link.toHttpUrlOrNull()?.resolve("/healthz")
        (listOfNotNull(ours) + pieces + MUSIC_VIDEO_PIECES).distinct().forEach { url ->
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

        /**
         * Every music video's pieces come from here (2026-12-28, three titles). Remembered names live only as long
         * as the app: the first video after a start opened this line for its first piece, 0.88 s of its 2.64 s on
         * the POCO.
         */
        private val MUSIC_VIDEO_PIECES = listOfNotNull("https://mvod.itunes.apple.com/".toHttpUrlOrNull())

        val shared: VideoLine by lazy { VideoLine(Http.client) { OwnNames.has(it.host) } }
    }
}
