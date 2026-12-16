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
}
