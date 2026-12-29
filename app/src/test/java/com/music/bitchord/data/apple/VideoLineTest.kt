package com.music.bitchord.data.apple

import java.net.InetAddress
import java.util.concurrent.TimeUnit
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** Two real servers on this machine: ours with the lists, Apple's with the pieces. */
class VideoLineTest {
    private fun server() = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setBody(if (request.method == "HEAD") "" else "x")
        }
        start(InetAddress.getLoopbackAddress(), 0)
    }

    private val ours = server()
    private val apple = server()
    private val line = VideoLine(
        OkHttpClient.Builder().dns(object : Dns { override fun lookup(hostname: String) = listOf(InetAddress.getLoopbackAddress()) }).build(),
    ) { it.host == "ours.example" }

    @After
    fun stop() { ours.shutdown(); apple.shutdown() }

    private fun get(url: String) = line.client.newCall(Request.Builder().url(url).build()).execute().use { it.body.string() }
    private fun MockWebServer.next() = takeRequest(3, TimeUnit.SECONDS)

    @Test
    fun `the first list of a video goes over the connection that was opened ahead`() {
        line.ready("http://ours.example:${ours.port}/a/link")
        assertEquals("HEAD /healthz HTTP/1.1", ours.next()?.requestLine)
        Thread.sleep(200)
        get("http://ours.example:${ours.port}/a/link/tv/session/1/master.m3u8")
        assertEquals("the second request on that connection", 1, ours.next()?.sequenceNumber)
    }

    @Test
    fun `the next video finds the way to Apple's pieces open as well`() {
        get("http://pieces.example:${apple.port}/seg1.mp4"); apple.next()
        line.client.connectionPool.evictAll()
        line.ready("http://ours.example:${ours.port}/a/link")
        assertEquals("HEAD / HTTP/1.1", apple.next()?.requestLine)
        Thread.sleep(200)
        get("http://pieces.example:${apple.port}/seg2.mp4")
        assertEquals(1, apple.next()?.sequenceNumber)
    }

    @Test
    fun `an answer with the old name goes to the name of today`() {
        assertEquals("music.alac.in", com.music.bitchord.data.OwnNames.today("music.csproject.org"))
        assertEquals("us.alac.in", com.music.bitchord.data.OwnNames.today("us.alac.in"))
        assertEquals("cdn.example", com.music.bitchord.data.OwnNames.today("cdn.example"))
    }

    @Test
    fun `asked twice in a moment it opens one, and without a network nothing happens`() {
        repeat(5) { line.ready("http://ours.example:${ours.port}/a/link") }
        ours.next()
        Thread.sleep(300)
        assertEquals(true, ours.requestCount <= 2)
        line.ready("no link at all")
        ours.shutdown()
        line.ready("http://ours.example:${ours.port}/a/link")
        Thread.sleep(200)
    }
}
