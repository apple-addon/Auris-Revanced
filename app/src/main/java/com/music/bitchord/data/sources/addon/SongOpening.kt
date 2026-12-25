package com.music.bitchord.data.sources.addon

import com.music.bitchord.data.OwnNames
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
 * Only for a song that starts now, never for reading ahead: what is opened is played.
 */
object SongOpening {
    const val HEADER = "X-Appix-Stream"

    /** Marks a search for the address of a song that is about to be heard. */
    object Starting : AbstractCoroutineContextElement(Key)
    private object Key : CoroutineContext.Key<Starting>

    suspend fun starting(): Boolean = coroutineContext[Key] != null

    /** How long an answer waits for the player, and how long a server that knows no `/open` is left alone. */
    private const val HELD_MS = 8_000L
    private const val UNKNOWN_MS = 10 * 60_000L

    private class Held(val url: String, val response: Response) {
        var drop: ScheduledFuture<*>? = null
    }

    private val timer = Executors.newSingleThreadScheduledExecutor { Thread(it, "song-opening").apply { isDaemon = true } }
    private val unknown = HashMap<String, Long>()
    private var held: Held? = null

    /** Whose servers are asked; a test puts its own here. */
    internal var ours: (String?) -> Boolean = { OwnNames.has(it) }

    fun asks(host: String?, now: Long = System.currentTimeMillis()): Boolean =
        ours(host) && synchronized(this) { (unknown[host] ?: 0L) <= now }

    fun knowsNot(host: String, now: Long = System.currentTimeMillis()) {
        synchronized(this) { unknown[host] = now + UNKNOWN_MS }
    }

    /** For tests. */
    internal fun forget() = synchronized(this) {
        unknown.clear()
        ours = { OwnNames.has(it) }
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
