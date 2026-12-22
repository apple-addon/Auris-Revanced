package com.music.bitchord.data

import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Requests that do not sit on a dead connection.
 *
 * Mobile data freezes for a few seconds now and then. The connection that was
 * open across the freeze often stays stuck long after the network is back:
 * TCP waits twice as long before each new try, and the client's own limits
 * are 20 s to connect and 30 s to read. A song change on a phone behind a
 * hotspot was measured waiting 21 s that way.
 *
 * So a GET to a host named with [watch] whose answer has not begun after
 * [HEDGE_AFTER_MS] is asked again on a new connection, and the first answer
 * wins. Once an answer has begun, silence for [BODY_STALL_S] ends it, and the
 * caller's own retry carries on from the byte it had reached.
 *
 * Only for hosts named here: asking twice is harmless on the Apple addon,
 * whereas other music hosts count requests against the listener.
 */
object Rescue {
    private const val HEDGE_AFTER_MS = 2_500L
    private const val BODY_STALL_S = 8L
    private const val CONNECT_S = 6L

    private val hosts: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Names a host whose requests may be asked twice. */
    fun watch(host: String) {
        hosts.add(host.lowercase())
    }

    /** [base], with watched hosts rescued and everything else untouched. */
    fun over(base: OkHttpClient, hedgeAfterMs: Long = HEDGE_AFTER_MS): OkHttpClient {
        val first = base.newBuilder()
            .connectTimeout(CONNECT_S, TimeUnit.SECONDS)
            // Its own: these are queued calls, and the shared dispatcher's
            // limit per host would put a page behind a song being read ahead.
            .dispatcher(Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 64 })
            .build()
        val spare = first.newBuilder()
            .connectionPool(ConnectionPool(2, 1, TimeUnit.MINUTES))
            .build()
        return base.newBuilder()
            .apply { interceptors().add(0, Interceptor { chain -> answer(chain, first, spare, hedgeAfterMs) }) }
            .build()
    }

    private class Attempt(val call: Call, val response: Response?, val failure: IOException?)

    private fun answer(
        chain: Interceptor.Chain,
        first: OkHttpClient,
        spare: OkHttpClient,
        hedgeAfterMs: Long,
    ): Response {
        val request = chain.request()
        if (request.method != "GET" || request.url.host.lowercase() !in hosts) return chain.proceed(request)
        val race = Race()
        try {
            race.start(first, request)
            // Someone is typing and watching: both are asked again sooner. The
            // addon answers a repeated search from the one under way, so it
            // costs Apple nothing.
            val patience = if (request.url.queryParameter("refresh") == "1") {
                // A refresh is the addon reading Apple afresh, 1-3 s by
                // design, behind a page already on screen. Asked twice at
                // 2.5 s it made Apple do it twice (2026-12-21).
                maxOf(hedgeAfterMs * 3, 6_000L)
            } else when (request.url.pathSegments.lastOrNull()) {
                // A playlist's songs are kept on the addon and joined there too.
                "suggest", "tracks" -> hedgeAfterMs * 2 / 5
                "search" -> hedgeAfterMs * 4 / 5
                else -> hedgeAfterMs
            }
            val hedgeAt = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(patience)
            var hedged = false
            var failure: IOException? = null
            while (true) {
                if (chain.call().isCanceled()) throw IOException("Canceled")
                val attempt = race.next()
                if (attempt?.response != null) {
                    runCatching { attempt.response.body.source().timeout().timeout(BODY_STALL_S, TimeUnit.SECONDS) }
                    // Won on the new connection: the old one is stuck, and the
                    // next request would go out on it and wait as long again.
                    if (hedged && attempt.call !== race.original) race.dropOn(first.connectionPool)
                    return race.won(attempt)
                }
                if (attempt != null) failure = failure ?: attempt.failure
                if (!hedged && (attempt != null || System.nanoTime() >= hedgeAt)) {
                    hedged = true
                    // A connection left from an earlier rescue may be stuck too.
                    spare.connectionPool.evictAll()
                    race.start(spare, request)
                } else if (attempt != null && race.running == 0) {
                    throw failure ?: IOException("No answer")
                }
            }
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("interrupted")
        } finally {
            race.end()
        }
    }

    /** The calls under way for one request; whatever lands after the end is closed. */
    private class Race {
        private val calls = ArrayList<Call>(2)
        private val landed = LinkedBlockingQueue<Attempt>()
        private var winner: Call? = null
        private var over = false
        private var stuck: ConnectionPool? = null
        val original: Call? get() = calls.firstOrNull()
        var running = 0
            private set

        fun start(client: OkHttpClient, request: Request) {
            val call = client.newCall(request)
            calls.add(call)
            running++
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = land(Attempt(call, null, e))
                override fun onResponse(call: Call, response: Response) = land(Attempt(call, response, null))
            })
        }

        private fun land(attempt: Attempt) {
            val late = synchronized(this) {
                if (!over) landed.add(attempt)
                over
            }
            if (late) attempt.response?.close()
            if (late && attempt.call === original) stuck?.evictAll()
        }

        fun dropOn(pool: ConnectionPool) {
            stuck = pool
        }

        /** Waits a moment only, so a cancelled caller is noticed. */
        fun next(): Attempt? = landed.poll(50, TimeUnit.MILLISECONDS)?.also { running-- }

        fun won(attempt: Attempt): Response {
            winner = attempt.call
            return attempt.response!!
        }

        fun end() {
            synchronized(this) { over = true }
            while (true) (landed.poll() ?: break).response?.close()
            calls.forEach { if (it !== winner) it.cancel() }
        }
    }
}
