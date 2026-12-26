package com.music.bitchord.data.sources.addon

import androidx.media3.datasource.DataSpec
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okio.ByteString.Companion.decodeBase64

/**
 * A song's address and its beginning in one answer.
 *
 * A song used to cost two ways to the server and back, one after the other: where is
 * it, then its first bytes. Our server answers both at once on `/open/<id>`: the body is
 * the song from its first byte, and a header holds what `/stream/<id>` would have said.
 * The open answer is kept for the moment it takes the player to ask for that very
 * address, and handed to it instead of asking again.
 *
 * Only for what the player itself opens, never for reading ahead: an answer nobody
 * picks up keeps arriving, and took the line from the song being heard (81 MB for
 * eight songs, 2026-12-25). The player's own connection says so, see [ofThePlayer].
 */
object SongOpening {
    const val HEADER = "X-Appix-Stream"

    /**
     * How much of the song the answer holds: what the player reads in one piece. Past it
     * the player asks in ranges, and whatever else was under way came for nothing
     * (4.9 MB arrived where 2 were read). A server that cannot stop there sends it all.
     */
    const val FIRST = "first"
    const val FIRST_BYTES = 2L * 1024 * 1024

    /** Marks a search for the address of a song that is about to be heard. */
    object Starting : AbstractCoroutineContextElement(Key)
    private object Key : CoroutineContext.Key<Starting>

    /** What the player's connection puts on its requests; read-ahead has its own connection and no mark. */
    private object Player

    fun ofThePlayer(spec: DataSpec): DataSpec =
        if (spec.position == 0L && spec.customData == null) spec.buildUpon().setCustomData(Player).build() else spec

    fun isOfThePlayer(spec: DataSpec): Boolean = spec.position == 0L && spec.customData === Player

    suspend fun starting(): Boolean = coroutineContext[Key] != null

    /**
     * Whether somebody listens here. The server takes an opening as pressing play, which stops the
     * listener's other phone; the song of a restored queue is only made ready. Set by `Turn`.
     */
    @Volatile
    var listening: () -> Boolean = { true }

    /** Refused as another device's turn: true once the press that asked for the turn is through. */
    @Volatile
    var turnHad: () -> Boolean = { false }

    /** The press itself comes a few milliseconds after the player has begun to look the song up. */
    internal suspend fun wanted(): Boolean =
        listening() || kotlinx.coroutines.withTimeoutOrNull(PRESS_MS) { while (!listening()) kotlinx.coroutines.delay(4) } != null

    private const val PRESS_MS = 80L

    /** How long an answer waits for the player. */
    private const val HELD_MS = 2_000L

    private class Held(val url: String, val response: Response) {
        var drop: ScheduledFuture<*>? = null
    }

    private val timer = Executors.newSingleThreadScheduledExecutor { Thread(it, "song-opening").apply { isDaemon = true } }
    private var held: Held? = null

    /** For tests. */
    internal fun forget() = synchronized(this) {
        held?.let { it.drop?.cancel(false); it.response.close() }
        held = null
    }

    /** What `/stream` would have answered, out of the header; null when there is none. */
    fun stated(response: Response): String? = response.header(HEADER)?.decodeBase64()?.utf8()?.takeIf { it.isNotBlank() }

    /** The whole song, or, for one that was asked for a moment ago, a range that begins at its first byte. */
    fun fromTheStart(response: Response): Boolean = response.code == 200 ||
        (response.code == 206 && response.header("Content-Range")?.trim()?.startsWith("bytes 0-") == true)

    /** Keeps [response], the song at [url], for the player. One at a time: a newer song is the one that is heard. */
    fun hold(url: String, response: Response) {
        val now = Held(url, response)
        val before = synchronized(this) { held.also { held = now } }
        before?.let(::close)
        now.drop = timer.schedule({ if (synchronized(this) { (held === now).also { if (it) held = null } }) close(now) }, HELD_MS, TimeUnit.MILLISECONDS)
    }

    private fun close(one: Held) {
        one.drop?.cancel(false)
        runCatching { one.response.close() }
    }

    private fun take(request: Request): Response? {
        if (request.method != "GET") return null
        // Only from the first byte on; anything else is a jump and goes its own way.
        val range = request.header("Range")
        if (range != null && !range.startsWith("bytes=0-")) return null
        val url = request.url.toString()
        val found = synchronized(this) { held?.takeIf { it.url == url }?.also { held = null } } ?: return null
        found.drop?.cancel(false)
        return found.response
    }

    /** Hands the player what is held for the address it asks for. */
    val interceptor = Interceptor { chain ->
        take(chain.request())?.newBuilder()?.request(chain.request())?.build() ?: chain.proceed(chain.request())
    }

    /** The answer's head, as soon as it is there; the call goes with the coroutine. */
    suspend fun begin(call: Call): Response? = suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: java.io.IOException) {
                if (waiting.isActive) waiting.resume(null)
            }

            override fun onResponse(call: Call, response: Response) {
                if (waiting.isActive) waiting.resume(response) else response.close()
            }
        })
    }
}
