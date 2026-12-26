package com.music.bitchord.data

import java.net.InetAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** A new link made on one phone, and what another phone of the same account does with the old one. */
class OwnLinksTest {
    private val server = MockWebServer()
    private val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
    private var successors = 0
    private val client = OkHttpClient.Builder()
        .dns(object : Dns { override fun lookup(hostname: String) = listOf(InetAddress.getLoopbackAddress()) })
        .addInterceptor { OwnLinks.follow(it, it.request()) }
        .build()

    @BeforeTest
    fun start() {
        OwnLinks.forget()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.url.encodedPath
                return if (request.url.encodedPath.startsWith("/a/old/")) {
                    MockResponse(code = 401, body = """{"detail":"bad config token"}""")
                } else {
                    MockResponse(code = 200, body = "played ${request.url.encodedPath}?${request.url.encodedQuery.orEmpty()}")
                }
            }
        }
        server.start(InetAddress.getLoopbackAddress(), 0)
        OwnLinks.successor = { dead -> successors++; if (dead.endsWith("/a/old")) at("/a/new") else null }
    }

    @AfterTest
    fun stop() {
        OwnLinks.successor = null
        OwnLinks.forget()
        server.close()
    }

    private fun at(path: String) = "http://music.alac.in:${server.port}$path"
    private fun get(url: String) = client.newCall(Request.Builder().url(url).build()).execute().use { it.code to it.body.string() }

    @Test
    fun theSameRequestGoesOnUnderTheNewLink() {
        assertEquals(200 to "played /a/new/stream/144?q=max&n=a%20b", get(at("/a/old/stream/144?q=max&n=a%20b")))
        assertEquals(listOf("/a/old/stream/144", "/a/new/stream/144"), asked)
        // Whatever still holds the old link (the queue, a page) goes straight to the new one now.
        assertEquals(200, get(at("/a/old/lyrics/144")).first)
        assertEquals(listOf("/a/old/stream/144", "/a/new/stream/144", "/a/new/lyrics/144"), asked)
        assertEquals(1, successors)
    }

    @Test
    fun aSecondNewLinkIsFollowedTooAndNeverInACircle() {
        assertEquals(200, get(at("/a/old/stream/1")).first)
        // Now /a/new dies as well; the account goes on with /a/newer, and later back to a link called /a/new.
        val dead = mutableSetOf("/a/old/", "/a/new/")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.url.encodedPath
                return if (dead.any { request.url.encodedPath.startsWith(it) }) {
                    MockResponse(code = 401, body = """{"detail":"bad config token"}""")
                } else {
                    MockResponse(code = 200, body = "played")
                }
            }
        }
        OwnLinks.successor = { at("/a/newer") }
        assertEquals(200, get(at("/a/old/stream/2")).first)
        assertEquals("/a/newer/stream/2", asked.last())
        asked.clear()
        assertEquals(200, get(at("/a/old/stream/3")).first)
        assertEquals(listOf("/a/newer/stream/3"), asked)
        dead.remove("/a/new/"); dead.add("/a/newer/")
        OwnLinks.successor = { at("/a/new") }
        assertEquals(200, get(at("/a/old/stream/4")).first)
        assertEquals("/a/new/stream/4", asked.last())
    }

    @Test
    fun onlyTheSongBeingAskedForRaisesTheQuestionOfAnotherPlace() {
        assertEquals(false, Http.asksTheListener("other_place", readAhead = true))
        assertEquals(true, Http.asksTheListener("other_place", readAhead = false))
        // These are true for the phone as a whole, whichever song found out.
        assertEquals(true, Http.asksTheListener("device_removed", readAhead = true))
        assertEquals(true, Http.asksTheListener("too_many_devices", readAhead = true))
    }

    @Test
    fun aSentBodyGoesAlong() {
        val body = okhttp3.RequestBody.create(null, "x=1")
        val answer = client.newCall(Request.Builder().url(at("/a/old/here")).post(body).build()).execute().use { it.code }
        assertEquals(200, answer)
        assertEquals(listOf("/a/old/here", "/a/new/here"), asked)
    }

    @Test
    fun aRefusalOfAnotherKindOrAnotherAddressStaysWhatItIs() {
        OwnLinks.successor = { null }
        assertEquals(401, get(at("/a/old/stream/1")).first)
        assertEquals(1, asked.size)
        assertEquals(200, get(at("/healthz")).first)
        assertNull(OwnLinks.of("https://example.org/a/old/stream/1".toHttpUrl()))
        assertNull(OwnLinks.of("https://music.alac.in/healthz".toHttpUrl()))
        assertNull(OwnLinks.of("https://music.alac.in/legacy/healthz".toHttpUrl()))
    }

    @Test
    fun theLongerLinkFromTheDaysOfTheOldNameIsFollowedToo() {
        val url = "https://music.csproject.org/legacy/a/old/stream/1?q=max".toHttpUrl()
        val link = "https://music.csproject.org/legacy/a/old"
        assertEquals(link, OwnLinks.of(url))
        assertEquals("https://music.alac.in/a/new/stream/1?q=max", OwnLinks.under(url, link, "https://music.alac.in/a/new").toString())
        assertEquals("https://music.alac.in/legacy/a/new/stream/1?q=max", OwnLinks.under(url, link, "https://music.alac.in/legacy/a/new").toString())
    }

    @Test
    fun aNewLinkOnTheOtherServerKeepsPathAndQuestion() {
        val url = "https://music.alac.in/a/old/v1/catalog/songs/1?l=hi".toHttpUrl()
        assertEquals("https://us.alac.in/a/new/v1/catalog/songs/1?l=hi", OwnLinks.under(url, "https://music.alac.in/a/old", "https://us.alac.in/a/new/").toString())
    }
}
