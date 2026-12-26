package com.music.bitchord.data.account

import java.net.InetAddress
import java.util.Collections
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Two real servers on this machine under one name, one on IPv4 and one on IPv6. */
class OneHomeTest {
    private val asked = Collections.synchronizedList(mutableListOf<String>())
    private val v4 = InetAddress.getByName("127.0.0.1")
    private val v6 = InetAddress.getByName("::1")

    private fun server(kind: String) = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += "$kind ${request.path}"
                return MockResponse().setBody("{}")
            }
        }
    }

    private fun names(vararg all: InetAddress) = object : Dns { override fun lookup(hostname: String) = all.toList() }

    @Test
    fun `the manifest is asked for over one kind of address and the other in turn`() {
        val six = server("v6").apply { start(v6, 0) }
        val four = server("v4").apply { start(v4, six.port) }
        val url = "http://music.example:${six.port}/a/link/manifest.json"
        assertEquals(listOf(200, 200, 200, 200), OneHome.askInTurn(url, OkHttpClient(), names(v4, v6)))
        assertEquals(listOf("v6", "v4", "v6", "v4").map { "$it /a/link/manifest.json" }, asked)
        six.shutdown(); four.shutdown()
    }

    @Test
    fun `a name or a way with one kind only is left alone quietly`() {
        val four = server("v4").apply { start(v4, 0) }
        val url = "http://music.example:${four.port}/a/link/manifest.json"
        assertEquals(emptyList<Int>(), OneHome.askInTurn(url, OkHttpClient(), names(v4)))
        assertEquals("IPv6 has a name but nobody there", emptyList<Int>(), OneHome.askInTurn(url, OkHttpClient(), names(v4, v6)))
        four.shutdown()
    }

    @Test
    fun `play shows it again after ten minutes, not before`() {
        assertEquals(true, OneHome.due(5_000L, 0L))
        assertEquals(false, OneHome.due(9 * 60_000L, 1L))
        assertEquals(true, OneHome.due(11 * 60_000L, 1L))
    }

    @Test
    fun `only addresses the world can see make a network, and a phone's two of one home are one`() {
        fun of(vararg a: String) = OneHome.networksOf(a.map(InetAddress::getByName))
        assertEquals(emptySet<String>(), of("192.168.1.7", "fe80::1", "fd12:3456::7", "::1"))
        assertEquals(1, of("192.168.1.7", "2401:4900:1:2:aaaa::1", "2401:4900:1:2:bbbb::9").size)
        assertEquals(2, of("2401:4900:1:2::1", "2401:4900:1:3::1").size)
    }
}
