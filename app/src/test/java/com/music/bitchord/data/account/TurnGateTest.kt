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
import org.junit.Assert.assertNull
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

    /** The press is answered only after a request was refused: 150 ms were too few for one on a busy machine. */
    @Volatile private var requestFirst = false

    private val turn = TurnKeeper(
        scope = scope,
        ask = { awaitCancellation() },
        take = { while (requestFirst && asked.isEmpty()) delay(5); delay(150); elsewhere = false; Taken.Done },
        stop = { _, _ -> stopped++ },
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
                    MockResponse().setResponseCode(402).setBody("""{"account":true,"code":"three_playing","playing":[{"id":"1","name":"Galaxy S24","app":"Appix"}]}""")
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
        requestFirst = true
        turn.pressed(Source.MUSIC); turn.playing(Source.MUSIC, true)
        assertEquals("200 sound", call("/a/x/media/1").later().get(5, TimeUnit.SECONDS))
        assertEquals(2, asked.size)
        assertNull(turn.question.value); assertEquals(0, stopped)
    }

    @Test
    fun `opened while the other phone plays, the song waits for the press and then comes`() {
        elsewhere = true
        val song = call("/a/x/media/1").later()
        Thread.sleep(500)
        assertFalse(song.isDone); assertNull("nothing to ask about", turn.question.value)
        assertEquals("asked once, not again and again", listOf("ahead /a/x/media/1"), asked)
        turn.pressed(Source.MUSIC)
        assertEquals("200 sound", song.get(5, TimeUnit.SECONDS))
        assertEquals("heard /a/x/media/1", asked.last())
    }

    @Test
    fun `without a turn the song is made ready for the moment another one is stopped`() {
        turn.pressed(Source.MUSIC); turn.playing(Source.MUSIC, true)
        Thread.sleep(3_300)
        turn.refused(TurnQuestion.Over("Galaxy S24"))
        assertTrue(turn.isLost); assertEquals(1, stopped)
        assertEquals("200 sound", call("/a/x/media/1").later().get(5, TimeUnit.SECONDS))
        assertEquals(listOf("ahead /a/x/media/1"), asked)
        // Not even that: then it waits instead of failing again and again.
        elsewhere = true
        val rest = call("/a/x/media/2").later()
        Thread.sleep(500)
        assertFalse(rest.isDone); assertEquals(2, asked.size)
        turn.pressedInstead(TurnKeeper.Instead.Device("1"))
        assertEquals("200 sound", rest.get(5, TimeUnit.SECONDS))
        assertEquals("heard /a/x/media/2", asked.last())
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
        val three = """{"code":"three_playing","account":true,"error":"Three devices are playing on your network.","playing":[
            {"id":"1","name":"Galaxy S24","app":"Appix"},{"id":"2","name":"BitChord","app":"BitChord"},{"id":"3","name":"BitChord","app":"BitChord"}]}"""
        val list = listOf(PlayingDevice("1", "Galaxy S24", "Appix"), PlayingDevice("2", "BitChord", "BitChord"), PlayingDevice("3", "BitChord", "BitChord", nth = 2))
        assertEquals(TurnQuestion.Full(list), TurnAnswers.question(three))
        assertEquals(Taken.Refused(TurnQuestion.Full(list)), TurnAnswers.taken(402, three))
        assertEquals(Taken.Refused(TurnQuestion.Full(list, again = true)), TurnAnswers.taken(409, three.replace("three_playing", "gone")))
        assertEquals(list, TurnAnswers.playing(three))
        assertEquals(Answer.Theirs(TurnQuestion.Full(list)), TurnAnswers.answer(402, three))
        val other = """{"mine":false,"code":"other_place","error":"Another device is playing.","playing":[{"id":"1","name":"POCO","app":"Appix"}]}"""
        assertEquals(TurnQuestion.Elsewhere, TurnAnswers.question(other))
        assertEquals("begun without a press while another network plays", Answer.Theirs(TurnQuestion.Elsewhere), TurnAnswers.answer(200, other))
        assertEquals("switched away from", Answer.Theirs(TurnQuestion.Moved), TurnAnswers.answer(200, """{"mine":false,"by":"POCO","code":"other_place"}"""))
        assertNull(TurnAnswers.question("""{"account":true,"error":"Your plan has ended"}"""))
        assertEquals("a pasted link gets no list", TurnQuestion.Full(emptyList()), TurnAnswers.question("""{"code":"three_playing"}"""))
        assertEquals("and no word on a press", Taken.Stranger, TurnAnswers.taken(403, """{"error":"only for a signed-in phone"}"""))
        assertEquals(Answer.Stranger, TurnAnswers.answer(403, """{"error":"only for a signed-in phone"}"""))
        assertNull(TurnAnswers.question("<html>"))

        assertEquals(Answer.Mine, TurnAnswers.answer(200, """{"mine":true}"""))
        assertEquals(Answer.Theirs(TurnQuestion.Over("Anjali's S24")), TurnAnswers.answer(200, """{"mine":false,"by":"Anjali\u0027s S24"}"""))
        assertEquals(Answer.Theirs(TurnQuestion.Over("")), TurnAnswers.answer(200, """{"mine":false}"""))
        assertEquals(Answer.Theirs(TurnQuestion.Over("")), TurnAnswers.answer(200, """{"mine":false,"by":"Another device"}"""))
        assertEquals(listOf(1, 2), TurnAnswers.playing("""{"playing":[{"id":"1","name":"","app":""},{"id":"2","name":"","app":""}]}""")?.map { it.nth })
        assertEquals(Answer.Mine, TurnAnswers.answer(200, "<html>"))
        assertEquals(Answer.Failed, TurnAnswers.answer(404, ""))
        assertEquals("an ended plan is no question of devices", Answer.Failed, TurnAnswers.answer(402, """{"error":"Your plan has ended"}"""))
        assertEquals(Taken.Done, TurnAnswers.taken(200, """{"ok":true}"""))
        assertEquals(Taken.Wait(8), TurnAnswers.taken(429, """{"wait":7.2}"""))
        assertEquals(Taken.Failed, TurnAnswers.taken(503, ""))
        assertEquals("an older server without the word", Taken.Failed, TurnAnswers.taken(404, ""))
    }

    @Test
    fun `a press goes to the link the song is heard through`() {
        fun source(link: String, on: Boolean = true) =
            com.music.bitchord.data.sources.SourceConfig(kind = com.music.bitchord.data.sources.SourceKind.ADDON, label = "x", baseUrl = link, enabled = on)
        val now = "https://music.alac.in/a/now"; val own = "https://music.alac.in/a/own"
        assertEquals(own, playsThrough(source(own), now))
        assertEquals("switched off", now, playsThrough(source(own, on = false), now))
        assertEquals("removed", now, playsThrough(null, now))
        assertNull("somebody else's addon", playsThrough(source("https://example.org/addon"), now))
        assertNull("nothing of ours in use", playsThrough(null, null))
    }

    @Test
    fun `the sentences`() {
        assertEquals("Galaxy S24 is playing now", com.music.bitchord.ui.components.wordsOf(TurnQuestion.Over("Galaxy S24")))
        assertEquals("Another device is playing now", com.music.bitchord.ui.components.wordsOf(TurnQuestion.Over("")))
        assertEquals("Three devices are playing on your network", com.music.bitchord.ui.components.wordsOf(TurnQuestion.Full(emptyList())))
        assertEquals("Another device is playing", com.music.bitchord.ui.components.wordsOf(TurnQuestion.Elsewhere))
        assertEquals("The song started playing on another device", com.music.bitchord.ui.components.wordsOf(TurnQuestion.Moved))
    }
}
