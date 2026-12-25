package com.music.bitchord

import com.music.bitchord.playback.NetworkWait
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkWaitTest {
    @Test
    fun `in a tunnel the song waits for the network`() = assertTrue(NetworkWait.holds(switchedOffline = false, savedFurtherOn = false))

    @Test
    fun `a downloaded song further on is played meanwhile`() = assertFalse(NetworkWait.holds(switchedOffline = false, savedFurtherOn = true))

    @Test
    fun `a line is there when something answers on it`() = runBlocking {
        val open = java.net.ServerSocket(0)
        assertTrue(NetworkWait.reachable(listOf("127.0.0.1"), open.localPort))
        open.close()
        assertFalse(NetworkWait.reachable(listOf("127.0.0.1"), open.localPort))
        assertFalse(NetworkWait.reachable(listOf("no-such-name.invalid")))
    }

    @Test
    fun `offline by choice nothing is waited for`() = assertFalse(NetworkWait.holds(switchedOffline = true, savedFurtherOn = false))
}
