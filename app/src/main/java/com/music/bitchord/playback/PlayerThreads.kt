package com.music.bitchord.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.PlaybackLooperProvider
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * The two players' own threads, started before the players are built.
 *
 * Building a player starts its thread and waits for it. On a phone busy opening
 * the app that wait was 22 ms on the main thread (S22, 2026-12-23). Each player
 * still has a thread of its own, the very one it would have started.
 */
@OptIn(UnstableApi::class)
internal object PlayerThreads {
    private val asked = AtomicBoolean(false)
    private val ready = ConcurrentLinkedQueue<PlaybackLooperProvider>()

    /** Once a process, for the service's first two players. */
    fun warm() {
        if (!asked.compareAndSet(false, true)) return
        thread(name = "player-threads") {
            repeat(2) { ready += PlaybackLooperProvider().also { it.obtainLooper() } }
        }
    }

    /** A started thread to build one player on, or null to let it start its own. [PlaybackLooperProvider.releaseLooper] it once built. */
    fun take(): PlaybackLooperProvider? = ready.poll()
}
