package com.music.bitchord.download

import android.app.Application
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DownloadQueueTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    private fun song(id: String) = Song(videoId = id, title = "Song $id", artist = "Artist", thumbnailUrl = null, albumName = "Album")

    private fun waitFor(what: String, ready: () -> Boolean) {
        repeat(100) {
            if (ready()) return
            Thread.sleep(50)
        }
        throw AssertionError("not reached: $what")
    }

    private fun gate(wanted: DownloadGate) = runBlocking { withTimeout(3_000) { Downloads.gate.first { it == wanted } } }

    @After
    fun tidy() {
        Downloads.active.value.keys.toList().forEach(Downloads::cancel)
        AppSettings.meteredConnection.value = null
        DownloadWaitlist.write(app, emptyList())
    }

    @Test
    fun `the queue waits for what the listener allows`() {
        assertEquals(DownloadGate.OPEN, downloadGate(offlineMode = false, connected = true, metered = false, wifiOnly = true))
        assertEquals(DownloadGate.WAIT_FOR_WIFI, downloadGate(offlineMode = false, connected = true, metered = true, wifiOnly = true))
        assertEquals(DownloadGate.OPEN, downloadGate(offlineMode = false, connected = true, metered = true, wifiOnly = false))
        assertEquals(DownloadGate.NO_NETWORK, downloadGate(offlineMode = false, connected = true, metered = null, wifiOnly = false))
        assertEquals(DownloadGate.NO_NETWORK, downloadGate(offlineMode = false, connected = false, metered = false, wifiOnly = false))
        assertEquals(DownloadGate.OFFLINE_MODE, downloadGate(offlineMode = true, connected = true, metered = false, wifiOnly = false))
    }

    @Test
    fun `what waits is written down with everything a file needs`() {
        val entry = DownloadWaitlist.Entry(song("a").copy(isExplicit = true, durationText = "3:05", atmosAvailable = true), "Starboy")
        val back = DownloadWaitlist.decode(DownloadWaitlist.encode(listOf(entry, DownloadWaitlist.Entry(song("b"), null))))
        assertEquals(listOf("a", "b"), back.map { it.song.videoId })
        assertEquals(entry, back[0])
        assertNull(back[1].from)
    }

    @Test
    fun `songs asked for on mobile data wait for Wi-Fi and survive the end of the app`() {
        AppSettings.wifiOnlyDownloads.value = true
        AppSettings.meteredConnection.value = true
        Downloads.init(app)
        gate(DownloadGate.WAIT_FOR_WIFI)
        Downloads.enqueueAll(app, listOf(song("a"), song("b"), song("c")), "Starboy")
        assertTrue(Downloads.active.value.values.all { it is DownloadState.Queued })
        waitFor("the list on disk") { DownloadWaitlist.read(app).size == 3 }
        assertEquals("Starboy", DownloadWaitlist.read(app).first().from)
        assertNull("nothing may be fetched on mobile data", shadowOf(app).nextStartedService)

        AppSettings.meteredConnection.value = false
        waitFor("the service on Wi-Fi") {
            shadowOf(app).nextStartedService?.component?.className == DownloadService::class.java.name
        }

        // Wi-Fi goes away in the middle: the track stops and is the first again.
        assertEquals("a", Downloads.takeNext()?.videoId)
        Downloads.putBackRunning()
        assertEquals(0L, Downloads.onIdle("a"))
        assertTrue(Downloads.active.value["a"] is DownloadState.Queued)
        assertEquals("a", Downloads.takeNext()?.videoId)

        // The connection breaks: three more tries at the end of the queue, then it has failed.
        assertTrue(Downloads.triesAgain("a"))
        assertTrue(Downloads.onIdle("a") > 0)
        assertEquals("b", Downloads.takeNext()?.videoId)
        assertEquals("c", Downloads.takeNext()?.videoId)
        repeat(2) {
            assertEquals("a", Downloads.takeNext()?.videoId)
            assertTrue(Downloads.triesAgain("a"))
            Downloads.onIdle("a")
        }
        assertEquals("a", Downloads.takeNext()?.videoId)
        assertTrue(!Downloads.triesAgain("a"))

        // The service goes away while three are being fetched: all three wait again, in their order.
        Downloads.onStopped()
        assertEquals(listOf("b", "c", "a"), generateSequence { Downloads.takeNext()?.videoId }.toList())
        Downloads.cancel("b")
        waitFor("the called off one is gone from disk") { DownloadWaitlist.read(app).map { it.song.videoId } == listOf("c", "a") }
    }
}
