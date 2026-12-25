package com.music.bitchord

import com.music.bitchord.data.sources.addon.AddonClient
import com.music.bitchord.data.sources.addon.ServerSkills
import com.music.bitchord.data.sources.addon.SongOpening
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A song's address and its first bytes in one answer, and every way that can not work out. */
class SongOpeningTest {
    private val server = MockWebServer()
    private val song = ByteArray(300_000) { (it * 31).toByte() }
    private var knowsOpen = true
    private var refuses = false
    private var inRanges = false
    private var knowsLinks = true
    private var ready = setOf("7", "8")
    private val asked = ArrayList<String>()
    private lateinit var player: OkHttpClient

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath
                synchronized(asked) { asked += path.substringAfter("/a/t/").substringBefore('?') + (request.getHeader("Range")?.let { " $it" } ?: "") }
                val address = server.url("/a/t/media/7?q=lossless&v=2&clen=${song.size}").toString()
                val stated = """{"url":"$address","format":"m4a","codec":"alac","quality":"LOSSLESS"}"""
                return when {
                    path.endsWith("/manifest.json") -> MockResponse().setBody("""{"id":"x","name":"x","version":"1","resources":["search","stream"]}""")
                    "/404" in path -> MockResponse().setResponseCode(404).setBody("""{"error":"not found"}""")
                    refuses -> MockResponse().setResponseCode(402).setBody("""{"code":"other_place"}""")
                    "/open/" in path -> if (knowsOpen) MockResponse().setBody(Buffer().write(song)).addHeader(SongOpening.HEADER, stated.encodeUtf8().base64()).apply { if (inRanges) setResponseCode(206).addHeader("Content-Range", "bytes 0-${song.size - 1}/${song.size}") } else MockResponse().setResponseCode(404)
                    path.endsWith("/links") -> if (!knowsLinks) MockResponse().setResponseCode(404) else {
                        val ready = request.requestUrl!!.queryParameter("ids")!!.split(',').filter { it in ready }
                        MockResponse().setBody("""{"links":{${ready.joinToString(",") { "\"$it\":${stated.replace("media/7", "media/$it")}" }}}}""")
                    }
                    "/stream/" in path -> MockResponse().setBody(stated)
                    else -> MockResponse().setBody(Buffer().write(song))
                }
            }
        }
        server.start()
        ServerSkills.forget()
        SongOpening.forget()
        ServerSkills.ours = { it == server.hostName }
        player = OkHttpClient.Builder().addInterceptor(SongOpening.interceptor).readTimeout(5, TimeUnit.SECONDS).build()
    }

    @After
    fun stop() {
        ServerSkills.forget()
        SongOpening.forget()
        server.shutdown()
    }

    private fun client() = AddonClient(server.url("/a/t").toString())
    private suspend fun starting(id: String = "7") = withContext(SongOpening.Starting) { client().stream(id, AddonClient.TIER_LOSSLESS) }
    private fun fetched(url: String, range: String? = null) = player.newCall(Request.Builder().url(url).apply { range?.let { header("Range", it) } }.build()).execute()
    private fun songCalls() = synchronized(asked) { asked.filter { !it.startsWith("manifest") } }

    @Test
    fun `a song that starts costs one way to the server`() = runBlocking {
        val stream = starting().getOrThrow()
        assertEquals("alac", stream.codec)
        val first = fetched(stream.url, "bytes=0-65535").use { it.body!!.source().readByteArray(65_536) }
        assertArrayEquals("the very song, from its first byte", song.copyOf(65_536), first)
        assertEquals(listOf("open/7"), songCalls())
        // What was handed over is gone: the next piece is asked for as always.
        fetched(stream.url, "bytes=65536-").close()
        assertEquals(listOf("open/7", "media/7 bytes=65536-"), songCalls())
    }

    @Test
    fun `a range from the first byte is as good as the whole song`() = runBlocking {
        inRanges = true
        val stream = starting().getOrThrow()
        assertArrayEquals(song.copyOf(1_000), fetched(stream.url).use { it.body!!.source().readByteArray(1_000) })
        assertTrue(starting().isSuccess)
        assertEquals("and the server still knows how", listOf("open/7", "open/7"), songCalls())
    }

    @Test
    fun `reading ahead asks for the address alone`() = runBlocking {
        client().stream("7", AddonClient.TIER_LOSSLESS).getOrThrow()
        assertEquals(listOf("stream/7"), songCalls())
    }

    @Test
    fun `an older server is asked once and then as before`() = runBlocking {
        knowsOpen = false
        assertTrue(starting().getOrThrow().url.contains("/media/7"))
        assertTrue(starting().isSuccess)
        assertEquals(listOf("open/7", "stream/7", "stream/7"), songCalls())
    }

    @Test
    fun `a song that does not exist says nothing about the server`() = runBlocking {
        assertTrue(starting("404").isFailure)
        assertTrue(starting().isSuccess)
        assertEquals(listOf("open/404", "stream/404", "open/7"), songCalls())
    }

    @Test
    fun `a refusal is the one stream gives, and open is asked again next time`() = runBlocking {
        refuses = true
        assertTrue(starting().isFailure)
        refuses = false
        assertTrue(starting().isSuccess)
        assertEquals(listOf("open/7", "stream/7", "open/7"), songCalls())
    }

    @Test
    fun `a jump does not take the beginning`() = runBlocking {
        val stream = starting().getOrThrow()
        fetched(stream.url, "bytes=100000-").close()
        assertEquals(listOf("open/7", "media/7 bytes=100000-"), songCalls())
    }

    @Test
    fun `songs of an opened page have their address before the tap`() = runBlocking {
        val client = client()
        assertEquals("what the server has nothing for yet", listOf("9"), client.addressesAhead(listOf("7", "8", "9"), AddonClient.TIER_LOSSLESS))
        val stream = withContext(SongOpening.Starting) { client.stream("8", AddonClient.TIER_LOSSLESS) }.getOrThrow()
        assertTrue(stream.url.contains("/media/8"))
        // The server still hears that the song begins, once, and nobody waits for it.
        client.stream("8", AddonClient.TIER_LOSSLESS)
        withTimeout(3_000) { while (songCalls().size < 2) delay(5) }
        assertEquals(listOf("links", "stream/8"), songCalls())
        // Another quality is another question.
        client.stream("7", AddonClient.TIER_HIGH)
        assertEquals(listOf("links", "stream/8", "stream/7"), songCalls())
        // And only what is still missing is asked for again.
        ready = ready + "9"
        assertEquals(emptyList<String>(), client.addressesAhead(listOf("7", "8", "9"), AddonClient.TIER_LOSSLESS))
        assertEquals(emptyList<String>(), client.addressesAhead(listOf("7", "8", "9"), AddonClient.TIER_LOSSLESS))
        assertEquals(listOf("links", "stream/8", "stream/7", "links"), songCalls())
    }

    @Test
    fun `a server without that answer is not asked again and again`() = runBlocking {
        knowsLinks = false
        repeat(3) { assertEquals(emptyList<String>(), client().addressesAhead(listOf("7"), AddonClient.TIER_LOSSLESS)) }
        assertTrue(client().stream("7", AddonClient.TIER_LOSSLESS).isSuccess)
        assertEquals(listOf("links", "stream/7"), songCalls())
    }

    @Test
    fun `the songs around what is shown are asked for`() {
        assertEquals(0..11, com.music.bitchord.playback.SongAddresses.around(0, 12))
        assertEquals(36..65, com.music.bitchord.playback.SongAddresses.around(40, 100))
        assertEquals(96..99, com.music.bitchord.playback.SongAddresses.around(105, 100).let { it.first.coerceAtMost(96)..it.last })
        assertTrue(com.music.bitchord.playback.SongAddresses.around(3, 0).isEmpty())
    }

    @Test
    fun `somebody else's addon is never asked`() = runBlocking {
        ServerSkills.ours = { false }
        assertTrue(starting().isSuccess)
        assertEquals(listOf("stream/7"), songCalls())
    }
}
