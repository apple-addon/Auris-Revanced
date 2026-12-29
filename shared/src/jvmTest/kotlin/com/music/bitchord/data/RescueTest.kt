package com.music.bitchord.data

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RescueTest {
    private fun on(server: MockWebServer, watched: Boolean = true): Pair<OkHttpClient, Request> {
        server.start()
        // A name of its own for the host nobody may ask twice.
        val url = server.url("/page").newBuilder().host(if (watched) "localhost" else "127.0.0.1").build()
        if (watched) Rescue.watch(url.host)
        return Rescue.over(OkHttpClient(), hedgeAfterMs = 200) to Request.Builder().url(url).build()
    }

    @Test
    fun aDeadConnectionIsAskedAgain() = MockWebServer().use { server ->
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        server.enqueue(MockResponse().setBody("there"))
        val (client, request) = on(server)
        val began = System.nanoTime()
        assertEquals("there", client.newCall(request).execute().use { it.body.string() })
        assertTrue(System.nanoTime() - began < 5_000_000_000L)
    }

    @Test
    fun aPromptAnswerIsAskedForOnce() = MockWebServer().use { server ->
        server.enqueue(MockResponse().setBody("there"))
        val (client, request) = on(server)
        assertEquals("there", client.newCall(request).execute().use { it.body.string() })
        assertEquals(1, server.requestCount)
    }

    @Test
    fun anErrorStatusIsAnAnswer() = MockWebServer().use { server ->
        server.enqueue(MockResponse().setResponseCode(404))
        val (client, request) = on(server)
        assertEquals(404, client.newCall(request).execute().use { it.code })
        assertEquals(1, server.requestCount)
    }

    @Test
    fun otherHostsAreNeverAskedTwice() = MockWebServer().use { server ->
        server.enqueue(MockResponse().setBody("slow").setHeadersDelay(600, java.util.concurrent.TimeUnit.MILLISECONDS))
        val (client, request) = on(server, watched = false)
        assertEquals("slow", client.newCall(request).execute().use { it.body.string() })
        assertEquals(1, server.requestCount)
    }

    /** The first request is never answered; the [broken] after it find no line; then the server is there again. */
    private fun gone(server: MockWebServer, broken: Int) {
        val asked = java.util.concurrent.atomic.AtomicInteger()
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                val turn = asked.getAndIncrement()
                return when {
                    turn == 0 -> MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
                    turn <= broken -> MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)
                    else -> MockResponse().setBody("back")
                }
            }
        }
    }

    @Test
    fun aLineThatComesBackLaterIsFoundAgain() = MockWebServer().use { server ->
        gone(server, broken = 3)
        val (client, request) = on(server)
        val begun = System.nanoTime()
        client.newCall(request).execute().use { assertEquals("back", it.body.string()) }
        assertTrue((System.nanoTime() - begun) / 1_000_000 < 3_000)
    }

    @Test
    fun aLineThatStaysGoneIsToldSoon() = MockWebServer().use { server ->
        gone(server, broken = 1_000)
        val url = server.url("/x")
        Rescue.watch(url.host)
        val client = Rescue.over(OkHttpClient(), hedgeAfterMs = 100, giveUpMs = 400)
        val begun = System.nanoTime()
        assertTrue(runCatching { client.newCall(Request.Builder().url(url).build()).execute() }.exceptionOrNull() is java.io.IOException)
        assertTrue((System.nanoTime() - begun) / 1_000_000 < 3_000)
    }

    @Test
    fun thePhonesWordThatTheLineIsBackIsActedOnAtOnce() = MockWebServer().use { server ->
        gone(server, broken = 0)
        val url = server.url("/x")
        Rescue.watch(url.host)
        val client = Rescue.over(OkHttpClient(), hedgeAfterMs = 20_000)
        Thread { Thread.sleep(300); Rescue.lineBack() }.start()
        val begun = System.nanoTime()
        client.newCall(Request.Builder().url(url).build()).execute().use { assertEquals("back", it.body.string()) }
        assertTrue((System.nanoTime() - begun) / 1_000_000 < 5_000)
    }

    @Test
    fun whoHasConnectionsOfItsOwnIsToldAndOnesFailureHidesNobodys() {
        var told = 0
        Rescue.onLineBack { error("closed") }
        Rescue.onLineBack { told++ }
        Rescue.lineBack()
        assertEquals(1, told)
    }
}
