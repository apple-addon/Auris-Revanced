package com.music.bitchord

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.music.bitchord.playback.ChunkedDataSource
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The whole song arrives, byte for byte, however its first answer is cut. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [30, 35])
class ChunkedDataSourceTest {
    private val server = MockWebServer()
    private val song = ByteArray(250_000) { (it * 7 + it / 256).toByte() }
    private val asked = ArrayList<String?>()

    /** How much of the song a request without a range gets; null sends it whole. */
    private var endsAfter: Int? = null

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val range = request.getHeader("Range")
                synchronized(asked) { asked += range }
                val whole = range == null && endsAfter == null
                val from = range?.substringAfter('=')?.substringBefore('-')?.toInt() ?: 0
                val to = when {
                    range == null -> (endsAfter ?: song.size) - 1
                    else -> range.substringAfter('-').toIntOrNull() ?: (song.size - 1)
                }.coerceAtMost(song.size - 1)
                val answer = MockResponse().setBody(Buffer().write(song, from, to - from + 1))
                return if (whole) answer else answer.setResponseCode(206).addHeader("Content-Range", "bytes $from-$to/${song.size}")
            }
        }
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    private fun read(path: String, position: Long = 0): Pair<Long, ByteArray> {
        val source = ChunkedDataSource.Factory(OkHttpDataSource.Factory(OkHttpClient()), 100_000L).createDataSource()
        val length = source.open(DataSpec.Builder().setUri(Uri.parse(server.url(path).toString())).setPosition(position).build())
        val out = java.io.ByteArrayOutputStream()
        val piece = ByteArray(8_192)
        while (true) {
            val n = source.read(piece, 0, piece.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(piece, 0, n)
        }
        source.close()
        return length to out.toByteArray()
    }

    @Test
    fun `a first answer that ends early is not taken for the whole song`() {
        endsAfter = 100_000
        val (length, bytes) = read("/a/t/media/7")
        assertEquals(song.size.toLong(), length)
        assertArrayEquals(song, bytes)
        assertEquals(listOf(null, "bytes=100000-199999", "bytes=200000-249999"), asked)
    }

    @Test
    fun `a first answer shorter than a piece is carried on from where it ended`() {
        endsAfter = 40_000
        assertArrayEquals(song, read("/a/t/media/7").second)
        assertEquals("bytes=40000-139999", asked[1])
    }

    @Test
    fun `an answer that holds everything is read in pieces as before`() {
        val (length, bytes) = read("/a/t/media/7")
        assertEquals(song.size.toLong(), length)
        assertArrayEquals(song, bytes)
    }

    @Test
    fun `a song whose size the address states is whole too`() =
        assertArrayEquals(song, read("/a/t/media/7?clen=${song.size}").second)

    @Test
    fun `a jump begins where it was asked`() =
        assertArrayEquals(song.copyOfRange(123_456, song.size), read("/a/t/media/7", 123_456).second)
}
