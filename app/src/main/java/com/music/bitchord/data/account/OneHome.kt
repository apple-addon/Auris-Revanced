package com.music.bitchord.data.account

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.Http
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.sources.SourceRegistry
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Shows our server that this phone's IPv4 and IPv6 address are one home.
 *
 * An account plays in one place at a time, and a place is an internet address. Most homes have two,
 * and at home one phone may only ever use the one and a second phone the other: to the server these
 * looked like two places, and one of them was refused (2026-12-26). A phone that asks over both
 * within seconds settles it, for every device there. So it asks for the addon's small manifest over
 * one and the other in turn, a little after the start and after each change of network, and once more
 * half a minute later, which a phone that is only just leaving the Wi-Fi does not do.
 *
 * Nothing waits for it and nobody hears of a failure.
 */
internal object OneHome {
    private const val FIRST_MS = 4_000L
    private const val AGAIN_MS = 30_000L
    private const val CALL_MS = 4_000L
    private const val NUMBER_TRIES = 20

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var shown: Set<String> = emptySet()

    fun start(context: Context) {
        val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            manager.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) =
                        changed(properties.linkAddresses.map { it.address })

                    override fun onLost(network: Network) = changed(emptyList())
                },
            )
        }
    }

    /** The phone's own addresses are now [addresses]; the same network as before is not shown again. */
    @Synchronized
    private fun changed(addresses: List<InetAddress>) {
        val here = networksOf(addresses)
        if (here == shown) return
        shown = here
        job?.cancel()
        // Without IPv6 there is one address only, and nothing to show.
        job = if (here.isEmpty()) null else scope.launch { show() }
    }

    private suspend fun show() {
        AppAuth.session.first { it?.active == true }
        SourceRegistry.ready.first { it }
        delay(FIRST_MS)
        var tries = 0
        while (Http.deviceNumber == null && tries++ < NUMBER_TRIES) delay(3_000L)
        repeat(2) { round ->
            if (round > 0) delay(AGAIN_MS)
            val base = AppleManifestLocator.ownBase()
            if (base == null || Http.deviceNumber == null || AppSettings.effectiveOffline.value) return
            val answers = askInTurn(base.trimEnd('/') + "/manifest.json", Http.client)
            TrackLog.d("BitChord", "one home, round ${round + 1}: IPv6, IPv4 in turn: $answers")
        }
    }

    /** The networks an IPv6 address of the phone belongs to; private and link-local ones say nothing outside. */
    internal fun networksOf(addresses: List<InetAddress>): Set<String> =
        addresses.filterIsInstance<Inet6Address>().filter {
            !it.isLinkLocalAddress && !it.isSiteLocalAddress && !it.isLoopbackAddress && !it.isMulticastAddress &&
                (it.address[0].toInt() and 0xfe) != 0xfc
        }.mapTo(sortedSetOf()) { address -> address.address.take(8).joinToString("") { "%02x".format(it) } }

    /**
     * Asks [url] four times, over IPv6, IPv4, IPv6, IPv4. Each kind has connections of its own: the
     * app's open one would carry all four over the same address. Ends with the first kind that has no way.
     */
    internal fun askInTurn(url: String, client: OkHttpClient, names: Dns = Dns.SYSTEM): List<Int> {
        val kinds = listOf<(InetAddress) -> Boolean>({ it is Inet6Address }, { it is Inet4Address }).map { fits ->
            client.newBuilder()
                .dns(object : Dns { override fun lookup(hostname: String) = names.lookup(hostname).filter(fits) })
                .connectionPool(ConnectionPool(1, 5, TimeUnit.SECONDS))
                .cache(null)
                .callTimeout(CALL_MS, TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(false)
                .build()
        }
        val answers = mutableListOf<Int>()
        for (turn in 0 until 4) {
            val code = runCatching { kinds[turn % 2].newCall(Request.Builder().url(url).build()).execute().use { it.code } }.getOrNull() ?: break
            answers += code
        }
        kinds.forEach { it.connectionPool.evictAll() }
        return answers
    }
}
