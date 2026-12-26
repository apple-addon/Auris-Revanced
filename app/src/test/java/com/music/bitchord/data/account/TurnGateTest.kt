package com.music.bitchord.data.account

import com.music.bitchord.data.account.TurnKeeper.Answer
import com.music.bitchord.data.account.TurnKeeper.Source
import com.music.bitchord.data.account.TurnKeeper.Taken
import java.io.IOException
import java.net.InetAddress
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import okhttp3.Call
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The player's requests for sound against a real web server that refuses until the turn is had. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TurnGateTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val asked = Collections.synchronizedList(mutableListOf<String>())
    private val server = MockWebServer()

    @Volatile private var elsewhere = false
    @Volatile private var stopped = 0

    private val turn = TurnKeeper(
        scope = scope,
        ask = { awaitCancellation() },
        take = { delay(150); elsewhere = false; Taken.Done },
        stop = { stopped++ },
        now = { System.nanoTime() / 1_000_000 },
    )
    private val client = OkHttpClient.Builder()
        .dns(object : Dns { override fun lookup(hostname: String) = listOf(InetAddress.getLoopbackAddress()) })
        .addInterceptor(TurnGate(turn))
        .build()

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += (if (request.getHeader("X-Appix-Read-Ahead") == "1") "ahead " else "heard ") + request.path
                return if (elsewhere) {
                    MockResponse().setResponseCode(402).setBody("""{"account":true,"code":"other_place"}""")
                } else {
                    MockResponse().setBody("sound")
                }
            }
        }
        server.start(InetAddress.getLoopbackAddress(), 0)
    }

    @After
    fun stop() {
        scope.cancel()
        server.shutdown()
    }

    private fun call(path: String): Call =
        client.newCall(Request.Builder().url("http://music.alac.in:${server.port}$path").build())

    private fun Call.later(): CompletableFuture<String> =
        CompletableFuture.supplyAsync { execute().use { "${it.code} ${it.body.string()}" } }

    @Test
    fun `without anybody listening the player only reads ahead`() {
        assertEquals("200 sound", call("/a/x/media/1").later().get(5, TimeUnit.SECONDS))
        assertEquals(listOf("ahead /a/x/media/1"), asked)
    }

    @Test
    fun `after a press it is for listening`() {
        turn.pressed(Source.MUSIC)
        call("/a/x/media/1").later().get(5, TimeUnit.SECONDS)
        assertEquals(listOf("heard /a/x/media/1"), asked)
    }

    @Test
    fun `faster than the press itself it is asked once more, and nobody hears of it`() {
        elsewhere = true
        turn.pressed(Source.MUSIC); turn.playing(Source.MUSIC, true)
        assertEquals("200 sound", call("/a/x/media/1").later().get(5, TimeUnit.SECONDS))
        assertEquals(2, asked.size)
        assertFalse(turn.question.value); assertEquals(0, stopped)
    }

    @Test
    fun `opened while the other phone plays, the song waits for the press and then comes`() {
        elsewhere = true
        val song = call("/a/x/media/1").later()
        Thread.sleep(500)
        assertFalse(song.isDone); assertFalse("nothing to ask about", turn.question.value)
        assertEquals("asked once, not again and again", listOf("ahead /a/x/media/1"), asked)
        turn.pressed(Source.MUSIC)
        assertEquals("200 sound", song.get(5, TimeUnit.SECONDS))
        assertEquals("heard /a/x/media/1", asked.last())
    }

    @Test
    fun `after the turn went elsewhere nothing is asked for until the press`() {
        turn.pressed(Source.MUSIC); turn.playing(Source.MUSIC, true)
        Thread.sleep(3_300)
        turn.refused()
        assertTrue(turn.isLost); assertEquals(1, stopped)
        val rest = call("/a/x/media/1").later()
        Thread.sleep(500)
        assertEquals(emptyList<String>(), asked)
        turn.pressed(Source.MUSIC)
        assertEquals("200 sound", rest.get(5, TimeUnit.SECONDS))
    }

    @Test
    fun `a song that begins by itself is fetched at once, not at the next look`() {
        elsewhere = true
        val song = call("/a/x/media/1").later()
        Thread.sleep(400)
        elsewhere = false
        val began = System.nanoTime()
        turn.playing(Source.MUSIC, true)
        assertEquals("200 sound", song.get(5, TimeUnit.SECONDS))
        val took = (System.nanoTime() - began) / 1_000_000
        assertTrue("$took ms", took < 1_500)
    }

    @Test
    fun `a held request ends when the player gives it up`() {
        elsewhere = true
        val call = call("/a/x/media/1"); val song = call.later()
        Thread.sleep(300)
        call.cancel()
        val end = runCatching { song.get(5, TimeUnit.SECONDS) }.exceptionOrNull()
        assertTrue("$end", end is ExecutionException && end.cause is IOException)
    }

    @Test
    fun `only what the server takes as playing is looked at`() {
        fun sound(url: String) = TurnGate.bringsSound(url.toHttpUrl())
        assertTrue(sound("https://music.alac.in/a/x/media/1440871420?q=max"))
        assertTrue(sound("https://music.alac.in/legacy/a/x/media/1"))
        assertTrue(sound("https://us.alac.in/a/x/radio/segment?u=1"))
        assertTrue(sound("https://music.alac.in/a/x/radio/playlist/ra.1/variant.m3u8"))
        assertFalse(sound("https://music.alac.in/a/x/radio/live"))
        assertFalse(sound("https://music.alac.in/a/x/open/1"))
        assertFalse(sound("https://music.alac.in/a/x/lyrics/1"))
        assertFalse(sound("https://rr1.googlevideo.com/a/x/media/1"))
    }

    @Test
    fun `the answers of the server`() {
        assertEquals(Answer.MINE, Turn.answerOf(200, """{"mine":true}"""))
        assertEquals(Answer.THEIRS, Turn.answerOf(200, """{"mine":false,"on":"POCO X6 Pro 5G"}"""))
        assertEquals(Answer.MINE, Turn.answerOf(200, "<html>"))
        assertEquals(Answer.FAILED, Turn.answerOf(404, ""))
        assertEquals(Taken.Done, Turn.takenOf(200, """{"ok":true}"""))
        assertEquals(Taken.Wait(8), Turn.takenOf(429, """{"wait":7.2}"""))
        assertEquals(Taken.Wait(15), Turn.takenOf(429, ""))
        assertEquals(Taken.Failed, Turn.takenOf(503, ""))
    }
}
