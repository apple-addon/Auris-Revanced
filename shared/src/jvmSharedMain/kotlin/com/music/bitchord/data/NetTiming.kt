package com.music.bitchord.data

import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.Protocol
import okhttp3.Response
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy

/**
 * Where a slow request's time went, for debug builds only: queued in the app,
 * looking up the name, opening a connection, the secure handshake, sending,
 * and waiting for the answer's first line. A song that starts late is the
 * phone's fault, the network's or the server's, and this line says which.
 *
 * Only requests slower than [SLOW_MS] are written, and never their address
 * in full: the addon's path carries the listener's token.
 */
class NetTiming : EventListener() {
    private val start = System.nanoTime()
    private val marks = StringBuilder()
    private var reused = true
    private var what = ""

    private fun at(): Long = (System.nanoTime() - start) / 1_000_000

    private fun mark(name: String) {
        marks.append(' ').append(name).append('@').append(at())
    }

    override fun callStart(call: Call) {
        val url = call.request().url
        what = call.request().method + " " + url.pathSegments.takeLast(2).joinToString("/") +
            (call.request().header("Range")?.let { " $it" } ?: "")
    }

    override fun dnsStart(call: Call, domainName: String) = mark("dns")
    override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
        reused = false
        mark("connect")
    }
    override fun secureConnectStart(call: Call) = mark("tls")
    override fun connectEnd(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy, protocol: Protocol?) =
        mark("connected")
    override fun connectFailed(
        call: Call,
        inetSocketAddress: InetSocketAddress,
        proxy: Proxy,
        protocol: Protocol?,
        ioe: IOException,
    ) = mark("connectFailed")
    override fun connectionAcquired(call: Call, connection: Connection) = mark("conn")
    override fun requestHeadersEnd(call: Call, request: okhttp3.Request) = mark("sent")
    override fun responseHeadersStart(call: Call) = mark("answer")
    override fun responseHeadersEnd(call: Call, response: Response) {
        val total = at()
        if (total >= SLOW_MS) {
            DebugLog.d(TAG, "$what ${response.code} first line in ${total}ms" + (if (reused) " (open connection)" else " (new connection)") + " |$marks")
        }
    }
    override fun callFailed(call: Call, ioe: IOException) {
        DebugLog.d(TAG, "$what failed after ${at()}ms: ${ioe.javaClass.simpleName} |$marks")
    }
    override fun canceled(call: Call) = mark("canceled")

    companion object {
        private const val TAG = "NET"
        private const val SLOW_MS = 250L

        /** Set once, by a debug build, before the first request. */
        @Volatile
        var enabled = false

        val factory = EventListener.Factory { if (enabled) NetTiming() else NONE }
    }
}
