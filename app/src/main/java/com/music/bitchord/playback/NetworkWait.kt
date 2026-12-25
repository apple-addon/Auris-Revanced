package com.music.bitchord.playback

import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The player stands at a song it cannot fetch, because there is no network, and goes on
 * with it when there is one. The buttons turn their circle for as long.
 */
internal object NetworkWait {
    private val waiting = MutableStateFlow(false)
    val active: StateFlow<Boolean> = waiting.asStateFlow()

    fun set(on: Boolean) {
        waiting.value = on
    }

    /** Survives a lookup that hangs on a dead line; nobody waits for that one any longer. */
    private val probes = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Whether anything out there answers: our server or Apple. Nobody else is asked: the app talks to no others. */
    suspend fun reachable(hosts: List<String> = listOf("music.alac.in", "music.apple.com"), port: Int = 443): Boolean = coroutineScope {
        val answers = hosts.map { host ->
            probes.async { runCatching { Socket().use { it.connect(InetSocketAddress(host, port), PROBE_MS) } }.isSuccess }
        }
        withTimeoutOrNull(PROBE_MS + 500L) { answers.any { it.await() } } ?: false
    }

    private const val PROBE_MS = 3_000

    /**
     * What to do with a song that is not on the phone while there is no network. A
     * downloaded one further on is played; with none, moving on only loses the song the
     * listener chose: in a tunnel a whole album ran past, one song every few seconds.
     * The offline switch is no tunnel: nothing comes back by itself then.
     */
    fun holds(switchedOffline: Boolean, savedFurtherOn: Boolean): Boolean = !switchedOffline && !savedFurtherOn
}
