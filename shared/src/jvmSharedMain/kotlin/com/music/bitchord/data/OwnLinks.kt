package com.music.bitchord.data

import java.util.concurrent.ConcurrentHashMap
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response

/**
 * The addon links of our own server, `https://music.alac.in/a/<secret>`, and what becomes of one
 * that was replaced. A new link made on one phone ends the old one everywhere at once: the other
 * phones of the account got "unknown" for every song until they asked, which they did once a day.
 */
object OwnLinks {
    /** Asked for the link that took the place of a dead one of this account; null when there is none. May take a moment. */
    @Volatile
    var successor: ((dead: String) -> String?)? = null

    private val moved = ConcurrentHashMap<String, String>()
    /** Both shapes are in use: `/a/<secret>` and the longer `/legacy/a/<secret>` from the days of the old name. */
    private val LINK = Regex("""^(?:/legacy)?/a/[^/]+""")

    /** The link [url] belongs to, without anything after it; null for every other address. */
    fun of(url: HttpUrl): String? {
        if (!OwnNames.has(url.host)) return null
        val path = LINK.find(url.encodedPath)?.value ?: return null
        return url.newBuilder().encodedPath(path).query(null).fragment(null).build().toString()
    }

    /** [url] as it is under [to] instead of [from]. */
    fun under(url: HttpUrl, from: String, to: String): HttpUrl? {
        val target = to.trimEnd('/').toHttpUrlOrNull() ?: return null
        val rest = url.encodedPath.removePrefix(from.toHttpUrlOrNull()?.encodedPath ?: return null)
        return url.newBuilder().scheme(target.scheme).host(target.host).port(target.port)
            .encodedPath(target.encodedPath.trimEnd('/') + rest).build()
    }

    /** The newest link known for [link]: links can be replaced more than once while the app runs. */
    private fun newest(link: String): String {
        var now = link
        repeat(MOST_MOVES) { now = moved[now] ?: return now }
        return now
    }

    /** Sends a request once more under the new link when the one it carries is refused as unknown. */
    internal fun follow(chain: Interceptor.Chain, request: okhttp3.Request): Response {
        val asked = of(request.url) ?: return chain.proceed(request)
        val known = newest(asked)
        val first = if (known == asked) request else request.at(asked, known) ?: request
        val response = chain.proceed(first)
        if (response.code != 401 || !unknown(response)) return response
        val used = of(first.url) ?: return response
        val to = runCatching { successor?.invoke(used) }.getOrNull()?.trimEnd('/')?.takeIf { it != used } ?: return response
        val again = first.at(used, to) ?: return response
        // Never a circle: the link that works now is the end of the line.
        moved.remove(to)
        moved[used] = to
        response.close()
        return chain.proceed(again)
    }

    private fun okhttp3.Request.at(from: String, to: String): okhttp3.Request? =
        under(url, from, to)?.let { newBuilder().url(it).build() }

    private fun unknown(response: Response): Boolean =
        runCatching { "bad config token" in response.peekBody(512).string() }.getOrDefault(false)

    internal fun forget() = moved.clear()

    private const val MOST_MOVES = 16
}
