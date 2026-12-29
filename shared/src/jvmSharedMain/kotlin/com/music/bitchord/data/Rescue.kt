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
import java.util.concurrent.atomic.AtomicInteger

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
 * A line that is gone for longer lets no new connection through either. The
 * first one then said nothing for its whole 30 s, and a page opened in that
 * time stood on grey lines long after the line was back (2026-12-29). So new
 * connections are tried again while the first is silent, at once when the
 * phone says that the line is back, and after [GIVE_UP_MS] of nothing but
 * failures the caller is told, whose page then asks again by itself.
 *
 * Only for hosts named here: asking twice is harmless on the Apple addon,
 * whereas other music hosts count requests against the listener.
 */
object Rescue {
    private const val HEDGE_AFTER_MS = 2_500L
    private const val BODY_STALL_S = 8L
    private const val CONNECT_S = 6L
    private const val GIVE_UP_MS = 8_000L
    private const val SPARES_MOST = 8

    private val hosts: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Names a host whose requests may be asked twice. */
    fun watch(host: String) {
        hosts.add(host.lowercase())
    }

    /** Counts how often the line came back; every request under way looks at it. */
    private val linesBack = AtomicInteger()

    /** The phone has its line back: whoever still waits on an old connection asks on a new one now. */
    fun lineBack() {
        linesBack.incrementAndGet()
        // Connections nobody uses at the moment belong to the line that is gone: the next request would go out on one of them.
        pools.forEach { runCatching { it.evictAll() } }
        others.forEach { runCatching(it) }
    }

    private val pools: MutableSet<ConnectionPool> = ConcurrentHashMap.newKeySet()
    private val others = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    /** [act] is called when the line is back, by whoever has connections of its own. */
    fun onLineBack(act: () -> Unit) {
        others.add(act)
    }

    /** [base], with watched hosts rescued and everything else untouched. */
    fun over(base: OkHttpClient, hedgeAfterMs: Long = HEDGE_AFTER_MS, giveUpMs: Long = GIVE_UP_MS): OkHttpClient {
        val first = base.newBuilder()
            .connectTimeout(CONNECT_S, TimeUnit.SECONDS)
            // Its own: these are queued calls, and the shared dispatcher's
            // limit per host would put a page behind a song being read ahead.
            .dispatcher(Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 64 })
            .build()
        pools.add(first.connectionPool)
        val spare = first.newBuilder()
            .connectionPool(ConnectionPool(2, 1, TimeUnit.MINUTES))
            .build()
        return base.newBuilder()
            .apply { interceptors().add(0, Interceptor { chain -> answer(chain, first, spare, hedgeAfterMs, giveUpMs) }) }
            .build()
    }

    private class Attempt(val call: Call, val response: Response?, val failure: IOException?)

    private fun answer(
        chain: Interceptor.Chain,
        first: OkHttpClient,
        spare: OkHttpClient,
        hedgeAfterMs: Long,
        giveUpMs: Long,
    ): Response {
        val request = chain.request()
        if (request.method != "GET" || request.url.host.lowercase() !in hosts) return chain.proceed(request)
        val race = Race()
        try {
            val begun = System.nanoTime()
            var lines = linesBack.get()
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
            // New connections that did not get through while the first is silent, and when the next one is tried.
            var broken = 0
            var spares = 0
            var spareAt = Long.MAX_VALUE
            fun ask() {
                spares++
                spareAt = Long.MAX_VALUE
                // A connection left from an earlier rescue may be stuck too.
                spare.connectionPool.evictAll()
                race.start(spare, request)
            }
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
                val now = System.nanoTime()
                if (attempt != null) {
                    failure = failure ?: attempt.failure
                    if (attempt.call !== race.original) {
                        broken++
                        spareAt = now + TimeUnit.MILLISECONDS.toNanos(hedgeAfterMs * 2 / 5)
                    }
                }
                val back = linesBack.get() != lines
                if (back) lines = linesBack.get()
                if (!hedged && (attempt != null || back || now >= hedgeAt)) {
                    hedged = true
                    ask()
                } else if (attempt != null && race.running == 0) {
                    throw failure ?: IOException("No answer")
                } else if (broken >= 2 && now - begun >= TimeUnit.MILLISECONDS.toNanos(giveUpMs)) {
                    throw failure ?: IOException("No answer")
                } else if ((back || now >= spareAt) && spares < SPARES_MOST) {
                    ask()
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
